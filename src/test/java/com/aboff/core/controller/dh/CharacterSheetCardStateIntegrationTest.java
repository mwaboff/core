package com.aboff.core.controller.dh;

import com.aboff.core.model.entity.User;
import com.aboff.core.model.entity.dh.BaseItem;
import com.aboff.core.model.entity.dh.CharacterSheet;
import com.aboff.core.model.entity.dh.CharacterSheetActionState;
import com.aboff.core.model.entity.dh.CharacterSheetCardTokens;
import com.aboff.core.model.entity.dh.CharacterSheetDomainCard;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.DomainCard;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Experience;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.enums.DomainCardType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.Role;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.security.CustomUserDetails;
import com.aboff.core.service.dh.FeatureActionWriter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.collection.CollectionPersister;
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
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the uses, switched-on actions and tokens saved and read through the
 * character sheet endpoints, and for how many queries reading cards takes. Every request starts
 * with an empty session, as it does in production.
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

    /** Set by {@link #vaultCardWithChoice}. */
    private long choiceCardId;
    private long choiceId;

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

    // ==================== one-time choices ====================

    @Test
    void aChoiceIsSavedCorrectedAndClearedOnAVaultedCard() throws Exception {
        vaultCardWithChoice(2, false, "first", "second", "third");
        long sailor = persistExperience(sheet, "Sailor");
        long baker = persistExperience(sheet, "Baker");
        read().andExpect(jsonPath("$.featureActionStates").isEmpty());

        saveChoice("\"chosenOptions\": [\"third\", \"first\"], \"experienceIds\": [%d, %d]".formatted(baker, sailor))
                .andExpect(status().isOk());
        expectChoice(List.of("third", "first"), List.of(baker, sailor));

        saveChoice("\"chosenOptions\": [\"first\", \"second\"]").andExpect(status().isOk());
        saveChoice("\"used\": 1").andExpect(status().isOk());
        expectChoice(List.of("first", "second"), List.of(baker, sailor));

        saveChoice("\"chosenOptions\": [], \"experienceIds\": []").andExpect(status().isOk());
        expectChoice(List.of(), List.of());
    }

    @Test
    void anOptionCanBePickedTwiceOnlyIfItsStepsAllowIt() throws Exception {
        String twice = "\"chosenOptions\": [\"first\", \"first\"]";

        vaultCardWithChoice(2, false, "first", "second");
        saveChoice(twice).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("more than once")));

        vaultCardWithChoice(2, true, "first", "second");
        saveChoice(twice).andExpect(status().isOk());
    }

    @Test
    void rejectsAChoiceTheActionDoesNotOffer() throws Exception {
        vaultCardWithChoice(2, false, "first", "second", "third");

        saveChoice("\"chosenOptions\": [\"first\", \"fourth\"]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("has no option 'fourth'")));
        for (String wrongCount : List.of("\"first\"", "\"first\", \"second\", \"third\"")) {
            saveChoice("\"chosenOptions\": [%s]".formatted(wrongCount)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message", containsString("needs 2 option(s)")));
        }
        expectRejected("\"actionId\": %d, \"chosenOptions\": []".formatted(toggleId), "is not a one-time choice");
        expectRejected("\"actionId\": %d, \"experienceIds\": []".formatted(toggleId), "is not a one-time choice");
        saveChoice("\"chosenOptions\": [null], \"experienceIds\": [null]").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].chosenOptions[0]']").exists())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].experienceIds[0]']").exists());
        read().andExpect(jsonPath("$.featureActionStates").isEmpty());
    }

    @Test
    void aChoiceTakesOnlyDifferentExperiencesOnTheSheet() throws Exception {
        vaultCardWithChoice(1, true, "first");
        long own = persistExperience(sheet, "Sailor");
        long ofAnotherSheet = persistExperience(persistSheet(), "Elsewhere");

        saveChoice("\"experienceIds\": [%d, %d]".formatted(own, ofAnotherSheet)).andExpect(status().isNotFound());
        saveChoice("\"experienceIds\": [%d, %d]".formatted(own, own)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['featureActionStates[0].experienceIds']").exists());
    }

    @Test
    void aDeletedExperienceDropsOutOfTheChoice() throws Exception {
        vaultCardWithChoice(1, true, "first");
        long sailor = persistExperience(sheet, "Sailor");
        long baker = persistExperience(sheet, "Baker");
        saveChoice("\"chosenOptions\": [\"first\"], \"experienceIds\": [%d, %d]".formatted(sailor, baker))
                .andExpect(status().isOk());
        detachAll();

        entityManager.remove(entityManager.find(Experience.class, sailor));

        expectChoice(List.of("first"), List.of(baker));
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
    void readingASheetTakesNoMoreQueriesForTenCardsThanForOne() throws Exception {
        assertThat(queriesToReadASheetWith(10)).isEqualTo(queriesToReadASheetWith(1));
    }

    @Test
    void listingDomainCardsTakesNoMoreQueriesForTenThanForOne() throws Exception {
        // Cards are listed by name, so these come before the example card, whose actions have no gate.
        for (int i = 0; i < 10; i++) {
            persistCardWithGatedAction("Card " + i);
        }

        assertThat(queriesToListCards(10)).isEqualTo(queriesToListCards(1));
    }

    /**
     * Rows for many cards arrive in one query, and Postgres returns them in any order unless the
     * mapping sets one. H2 hides that by returning them in ID order, so this checks the mappings.
     */
    @Test
    void everyCollectionLoadedInBatchesHasAnOrder() {
        assertThat(sessionFactory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel()
                .streamCollectionDescriptors()
                .filter(CollectionPersister::isBatchLoadable)
                // Items' features and campaigns were batched without an order before this check.
                .filter(batched -> !BaseItem.class.isAssignableFrom(batched.getOwnerEntityPersister().getMappedClass()))
                .filter(batched -> !batched.hasOrdering() && !batched.hasManyToManyOrdering())
                .map(CollectionPersister::getRole))
                .isEmpty();
    }

    private long queriesToReadASheetWith(int cards) throws Exception {
        CharacterSheet read = persistSheet();
        for (int i = 0; i < cards; i++) {
            DomainCard held = persistCardWithGatedAction("Card " + cards + "." + i);
            hold(read, held, i < 5);
            entityManager.persist(CharacterSheetActionState.builder().characterSheet(read).card(held)
                    .featureAction(held.getFeatures().iterator().next().getActions().getFirst()).used(1).build());
            entityManager.persist(CharacterSheetCardTokens.builder()
                    .characterSheet(read).card(held).tokens(1).build());
        }
        return queriesFor(get("/api/dh/character-sheets/{id}", read.getId()).param("expand", SHEET_PAGE_EXPAND),
                jsonPath("$.domainCards[*].features[*].actions[*].steps[*]", hasSize(cards)),
                jsonPath("$.featureActionStates", hasSize(cards)),
                jsonPath("$.cardTokens", hasSize(cards)));
    }

    private long queriesToListCards(int size) throws Exception {
        return queriesFor(get("/api/dh/cards/domain").param("expand", "features,actions,costTags,modifiers")
                        .param("expansionId", expansion.getId().toString()).param("size", String.valueOf(size)),
                jsonPath("$.content", hasSize(size)));
    }

    private long queriesFor(MockHttpServletRequestBuilder request, ResultMatcher... expected) throws Exception {
        detachAll();
        Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            mockMvc.perform(request.with(user(new CustomUserDetails(player))))
                    .andExpect(status().isOk()).andExpectAll(expected);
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

    /** Puts a card in the vault whose only action is a one-time choice, and makes it the current one. */
    private void vaultCardWithChoice(int picks, boolean allowRepeats, String... options) {
        Feature feature = feature("Choice");
        FeatureAction choice = FeatureAction.builder().feature(feature).displayOrder(0)
                .actionType(FeatureActionType.ONE_TIME_CHOICE).resetCadence(ResetCadence.PERMANENT).usesMax(1).build();
        for (String option : options) {
            choice.getSteps().add(FeatureActionStep.builder().featureAction(choice)
                    .displayOrder(choice.getSteps().size()).stepType(FeatureStepType.NARRATIVE).rendersChip(false)
                    .choiceGroup("menu").choiceOption(option).choicePicks(picks).choiceAllowRepeats(allowRepeats)
                    .text("Example.").build());
        }
        feature.getActions().add(choice);
        entityManager.persist(choice);
        DomainCard choiceCard = persistCard("Choice Card " + choice.getId(), feature);
        hold(sheet, choiceCard, false);
        choiceId = choice.getId();
        choiceCardId = choiceCard.getId();
    }

    private ResultActions saveChoice(String fields) throws Exception {
        return save("{\"featureActionStates\": [{\"cardId\": %d, \"actionId\": %d, %s}]}"
                .formatted(choiceCardId, choiceId, fields));
    }

    private void expectChoice(List<String> options, List<Long> experienceIds) throws Exception {
        read().andExpect(jsonPath("$.featureActionStates.length()").value(1))
                .andExpect(jsonPath("$.featureActionStates[0].chosenOptions", equalTo(options)))
                .andExpect(jsonPath("$.featureActionStates[0].experienceIds",
                        equalTo(experienceIds.stream().map(Long::intValue).toList())));
    }

    private long persistExperience(CharacterSheet owner, String description) {
        Experience created = Experience.builder()
                .characterSheet(owner).createdBy(player).description(description).modifier(2).build();
        entityManager.persist(created);
        return created.getId();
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
        action.getSteps().add(FeatureActionStep.builder().featureAction(action).displayOrder(0)
                .stepType(FeatureStepType.SPEND_RESOURCE).rendersChip(true)
                .resource("HOPE").amount(1).payer(StepActor.SELF).build());
        feature.getActions().add(action);
        entityManager.persist(action);
        return action;
    }

    private DomainCard persistCardWithGatedAction(String name) {
        Feature feature = feature(name);
        FeatureAction action = addAction(feature, FeatureActionType.ACTIVE);
        action.setSynergyGateDomain(persistDomain("Gate of " + name));
        action.setSynergyGateMinCount(4);
        return persistCard(name, feature);
    }

    private DomainCard persistCard(String name, Feature feature) {
        DomainCard created = DomainCard.builder().name(name).expansion(expansion).isOfficial(false)
                .associatedDomain(persistDomain("Domain of " + name)).level(1).recallCost(0)
                .type(DomainCardType.SPELL).features(Set.of(feature)).build();
        entityManager.persist(created);
        return created;
    }
}
