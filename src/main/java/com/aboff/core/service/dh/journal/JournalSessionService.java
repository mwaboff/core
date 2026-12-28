package com.aboff.core.service.dh.journal;

import com.aboff.core.event.JournalLineTyped;
import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.exception.ReadersChangedException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceChangeDto;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalLineRequest;
import com.aboff.core.model.dto.dh.request.journal.CreateJournalPageRequest;
import com.aboff.core.model.dto.dh.request.journal.JournalSessionRequest;
import com.aboff.core.model.dto.dh.request.journal.UpdateJournalLineRequest;
import com.aboff.core.model.dto.dh.response.journal.GmJournalNewLineResponse;
import com.aboff.core.model.dto.dh.response.journal.GmJournalPageResponse;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.AuditAction;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalItemType;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.util.PlainTextUtil;
import jakarta.persistence.EntityNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

/**
 * Starts and ends the sessions of a campaign and writes the lines of the running one. At most one
 * session runs, and at most one of its lines is live: everyone reads it while it is written.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class JournalSessionService {

    private final JournalAccess journalAccess;
    private final JournalVisibility journalVisibility;
    private final JournalPageService pageService;
    private final JournalAudienceService audienceService;
    private final JournalStateWriter stateWriter;
    private final JournalTableService tableService;
    private final JournalPageRepository pageRepository;
    private final JournalPartRepository partRepository;
    private final GmJournalMapper mapper;
    private final ApplicationEventPublisher eventPublisher;
    private final JournalAudit journalAudit;
    private final Clock clock;

    /**
     * Makes a page for a new session and lets it run. The session that ran before ends. If the number
     * asked for is running already, nothing happens: then it is the repeat of a request whose answer got
     * lost.
     *
     * @param campaignId the ID of the campaign
     * @param request the number, by default the highest plus one, and the day
     * @param auth the current user
     * @return the page of the running session
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws InvalidFieldException if the journal is full
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalPageResponse startSession(Long campaignId, JournalSessionRequest request, Authentication auth) {
        VisibleJournal journal = journalVisibility.of(journalAccess.gameMasterForChange(campaignId, auth));
        Optional<VisiblePage> running = journal.runningSession()
                .filter(session -> session.sessionNumber() != null && session.sessionNumber().equals(request.number()));
        if (running.isPresent()) {
            return mapper.toPage(running.get(), journal);
        }

        int number = request.number() != null ? request.number() : journal.nextSessionNumber();
        String pageId = pageService.createPage(campaignId, new CreateJournalPageRequest(JournalPageKind.SESSION,
                "Session " + number, null, null, null, new JournalSessionRequest(number, request.date()), null), auth).id();
        JournalState state = stateWriter.of(campaignId);
        stateWriter.endLiveLine(state);
        state.setRunningPage(pageRepository.getReferenceById(pageId));
        tableService.rememberShowing(state);

        journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_SESSION_STARTED, campaignId, "journal_page_id: " + pageId, auth);
        return pageService.getPage(campaignId, pageId, auth);
    }

    /**
     * Ends the running session, if there is one, and leaves nothing on the table. The session's page and
     * lines stay. Deleting that page ends the session as well, but leaves the table as it is.
     *
     * @param campaignId the ID of the campaign
     * @param auth the current user
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws IllegalStateException if the campaign has ended
     */
    public void endSession(Long campaignId, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        JournalState state = stateWriter.of(campaignId);
        if (state.getRunningPage() != null) {
            String pageId = state.getRunningPage().getId();
            stateWriter.endLiveLine(state);
            state.setRunningPage(null);
            tableService.clear(campaignId, state, auth);
            journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_SESSION_ENDED, campaignId, "journal_page_id: " + pageId, auth);
        }
    }

    /**
     * Writes a line of the running session. One for everyone gives them the session's page as well, but
     * nothing else on it. If a line with the same key is there already, nothing happens: then it is the
     * repeat of a request whose answer got lost.
     *
     * @param campaignId the ID of the campaign
     * @param request the line
     * @param auth the current user
     * @return the line, and who sees something now that they didn't see before
     * @throws EntityNotFoundException if the user doesn't run the campaign
     * @throws InvalidFieldException if a field isn't valid, or a limit is reached
     * @throws IllegalStateException if no session runs, or the campaign has ended
     */
    public GmJournalNewLineResponse addLine(Long campaignId, CreateJournalLineRequest request, Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForChange(campaignId, auth);
        if (request.audience().kind() == JournalAudienceKind.SOME) {
            throw new InvalidFieldException("audience.kind", "must be GM or ALL");
        }
        boolean isForEveryone = request.audience().kind() == JournalAudienceKind.ALL;
        if (request.isLive() && !isForEveryone) {
            throw new InvalidFieldException("live", "is only for a line for everyone");
        }
        String text = readText(request.text(), request.isLive());

        Optional<JournalPart> written = request.key() == null
                ? Optional.empty()
                : partRepository.findLineByKey(campaignId, request.key());
        if (written.isPresent()) {
            return toRepeatedLine(written.get(), viewer);
        }

        JournalState state = stateWriter.of(campaignId);
        JournalPage session = state.getRunningPage();
        if (session == null) {
            throw new IllegalStateException("No session is running");
        }
        if (partRepository.countLines(session.getId()) >= JournalLimits.LINES) {
            throw new InvalidFieldException("text", "The session is full: %d lines".formatted(JournalLimits.LINES));
        }
        if (request.isLive()) {
            stateWriter.endLiveLine(state);
        }
        JournalPart line = partRepository.save(JournalPart.builder()
                .page(session)
                .isLine(true)
                .position(partRepository.findNextLinePosition(session.getId()))
                .body(text)
                .sentKey(request.key())
                .audience(JournalAudienceKind.GM)
                .audienceAt(LocalDateTime.now(clock))
                .build());
        JournalLimits.checkText(partRepository.countCharacters(campaignId), "text");
        JournalAudience audience = isForEveryone ? JournalAudience.EVERYONE : JournalAudience.GAME_MASTERS;
        // The author has just written the line, and it goes on the page of tonight, whichever state that is in.
        VisiblePage tonight = pageOf(line, journalVisibility.of(viewer));
        Map<String, String> seen = Map.of(
                tonight.id(), JournalRevision.stampOf(tonight),
                line.getId(), JournalRevision.stampOf(find(line, tonight).part(), tonight));
        JournalAudienceChangeDto change = audienceService.give(itemOf(line), audience, true, null, seen, viewer, auth);
        if (request.isLive()) {
            state.setLiveLine(line);
            state.setLiveAt(LocalDateTime.now(clock));
        }

        journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_LINE_CREATED, campaignId, "journal_line_id: " + line.getId(), auth);
        VisiblePage page = pageOf(line, journalVisibility.of(viewer));
        return new GmJournalNewLineResponse(mapper.toLine(find(line, page), page), change);
    }

    /**
     * Changes the text of a line. While the line is live, everyone gets the text at once, and it stays
     * live until a change says otherwise. A line that isn't live doesn't become so: what was written
     * for few must not go out by accident. A new text is refused if its author saw other readers than the
     * line has.
     *
     * @param campaignId the ID of the campaign
     * @param lineId the ID of the line
     * @param request the new text. With a number that isn't higher than the last one it arrived late,
     *                and nothing happens
     * @param auth the current user
     * @return the line as stored
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such line
     * @throws InvalidFieldException if the text isn't valid, or the journal is full
     * @throws ReadersChangedException if the line has other readers than the request says
     * @throws IllegalStateException if the campaign has ended
     */
    public GmJournalPageResponse.Line updateLine(Long campaignId, String lineId, UpdateJournalLineRequest request,
                                                 Authentication auth) {
        JournalViewer viewer = journalAccess.gameMasterForLine(campaignId, auth);
        JournalPart line = partRepository.findLine(campaignId, lineId).orElseThrow(JournalAccess::notFound);
        VisiblePage page = pageOf(line, journalVisibility.of(viewer));
        VisibleLine before = find(line, page);
        if (request.step() != null && request.step() <= line.getStep()) {
            return mapper.toLine(before, page);
        }
        String text = readText(request.text(), request.isLive());
        if (!text.equals(line.getBody())) {
            JournalAudienceService.checkReaders(
                    JournalRevision.ofReaders(page, before.part().audience()), request.readers());
        }

        line.setBody(text);
        if (request.step() != null) {
            line.setStep(request.step());
        }
        JournalLimits.checkText(partRepository.countCharacters(campaignId), "text");

        JournalState state = stateWriter.of(campaignId);
        boolean wasLive = stateWriter.isLiveLine(state, line);
        if (wasLive && request.isLive()) {
            state.setLiveAt(LocalDateTime.now(clock));
        } else if (wasLive) {
            stateWriter.clearLiveLine(state);
        }

        VisibleLine stored = before.with(text, wasLive && request.isLive(), line.getStep());
        boolean isTyped = wasLive && journalVisibility.isForEveryone(page, stored.part());
        if (isTyped) {
            eventPublisher.publishEvent(new JournalLineTyped(campaignId, line.getPage().getId(), lineId,
                    JournalText.withoutLinks(line.getBody()), request.isLive(), line.getStep()));
        }
        if (!isTyped || !request.isLive()) {
            journalAccess.announceChange(campaignId);
            journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_LINE_UPDATED, campaignId, "journal_line_id: " + lineId, auth);
        }
        return mapper.toLine(stored, page);
    }

    /**
     * Deletes a line for good.
     *
     * @param campaignId the ID of the campaign
     * @param lineId the ID of the line
     * @param auth the current user
     * @throws EntityNotFoundException if the user doesn't run the campaign, or it has no such line
     * @throws IllegalStateException if the campaign has ended
     */
    public void deleteLine(Long campaignId, String lineId, Authentication auth) {
        journalAccess.gameMasterForChange(campaignId, auth);
        JournalPart line = partRepository.findLine(campaignId, lineId).orElseThrow(JournalAccess::notFound);
        stateWriter.onHidden(line);
        partRepository.delete(line);
        journalAudit.log(AuditAction.CAMPAIGN_JOURNAL_LINE_DELETED, campaignId, "journal_line_id: " + lineId, auth);
    }

    private String readText(String sent, boolean isLive) {
        String text = PlainTextUtil.tidy(sent);
        if (text.isBlank() && !isLive) {
            throw new InvalidFieldException("text", "Text is required");
        }
        return text;
    }

    /** What the first request opened besides the line isn't known any more, so undoing this hides the line only. */
    private GmJournalNewLineResponse toRepeatedLine(JournalPart line, JournalViewer viewer) {
        VisiblePage page = pageOf(line, journalVisibility.of(viewer));
        JournalAudienceChangeDto change = PageAudiences.of(page)
                .with(Map.of(itemOf(line), JournalAudience.GAME_MASTERS))
                .changeTo(page);
        return new GmJournalNewLineResponse(mapper.toLine(find(line, page), page), change);
    }

    private VisiblePage pageOf(JournalPart line, VisibleJournal journal) {
        return journal.page(line.getPage().getId()).orElseThrow();
    }

    private VisibleLine find(JournalPart line, VisiblePage page) {
        return page.lines().stream()
                .filter(visible -> visible.part().id().equals(line.getId()))
                .findFirst()
                .orElseThrow();
    }

    private JournalItem itemOf(JournalPart line) {
        return new JournalItem(JournalItemType.PART, line.getId());
    }
}
