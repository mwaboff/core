package com.aboff.core.service.dh.journal;

import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalNpcResponse;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.service.dh.journal.JournalCharacterRepository.NameRow;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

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
 * </ol>
 * <p>
 * What is left out here is gone for good: the texts lose their references to it as well, so nothing
 * made from the result has to look again.
 * </p>
 * <p>
 * Call it in a transaction that reads at one point in time ({@code REPEATABLE_READ}), or in one that
 * has locked the campaign. The rows come from several queries, and a page from before a change must
 * not meet a part from after it.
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

    private final JournalPageRepository pageRepository;
    private final JournalPartRepository partRepository;
    private final JournalGrantRepository grantRepository;
    private final JournalCharacterRepository characterRepository;

    /**
     * Loads a campaign's journal and leaves out what the viewer may not see. The number of queries
     * doesn't depend on the size of the journal.
     *
     * @param viewer whose rights count
     * @return the journal for this viewer
     */
    VisibleJournal of(JournalViewer viewer) {
        if (viewer.isGameMaster()) {
            return load(viewer.campaignId(), grantRepository.findAllOfCampaign(viewer.campaignId()),
                    loadNpcs(viewer.campaignId()));
        }
        // Only their own grants and no NPCs, so that nobody else's ID can get into the result.
        VisibleJournal everything = load(viewer.campaignId(),
                grantRepository.findOfPlayer(viewer.campaignId(), viewer.userId()), List.of());
        return only(everything, audience -> audience.includes(viewer.userId()));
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

    private VisibleJournal only(VisibleJournal journal, Predicate<JournalAudience> isAllowed) {
        List<VisiblePage> pages = journal.pages().stream()
                .filter(page -> isAllowed.test(page.audience()))
                .toList();
        Set<String> pageIds = pages.stream().map(VisiblePage::id).collect(toSet());
        return withCharacters(
                pages.stream().map(page -> only(page, isAllowed, pageIds)).toList(),
                journal.characters(),
                List.of());
    }

    private VisiblePage only(VisiblePage page, Predicate<JournalAudience> isAllowed, Set<String> pageIds) {
        List<VisiblePart> parts = page.parts().stream()
                .filter(part -> isAllowed.test(part.audience()))
                .map(part -> new VisiblePart(
                        part.id(),
                        JournalText.forReader(part.heading(), pageIds),
                        JournalText.forReader(part.text(), pageIds),
                        part.audience(),
                        part.givenAt()))
                .toList();
        return new VisiblePage(
                page.id(),
                page.kind(),
                JournalText.forReader(page.title(), pageIds),
                JournalText.forReader(page.summary(), pageIds),
                page.sessionNumber(),
                page.sessionDate(),
                page.character(),
                null,
                page.audience(),
                page.givenAt(),
                null,
                parts);
    }

    private VisibleJournal load(Long campaignId, List<JournalGrant> grants, List<JournalNpcResponse> npcs) {
        List<JournalCharacterResponse> characters = loadCharacters(campaignId);
        Map<String, List<JournalGrant>> grantsByTarget = grants.stream().collect(groupingBy(JournalGrant::getTargetId));
        List<JournalPage> pages = pageRepository.findAllOfCampaign(campaignId);
        Map<String, List<VisiblePart>> partsByPage = partRepository.findAllOfCampaign(campaignId).stream()
                .collect(groupingBy(part -> part.getPage().getId(),
                        mapping(part -> toVisiblePart(part, grantsOn(part.getId(), grantsByTarget)), toList())));

        return withCharacters(
                pages.stream()
                        .map(page -> toVisiblePage(page, characters, npcs, grantsOn(page.getId(), grantsByTarget),
                                partsByPage.getOrDefault(page.getId(), List.of())))
                        .sorted(SESSIONS_THEN_TITLES)
                        .toList(),
                characters,
                npcs);
    }

    private VisiblePage toVisiblePage(JournalPage page, List<JournalCharacterResponse> characters,
                                      List<JournalNpcResponse> npcs, List<JournalGrant> grants,
                                      List<VisiblePart> parts) {
        JournalCharacterResponse character = characterOf(page, characters);
        return new VisiblePage(
                page.getId(),
                page.getKind(),
                character != null ? character.name() : page.getTitle(),
                page.getSummary(),
                page.getSessionNumber(),
                page.getSessionDate(),
                character,
                npcOf(page, npcs),
                audience(page.getAudience(), grants),
                givenAt(page.getAudienceAt(), grants),
                page.getVersion(),
                parts);
    }

    private VisiblePart toVisiblePart(JournalPart part, List<JournalGrant> grants) {
        return new VisiblePart(
                part.getId(),
                part.getHeading(),
                part.getBody(),
                audience(part.getAudience(), grants),
                givenAt(part.getAudienceAt(), grants));
    }

    private List<JournalGrant> grantsOn(String id, Map<String, List<JournalGrant>> grantsByTarget) {
        return grantsByTarget.getOrDefault(id, List.of());
    }

    private JournalAudience audience(JournalAudienceKind kind, List<JournalGrant> grants) {
        return JournalAudience.of(kind, grants.stream().map(grant -> grant.getUser().getId()).collect(toSet()));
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
    private VisibleJournal withCharacters(List<VisiblePage> pages, List<JournalCharacterResponse> characters,
                                          List<JournalNpcResponse> npcs) {
        Map<Long, String> pageIds = pages.stream()
                .filter(page -> page.character() != null)
                .collect(toMap(page -> page.character().sheetId(), VisiblePage::id));
        return new VisibleJournal(pages, characters.stream()
                .map(character -> character.withPageId(pageIds.get(character.sheetId())))
                .toList(), npcs);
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
