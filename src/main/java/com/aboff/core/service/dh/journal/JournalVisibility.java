package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalPictureResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalTextPictureResponse;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.entity.dh.JournalShowing;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.NameRow;
import com.aboff.core.service.dh.journal.JournalText.Targets;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

/**
 * Decides who sees what in the journal. This is the only place that does.
 * <ol>
 *   <li>Those who run the campaign see everything.</li>
 *   <li>A player sees a page that is for everyone, or for them by name.</li>
 *   <li>A player sees something on a page if they see the page, and it is for everyone or for them by
 *       name.</li>
 *   <li>The table shows the same to all: what is for everyone, on pages that are for everyone.</li>
 *   <li>A player sees a picture if they see a page it belongs to or a text it stands in. It has no
 *       audience of its own.</li>
 * </ol>
 * <p>
 * What is left out here is gone for good: the texts lose their references to it as well, so nothing
 * made from the result has to look again.
 * </p>
 * <p>
 * Call it in a method that {@link ReadsJournal}, or in a transaction that has locked the campaign. The rows
 * come from several queries, and a page from before a change must not meet a part from after it.
 * </p>
 */
@Component
@RequiredArgsConstructor
class JournalVisibility {

    private static final Comparator<VisiblePage> SESSIONS_THEN_TITLES = Comparator
            .comparing((VisiblePage page) -> page.kind() != JournalPageKind.SESSION)
            .thenComparing(VisiblePage::sessionNumber, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(VisiblePage::title, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(VisiblePage::id);

    /** A line that is written live counts as live this long after its last change. */
    private static final Duration STAYS_LIVE = Duration.ofSeconds(30);

    private final JournalAccess journalAccess;
    private final CampaignRepository campaignRepository;
    private final JournalPageRepository pageRepository;
    private final JournalPartRepository partRepository;
    private final JournalPinRepository pinRepository;
    private final JournalGrantRepository grantRepository;
    private final JournalCharacterRepository characterRepository;
    private final JournalStateRepository stateRepository;
    private final JournalShowingRepository showingRepository;
    private final JournalPictureRepository pictureRepository;
    private final Clock clock;

    /**
     * Loads a campaign's journal and leaves out what the viewer may not see. The number of queries
     * doesn't depend on the size of the journal.
     *
     * @param viewer whose rights count
     * @return the journal for this viewer
     * @throws IllegalStateException if there is no transaction, or one that only reads, but not at one point in time
     */
    VisibleJournal of(JournalViewer viewer) {
        checkReadsAtOnePointInTime();
        if (viewer.isGameMaster()) {
            return load(viewer.campaignId(), grantRepository.findAllOfCampaign(viewer.campaignId()),
                    loadNpcs(viewer.campaignId()), showingRepository.findAllOfCampaign(viewer.campaignId()),
                    journalAccess.playersOf(viewer.campaignId()).stream().map(User::getId).collect(toSet()));
        }
        // Only their own grants, no NPCs, showings and players, so that no ID of these can get into the result.
        VisibleJournal everything = load(viewer.campaignId(),
                grantRepository.findOfPlayer(viewer.campaignId(), viewer.userId()), List.of(), List.of(), Set.of());
        return only(everything, audience -> audience.includes(viewer.userId()));
    }

    /**
     * Says whether somebody may see a picture. For a game master that is every picture of the campaign, so
     * their journal isn't loaded for it.
     *
     * @param viewer whose rights count
     * @param pictureId the ID of the picture
     * @return false also if the campaign has no such picture
     */
    boolean isPictureVisible(JournalViewer viewer, String pictureId) {
        return viewer.isGameMaster()
                ? pictureRepository.findOfCampaign(viewer.campaignId(), pictureId).isPresent()
                : of(viewer).pictureIds().contains(pictureId);
    }

    /**
     * Says whether somebody may see a map, without loading the journal for it.
     *
     * @param viewer whose rights count
     * @param pageId the ID of a page
     * @return false also if the campaign has no such page, or it isn't a map
     * @throws IllegalStateException if there is no transaction, or one that only reads, but not at one point in time
     */
    boolean isMapVisible(JournalViewer viewer, String pageId) {
        checkReadsAtOnePointInTime();
        return pageRepository.findOfCampaign(viewer.campaignId(), pageId)
                .filter(page -> page.getKind() == JournalPageKind.MAP)
                .filter(page -> viewer.isGameMaster() || JournalAudience
                        .ofGrants(page.getAudience(), grantRepository.findOfTarget(pageId))
                        .includes(viewer.userId()))
                .isPresent();
    }

    /**
     * Leaves only what may lie on the table, where everyone sees the same.
     *
     * @param journal the journal of any viewer; but for the times, the result is the same for each
     * @return what is for everyone
     */
    VisibleJournal forTable(VisibleJournal journal) {
        return only(journal, JournalAudience::isForEveryone);
    }

    /**
     * Says whether everyone sees something on a page, as on the table.
     *
     * @param page the page
     * @param part a part or line on it
     * @return true if both are for everyone
     */
    boolean isForEveryone(VisiblePage page, VisiblePart part) {
        return page.audience().isForEveryone() && part.audience().isForEveryone();
    }

    /**
     * Notices a missing {@link ReadsJournal}. A transaction that may write passes, because it can't be seen
     * here whether it has locked the campaign. So nothing would notice if the annotation were missing at
     * {@link JournalTableService#getTable}, whose class has such transactions.
     */
    private void checkReadsAtOnePointInTime() {
        Integer isolation = TransactionSynchronizationManager.getCurrentTransactionIsolationLevel();
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()
                && !Objects.equals(isolation, TransactionDefinition.ISOLATION_REPEATABLE_READ)) {
            throw new IllegalStateException("Whoever only reads the journal needs @ReadsJournal");
        }
    }

    private VisibleJournal only(VisibleJournal journal, Predicate<JournalAudience> isAllowed) {
        List<VisiblePage> allowedPages = journal.pages().stream()
                .filter(page -> isAllowed.test(page.audience()))
                .toList();
        Set<String> pageIds = allowedPages.stream().map(VisiblePage::id).collect(toSet());
        Targets targets = new Targets(pageIds, journal.pictureIds());
        List<VisiblePage> pages = allowedPages.stream().map(page -> only(page, isAllowed, targets)).toList();
        return withCharacters(
                pages,
                picturesOn(pages, journal.pictures()),
                journal.characters(),
                List.of(),
                journal.table() != null && pageIds.contains(journal.table().pageId()) ? journal.table() : null,
                journal.fear() != null && journal.fear().isShared() ? journal.fear() : null);
    }

    /** Finds the pictures that are left with these pages. */
    private Map<String, JournalTextPictureResponse> picturesOn(List<VisiblePage> pages,
                                                               Map<String, JournalTextPictureResponse> pictures) {
        if (pictures.isEmpty()) {
            return Map.of();
        }
        return pages.stream()
                .flatMap(page -> Stream.concat(
                        Stream.ofNullable(page.picture()).map(JournalPictureResponse::id),
                        page.texts().stream().flatMap(part -> JournalText.pictures(part.text()).stream())))
                .filter(pictures::containsKey)
                .distinct()
                .collect(toMap(id -> id, pictures::get));
    }

    private VisiblePage only(VisiblePage page, Predicate<JournalAudience> isAllowed, Targets targets) {
        List<VisiblePart> parts = page.parts().stream()
                .filter(part -> isAllowed.test(part.audience()))
                .map(part -> withoutHiddenLinks(part, targets))
                .toList();
        // A line can be empty while it is written. Later there is nothing to see in it.
        List<VisibleLine> lines = page.lines().stream()
                .filter(line -> isAllowed.test(line.part().audience()))
                .map(line -> new VisibleLine(withoutHiddenLinks(line.part(), targets), line.at(), line.isLive(), 0))
                .filter(line -> line.isLive() || !line.isBlank())
                .toList();
        return new VisiblePage(
                page.id(),
                page.kind(),
                lineForReader(page.title(), targets),
                lineForReader(page.summary(), targets),
                pictureForReader(page.picture()),
                page.sessionNumber(),
                page.sessionDate(),
                page.isRunning(),
                page.character(),
                null,
                page.audience(),
                page.givenAt(),
                null,
                parts,
                lines,
                page.pins().stream()
                        .filter(pin -> isAllowed.test(pin.audience()))
                        .map(pin -> withoutHiddenLinks(pin, targets))
                        .toList(),
                List.of(),
                Set.of());
    }

    private VisiblePart withoutHiddenLinks(VisiblePart part, Targets targets) {
        return new VisiblePart(
                part.id(),
                lineForReader(part.heading(), targets),
                JournalText.forReader(part.text(), targets),
                part.audience(),
                part.givenAt());
    }

    private VisiblePin withoutHiddenLinks(VisiblePin pin, Targets targets) {
        boolean leadsToVisiblePage = pin.linkPageId() != null && targets.pageIds().contains(pin.linkPageId());
        return new VisiblePin(pin.id(), pin.x(), pin.y(), lineForReader(pin.label(), targets), pin.sign(),
                leadsToVisiblePage ? pin.linkPageId() : null, pin.audience());
    }

    /** The title is the game master's name for the picture, so readers don't get it. */
    private JournalPictureResponse pictureForReader(JournalPictureResponse picture) {
        return picture == null
                ? null
                : new JournalPictureResponse(picture.id(), null, picture.width(), picture.height());
    }

    /** A title, summary, heading or label shows no pictures, so nobody sees a picture named there. */
    private String lineForReader(String line, Targets targets) {
        return JournalText.forReader(line, new Targets(targets.pageIds(), Set.of()));
    }

    private VisibleJournal load(Long campaignId, List<JournalGrant> grants, List<JournalNpcResponse> npcs,
                                List<JournalShowing> showings, Set<Long> playerIds) {
        Campaign campaign = campaignRepository.getReferenceById(campaignId);
        JournalState state = loadState(campaign);
        List<JournalCharacterResponse> characters = loadCharacters(campaignId);
        Map<String, JournalPictureResponse> pictures = pictureRepository.findAllOfCampaign(campaignId).stream()
                .collect(toMap(JournalPicture::getId, JournalPictureService::toResponse));
        Map<String, List<JournalGrant>> grantsByTarget = grants.stream().collect(groupingBy(JournalGrant::getTargetId));
        List<JournalPage> pages = pageRepository.findAllOfCampaign(campaignId);
        Map<String, List<JournalPart>> partsByPage = partRepository.findAllOfCampaign(campaignId).stream()
                .collect(groupingBy(part -> part.getPage().getId()));
        Map<String, List<JournalPin>> pinsByPage = pinRepository.findAllOfCampaign(campaignId).stream()
                .collect(groupingBy(pin -> pin.getPage().getId()));
        Map<String, List<String>> shownBySession = showings.stream()
                .collect(groupingBy(showing -> showing.getSessionPage().getId(),
                        mapping(showing -> showing.getPage().getId(), toList())));

        return withCharacters(
                pages.stream()
                        .map(page -> toVisiblePage(page, pictures, characters, npcs, grantsByTarget,
                                partsByPage.getOrDefault(page.getId(), List.of()),
                                pinsByPage.getOrDefault(page.getId(), List.of()), state,
                                shownBySession.getOrDefault(page.getId(), List.of()), playerIds))
                        .sorted(SESSIONS_THEN_TITLES)
                        .toList(),
                pictures.values().stream()
                        .map(picture -> new JournalTextPictureResponse(picture.id(), picture.width(), picture.height()))
                        .collect(toMap(JournalTextPictureResponse::id, picture -> picture)),
                characters,
                npcs,
                state.getShownPage() == null
                        ? null
                        : new VisibleTable(state.getShownPage().getId(), state.getShownAt()),
                new VisibleFear(campaign.getFear(), campaign.isFearShared()));
    }

    /** In an ended campaign nothing goes on any more, and nobody could stop it. */
    private JournalState loadState(Campaign campaign) {
        return stateRepository.findById(campaign.getId())
                .filter(state -> !campaign.isEnded())
                .orElseGet(JournalState::new);
    }

    private VisiblePage toVisiblePage(JournalPage page, Map<String, JournalPictureResponse> pictures,
                                      List<JournalCharacterResponse> characters, List<JournalNpcResponse> npcs,
                                      Map<String, List<JournalGrant>> grantsByTarget,
                                      List<JournalPart> parts, List<JournalPin> pins, JournalState state,
                                      List<String> shown, Set<Long> playerIds) {
        JournalCharacterResponse character = characterOf(page, characters);
        List<JournalGrant> grants = grantsOn(page.getId(), grantsByTarget);
        return new VisiblePage(
                page.getId(),
                page.getKind(),
                character != null ? character.name() : page.getTitle(),
                page.getSummary(),
                page.getPicture() == null ? null : pictures.get(page.getPicture().getId()),
                page.getSessionNumber(),
                page.getSessionDate(),
                state.getRunningPage() != null && state.getRunningPage().getId().equals(page.getId()),
                character,
                npcOf(page, npcs),
                JournalAudience.ofGrants(page.getAudience(), grants),
                givenAt(page.getAudienceAt(), grants),
                page.getVersion(),
                parts.stream()
                        .filter(part -> !part.isLine())
                        .map(part -> toVisiblePart(part, grantsOn(part.getId(), grantsByTarget)))
                        .toList(),
                parts.stream()
                        .filter(JournalPart::isLine)
                        .map(line -> new VisibleLine(toVisiblePart(line, grantsOn(line.getId(), grantsByTarget)),
                                line.getCreatedAt(), isLive(line, state), line.getStep()))
                        .toList(),
                pins.stream().map(pin -> toVisiblePin(pin, grantsOn(pin.getId(), grantsByTarget))).toList(),
                shown,
                playerIds);
    }

    private boolean isLive(JournalPart line, JournalState state) {
        return state.getLiveLine() != null
                && state.getLiveLine().getId().equals(line.getId())
                && state.getLiveAt().plus(STAYS_LIVE).isAfter(LocalDateTime.now(clock));
    }

    private VisiblePart toVisiblePart(JournalPart part, List<JournalGrant> grants) {
        return new VisiblePart(
                part.getId(),
                part.getHeading(),
                part.getBody(),
                JournalAudience.ofGrants(part.getAudience(), grants),
                givenAt(part.getAudienceAt(), grants));
    }

    private VisiblePin toVisiblePin(JournalPin pin, List<JournalGrant> grants) {
        return new VisiblePin(
                pin.getId(),
                pin.getX(),
                pin.getY(),
                pin.getLabel(),
                pin.getSign(),
                pin.getLinkPage() == null ? null : pin.getLinkPage().getId(),
                JournalAudience.ofGrants(pin.getAudience(), grants));
    }

    private List<JournalGrant> grantsOn(String id, Map<String, List<JournalGrant>> grantsByTarget) {
        return grantsByTarget.getOrDefault(id, List.of());
    }

    /**
     * Finds out when a player was given something. Only their own grant is loaded, so there is one at
     * most. It counts with every audience: whoever had something by name before it was for everyone
     * doesn't get it anew.
     */
    private LocalDateTime givenAt(LocalDateTime audienceAt, List<JournalGrant> grants) {
        return grants.isEmpty() ? audienceAt : grants.getFirst().getGrantedAt();
    }

    /**
     * Finds the player character a page is about. The sheet of a person's page is an NPC, which
     * isn't for players, so it is not looked up. A character who left the campaign isn't found.
     */
    private JournalCharacterResponse characterOf(JournalPage page, List<JournalCharacterResponse> characters) {
        if (page.getKind() != JournalPageKind.CHARACTER || page.getCharacterSheet() == null) {
            return null;
        }
        Long sheetId = page.getCharacterSheet().getId();
        return characters.stream()
                .filter(character -> character.sheetId().equals(sheetId))
                .findFirst()
                .orElse(null);
    }

    /** Finds the NPC a page is about. One who left the campaign isn't found. */
    private JournalNpcResponse npcOf(JournalPage page, List<JournalNpcResponse> npcs) {
        if (page.getKind() != JournalPageKind.PERSON || page.getCharacterSheet() == null) {
            return null;
        }
        Long sheetId = page.getCharacterSheet().getId();
        return npcs.stream().filter(npc -> npc.sheetId().equals(sheetId)).findFirst().orElse(null);
    }

    /** Gives each character the ID of its page, if that is one of these. */
    private VisibleJournal withCharacters(List<VisiblePage> pages, Map<String, JournalTextPictureResponse> pictures,
                                          List<JournalCharacterResponse> characters, List<JournalNpcResponse> npcs,
                                          VisibleTable table, VisibleFear fear) {
        Map<Long, String> pageIds = pages.stream()
                .filter(page -> page.character() != null)
                .collect(toMap(page -> page.character().sheetId(), VisiblePage::id));
        return new VisibleJournal(pages, pictures, characters.stream()
                .map(character -> character.withPageId(pageIds.get(character.sheetId())))
                .toList(), npcs, table, fear);
    }

    private List<JournalCharacterResponse> loadCharacters(Long campaignId) {
        Map<Long, String> ancestries = joinNames(characterRepository.findAncestries(campaignId));
        Map<Long, String> communities = joinNames(characterRepository.findCommunities(campaignId));
        Map<Long, String> classes = joinNames(characterRepository.findClasses(campaignId));
        return characterRepository.findCharacters(campaignId).stream()
                .map(character -> new JournalCharacterResponse(
                        character.sheetId(),
                        character.name(),
                        ancestries.get(character.sheetId()),
                        communities.get(character.sheetId()),
                        classes.get(character.sheetId()),
                        character.level(),
                        null))
                .toList();
    }

    private List<JournalNpcResponse> loadNpcs(Long campaignId) {
        return characterRepository.findNpcs(campaignId).stream()
                .map(npc -> new JournalNpcResponse(npc.sheetId(), npc.name()))
                .toList();
    }

    private Map<Long, String> joinNames(List<NameRow> rows) {
        return rows.stream().collect(groupingBy(NameRow::sheetId, mapping(NameRow::name, joining(" / "))));
    }
}
