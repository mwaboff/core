package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureActionType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.UseGate;
import jakarta.validation.ConstraintViolation;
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
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Verifies that a shard payload the feature_actions tables' constraints would reject is already
 * rejected by bean validation, so a dry run cannot pass and the real run then fail with a 409.
 */
class FeatureActionShardImportRequestTest {

    private static final String ACTION = "cards[0].features[0].actions[0].";
    private static final String STEP = ACTION + "steps[0].";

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
    void rejectsActionTheDatabaseWouldReject(String path, Consumer<ShardAction> mutation) {
        ShardAction action = validAction();
        mutation.accept(action);

        assertThat(violationPaths(action)).containsExactly(path);
    }

    static Stream<Arguments> invalidActions() {
        return Stream.of(
                invalid(ACTION + "synergyGate.minCount",
                        a -> a.setSynergyGate(ShardSynergyGate.builder().domain("ARCANA").build())),
                invalid(ACTION + "synergyGate.domain",
                        a -> a.setSynergyGate(ShardSynergyGate.builder().minCount(4).build())),
                invalid(ACTION + "usesMaxExclusive", a -> {
                    a.setUsesMax(1);
                    a.setUsesMaxExpression("example");
                }),
                invalid(ACTION + "consumesUseOnCapped", a -> a.setConsumesUseOn(UseGate.SUCCESS)),
                invalid(ACTION + "label", a -> a.setLabel("x".repeat(101))),
                invalidStep(STEP + "rangeAllowed", s -> s.setRange(Range.OUT_OF_RANGE)),
                invalidStep(STEP + "amountExclusive", s -> {
                    s.setAmount(1);
                    s.setAmountExpression("example");
                }),
                invalidStep(STEP + "choicePicksExclusive", s -> {
                    s.setChoicePicks(1);
                    s.setChoicePicksExpression("example");
                }),
                invalidStep(STEP + "resource", s -> s.setResource("x".repeat(51))),
                invalidStep(STEP + "conditionApplied", s -> s.setConditionApplied("x".repeat(51))),
                invalidStep(STEP + "choiceGroup", s -> s.setChoiceGroup("x".repeat(101))),
                invalidStep(STEP + "choiceOption", s -> s.setChoiceOption("x".repeat(101))),
                invalidStep(STEP + "damage.diceCountExclusive", s -> s.setDamage(ShardDamage.builder()
                        .diceType(DiceType.D6).diceCount(1).diceCountExpression("example").build())),
                invalidStep(STEP + "damage.modifierExclusive", s -> s.setDamage(ShardDamage.builder()
                        .diceType(DiceType.D6).modifier(1).modifierExpression("example").build())),
                invalidStep(STEP + "modifier.valueExclusive", s -> s.setModifier(ShardModifier.builder()
                        .target(ModifierTarget.EVASION).operation(ModifierOperation.ADD)
                        .value(1).valueExpression("example").build())),
                invalidStep(STEP + "modifier.condition.stat", s -> s.setModifier(ShardModifier.builder()
                        .target(ModifierTarget.EVASION).operation(ModifierOperation.ADD).value(1)
                        .condition(ShardModifierCondition.builder()
                                .comparator(ConditionComparator.EQ).value(0).build())
                        .build())),
                invalidStep(STEP + "materials[0].resource", s -> s.setMaterials(List.of(
                        ShardMaterial.builder().amount(1).resource("x".repeat(51)).build()))));
    }

    @Test
    void acceptsEitherHalfOfEachExclusivePair() {
        ShardAction literal = validAction();
        literal.setUsesMax(1);
        literal.setConsumesUseOn(UseGate.SUCCESS);
        literal.setSynergyGate(ShardSynergyGate.builder().domain("ARCANA").minCount(4).build());
        ShardActionStep literalStep = literal.getSteps().get(0);
        literalStep.setAmount(1);
        literalStep.setChoicePicks(1);
        literalStep.setDamage(ShardDamage.builder().diceType(DiceType.D6).diceCount(1).modifier(1).build());

        ShardAction expression = validAction();
        expression.setUsesMaxExpression("example");
        expression.setConsumesUseOn(UseGate.FAILURE);
        ShardActionStep expressionStep = expression.getSteps().get(0);
        expressionStep.setAmountExpression("example");
        expressionStep.setChoicePicksExpression("example");
        expressionStep.setDamage(ShardDamage.builder().diceType(DiceType.D6)
                .diceCountExpression("example").modifierExpression("example").build());

        assertThat(violationPaths(literal)).isEmpty();
        assertThat(violationPaths(expression)).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = Range.class, mode = EnumSource.Mode.EXCLUDE, names = "OUT_OF_RANGE")
    void acceptsEveryOtherRange(Range range) {
        ShardAction action = validAction();
        action.getSteps().get(0).setRange(range);

        assertThat(violationPaths(action)).isEmpty();
    }

    private static Arguments invalid(String path, Consumer<ShardAction> mutation) {
        return arguments(path, mutation);
    }

    private static Arguments invalidStep(String path, Consumer<ShardActionStep> mutation) {
        return invalid(path, action -> mutation.accept(action.getSteps().get(0)));
    }

    private static ShardAction validAction() {
        return ShardAction.builder()
                .displayOrder(0)
                .actionType(FeatureActionType.ACTIVE)
                .steps(List.of(ShardActionStep.builder()
                        .displayOrder(0)
                        .stepType(FeatureStepType.NARRATIVE)
                        .rendersChip(false)
                        .build()))
                .build();
    }

    private static List<String> violationPaths(ShardAction action) {
        FeatureActionShardImportRequest shard = FeatureActionShardImportRequest.builder()
                .cards(List.of(ShardCard.builder()
                        .name("Example Card")
                        .cardType("DOMAIN")
                        .features(List.of(ShardFeature.builder()
                                .description("Example text.")
                                .actions(List.of(action))
                                .build()))
                        .build()))
                .build();
        return validator.validate(shard).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .toList();
    }
}
