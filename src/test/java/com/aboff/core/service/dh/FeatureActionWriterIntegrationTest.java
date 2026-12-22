package com.aboff.core.service.dh;

import com.aboff.core.model.dto.dh.request.FeatureActionInput;
import com.aboff.core.model.dto.dh.request.FeatureActionStepInput;
import com.aboff.core.model.entity.dh.CardCostTag;
import com.aboff.core.model.entity.dh.Domain;
import com.aboff.core.model.entity.dh.Expansion;
import com.aboff.core.model.entity.dh.Feature;
import com.aboff.core.model.entity.dh.FeatureAction;
import com.aboff.core.model.entity.dh.FeatureActionStep;
import com.aboff.core.model.entity.dh.FeatureActionStepMaterial;
import com.aboff.core.model.entity.dh.FeatureModifier;
import com.aboff.core.model.enums.Aggregation;
import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.aboff.core.model.enums.CostTagCategory;
import com.aboff.core.model.enums.DamageScale;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.FeatureType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.ModifierValueSource;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import com.aboff.core.model.enums.UseGate;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Exercises {@link FeatureActionWriter} and the entity mappings behind it against a real
 * database: what is stored, what is kept, and how many queries reading it back takes.
 */
@SpringBootTest
@TestPropertySource(locations = "classpath:application-test.properties")
@Transactional
class FeatureActionWriterIntegrationTest {

    @Autowired
    private FeatureActionWriter writer;

    @Autowired
    private FeatureActionService featureActionService;

    @Autowired
    private FeatureService featureService;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private SessionFactory sessionFactory;

    @PersistenceContext
    private EntityManager entityManager;

    private Expansion expansion;
    private Feature feature;

    @BeforeEach
    void setUp() {
        expansion = Expansion.builder().name("Writer Test Book").isPublished(true).build();
        entityManager.persist(expansion);
        entityManager.persist(Domain.builder()
                .name("Clockwork").expansion(expansion).isOfficial(false).build());
        feature = persistFeature("Example", FeatureType.DOMAIN);
    }

    @Test
    void everyFieldSurvivesTheTripThroughTheDatabaseAndTheAdminResponse() {
        FeatureActionStepInput damage = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.DAMAGE).rendersChip(true).repeatable(true)
                .payer(StepActor.TARGET).roller(StepActor.SELF)
                .damage(FeatureActionStepInput.Damage.builder()
                        .diceCount(2).diceType(DiceType.D8).modifier(3).damageType(DamageType.MAGIC).build())
                .damageScale(DamageScale.FULL).aggregation(Aggregation.MAX)
                .isTemporary(false).range(Range.CLOSE)
                .choiceGroup("example-menu").choiceOption("first").choicePicks(1).choiceAllowRepeats(false)
                .text("Example damage.")
                .build();
        FeatureActionStepInput flatRoll = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.ROLL).rendersChip(true).repeatable(false)
                .roller(StepActor.SELF).rollType(RollType.FLAT).trait(Trait.FINESSE).difficulty(12)
                .damage(FeatureActionStepInput.Damage.builder()
                        .diceCountExpression("example count").diceType(DiceType.D6)
                        .modifierExpression("example bonus").build())
                .isTemporary(false).choicePicksExpression("example picks").choiceAllowRepeats(true)
                .build();
        FeatureActionStepInput modifyStat = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.MODIFY_STAT).rendersChip(false).repeatable(false)
                .payer(StepActor.SELF)
                .modifier(FeatureActionStepInput.Modifier.builder()
                        .target(ModifierTarget.EVASION).operation(ModifierOperation.ADD)
                        .valueSource(ModifierValueSource.HALF_AGILITY)
                        .condition(FeatureActionStepInput.Condition.builder()
                                .stat(ConditionStat.STRESS_UNMARKED).comparator(ConditionComparator.EQ).value(0)
                                .build())
                        .build())
                .isTemporary(true).choiceAllowRepeats(true)
                .build();
        FeatureActionStepInput condition = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.APPLY_CONDITION).rendersChip(false).repeatable(false)
                .payer(StepActor.TARGET).conditionApplied("EXAMPLE").isTemporary(false).choiceAllowRepeats(true)
                .build();
        FeatureActionStepInput spend = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.SPEND_RESOURCE).rendersChip(true).repeatable(false)
                .resource("HOPE").amountExpression("example amount").payer(StepActor.SELF)
                .substitutesFor("example cost").isTemporary(false).choiceAllowRepeats(true)
                .build();
        FeatureActionStepInput craft = FeatureActionStepInput.builder()
                .stepType(FeatureStepType.CRAFT).rendersChip(true).repeatable(false)
                .isTemporary(false).choiceAllowRepeats(true)
                .materials(List.of(
                        FeatureActionStepInput.Material.builder().resource("SCRAP").amount(3).build(),
                        FeatureActionStepInput.Material.builder().amount(1).text("example part").build()))
                .build();
        List<FeatureActionInput> inputs = List.of(
                FeatureActionInput.builder()
                        .actionType(FeatureActionType.REACTION).label("Example").trigger("Example trigger.")
                        .resetCadence(ResetCadence.LONG_REST).usesMax(2).consumesUseOn(UseGate.SUCCESS)
                        .expiresOn("Example ending.").endsOn(ResetCadence.SESSION).requiresGm(true).vaultOnUse(true)
                        // The import sends domain names in capitals.
                        .synergyGate(FeatureActionInput.SynergyGate.builder().domain("CLOCKWORK").minCount(4).build())
                        .notes("Example notes.").steps(List.of(damage, flatRoll, modifyStat, condition, spend, craft))
                        .build(),
                FeatureActionInput.builder()
                        .actionType(FeatureActionType.ACTIVE).usesMaxExpression("example uses")
                        .resetCadence(ResetCadence.PERMANENT)
                        .requiresGm(false).vaultOnUse(false).steps(List.of(narrative()))
                        .build());

        writer.replaceActions(feature, inputs);
        reload();

        // The editor sends back what it read, so the response has to parse as an input.
        List<FeatureActionInput> readBack = featureActionService.toAdminResponses(feature).stream()
                .map(response -> jsonMapper.readValue(jsonMapper.writeValueAsString(response), FeatureActionInput.class))
                .toList();
        assertThat(readBack).extracting(FeatureActionInput::getId).doesNotContainNull();
        assertThat(readBack.get(0).getSynergyGate().getDomain()).isEqualTo("Clockwork");
        readBack.forEach(action -> action.setId(null));
        readBack.get(0).getSynergyGate().setDomain("CLOCKWORK");
        assertThat(readBack).usingRecursiveComparison().isEqualTo(inputs);
    }

    @Test
    void omittedFlagsGetTheirDefaults() {
        writer.replaceActions(feature, List.of(action("Only", narrative())));
        reload();

        FeatureAction action = feature.getActions().get(0);
        assertThat(action.getRequiresGm()).isFalse();
        assertThat(action.getVaultOnUse()).isFalse();
        FeatureActionStep step = action.getSteps().get(0);
        assertThat(step.getRepeatable()).isFalse();
        assertThat(step.getIsTemporary()).isFalse();
        assertThat(step.getChoiceAllowRepeats()).isTrue();
    }

    @Test
    void updatesReordersAddsAndRemovesByIdWithoutLeavingRowsBehind() {
        writer.replaceActions(feature, List.of(
                action("Kept", narrative(), narrative()), action("Removed", craft()), action("Moved", narrative())));
        reload();
        Long keptId = feature.getActions().get(0).getId();
        Long movedId = feature.getActions().get(2).getId();

        FeatureActionInput moved = action("Moved", narrative());
        moved.setId(movedId);
        FeatureActionInput kept = action("Renamed", craft());
        kept.setId(keptId);
        FeatureActionInput added = action("Added", narrative());
        writer.replaceActions(feature, List.of(moved, kept, added));

        // New rows have IDs as soon as the writer returns.
        assertThat(feature.getActions()).extracting(FeatureAction::getId).doesNotContainNull();
        reload();
        assertThat(feature.getActions()).extracting(FeatureAction::getLabel)
                .containsExactly("Moved", "Renamed", "Added");
        assertThat(feature.getActions()).extracting(FeatureAction::getId).startsWith(movedId, keptId);
        assertThat(feature.getActions().get(1).getSteps()).singleElement()
                .satisfies(step -> assertThat(step.getMaterials()).hasSize(1));
        assertThat(count(FeatureAction.class)).isEqualTo(3);
        assertThat(count(FeatureActionStep.class)).isEqualTo(3);
        assertThat(count(FeatureActionStepMaterial.class)).isEqualTo(1);
    }

    @Test
    void clearsFieldsTheNewInputLeavesOut() {
        FeatureActionInput limited = action("Limited", narrative());
        limited.setUsesMax(1);
        limited.setResetCadence(ResetCadence.ANY_REST);
        limited.setSynergyGate(FeatureActionInput.SynergyGate.builder().domain("Clockwork").minCount(4).build());
        writer.replaceActions(feature, List.of(limited));
        reload();

        FeatureActionInput unlimited = action("Unlimited", narrative());
        unlimited.setId(feature.getActions().get(0).getId());
        writer.replaceActions(feature, List.of(unlimited));
        reload();

        FeatureAction action = feature.getActions().get(0);
        assertThat(action.getUsesMax()).isNull();
        assertThat(action.getResetCadence()).isNull();
        assertThat(action.getSynergyGateDomain()).isNull();
        assertThat(action.getSynergyGateMinCount()).isNull();
    }

    @Test
    void rejectsAnActionOfAnotherFeature() {
        Feature other = persistFeature("Other", FeatureType.DOMAIN);
        writer.replaceActions(other, List.of(action("Other", narrative())));
        FeatureActionInput foreign = action("Foreign", narrative());
        foreign.setId(other.getActions().get(0).getId());

        assertRejected(feature, "is not on feature", foreign);
    }

    @Test
    void rejectsTheSameIdTwice() {
        writer.replaceActions(feature, List.of(action("Example", narrative())));
        FeatureActionInput first = action("Example", narrative());
        first.setId(feature.getActions().get(0).getId());

        assertRejected(feature, "listed twice", first, first);
    }

    @Test
    void rejectsAnUnknownDomain() {
        FeatureActionInput gated = action("Gated", narrative());
        gated.setSynergyGate(FeatureActionInput.SynergyGate.builder().domain("No Such Domain").minCount(4).build());

        assertRejected(feature, "'No Such Domain' is not a known domain", gated);
    }

    @Test
    void rejectsAFeatureThatIsNotADomainFeature() {
        assertRejected(persistFeature("Weapon", FeatureType.ITEM), "Only a DOMAIN feature",
                action("Example", narrative()));
    }

    @Test
    void readingManyFeaturesDoesNotIssueOneQueryPerRow() {
        CardCostTag costTag = CardCostTag.builder().label("Example").category(CostTagCategory.COST).build();
        entityManager.persist(costTag);
        FeatureModifier modifier = FeatureModifier.builder()
                .target(ModifierTarget.EVASION).operation(ModifierOperation.ADD).value(1).build();
        entityManager.persist(modifier);
        List<Long> ids = IntStream.range(0, 20).mapToObj(i -> {
            entityManager.persist(Domain.builder()
                    .name("Domain " + i).expansion(expansion).isOfficial(false).build());
            Feature row = persistFeature("Batched " + i, FeatureType.DOMAIN);
            row.setCostTags(Set.of(costTag));
            row.setModifiers(Set.of(modifier));
            FeatureActionInput gated = action("Gated", craft(), narrative());
            gated.setSynergyGate(FeatureActionInput.SynergyGate.builder().domain("Domain " + i).minCount(4).build());
            writer.replaceActions(row, List.of(gated, action("Plain", craft())));
            return row.getId();
        }).toList();
        entityManager.flush();
        entityManager.clear();
        List<Feature> features = entityManager
                .createQuery("SELECT f FROM Feature f WHERE f.id IN :ids", Feature.class)
                .setParameter("ids", ids)
                .getResultList();

        Statistics statistics = sessionFactory.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            statistics.clear();
            features.forEach(row -> featureService.toResponse(row, Set.of("actions", "costTags", "modifiers")));
            // One each for cost tags, modifiers, actions, domains, steps and materials.
            assertThat(statistics.getPrepareStatementCount()).isLessThanOrEqualTo(6);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    // ==================== helpers ====================

    private void assertRejected(Feature target, String message, FeatureActionInput... inputs) {
        assertThatThrownBy(() -> writer.replaceActions(target, Arrays.asList(inputs)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(message);
    }

    /** Reads the feature from the database again instead of from the session. */
    private void reload() {
        entityManager.flush();
        entityManager.clear();
        feature = entityManager.find(Feature.class, feature.getId());
    }

    private long count(Class<?> entity) {
        return entityManager.createQuery("SELECT COUNT(e) FROM " + entity.getSimpleName() + " e", Long.class)
                .getSingleResult();
    }

    private Feature persistFeature(String name, FeatureType type) {
        Feature created = Feature.builder().name(name).featureType(type).isOfficial(false).build();
        entityManager.persist(created);
        return created;
    }

    private static FeatureActionInput action(String label, FeatureActionStepInput... steps) {
        return FeatureActionInput.builder()
                .actionType(FeatureActionType.ACTIVE).label(label).steps(List.of(steps)).build();
    }

    private static FeatureActionStepInput narrative() {
        return FeatureActionStepInput.builder()
                .stepType(FeatureStepType.NARRATIVE).rendersChip(false).repeatable(false)
                .isTemporary(false).choiceAllowRepeats(true).text("Example.").build();
    }

    private static FeatureActionStepInput craft() {
        return FeatureActionStepInput.builder()
                .stepType(FeatureStepType.CRAFT).rendersChip(true)
                .materials(List.of(FeatureActionStepInput.Material.builder().resource("SCRAP").amount(1).build()))
                .build();
    }
}
