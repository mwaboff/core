package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalGrant.JournalGrantBuilder;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.repository.UserRepository;
import com.aboff.core.repository.dh.CampaignRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import static java.util.stream.Collectors.toSet;

/**
 * Stores who pages and parts are for. Call it only in a transaction that began with
 * {@link JournalAccess#gameMasterForChange}.
 */
@Component
@RequiredArgsConstructor
class JournalAudienceWriter {

    private final CampaignRepository campaignRepository;
    private final JournalGrantRepository grantRepository;
    private final UserRepository userRepository;
    private final JournalStateWriter stateWriter;
    private final Clock clock;

    /**
     * Reads an audience a game master sent. {@code SOME} without anybody becomes {@code GM}. It may name
     * a player who runs the campaign by now: their grants stay, so answers name them as well.
     *
     * @param campaignId the ID of the campaign
     * @param sent the audience as sent
     * @param field its path in the request, for the error
     * @return the audience
     * @throws InvalidFieldException if it names somebody who isn't a player in this campaign
     */
    JournalAudience read(Long campaignId, JournalAudienceDto sent, String field) {
        if (sent.kind() != JournalAudienceKind.SOME || sent.userIds() == null) {
            return JournalAudience.of(sent.kind(), Set.of());
        }
        Set<Long> userIds = new HashSet<>(sent.userIds());
        Campaign campaign = campaignRepository.findActiveById(campaignId).orElseThrow(JournalAccess::notFound);
        if (!userIds.stream().allMatch(campaign::isPlayer)) {
            throw new InvalidFieldException(field + ".userIds", "must be players in this campaign");
        }
        return JournalAudience.of(sent.kind(), userIds);
    }

    /**
     * Changes who a page is for. If that is what it is already, nothing happens. A page that isn't for
     * everyone any more is taken off the table.
     *
     * @param page a stored page
     * @param audience the new audience
     * @return whether it changed
     */
    boolean set(JournalPage page, JournalAudience audience) {
        List<JournalGrant> grants = grantRepository.findOfTarget(page.getId());
        if (audienceOf(page.getAudience(), grants).equals(audience)) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        setGrants(grants, audience, page.getAudience() == JournalAudienceKind.ALL ? page.getAudienceAt() : now,
                () -> JournalGrant.builder().page(page));
        page.setAudience(audience.kind());
        page.setAudienceAt(now);
        if (!audience.isForEveryone()) {
            stateWriter.onHidden(page);
        }
        return true;
    }

    /**
     * Changes who a part is for, among those who have its page. If that is what it is already,
     * nothing happens.
     *
     * @param part a stored part
     * @param audience the new audience
     * @return whether it changed
     */
    boolean set(JournalPart part, JournalAudience audience) {
        List<JournalGrant> grants = grantRepository.findOfTarget(part.getId());
        if (audienceOf(part.getAudience(), grants).equals(audience)) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        setGrants(grants, audience, part.getAudience() == JournalAudienceKind.ALL ? part.getAudienceAt() : now,
                () -> JournalGrant.builder().part(part));
        part.setAudience(audience.kind());
        part.setAudienceAt(now);
        if (!audience.isForEveryone()) {
            stateWriter.onHidden(part);
        }
        return true;
    }

    /**
     * Gives a new part the audience another one has, since the same moments: the text was there
     * before, it only stands in a part of its own now.
     *
     * @param part a stored part without grants
     * @param original the part it was cut from
     */
    void copy(JournalPart part, JournalPart original) {
        part.setAudience(original.getAudience());
        part.setAudienceAt(original.getAudienceAt());
        grantRepository.findOfTarget(original.getId()).forEach(grant -> grantRepository.save(JournalGrant.builder()
                .part(part).user(grant.getUser()).grantedAt(grant.getGrantedAt()).build()));
    }

    private JournalAudience audienceOf(JournalAudienceKind kind, List<JournalGrant> grants) {
        return JournalAudience.of(kind, grants.stream().map(grant -> grant.getUser().getId()).collect(toSet()));
    }

    /**
     * Whoever had the thing before keeps the time they got it, which tells news from old. So with
     * {@code ALL} the grants stay, though they give nobody access then.
     */
    private void setGrants(List<JournalGrant> grants, JournalAudience audience, LocalDateTime grantedAt,
                           Supplier<JournalGrantBuilder> newGrant) {
        if (audience.isForEveryone()) {
            return;
        }
        Set<Long> missing = new HashSet<>(audience.userIds());
        for (JournalGrant grant : grants) {
            if (!missing.remove(grant.getUser().getId())) {
                grantRepository.delete(grant);
            }
        }
        for (Long userId : missing) {
            grantRepository.save(newGrant.get()
                    .user(userRepository.getReferenceById(userId)).grantedAt(grantedAt).build());
        }
    }
}
