package com.aboff.core.service.dh.journal;

import com.aboff.core.exception.InvalidFieldException;
import com.aboff.core.model.dto.dh.journal.JournalAudienceDto;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Campaign;
import com.aboff.core.model.entity.dh.JournalGrant;
import com.aboff.core.model.entity.dh.JournalPage;
import com.aboff.core.model.entity.dh.JournalPart;
import com.aboff.core.model.entity.dh.JournalPin;
import com.aboff.core.model.enums.JournalAudienceKind;
import com.aboff.core.model.enums.JournalPageKind;
import com.aboff.core.model.enums.Role;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.aboff.core.model.enums.JournalAudienceKind.ALL;
import static com.aboff.core.model.enums.JournalAudienceKind.GM;
import static com.aboff.core.model.enums.JournalAudienceKind.SOME;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class JournalAudienceWriterIntegrationTest {

    /** Older than anything the clock says. */
    private static final LocalDateTime BEFORE = LocalDateTime.of(2026, 2, 2, 20, 0);

    @Autowired
    private JournalAudienceWriter writer;

    @Autowired
    private EntityManager entityManager;

    private JournalFixture fixture;
    private User gameMaster;
    private User sam;
    private User kim;
    private Campaign campaign;
    private JournalPage page;

    @BeforeEach
    void setUp() {
        fixture = new JournalFixture(entityManager);
        gameMaster = fixture.person("writer-gm", Role.USER);
        sam = fixture.person("writer-sam", Role.USER);
        kim = fixture.person("writer-kim", Role.USER);
        campaign = fixture.campaign("Alpha", gameMaster, sam, kim);
        page = fixture.page(campaign, JournalPageKind.OTHER, "Page");
        page.setAudienceAt(BEFORE);
    }

    // ==================== read ====================

    @Test
    void someWithoutAnybodyIsGm() {
        assertThat(read(SOME, List.of())).isEqualTo(audience(GM));
        assertThat(read(SOME, null)).isEqualTo(audience(GM));
    }

    @Test
    void namesCountWithSomeOnly() {
        assertThat(read(ALL, List.of(999L))).isEqualTo(audience(ALL));
        assertThat(read(SOME, List.of(kim.getId(), sam.getId(), sam.getId()))).isEqualTo(audience(SOME, sam, kim));
    }

    @Test
    void aPlayerWhoRunsTheCampaignByNowCanBeNamed() {
        campaign.getGameMasters().add(sam);

        assertThat(read(SOME, List.of(sam.getId()))).isEqualTo(audience(SOME, sam));
    }

    @Test
    void whoeverIsNoPlayerHereCannotBeNamed() {
        assertThatThrownBy(() -> read(SOME, List.of(sam.getId(), gameMaster.getId())))
                .isInstanceOfSatisfying(InvalidFieldException.class,
                        exception -> assertThat(exception.getField()).isEqualTo("audience.userIds"));
    }

    // ==================== finding grants ====================

    @Test
    void theGrantsOfACampaignAreThoseOnPagesPartsAndPins(@Autowired JournalGrantRepository grants) {
        List<String> targets = List.of(
                fixture.pageFor(campaign, JournalPageKind.OTHER, "For Sam", sam).getId(),
                fixture.partFor(page, null, "For Kim", kim).getId(),
                fixture.pinFor(page, "For Sam", null, sam).getId());
        Campaign other = fixture.campaign("Beta", gameMaster, sam);
        JournalPage elsewhere = fixture.pageFor(other, JournalPageKind.MAP, "Elsewhere", sam);
        fixture.partFor(elsewhere, null, "Elsewhere", sam);
        fixture.pinFor(elsewhere, "Elsewhere", null, sam);
        fixture.done();

        assertThat(grants.findAllOfCampaign(campaign.getId())).extracting(JournalGrant::getTargetId)
                .containsExactlyInAnyOrderElementsOf(targets);
    }

    // ==================== set ====================

    @Test
    void theSameAudienceChangesNothing() {
        page.setAudience(SOME);
        fixture.grant(page, sam);

        assertThat(writer.set(page, audience(SOME, sam))).isFalse();
        assertThat(page.getAudienceAt()).isEqualTo(BEFORE);
    }

    @Test
    void whoGetsAHiddenThingGetsItNow() {
        assertThat(writer.set(page, audience(SOME, sam))).isTrue();

        assertThat(page.getAudience()).isEqualTo(SOME);
        assertThat(page.getAudienceAt()).isAfter(BEFORE);
        assertThat(grants(page.getId())).containsOnlyKeys(sam.getId());
        assertThat(grants(page.getId()).get(sam.getId())).isEqualTo(page.getAudienceAt());
    }

    @Test
    void whoKeepsAThingKeepsTheTime() {
        writer.set(page, audience(SOME, sam));
        ageGrants();

        writer.set(page, audience(SOME, sam, kim));

        assertThat(grants(page.getId()).get(sam.getId())).isEqualTo(BEFORE);
        assertThat(grants(page.getId()).get(kim.getId())).isAfter(BEFORE);
    }

    @Test
    void narrowingFromEveryoneKeepsTheTime() {
        page.setAudience(ALL);

        writer.set(page, audience(SOME, sam));

        assertThat(grants(page.getId())).isEqualTo(Map.of(sam.getId(), BEFORE));
    }

    @Test
    void wideningToEveryoneKeepsTheGrantsForTheirTime() {
        writer.set(page, audience(SOME, sam));
        ageGrants();

        writer.set(page, audience(ALL));

        assertThat(page.getAudience()).isEqualTo(ALL);
        assertThat(grants(page.getId())).isEqualTo(Map.of(sam.getId(), BEFORE));
    }

    @Test
    void takingAThingBackDeletesTheGrants() {
        writer.set(page, audience(SOME, sam, kim));

        writer.set(page, audience(GM));

        assertThat(page.getAudience()).isEqualTo(GM);
        assertThat(grants(page.getId())).isEmpty();
    }

    @Test
    void aPartHasAnAudienceOfItsOwn() {
        JournalPart part = fixture.part(page, ALL, null, "text");

        assertThat(writer.set(part, audience(SOME, kim))).isTrue();
        assertThat(writer.set(part, audience(SOME, kim))).isFalse();

        assertThat(part.getAudience()).isEqualTo(SOME);
        assertThat(grants(part.getId())).containsOnlyKeys(kim.getId());
        assertThat(page.getAudience()).isEqualTo(GM);
    }

    @Test
    void aPinHasAnAudienceOfItsOwn() {
        JournalPin pin = fixture.pin(page, ALL, "The inn", null);
        pin.setAudienceAt(BEFORE);

        assertThat(writer.set(pin, audience(SOME, kim))).isTrue();
        assertThat(writer.set(pin, audience(SOME, kim))).isFalse();

        assertThat(pin.getAudience()).isEqualTo(SOME);
        assertThat(pin.getAudienceAt()).isAfter(BEFORE);
        assertThat(grants(pin.getId())).containsExactly(Map.entry(kim.getId(), BEFORE));
        assertThat(page.getAudience()).isEqualTo(GM);
    }

    // ==================== copy ====================

    @Test
    void aCopyIsAsOldAsTheOriginal() {
        for (JournalAudienceKind kind : List.of(ALL, SOME)) {
            JournalPart original = fixture.partFor(page, null, "text", sam);
            original.setAudience(kind);
            original.setAudienceAt(BEFORE);
            JournalPart cut = fixture.part(page, GM, null, "rest");

            writer.copy(cut, original);

            assertThat(cut.getAudience()).isEqualTo(kind);
            assertThat(cut.getAudienceAt()).isEqualTo(BEFORE);
            assertThat(grants(cut.getId())).isNotEmpty().isEqualTo(grants(original.getId()));
        }
    }

    private JournalAudience read(JournalAudienceKind kind, List<Long> userIds) {
        return writer.read(campaign.getId(), new JournalAudienceDto(kind, userIds), "audience");
    }

    private JournalAudience audience(JournalAudienceKind kind, User... players) {
        return JournalAudience.of(kind, Set.of(players).stream().map(User::getId).collect(toSet()));
    }

    private void ageGrants() {
        entityManager.createQuery("SELECT g FROM JournalGrant g", JournalGrant.class).getResultList()
                .forEach(grant -> grant.setGrantedAt(BEFORE));
    }

    /** The stored grants on a page or part: who, and since when. */
    private Map<Long, LocalDateTime> grants(String targetId) {
        return entityManager.createQuery("SELECT g FROM JournalGrant g", JournalGrant.class).getResultStream()
                .filter(grant -> grant.getTargetId().equals(targetId))
                .collect(toMap(grant -> grant.getUser().getId(), JournalGrant::getGrantedAt));
    }
}
