package com.aboff.core.controller.dh;

import com.aboff.core.model.dto.dh.response.CharacterSheetResponse;
import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetActionState;
import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.Role;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.CharacterSheetService;
import com.aboff.core.service.dh.FeatureActionWriter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the uses, switched-on actions and tokens saved and read through the
 * character sheet endpoints. Every request starts with an empty session, as it does in production.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class CharacterSheetCardStateIntegrationTest {

    /** What the character sheet page asks for. */
    private static final String SHEET_PAGE_EXPAND = "experiences,communityCards,ancestryCards,class,subclassCards,"
            + "domainCards,inventoryWeapons,inventoryArmors,inventoryItems,features,questions,costTags,modifiers,"
            + "transformationCard,knownMartialStances,activeMartialStance,actions";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CharacterSheetService characterSheetService;

    @Autowired
    private FeatureActionWriter featureActionWriter;

    @Autowired
    private SessionFactory sessionFactory;

    @PersistenceContext
    private EntityManager entityManager;

    private User player;
    private Expansion expansion;
    private CharacterSheet sheet;

    /** In the loadout, with a toggle that can be used twice and an action without a use limit. */
    private DomainCard card;
    private long cardId;
    private long toggleId;
    private long unlimitedId;

    @BeforeEach
    void setUp() {
        player = persistUser("player", Role.USER);
        expansion = Expansion.builder().name("Card State Test Book").isPublished(true).build();
        entityManager.persist(expansion);
        sheet = persistSheet();

        Feature feature = feature("Example");
        FeatureAction toggle = addAction(feature, FeatureActionType.TOGGLE);
        toggle.setResetCadence(ResetCadence.LONG_REST);
        toggle.setUsesMax(2);
        FeatureAction unlimited = addAction(feature, FeatureActionType.ACTIVE);
        card = persistCard("Example Card", feature);
        hold(sheet, card, true);
        cardId = card.getId();
        toggleId = toggle.getId();
        unlimitedId = unlimited.getId();
    }

    // ==================== saving and reading ====================

    @Test
    void oneRequestSavesUsesSwitchesTokensAndOtherFields() throws Exception {
        save("""
                {"hopeMarked": 1,
                 "featureActionStates": [{"cardId": %d, "actionId": %d, "used": 1, "active": true}],
                 "cardTokens": [{"cardId": %d, "tokens": 3}]}""".formatted(cardId, toggleId, cardId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hopeMarked").value(1))
                .andExpect(jsonPath("$.featureActionStates").doesNotExist())
                .andExpect(jsonPath("$.cardTokens").doesNotExist());

        expectSaved(1, true, 3);
    }

    @Test
    void valuesAndEntriesThatAreNotSentStayAsTheyAre() throws Exception {
        saveState(2, true, 5);

        save("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"used\": 0}]}"
                .formatted(cardId, toggleId)).andExpect(status().isOk());
        expectSaved(0, true, 5);

        save("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"active\": false}]}"
                .formatted(cardId, toggleId)).andExpect(status().isOk());
        save("{\"cardTokens\": [{\"cardId\": %d, \"tokens\": 0}]}".formatted(cardId)).andExpect(status().isOk());
        save("{\"hopeMarked\": 2}").andExpect(status().isOk());
        expectSaved(0, false, 0);
    }

    @Test
    void theSameEntryTwiceInOneRequestKeepsTheLast() throws Exception {
        save("""
                {"featureActionStates": [{"cardId": %1$d, "actionId": %2$d, "used": 2, "active": true},
                                         {"cardId": %1$d, "actionId": %2$d, "used": 1}],
                 "cardTokens": [{"cardId": %1$d, "tokens": 1}, {"cardId": %1$d, "tokens": 4}]}"""
                .formatted(cardId, toggleId)).andExpect(status().isOk());

        expectSaved(1, true, 4);
    }

    @Test
    void cardsThatShareAFeatureAreCountedSeparately() throws Exception {
        DomainCard twin = persistCard("Twin", card.getFeatures().iterator().next());
        hold(sheet, twin, true);
        saveState(2, true, 5);

        save("""
                {"featureActionStates": [{"cardId": %1$d, "actionId": %2$d, "used": 1}],
                 "cardTokens": [{"cardId": %1$d, "tokens": 1}]}""".formatted(twin.getId(), toggleId))
                .andExpect(status().isOk());

        read().andExpect(content().json("""
                {"featureActionStates": [{"cardId": %1$d, "actionId": %3$d, "used": 2, "active": true},
                                         {"cardId": %2$d, "actionId": %3$d, "used": 1, "active": false}],
                 "cardTokens": [{"cardId": %1$d, "tokens": 5}, {"cardId": %2$d, "tokens": 1}]}"""
                .formatted(cardId, twin.getId(), toggleId)));
    }

    @Test
    void theListsAreEmptyWhenNothingIsSavedAndAbsentUnlessActionsAreExpanded() throws Exception {
        read().andExpect(jsonPath("$.featureActionStates").isEmpty())
                .andExpect(jsonPath("$.cardTokens").isEmpty());

        saveState(1, true, 3);
        detachAll();
        mockMvc.perform(get("/api/dh/character-sheets/{id}", sheet.getId())
                        .param("expand", "domainCards,features").with(user(new CustomUserDetails(player))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.featureActionStates").doesNotExist())
                .andExpect(jsonPath("$.cardTokens").doesNotExist());
    }

    @Test
    void theOwnerAndModeratorsCanSaveAndOthersCannot() throws Exception {
        String body = "{\"cardTokens\": [{\"cardId\": %d, \"tokens\": 3}]}".formatted(cardId);

        saveAs(persistUser("stranger", Role.USER), body).andExpect(status().isForbidden());
        read().andExpect(jsonPath("$.cardTokens").isEmpty());
        saveAs(persistUser("moderator", Role.MODERATOR), body).andExpect(status().isOk());
        read().andExpect(jsonPath("$.cardTokens[0].tokens").value(3));
    }

    // ==================== rejected values ====================

    @Test
    void rejectsValuesTheActionCannotTake() throws Exception {
        expectRejected("\"actionId\": %d, \"used\": 3".formatted(toggleId), "has only 2 use(s)");
        expectRejected("\"actionId\": %d, \"used\": 0".formatted(unlimitedId), "has no use limit");
        expectRejected("\"actionId\": %d, \"active\": false".formatted(unlimitedId), "cannot be switched on or off");
    }

    @Test
    void rejectsInvalidEntriesByField() throws Exception {
        save("""
                {"featureActionStates": [{"used": -1}, null],
                 "cardTokens": [{"cardId": 1, "tokens": -1}, {"cardId": 1, "tokens": 100}, {}, null]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].cardId']").exists())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].actionId']").exists())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].used']").exists())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[1]']").exists())
                .andExpect(jsonPath("$.fieldErrors['cardTokens[0].tokens']").exists())
                .andExpect(jsonPath("$.fieldErrors['cardTokens[1].tokens']").exists())
                .andExpect(jsonPath("$.fieldErrors['cardTokens[2].cardId']").exists())
                .andExpect(jsonPath("$.fieldErrors['cardTokens[2].tokens']").exists())
                .andExpect(jsonPath("$.fieldErrors['cardTokens[3]']").exists());
    }

    @Test
    void cardsTheSheetDoesNotHoldAndActionsNotOnTheCardAreNotFound() throws Exception {
        Feature otherFeature = feature("Other");
        long otherActionId = addAction(otherFeature, FeatureActionType.TOGGLE).getId();
        long otherCardId = persistCard("Other Card", otherFeature).getId();

        save("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"active\": true}]}"
                .formatted(otherCardId, otherActionId)).andExpect(status().isNotFound());
        save("{\"cardTokens\": [{\"cardId\": %d, \"tokens\": 1}]}".formatted(otherCardId))
                .andExpect(status().isNotFound());
        save("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"active\": true}]}"
                .formatted(cardId, otherActionId)).andExpect(status().isNotFound());
    }

    // ==================== changing the loadout ====================

    @Test
    void movingACardToTheVaultSwitchesItOffAndKeepsUsesAndTokens() throws Exception {
        saveState(1, true, 3);

        save(loadout("", cardId)).andExpect(status().isOk());
        expectSaved(1, false, 3);

        save(loadout(cardId, "")).andExpect(status().isOk());
        expectSaved(1, false, 3);
    }

    @Test
    void editingTheLoadoutAroundACardKeepsItSwitchedOn() throws Exception {
        saveState(1, true, 3);
        long added = persistCard("Added", feature("Added")).getId();

        save(loadout(cardId, added)).andExpect(status().isOk());

        expectSaved(1, true, 3);
    }

    @Test
    void entriesAreCheckedAgainstTheLoadoutInTheSameRequest() throws Exception {
        String entry = ", \"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, \"used\": 2%s}]";
        saveState(1, true, 3);

        // An action that vaults its own card spends the use in the same save.
        save(loadout("", cardId, entry.formatted(cardId, toggleId, ""))).andExpect(status().isOk());
        expectSaved(2, false, 3);

        save(loadout(cardId, "", entry.formatted(cardId, toggleId, ", \"active\": true"))).andExpect(status().isOk());
        expectSaved(2, true, 3);

        save(loadout("", cardId, entry.formatted(cardId, toggleId, ", \"active\": true")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("is in the vault")));
    }

    @Test
    void aRemovedCardHidesItsStateUntilItReturns() throws Exception {
        saveState(1, true, 3);

        save(loadout("", "")).andExpect(status().isOk());
        read().andExpect(jsonPath("$.featureActionStates").isEmpty())
                .andExpect(jsonPath("$.cardTokens").isEmpty());

        save(loadout(cardId, "")).andExpect(status().isOk());
        expectSaved(1, false, 3);
    }

    // ==================== changing the card's actions ====================

    @Test
    void removingAnActionRemovesItsStateAndKeepsTheTokens() throws Exception {
        saveState(1, true, 3);
        detachAll();

        featureActionWriter.replaceActions(
                entityManager.find(Feature.class, card.getFeatures().iterator().next().getId()), List.of());

        read().andExpect(jsonPath("$.featureActionStates").isEmpty())
                .andExpect(jsonPath("$.cardTokens[0].tokens").value(3));
    }

    // ==================== queries ====================

    @Test
    void readingASheetTakesNoMoreQueriesForTenCardsThanForOne() {
        assertThat(queriesToRead(10)).isEqualTo(queriesToRead(1));
    }

    private long queriesToRead(int cards) {
        CharacterSheet read = persistSheet();
        for (int i = 0; i < cards; i++) {
            Feature feature = feature("Feature " + i);
            FeatureAction action = addAction(feature, FeatureActionType.ACTIVE);
            Domain domain = persistDomain("Gate " + cards + "." + i);
            action.setSynergyGateDomain(domain);
            action.setSynergyGateMinCount(4);
            DomainCard held = persistCard("Card " + cards + "." + i, feature);
            hold(read, held, i < 5);
            entityManager.persist(CharacterSheetActionState.builder()
                    .characterSheet(read).card(held).featureAction(action).used(1).build());
            entityManager.persist(CharacterSheetCardTokens.builder()
                    .characterSheet(read).card(held).tokens(1).build());
        }
        detachAll();
        Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            CharacterSheetResponse response =
                    characterSheetService.getCharacterSheetById(read.getId(), SHEET_PAGE_EXPAND);
            assertThat(response.getFeatureActionStates()).hasSize(cards);
            assertThat(response.getCardTokens()).hasSize(cards);
            assertThat(response.getDomainCards()).hasSize(cards)
                    .allSatisfy(held -> assertThat(held.getFeatures().getFirst().getActions()).hasSize(1));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    // ==================== helpers ====================

    private ResultActions save(String body) throws Exception {
        return saveAs(player, body);
    }

    private ResultActions saveAs(User caller, String body) throws Exception {
        detachAll();
        return mockMvc.perform(put("/api/dh/character-sheets/{id}", sheet.getId())
                .contentType(MediaType.APPLICATION_JSON).content(body)
                .with(user(new CustomUserDetails(caller))));
    }

    /** Saves state for the example card's toggle, and its tokens. */
    private void saveState(int used, boolean active, int tokens) throws Exception {
        save("""
                {"featureActionStates": [{"cardId": %1$d, "actionId": %2$d, "used": %3$d, "active": %4$b}],
                 "cardTokens": [{"cardId": %1$d, "tokens": %5$d}]}"""
                .formatted(cardId, toggleId, used, active, tokens)).andExpect(status().isOk());
    }

    /** Reads the sheet as someone who doesn't own it, because anyone signed in may. */
    private ResultActions read() throws Exception {
        detachAll();
        return mockMvc.perform(get("/api/dh/character-sheets/{id}", sheet.getId())
                        .param("expand", SHEET_PAGE_EXPAND)
                        .with(user(new CustomUserDetails(User.builder().id(-1L).username("viewer").role(Role.USER).build()))))
                .andExpect(status().isOk());
    }

    private void expectSaved(int used, boolean active, int tokens) throws Exception {
        read().andExpect(jsonPath("$.featureActionStates.length()").value(1))
                .andExpect(jsonPath("$.featureActionStates[0].cardId").value(cardId))
                .andExpect(jsonPath("$.featureActionStates[0].actionId").value(toggleId))
                .andExpect(jsonPath("$.featureActionStates[0].used").value(used))
                .andExpect(jsonPath("$.featureActionStates[0].active").value(active))
                .andExpect(jsonPath("$.cardTokens.length()").value(1))
                .andExpect(jsonPath("$.cardTokens[0].cardId").value(cardId))
                .andExpect(jsonPath("$.cardTokens[0].tokens").value(tokens));
    }

    private void expectRejected(String entry, String message) throws Exception {
        save("{\"featureActionStates\": [{\"cardId\": %d, %s}]}".formatted(cardId, entry))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString(message)));
    }

    private static String loadout(Object equipped, Object vault) {
        return loadout(equipped, vault, "");
    }

    private static String loadout(Object equipped, Object vault, String moreFields) {
        return "{\"equippedDomainCardIds\": [%s], \"vaultDomainCardIds\": [%s]%s}"
                .formatted(equipped, vault, moreFields);
    }

    private void detachAll() {
        entityManager.flush();
        entityManager.clear();
    }

    private User persistUser(String name, Role role) {
        User created = User.builder().username(name).email(name + "@example.com").role(role).build();
        entityManager.persist(created);
        return created;
    }

    private CharacterSheet persistSheet() {
        CharacterSheet created = CharacterSheet.builder()
                .name("Example").level(5).majorDamageThreshold(3).severeDamageThreshold(6).owner(player).build();
        entityManager.persist(created);
        return created;
    }

    private void hold(CharacterSheet holder, DomainCard held, boolean equipped) {
        entityManager.persist(CharacterSheetDomainCard.builder()
                .characterSheet(holder).domainCard(held).equipped(equipped).build());
    }

    private Domain persistDomain(String name) {
        Domain created = Domain.builder().name(name).expansion(expansion).isOfficial(false).build();
        entityManager.persist(created);
        return created;
    }

    private Feature feature(String name) {
        Feature created = Feature.builder().name(name).featureType(FeatureType.DOMAIN).isOfficial(false).build();
        entityManager.persist(created);
        return created;
    }

    private FeatureAction addAction(Feature feature, FeatureActionType type) {
        FeatureAction action = FeatureAction.builder()
                .feature(feature).displayOrder(feature.getActions().size()).actionType(type).build();
        FeatureActionStep step = FeatureActionStep.builder().featureAction(action).displayOrder(0)
                .stepType(FeatureStepType.CRAFT).rendersChip(true).build();
        step.getMaterials().add(FeatureActionStepMaterial.builder()
                .step(step).displayOrder(0).resource("SCRAP").amount(1).build());
        action.getSteps().add(step);
        feature.getActions().add(action);
        entityManager.persist(action);
        return action;
    }

    private DomainCard persistCard(String name, Feature feature) {
        DomainCard created = DomainCard.builder().name(name).expansion(expansion).isOfficial(false)
                .associatedDomain(persistDomain("Domain of " + name)).level(1).recallCost(0)
                .type(DomainCardType.SPELL).features(Set.of(feature)).build();
        entityManager.persist(created);
        return created;
    }
}
