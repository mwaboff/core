package com.aboff.core.controller.dh;

import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.Armor;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetCondition;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.Companion;
import com.aboff.core.model.entity.dh.CompanionTraining;
import com.aboff.core.model.entity.dh.Condition;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.Loot;
import com.aboff.core.model.entity.dh.Weapon;
import com.aboff.core.model.enums.Burden;
import com.aboff.core.model.enums.CompanionTrainingOption;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.Role;
import com.aboff.core.model.enums.Trait;
import com.aboff.core.security.CustomUserDetails;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks that every change to a character moves the sheet's {@code lastModifiedAt}, also when only
 * something that belongs to the sheet changes. The GM screen compares it to decide which characters
 * to load again. Add a test here for every new way to change a character.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class CharacterSheetLastModifiedIntegrationTest {

    private static final LocalDateTime LONG_AGO = LocalDateTime.of(2020, 1, 1, 0, 0);

    @Autowired
    private MockMvc mockMvc;

    @PersistenceContext
    private EntityManager entityManager;

    private User player;
    private Expansion expansion;
    private CharacterSheet sheet;
    private DomainCard card;
    private FeatureAction toggle;

    @BeforeEach
    void setUp() {
        player = persist(User.builder().username("player").email("player@example.com").role(Role.USER).build());
        expansion = persist(Expansion.builder().name("Last Modified Test Book").isPublished(true).build());
        sheet = persist(CharacterSheet.builder().name("Example").level(2)
                .majorDamageThreshold(3).severeDamageThreshold(6).owner(player).build());
        Domain domain = persist(Domain.builder().name("Example").expansion(expansion).isOfficial(false).build());
        Feature feature = persist(Feature.builder()
                .name("Example").featureType(FeatureType.DOMAIN).isOfficial(false).build());
        toggle = persist(FeatureAction.builder()
                .feature(feature).displayOrder(0).actionType(FeatureActionType.TOGGLE).build());
        feature.getActions().add(toggle);
        card = persist(DomainCard.builder().name("Example Card").expansion(expansion).isOfficial(false)
                .associatedDomain(domain).level(1).recallCost(0).type(DomainCardType.SPELL)
                .features(Set.of(feature)).build());
        persist(CharacterSheetDomainCard.builder().characterSheet(sheet).domainCard(card).equipped(true).build());
    }

    // ==================== the sheet itself ====================

    @Test
    void hitPoints() throws Exception {
        expectMovesAfter(updateSheet("{\"hitPointMarked\": 1}"));
    }

    @Test
    void notes() throws Exception {
        expectMovesAfter(patch("/api/dh/character-sheets/{id}/notes", sheet.getId())
                .content("{\"notes\": \"Example.\"}"));
    }

    @Test
    void weapons() throws Exception {
        Weapon weapon = persist(Weapon.builder().name("Example").expansion(expansion).isOfficial(true)
                .isPrimary(true).trait(Trait.STRENGTH).range(Range.MELEE).burden(Burden.ONE_HANDED).tier(1)
                .damage(DamageRoll.builder().diceType(DiceType.D6).damageType(DamageType.PHYSICAL).build()).build());

        expectMovesAfter(updateSheet("{\"inventoryWeapons\": [{\"weaponId\": %d}]}".formatted(weapon.getId())));
    }

    @Test
    void armor() throws Exception {
        Armor armor = persist(Armor.builder().name("Example").expansion(expansion).isOfficial(true).tier(1)
                .baseMajorThreshold(8).baseSevereThreshold(12).baseScore(3).build());

        expectMovesAfter(updateSheet(
                "{\"inventoryArmors\": [{\"armorId\": %d, \"equipped\": true}]}".formatted(armor.getId())));
    }

    @Test
    void items() throws Exception {
        Loot item = persist(Loot.builder()
                .name("Example").expansion(expansion).isOfficial(true).isConsumable(false).tier(1).build());

        expectMovesAfter(updateSheet("{\"inventoryItems\": [{\"lootId\": %d}]}".formatted(item.getId())));
    }

    @Test
    void loadout() throws Exception {
        expectMovesAfter(updateSheet(
                "{\"equippedDomainCardIds\": [], \"vaultDomainCardIds\": [%d]}".formatted(card.getId())));
    }

    @Test
    void cardTokens() throws Exception {
        expectMovesAfter(updateSheet(
                "{\"cardTokens\": [{\"cardId\": %d, \"tokens\": 2}]}".formatted(card.getId())));
    }

    @Test
    void cardEffects() throws Exception {
        expectMovesAfter(updateSheet("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"active\": true}]}"
                .formatted(card.getId(), toggle.getId())));
    }

    @Test
    void levelUpAndUndo() throws Exception {
        expectMovesAfter(post("/api/dh/character-sheets/{id}/level-up", sheet.getId())
                .content("{\"advancements\": [{\"type\": \"GAIN_HP\"}, {\"type\": \"GAIN_STRESS\"}]}"));
        expectMovesAfter(delete("/api/dh/character-sheets/{id}/level-up", sheet.getId()));
    }

    // ==================== experiences ====================

    @Test
    void experienceCreated() throws Exception {
        expectMovesAfter(post("/api/dh/experiences")
                .content("{\"characterSheetId\": %d, \"description\": \"Example\"}".formatted(sheet.getId())));
    }

    @Test
    void experienceUpdated() throws Exception {
        expectMovesAfter(put("/api/dh/experiences/{id}", persistExperience().getId()).content("{\"modifier\": 3}"));
    }

    @Test
    void experienceDeleted() throws Exception {
        Experience experience = persistExperience();

        expectMovesAfter(delete("/api/dh/experiences/{id}", experience.getId()));

        assertThat(entityManager.find(Experience.class, experience.getId())).isNull();
    }

    @Test
    void companionExperienceCreatedUpdatedAndDeleted() throws Exception {
        Companion companion = persistCompanion();
        Experience existing = persist(Experience.builder()
                .companion(companion).createdBy(player).description("Example").modifier(2).build());

        expectMovesAfter(post("/api/dh/experiences")
                .content("{\"companionId\": %d, \"description\": \"Example\"}".formatted(companion.getId())));
        expectMovesAfter(put("/api/dh/experiences/{id}", existing.getId()).content("{\"modifier\": 3}"));
        expectMovesAfter(delete("/api/dh/experiences/{id}", existing.getId()));
    }

    // ==================== conditions ====================

    @Test
    void conditionCreated() throws Exception {
        expectMovesAfter(post("/api/dh/character-sheet-conditions")
                .content("{\"characterSheetId\": %d, \"conditionId\": %d}"
                        .formatted(sheet.getId(), persistCondition().getId())));
    }

    @Test
    void conditionUpdated() throws Exception {
        expectMovesAfter(put("/api/dh/character-sheet-conditions/{id}", attachCondition().getId())
                .content("{\"magnitude\": 2}"));
    }

    @Test
    void conditionDeleted() throws Exception {
        CharacterSheetCondition instance = attachCondition();

        expectMovesAfter(delete("/api/dh/character-sheet-conditions/{id}", instance.getId()));

        assertThat(entityManager.find(CharacterSheetCondition.class, instance.getId())).isNull();
    }

    // ==================== companions ====================

    @Test
    void companionCreated() throws Exception {
        expectMovesAfter(post("/api/dh/companions").content("""
                {"characterSheetId": %d, "name": "Example", "attackName": "Bite",
                 "attackRange": "MELEE", "damageDice": "D6"}""".formatted(sheet.getId())));
    }

    @Test
    void companionUpdated() throws Exception {
        expectMovesAfter(put("/api/dh/companions/{id}", persistCompanion().getId()).content("{\"stressMarked\": 1}"));
    }

    @Test
    void companionDeleted() throws Exception {
        expectMovesAfter(delete("/api/dh/companions/{id}", persistCompanion().getId()));
    }

    @Test
    void companionTrainingAdded() throws Exception {
        expectMovesAfter(post("/api/dh/companions/{id}/trainings", persistCompanion().getId())
                .content("{\"option\": \"AWARE\"}"));
    }

    @Test
    void companionTrainingRemoved() throws Exception {
        Companion companion = persistCompanion();
        CompanionTraining training = persist(CompanionTraining.builder()
                .companion(companion).option(CompanionTrainingOption.AWARE).acquiredAtLevel(2).build());

        expectMovesAfter(delete("/api/dh/companions/{id}/trainings/{trainingId}",
                companion.getId(), training.getId()));
    }

    // ==================== helpers ====================

    private void expectMovesAfter(MockHttpServletRequestBuilder request) throws Exception {
        entityManager.flush();
        entityManager.createQuery("UPDATE CharacterSheet cs SET cs.lastModifiedAt = :longAgo WHERE cs.id = :id")
                .setParameter("longAgo", LONG_AGO).setParameter("id", sheet.getId()).executeUpdate();
        entityManager.clear();

        mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).with(user(new CustomUserDetails(player))))
                .andExpect(status().is2xxSuccessful());

        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(CharacterSheet.class, sheet.getId()).getLastModifiedAt()).isAfter(LONG_AGO);
    }

    private MockHttpServletRequestBuilder updateSheet(String body) {
        return put("/api/dh/character-sheets/{id}", sheet.getId()).content(body);
    }

    private Experience persistExperience() {
        return persist(Experience.builder()
                .characterSheet(sheet).createdBy(player).description("Example").modifier(2).build());
    }

    private Condition persistCondition() {
        return persist(Condition.builder().name("Example").expansion(expansion).build());
    }

    private CharacterSheetCondition attachCondition() {
        return persist(CharacterSheetCondition.builder()
                .characterSheet(sheet).condition(persistCondition()).magnitude(1).build());
    }

    private Companion persistCompanion() {
        return persist(Companion.builder().characterSheet(sheet).name("Example").attackName("Bite")
                .baseAttackRange(Range.MELEE).baseDamageDice(DiceType.D6).build());
    }

    private <T> T persist(T entity) {
        entityManager.persist(entity);
        return entity;
    }
}
