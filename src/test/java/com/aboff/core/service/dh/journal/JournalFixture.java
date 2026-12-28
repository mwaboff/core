package com.aboff.core.service.dh.journal;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalPicture;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.entity.dh.JournalState;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.JournalPinSign;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

/**
 * Stores people, campaigns and journals for the journal's integration tests.
 */
class JournalFixture {

    private static final LocalDateTime LONG_AGO = LocalDateTime.of(2026, 1, 1, 12, 0);

    private final EntityManager entityManager;

    JournalFixture(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    User person(String name, Role role) {
        return persist(User.builder().username(name).email(name + "@example.test").role(role).build());
    }

    Campaign campaign(String name, User creator, User... players) {
        return persist(Campaign.builder()
                .name(name)
                .creator(creator)
                .gameMasters(new HashSet<>(Set.of(creator)))
                .players(new HashSet<>(List.of(players)))
                .build());
    }

    CharacterSheet sheet(String name, User owner) {
        return persist(CharacterSheet.builder()
                .name(name).level(3).majorDamageThreshold(3).severeDamageThreshold(6).owner(owner).build());
    }

    /** A page nobody but the game masters sees, to be changed as needed. */
    JournalPage page(Campaign campaign, JournalPageKind kind, String title) {
        return persist(JournalPage.builder()
                .campaign(campaign)
                .kind(kind)
                .title(title)
                .audience(JournalAudienceKind.GM)
                .audienceAt(LONG_AGO)
                .build());
    }

    /** A page for everyone. */
    JournalPage openPage(Campaign campaign, JournalPageKind kind, String title) {
        JournalPage page = page(campaign, kind, title);
        page.setAudience(JournalAudienceKind.ALL);
        return page;
    }

    /** A page for these players. */
    JournalPage pageFor(Campaign campaign, JournalPageKind kind, String title, User... players) {
        JournalPage page = page(campaign, kind, title);
        page.setAudience(JournalAudienceKind.SOME);
        for (User player : players) {
            grant(page, player);
        }
        return page;
    }

    /** A part after those the page has, for {@code GM} or for {@code ALL} who have the page. */
    JournalPart part(JournalPage page, JournalAudienceKind audience, String heading, String text) {
        long position = entityManager
                .createQuery("SELECT COUNT(p) FROM JournalPart p WHERE p.page = :page", Long.class)
                .setParameter("page", page)
                .getSingleResult();
        return persist(JournalPart.builder()
                .page(page)
                .position((int) position)
                .heading(heading)
                .body(text)
                .audience(audience)
                .audienceAt(LONG_AGO)
                .build());
    }

    /** A part for these players, as far as they have the page. */
    JournalPart partFor(JournalPage page, String heading, String text, User... players) {
        JournalPart part = part(page, JournalAudienceKind.SOME, heading, text);
        for (User player : players) {
            grant(part, player);
        }
        return part;
    }

    /** A pin in the middle of a map, for {@code GM} or for {@code ALL} who have the map. */
    JournalPin pin(JournalPage map, JournalAudienceKind audience, String label, JournalPage linkPage) {
        return persist(JournalPin.builder()
                .page(map)
                .x(0.5)
                .y(0.5)
                .label(label)
                .sign(JournalPinSign.INN)
                .linkPage(linkPage)
                .audience(audience)
                .audienceAt(LONG_AGO)
                .build());
    }

    /** A pin for these players, as far as they have the map. */
    JournalPin pinFor(JournalPage map, String label, JournalPage linkPage, User... players) {
        JournalPin pin = pin(map, JournalAudienceKind.SOME, label, linkPage);
        for (User player : players) {
            persist(JournalGrant.builder().pin(pin).user(player).grantedAt(LONG_AGO).build());
        }
        return pin;
    }

    /** Makes a line of a part; call it before {@link #done}. */
    static JournalPart asLine(JournalPart part) {
        part.setLine(true);
        return part;
    }

    /** Lets a session run, puts a page on the table and makes a line live, as far as they are given. */
    JournalState state(Campaign campaign, JournalPage running, JournalPage shown, JournalPart live) {
        LocalDateTime now = LocalDateTime.now();
        return persist(JournalState.builder().campaign(campaign).runningPage(running)
                .shownPage(shown).shownAt(shown == null ? null : now)
                .liveLine(live).liveAt(live == null ? null : now).build());
    }

    /** A picture without files; {@link TestPictures} writes them. */
    JournalPicture picture(Campaign campaign, String title) {
        return persist(JournalPicture.builder().campaign(campaign).title(title)
                .width(800).height(600).sizeBytes(1000).createdAt(LONG_AGO).build());
    }

    void grant(JournalPage page, User player) {
        persist(JournalGrant.builder().page(page).user(player).grantedAt(LONG_AGO).build());
    }

    void grant(JournalPart part, User player) {
        persist(JournalGrant.builder().part(part).user(player).grantedAt(LONG_AGO).build());
    }

    <T> T persist(T entity) {
        entityManager.persist(entity);
        return entity;
    }

    /** Writes everything to the database and forgets it, so that the next request has to read it. */
    void done() {
        entityManager.flush();
        entityManager.clear();
    }

    static RequestPostProcessor signedInAs(User person) {
        return user(new CustomUserDetails(person));
    }
}
