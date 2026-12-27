package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.EditConflictException;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
import com.aboff.core.model.AuditContext;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalSessionRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalPageRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalResponse;
import com.aboff.core.model.dto.dh.response.journal.JournalCharacterResponse;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.repository.dh.CampaignRepository;
import com.aboff.core.repository.dh.CharacterSheetRepository;
import com.aboff.core.service.AuditLogger;
import com.aboff.core.util.PlainTextUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.IntStream;

import static java.util.stream.Collectors.toMap;

/**
 * Reads and writes the pages of a campaign's journal for those who run it. The isolation of the
 * reading methods matters, see {@link JournalVisibility}.
 */
@Service
@RequiredArgsConstructor
public class JournalPageService {

    private static final Set<JournalPageKind> INTERCHANGEABLE_KINDS = Set.of(JournalPageKind.PERSON,
            JournalPageKind.PLACE, JournalPageKind.QUEST, JournalPageKind.HISTORY, JournalPageKind.OTHER);

    private static final Set<JournalPageKind> KINDS_WITH_PICTURE = Set.of(JournalPageKind.MAP, JournalPageKind.PICTURE);

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalAudienceWriter audienceWriter;
    private final GmJournalMapper mapper;
    private final JournalPageRepository pageRepository;
    private final JournalPartRepository partRepository;
    private final JournalPictureRepository pictureRepository;
    private final JournalPlayers journalPlayers;
    private final CampaignRepository campaignRepository;
    private final CharacterSheetRepository characterSheetRepository;
    private final AuditLogger auditLogger;
    private final Clock clock;

    /** What stands on a page besides its parts. A sheet that isn't in the campaign any more is left out. */
    private record Contents(JournalPageKind kind, String title, String summary, String pictureId, Long sheetId,
                            Integer sessionNumber, LocalDate sessionDate) {

        static Contents of(VisiblePage page) {
            Long sheetId = null;
            if (page.character() != null) {
                sheetId = page.character().sheetId();
            } else if (page.npc() != null) {
                sheetId = page.npc().sheetId();
            }
            return new Contents(page.kind(), page.title(), page.summary(),
                    page.picture() == null ? null : page.picture().id(), sheetId, page.sessionNumber(), page.sessionDate());
        }
    }

    /**
     * A part as it is to be stored.
     *
     * @param id the ID of the stored part, null for a new one
     * @param audience who it is to be for; null if {@code likePart} isn't on the page
     * @param likePart for a new part the ID of the stored part it was cut from, or null
     */
    private record NewPart(String id, String heading, String text, JournalAudience audience, String likePart) {

        boolean hasContentsOf(VisiblePart stored) {
            return (id == null || id.equals(stored.id()))
                    && text.equals(stored.text())
                    && Objects.equals(heading, stored.heading());
        }

        /**
         * Says whether the stored part is what an earlier save of this one left. That save may have
         * changed or deleted the part it was cut from, so {@code likePart} can't be checked any more.
         */
        boolean canHaveBecome(VisiblePart stored) {
            return likePart != null || stored.audience().equals(audience);
        }
    }

    /**
     * Reads the start of the journal: all pages, without their text, and who and what they can be for.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @return the journal
     * @throws EntityNotFoundException if the user doesn't run the campaign
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GmJournalResponse getJournal(Long campaignId, Authentication auth) {
        JournalViewer viewer = journalAccess.gameMaster(campaignId, auth);
        return mapper.toJournal(
                campaignRepository.getReferenceById(campaignId),
                journalVisibility.of(viewer),
                journalPlayers.of(campaignId));
    }

    /**
     * Reads one page with everything on it.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param auth the current user
     * @return the page
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such page
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public GmJournalPageResponse getPage(Long campaignId, String pageId, Authentication auth) {
        return read(journalAccess.gameMaster(campaignId, auth), pageId);
    }

    /**
     * Makes a page that only game masters see.
     *
     * @param campaignId the ID of the campaign
     * @param request the page
     * @param auth the current user
     * @return the page as stored
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws InvalidFieldException if a field doesn't fit the kind of page or the campaign, or a limit is reached
     * @throws IllegalStateException if the campaign has ended
     */
    @Transactional
    public GmJournalPageResponse createPage(Long campaignId, CreateJournalPageRequest request, Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        if (journal.pages().size() >= JournalLimits.PAGES) {
            throw new InvalidFieldException("pages", "The journal is full: %d pages".formatted(JournalLimits.PAGES));
        }
        if (request.kind() == JournalPageKind.CHARACTER && request.sheetId() == null) {
            throw new InvalidFieldException("sheetId", "is required for the page of a character");
        }
        JournalSessionRequest session = request.session();
        if (request.kind() == JournalPageKind.SESSION && (session == null || session.number() == null)) {
            session = new JournalSessionRequest(journal.nextSessionNumber(), session == null ? null : session.date());
        }
        Contents contents = readContents(campaignId, request.kind(), request.title(), request.summary(),
                request.pictureId(), request.sheetId(), session, journal, null);
        List<NewPart> parts = readParts(campaignId, request);

        JournalPage page = JournalPage.builder()
                .campaign(campaignRepository.getReferenceById(campaignId))
                .audience(JournalAudienceKind.GM)
                .audienceAt(LocalDateTime.now(clock))
                .build();
        store(contents, page);
        pageRepository.save(page);
        for (int position = 0; position < parts.size(); position++) {
            storeNewPart(parts.get(position), page, position, null);
        }
        JournalLimits.checkText(partRepository.countCharacters(campaignId), "parts");

        log(AuditAction.CAMPAIGN_JOURNAL_PAGE_CREATED, campaignId, page.getId(), auth);
        return read(viewer, page.getId());
    }

    /**
     * Replaces the contents of a page, all at once. Who the page is for stays as it is; a part only
     * changes its audience if the request says so.
     * <p>
     * A request that started from an older version is refused, unless it says what is stored already:
     * then it is the repeat of a save whose answer got lost. The same goes for one whose author saw
     * other readers than the page has.
     * </p>
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param request the new contents
     * @param auth the current user
     * @return the page as stored, and the parts whose audience changed
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such page
     * @throws EditConflictException if the page has changed since the version the request names, or it names
     *                               a part that isn't on the page
     * @throws ReadersChangedException if the page has other readers than the request says
     * @throws InvalidFieldException if a field doesn't fit the kind of page or the campaign, or a limit is reached
     * @throws IllegalStateException if the campaign has ended
     */
    @Transactional
    public GmJournalPageResponse updatePage(Long campaignId, String pageId, UpdateJournalPageRequest request,
                                            Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        VisibleJournal journal = journalVisibility.of(viewer);
        VisiblePage stored = journal.page(pageId).orElseThrow(JournalAccess::notFound);
        Contents contents = readContents(campaignId, request.kind(), request.title(), request.summary(),
                request.pictureId(), request.sheetId(), request.session(), journal, stored);
        List<NewPart> parts = readParts(campaignId, request, stored);

        boolean isCurrent = request.version().equals(stored.version());
        boolean sameContents = contents.equals(Contents.of(stored))
                && allMatch(parts, stored.parts(), NewPart::hasContentsOf);
        boolean isStored = sameContents && allMatch(parts, stored.parts(), isCurrent
                ? (part, storedPart) -> storedPart.audience().equals(part.audience())
                : NewPart::canHaveBecome);
        if (isStored) {
            return toSavedPage(stored, journal);
        }
        if (!isCurrent || parts.stream().anyMatch(part -> part.audience() == null)) {
            throw changedSomewhereElse();
        }
        JournalAudienceService.checkReaders(JournalRevision.ofReaders(stored), request.readers());

        JournalPage page = pageRepository.findById(pageId).orElseThrow(JournalAccess::notFound);
        if (!contents.equals(Contents.of(stored))) {
            store(contents, page);
        }
        boolean hasNewParts = parts.stream().anyMatch(part -> part.id() == null);
        if (!sameContents || hasNewParts) {
            page.setVersion(page.getVersion() + 1);
        }
        storeParts(parts, page, stored);
        JournalLimits.checkText(partRepository.countCharacters(campaignId), "parts");

        log(AuditAction.CAMPAIGN_JOURNAL_PAGE_UPDATED, campaignId, pageId, auth);
        return toSavedPage(stored, journalVisibility.of(viewer));
    }

    /**
     * Deletes a page for good, with everything on it.
     *
     * @param campaignId the ID of the campaign
     * @param pageId the ID of the page
     * @param auth the current user
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such page
     * @throws IllegalStateException if the campaign has ended
     */
    @Transactional
    public void deletePage(Long campaignId, String pageId, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        if (pageRepository.deleteOfCampaign(campaignId, pageId) == 0) {
            throw JournalAccess.notFound();
        }
        log(AuditAction.CAMPAIGN_JOURNAL_PAGE_DELETED, campaignId, pageId, auth);
    }

    private GmJournalPageResponse read(JournalViewer viewer, String pageId) {
        VisibleJournal journal = journalVisibility.of(viewer);
        return mapper.toPage(journal.page(pageId).orElseThrow(JournalAccess::notFound), journal);
    }

    private GmJournalPageResponse toSavedPage(VisiblePage before, VisibleJournal journal) {
        VisiblePage page = journal.page(before.id()).orElseThrow();
        return mapper.toSavedPage(page, journal, PageAudiences.of(before).changeTo(page));
    }

    // ==================== reading a request ====================

    /** Tidies and checks everything but the parts. {@code stored} is null for a new page. */
    private Contents readContents(Long campaignId, JournalPageKind kind, String title, String summary, String pictureId,
                                  Long sheetId, JournalSessionRequest session, VisibleJournal journal,
                                  VisiblePage stored) {
        if (stored != null && kind != stored.kind()
                && !(INTERCHANGEABLE_KINDS.contains(kind) && INTERCHANGEABLE_KINDS.contains(stored.kind()))) {
            throw new InvalidFieldException("kind", "%s can't become %s".formatted(stored.kind(), kind));
        }
        if (session != null && kind != JournalPageKind.SESSION) {
            throw new InvalidFieldException("session", "is only for the page of a session");
        }
        if (pictureId == null ? KINDS_WITH_PICTURE.contains(kind) : !journal.pictureIds().contains(pictureId)) {
            throw new InvalidFieldException("pictureId", "must be the ID of a picture in this campaign");
        }
        if (sheetId != null) {
            checkSheet(campaignId, kind, sheetId, journal, stored);
        }
        String shownTitle = kind == JournalPageKind.CHARACTER && sheetId != null
                ? character(sheetId, journal).name()
                : line(title);
        if (shownTitle == null) {
            throw new InvalidFieldException("title", "Title is required");
        }
        return new Contents(kind, shownTitle, line(summary), pictureId, sheetId,
                session == null ? null : session.number(),
                session == null ? null : session.date());
    }

    private void checkSheet(Long campaignId, JournalPageKind kind, Long sheetId, VisibleJournal journal,
                            VisiblePage stored) {
        switch (kind) {
            case CHARACTER -> character(sheetId, journal);
            case PERSON -> {
                if (journal.npcs().stream().noneMatch(npc -> npc.sheetId().equals(sheetId))) {
                    throw new InvalidFieldException("sheetId", "must be an NPC of this campaign");
                }
            }
            default -> throw new InvalidFieldException("sheetId", "is only for characters and people");
        }
        pageRepository.findIdBySheet(campaignId, sheetId)
                .filter(pageId -> stored == null || !pageId.equals(stored.id()))
                .ifPresent(pageId -> {
                    throw new InvalidFieldException("sheetId", "has a page already");
                });
    }

    private JournalCharacterResponse character(Long sheetId, VisibleJournal journal) {
        return journal.characters().stream()
                .filter(character -> character.sheetId().equals(sheetId))
                .findFirst()
                .orElseThrow(() -> new InvalidFieldException("sheetId", "must be a player character of this campaign"));
    }

    private List<NewPart> readParts(Long campaignId, CreateJournalPageRequest request) {
        List<CreateJournalPageRequest.Part> sent = request.parts() == null ? List.of() : request.parts();
        checkMayHaveParts(request.kind(), sent);
        List<NewPart> parts = new ArrayList<>();
        for (int i = 0; i < sent.size(); i++) {
            CreateJournalPageRequest.Part part = sent.get(i);
            JournalAudience audience = part.audience() == null
                    ? JournalAudience.of(JournalAudienceKind.ALL, Set.of())
                    : audienceWriter.read(campaignId, part.audience(), "parts[%d].audience".formatted(i));
            parts.add(new NewPart(null, line(part.heading()), PlainTextUtil.tidy(part.text()), audience, null));
        }
        return parts;
    }

    /** Works out what each sent part is to be, compared with the parts the page has. */
    private List<NewPart> readParts(Long campaignId, UpdateJournalPageRequest request, VisiblePage stored) {
        checkMayHaveParts(request.kind(), request.parts());
        Map<String, JournalAudience> storedAudiences = audiencesOf(stored);
        // On a page somebody can read already, a new part stays hidden until the game master gives it.
        JournalAudience forNewParts = JournalAudience.of(
                stored.audience().kind() == JournalAudienceKind.GM ? JournalAudienceKind.ALL : JournalAudienceKind.GM,
                Set.of());

        Set<String> ids = new HashSet<>();
        List<NewPart> parts = new ArrayList<>();
        for (int i = 0; i < request.parts().size(); i++) {
            UpdateJournalPageRequest.Part part = request.parts().get(i);
            String field = "parts[%d]".formatted(i);
            if (part.id() != null && !ids.add(part.id())) {
                throw new InvalidFieldException(field + ".id", "must not stand on the page twice");
            }
            if (part.likePart() != null && (part.id() != null || part.audience() != null)) {
                throw new InvalidFieldException(field + ".likePart", "is only for a new part without an audience");
            }
            String source = part.id() != null ? part.id() : part.likePart();
            JournalAudience audience = source == null ? forNewParts : storedAudiences.get(source);
            if (audience == null && part.id() != null) {
                throw changedSomewhereElse();
            }
            if (part.audience() != null) {
                audience = audienceWriter.read(campaignId, part.audience(), field + ".audience");
            }
            parts.add(new NewPart(part.id(), line(part.heading()), PlainTextUtil.tidy(part.text()), audience,
                    part.likePart()));
        }
        return parts;
    }

    private void checkMayHaveParts(JournalPageKind kind, List<?> parts) {
        if (KINDS_WITH_PICTURE.contains(kind) && !parts.isEmpty()) {
            throw new InvalidFieldException("parts", "A map or picture has no parts");
        }
    }

    private Map<String, JournalAudience> audiencesOf(VisiblePage page) {
        return page.parts().stream().collect(toMap(VisiblePart::id, VisiblePart::audience));
    }

    /** Tidies a title, summary or heading; nothing but spaces becomes null. */
    private String line(String text) {
        String tidied = text == null ? "" : PlainTextUtil.tidy(text).strip();
        return tidied.isEmpty() ? null : tidied;
    }

    /** Compares each part with the stored one at the same place. */
    private boolean allMatch(List<NewPart> parts, List<VisiblePart> stored,
                             BiPredicate<NewPart, VisiblePart> isSame) {
        return parts.size() == stored.size()
                && IntStream.range(0, parts.size()).allMatch(i -> isSame.test(parts.get(i), stored.get(i)));
    }

    private EditConflictException changedSomewhereElse() {
        return new EditConflictException("The page was changed somewhere else");
    }

    // ==================== storing ====================

    private void store(Contents contents, JournalPage page) {
        page.setKind(contents.kind());
        page.setTitle(contents.title());
        page.setSummary(contents.summary());
        page.setPicture(contents.pictureId() == null
                ? null
                : pictureRepository.getReferenceById(contents.pictureId()));
        page.setCharacterSheet(contents.sheetId() == null
                ? null
                : characterSheetRepository.getReferenceById(contents.sheetId()));
        page.setSessionNumber(contents.sessionNumber());
        page.setSessionDate(contents.sessionDate());
    }

    private void storeParts(List<NewPart> parts, JournalPage page, VisiblePage stored) {
        Map<String, JournalPart> leftOver = new HashMap<>();
        partRepository.findAllById(stored.parts().stream().map(VisiblePart::id).toList())
                .forEach(part -> leftOver.put(part.getId(), part));

        Map<String, JournalAudience> storedAudiences = audiencesOf(stored);

        // New parts first: "like that part" means the audience it has before this save.
        for (int position = 0; position < parts.size(); position++) {
            NewPart part = parts.get(position);
            if (part.id() == null) {
                storeNewPart(part, page, position, leftOver.get(part.likePart()));
            }
        }
        for (int position = 0; position < parts.size(); position++) {
            NewPart part = parts.get(position);
            if (part.id() != null) {
                JournalPart entity = leftOver.remove(part.id());
                entity.setHeading(part.heading());
                entity.setBody(part.text());
                entity.setPosition(position);
                if (!part.audience().equals(storedAudiences.get(part.id()))) {
                    audienceWriter.set(entity, part.audience());
                }
            }
        }
        partRepository.deleteAll(leftOver.values());
    }

    private void storeNewPart(NewPart part, JournalPage page, int position, JournalPart original) {
        JournalPart entity = partRepository.save(JournalPart.builder()
                .page(page)
                .position(position)
                .heading(part.heading())
                .body(part.text())
                .audience(JournalAudienceKind.GM)
                .audienceAt(LocalDateTime.now(clock))
                .build());
        if (original != null) {
            audienceWriter.copy(entity, original);
        } else {
            audienceWriter.set(entity, part.audience());
        }
    }

    private void log(AuditAction action, Long campaignId, String pageId, Authentication auth) {
        auditLogger.log(action, AuditContext.forUser(auth).withCampaignId(campaignId).build(),
                "journal_page_id: " + pageId);
    }
}
