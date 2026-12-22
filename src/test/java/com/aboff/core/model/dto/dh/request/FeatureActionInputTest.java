package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.ModifierValueSource;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.ResetCadence;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import com.aboff.core.model.enums.UseGate;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Covers every validation rule on {@link FeatureActionInput} and {@link FeatureActionStepInput},
 * including the ones that mirror the database's constraints: a dry run must reject whatever the
 * real run would.
 */
class FeatureActionInputTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void tearDownValidator() {
        validatorFactory.close();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidActions")
    void rejectsInvalidAction(String path, Consumer<FeatureActionInput> mutation) {
        FeatureActionInput action = action(narrative());
        mutation.accept(action);

        assertThat(invalidPaths(action)).containsExactly(path);
    }

    static Stream<Arguments> invalidActions() {
        return Stream.of(
                invalidAction("actionType", a -> a.setActionType(null)),
                invalidAction("label", a -> a.setLabel("x".repeat(101))),
                invalidAction("steps", a -> a.setSteps(null)),
                invalidAction("steps", a -> a.setSteps(List.of())),
                invalidAction("usesMax", a -> {
                    a.setResetCadence(ResetCadence.ANY_REST);
                    a.setUsesMax(0);
                }),
                invalidAction("usesMaxExclusive", a -> {
                    a.setResetCadence(ResetCadence.ANY_REST);
                    a.setUsesMax(1);
                    a.setUsesMaxExpression("example");
                }),
                invalidAction("resetCadenceCapped", a -> a.setUsesMax(1)),
                invalidAction("resetCadenceCapped", a -> a.setUsesMaxExpression("example")),
                invalidAction("resetCadenceCapped", a -> a.setResetCadence(ResetCadence.PERMANENT)),
                invalidAction("consumesUseOnCapped", a -> a.setConsumesUseOn(UseGate.SUCCESS)),
                invalidAction("synergyGate.domain", a -> a.setSynergyGate(gate(null, 4))),
                invalidAction("synergyGate.minCount", a -> a.setSynergyGate(gate("Example", null))),
                invalidAction("synergyGate.minCount", a -> a.setSynergyGate(gate("Example", 0))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSteps")
    void rejectsInvalidStep(String path, FeatureActionStepInput step) {
        assertThat(invalidPaths(action(step))).containsExactly("steps[0]." + path);
    }

    static Stream<Arguments> invalidSteps() {
        return Stream.of(
                invalidStep("stepType", narrative(), s -> s.setStepType(null)),
                invalidStep("rendersChip", narrative(), s -> s.setRendersChip(null)),
                invalidStep("rangeAllowed", narrative(), s -> s.setRange(Range.OUT_OF_RANGE)),
                invalidStep("choiceGroup", narrative(), s -> s.setChoiceGroup("x".repeat(101))),
                invalidStep("choiceOption", narrative(), s -> s.setChoiceOption("x".repeat(101))),
                invalidStep("choicePicks", narrative(), s -> s.setChoicePicks(0)),
                invalidStep("choicePicksExclusive", narrative(), s -> {
                    s.setChoicePicks(1);
                    s.setChoicePicksExpression("example");
                }),
                invalidStep("resource", spend(), s -> s.setResource("x".repeat(51))),
                invalidStep("amount", spend(), s -> s.setAmount(0)),
                invalidStep("amountExclusive", spend(), s -> s.setAmountExpression("example")),
                invalidStep("damage.diceType", damage(), s -> s.getDamage().setDiceType(null)),
                invalidStep("damage.diceCount", damage(), s -> s.getDamage().setDiceCount(0)),
                invalidStep("damage.diceCountExclusive", damage(), s -> {
                    s.getDamage().setDiceCount(1);
                    s.getDamage().setDiceCountExpression("example");
                }),
                invalidStep("damage.modifierExclusive", damage(), s -> {
                    s.getDamage().setModifier(1);
                    s.getDamage().setModifierExpression("example");
                }),
                invalidStep("conditionApplied", applyCondition(), s -> s.setConditionApplied("x".repeat(51))),
                invalidStep("modifier.target", modifyStat(), s -> s.getModifier().setTarget(null)),
                invalidStep("modifier.operation", modifyStat(), s -> s.getModifier().setOperation(null)),
                invalidStep("modifier.valueExclusive", modifyStat(), s -> s.getModifier().setValue(null)),
                invalidStep("modifier.valueExclusive", modifyStat(),
                        s -> s.getModifier().setValueSource(ModifierValueSource.PROFICIENCY)),
                invalidStep("modifier.condition.stat", modifyStat(),
                        s -> s.getModifier().setCondition(condition(null, ConditionComparator.EQ, 0))),
                invalidStep("modifier.condition.comparator", modifyStat(),
                        s -> s.getModifier().setCondition(condition(ConditionStat.HOPE, null, 0))),
                invalidStep("modifier.condition.value", modifyStat(),
                        s -> s.getModifier().setCondition(condition(ConditionStat.HOPE, ConditionComparator.EQ, null))),
                invalidStep("materials[0].resource", craft(),
                        s -> s.getMaterials().get(0).setResource("x".repeat(51))),
                invalidStep("materials[0].amount", craft(), s -> s.getMaterials().get(0).setAmount(null)),
                invalidStep("materials[0].amount", craft(), s -> s.getMaterials().get(0).setAmount(0)));
    }

    @ParameterizedTest(name = "{0} without {1}")
    @MethodSource("requiredFields")
    void rejectsStepWithoutAFieldItsTypeNeeds(
            FeatureStepType type, String field, FeatureActionStepInput step) {
        assertThat(invalidPaths(action(step))).containsExactly("steps[0]." + field);
    }

    static Stream<Arguments> requiredFields() {
        return Stream.of(
                missing("resource", spend(), s -> s.setResource(null)),
                missing("amount", spend(), s -> s.setAmount(null)),
                missing("payer", spend(), s -> s.setPayer(null)),
                missing("resource", step(FeatureStepType.GAIN_RESOURCE), s -> {
                    s.setAmount(1);
                    s.setPayer(StepActor.SELF);
                }),
                missing("resource", step(FeatureStepType.CLEAR_RESOURCE), s -> {
                    s.setAmount(1);
                    s.setPayer(StepActor.SELF);
                }),
                missing("roller", roll(RollType.SPELLCAST), s -> s.setRoller(null)),
                missing("rollType", roll(RollType.SPELLCAST), s -> s.setRollType(null)),
                missing("trait", roll(RollType.TRAIT), s -> { }),
                missing("damage", roll(RollType.FLAT), s -> { }),
                missing("payer", damage(), s -> s.setPayer(null)),
                missing("roller", damage(), s -> s.setRoller(null)),
                missing("damage", damage(), s -> s.setDamage(null)),
                missing("payer", applyCondition(), s -> s.setPayer(null)),
                missing("conditionApplied", applyCondition(), s -> s.setConditionApplied(null)),
                missing("payer", modifyStat(), s -> s.setPayer(null)),
                missing("modifier", modifyStat(), s -> s.setModifier(null)),
                missing("materials", craft(), s -> s.setMaterials(List.of())),
                missing("text", narrative(), s -> s.setText(null)),
                missing("text", step(FeatureStepType.SUMMON), s -> { }),
                missing("text", step(FeatureStepType.GRANT_SPOTLIGHT), s -> { }),
                missing("text", step(FeatureStepType.PLAYER_CHOICE), s -> { }),
                missing("text", step(FeatureStepType.NEGATE_EFFECT), s -> { }),
                missing("text", step(FeatureStepType.RECLASSIFY_OUTCOME), s -> { }));
    }

    @Test
    void reportsEveryMissingField() {
        assertThat(invalidPaths(action(step(FeatureStepType.SPEND_RESOURCE))))
                .containsExactlyInAnyOrder("steps[0].resource", "steps[0].amount", "steps[0].payer");
    }

    @Test
    void acceptsEveryStepTypeWithItsRequiredFields() {
        FeatureActionStepInput traitRoll = roll(RollType.TRAIT);
        traitRoll.setTrait(Trait.AGILITY);
        FeatureActionStepInput flatRoll = roll(RollType.FLAT);
        flatRoll.setDamage(FeatureActionStepInput.Damage.builder().diceType(DiceType.D6).build());

        assertThat(invalidPaths(action(narrative(), spend(), roll(RollType.SPELLCAST), traitRoll, flatRoll,
                damage(), applyCondition(), modifyStat(), craft()))).isEmpty();
    }

    @Test
    void acceptsTheOtherHalfOfEachPair() {
        FeatureActionStepInput spend = spend();
        spend.setAmount(null);
        spend.setAmountExpression("example");
        spend.setChoicePicksExpression("example");
        FeatureActionStepInput damage = damage();
        damage.getDamage().setDiceCountExpression("example");
        damage.getDamage().setModifierExpression("example");
        FeatureActionStepInput modifyStat = modifyStat();
        modifyStat.getModifier().setValue(null);
        modifyStat.getModifier().setValueSource(ModifierValueSource.HALF_AGILITY);
        FeatureActionInput action = action(spend, damage, modifyStat);
        action.setUsesMaxExpression("example");
        action.setResetCadence(ResetCadence.PERMANENT);
        action.setConsumesUseOn(UseGate.FAILURE);

        assertThat(invalidPaths(action)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Range.class, mode = EnumSource.Mode.EXCLUDE, names = "OUT_OF_RANGE")
    void acceptsEveryOtherRange(Range range) {
        FeatureActionStepInput step = narrative();
        step.setRange(range);

        assertThat(invalidPaths(action(step))).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(ResetCadence.class)
    void acceptsOnlyRestsAndSessionsAsEndsOn(ResetCadence endsOn) {
        FeatureActionInput action = action(narrative());
        action.setEndsOn(endsOn);

        boolean allowed = Set.of(ResetCadence.ANY_REST, ResetCadence.LONG_REST, ResetCadence.SESSION).contains(endsOn);
        assertThat(invalidPaths(action)).isEqualTo(allowed ? List.of() : List.of("endsOnAllowed"));
    }

    @Test
    void importNeedsAnActionsListSoThatOmittingItCannotDeleteThem() {
        FeatureActionImportRequest request = FeatureActionImportRequest.builder()
                .cards(List.of(
                        FeatureActionImportRequest.Card.builder()
                                .name("Example Card")
                                .features(List.of(FeatureActionImportRequest.CardFeature.builder()
                                        .description("Example text.")
                                        .build()))
                                .build(),
                        FeatureActionImportRequest.Card.builder().name("Another Card").build()))
                .build();

        assertThat(invalidPaths(request))
                .containsExactlyInAnyOrder("cards[0].features[0].actions", "cards[1].features");
    }

    private static Arguments invalidAction(String path, Consumer<FeatureActionInput> mutation) {
        return arguments(path, mutation);
    }

    private static Arguments invalidStep(
            String path, FeatureActionStepInput step, Consumer<FeatureActionStepInput> mutation) {
        mutation.accept(step);
        return arguments(path, step);
    }

    private static Arguments missing(
            String field, FeatureActionStepInput step, Consumer<FeatureActionStepInput> mutation) {
        mutation.accept(step);
        return arguments(step.getStepType(), field, step);
    }

    private static FeatureActionInput action(FeatureActionStepInput... steps) {
        return FeatureActionInput.builder()
                .actionType(FeatureActionType.ACTIVE)
                .steps(List.of(steps))
                .build();
    }

    private static FeatureActionInput.SynergyGate gate(String domain, Integer minCount) {
        return FeatureActionInput.SynergyGate.builder().domain(domain).minCount(minCount).build();
    }

    private static FeatureActionStepInput.Condition condition(
            ConditionStat stat, ConditionComparator comparator, Integer value) {
        return FeatureActionStepInput.Condition.builder().stat(stat).comparator(comparator).value(value).build();
    }

    private static FeatureActionStepInput step(FeatureStepType type) {
        return FeatureActionStepInput.builder().stepType(type).rendersChip(false).build();
    }

    private static FeatureActionStepInput narrative() {
        FeatureActionStepInput step = step(FeatureStepType.NARRATIVE);
        step.setText("Example.");
        return step;
    }

    private static FeatureActionStepInput spend() {
        FeatureActionStepInput step = step(FeatureStepType.SPEND_RESOURCE);
        step.setResource("HOPE");
        step.setAmount(1);
        step.setPayer(StepActor.SELF);
        return step;
    }

    private static FeatureActionStepInput roll(RollType type) {
        FeatureActionStepInput step = step(FeatureStepType.ROLL);
        step.setRoller(StepActor.SELF);
        step.setRollType(type);
        return step;
    }

    private static FeatureActionStepInput damage() {
        FeatureActionStepInput step = step(FeatureStepType.DAMAGE);
        step.setPayer(StepActor.TARGET);
        step.setRoller(StepActor.SELF);
        step.setDamage(FeatureActionStepInput.Damage.builder().diceType(DiceType.D6).build());
        return step;
    }

    private static FeatureActionStepInput applyCondition() {
        FeatureActionStepInput step = step(FeatureStepType.APPLY_CONDITION);
        step.setPayer(StepActor.TARGET);
        step.setConditionApplied("EXAMPLE");
        return step;
    }

    private static FeatureActionStepInput modifyStat() {
        FeatureActionStepInput step = step(FeatureStepType.MODIFY_STAT);
        step.setPayer(StepActor.SELF);
        step.setModifier(FeatureActionStepInput.Modifier.builder()
                .target(ModifierTarget.EVASION).operation(ModifierOperation.ADD).value(1).build());
        return step;
    }

    private static FeatureActionStepInput craft() {
        FeatureActionStepInput step = step(FeatureStepType.CRAFT);
        step.setMaterials(List.of(FeatureActionStepInput.Material.builder().amount(1).build()));
        return step;
    }

    private static List<String> invalidPaths(Object input) {
        return validator.validate(input).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .toList();
    }
}
