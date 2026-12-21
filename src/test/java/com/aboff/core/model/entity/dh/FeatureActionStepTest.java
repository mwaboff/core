package com.aboff.core.model.entity.dh;

import com.aboff.core.model.embeddable.DamageRoll;
import com.aboff.core.model.enums.Aggregation;
import com.aboff.core.model.enums.ConditionComparator;
import com.aboff.core.model.enums.ConditionStat;
import com.aboff.core.model.enums.DamageType;
import com.aboff.core.model.enums.DiceType;
import com.aboff.core.model.enums.FeatureStepType;
import com.aboff.core.model.enums.ModifierOperation;
import com.aboff.core.model.enums.ModifierTarget;
import com.aboff.core.model.enums.Range;
import com.aboff.core.model.enums.RollType;
import com.aboff.core.model.enums.StepActor;
import com.aboff.core.model.enums.Trait;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the FeatureActionStep entity.
 */
class FeatureActionStepTest {

    @Test
    void builder_WithDamageStepFields_CreatesValidInstance() {
        FeatureAction action = FeatureAction.builder().id(1L).displayOrder(0).build();
        DamageRoll damage = DamageRoll.builder()
                .diceType(DiceType.D10)
                .modifier(3)
                .damageType(DamageType.MAGIC)
                .build();

        FeatureActionStep step = FeatureActionStep.builder()
                .featureAction(action)
                .displayOrder(0)
                .stepType(FeatureStepType.DAMAGE)
                .rendersChip(true)
                .roller(StepActor.SELF)
                .payer(StepActor.EACH_CREATURE_IN_AREA)
                .damage(damage)
                .damageScale(null)
                .aggregation(Aggregation.SUM)
                .build();

        assertThat(step.getFeatureAction()).isEqualTo(action);
        assertThat(step.getStepType()).isEqualTo(FeatureStepType.DAMAGE);
        assertThat(step.getRendersChip()).isTrue();
        assertThat(step.getRoller()).isEqualTo(StepActor.SELF);
        assertThat(step.getPayer()).isEqualTo(StepActor.EACH_CREATURE_IN_AREA);
        assertThat(step.getDamage()).isEqualTo(damage);
        assertThat(step.getAggregation()).isEqualTo(Aggregation.SUM);
    }

    @Test
    void builder_WithRollStepFields_CreatesValidInstance() {
        FeatureActionStep step = FeatureActionStep.builder()
                .displayOrder(0)
                .stepType(FeatureStepType.ROLL)
                .rendersChip(true)
                .rollType(RollType.TRAIT)
                .trait(Trait.INSTINCT)
                .difficulty(13)
                .range(Range.VERY_CLOSE)
                .build();

        assertThat(step.getRollType()).isEqualTo(RollType.TRAIT);
        assertThat(step.getTrait()).isEqualTo(Trait.INSTINCT);
        assertThat(step.getDifficulty()).isEqualTo(13);
        assertThat(step.getRange()).isEqualTo(Range.VERY_CLOSE);
        // ROLL steps carry no payer -- see payer_optionality in the contract
        assertThat(step.getPayer()).isNull();
    }

    @Test
    void builder_WithModifyStatFields_SupportsExpressionAndCondition() {
        FeatureActionStep step = FeatureActionStep.builder()
                .displayOrder(0)
                .stepType(FeatureStepType.MODIFY_STAT)
                .rendersChip(false)
                .payer(StepActor.SELF)
                .modifierTarget(ModifierTarget.AGILITY)
                .modifierOperation(ModifierOperation.ADD)
                .modifierValueExpression("half your Agility")
                .modifierConditionStat(ConditionStat.STRESS_UNMARKED)
                .modifierConditionComparator(ConditionComparator.EQ)
                .modifierConditionValue(0)
                .build();

        assertThat(step.getModifierTarget()).isEqualTo(ModifierTarget.AGILITY);
        assertThat(step.getModifierValue()).isNull();
        assertThat(step.getModifierValueExpression()).isEqualTo("half your Agility");
        assertThat(step.getModifierConditionStat()).isEqualTo(ConditionStat.STRESS_UNMARKED);
        assertThat(step.getModifierConditionComparator()).isEqualTo(ConditionComparator.EQ);
        assertThat(step.getModifierConditionValue()).isZero();
    }

    @Test
    void builder_WithAdvantageModifierTarget_IsNotArithmeticButIsStorable() {
        FeatureActionStep step = FeatureActionStep.builder()
                .displayOrder(0)
                .stepType(FeatureStepType.MODIFY_STAT)
                .rendersChip(false)
                .payer(StepActor.SELF)
                .modifierTarget(ModifierTarget.ADVANTAGE)
                .modifierOperation(ModifierOperation.ADD)
                .modifierValue(1)
                .text("on action rolls to pick nonmagical locks")
                .build();

        assertThat(step.getModifierTarget()).isEqualTo(ModifierTarget.ADVANTAGE);
        assertThat(step.getText()).isEqualTo("on action rolls to pick nonmagical locks");
    }

    @Test
    void builder_WithMinimalFields_UsesDefaults() {
        FeatureActionStep step = FeatureActionStep.builder()
                .displayOrder(0)
                .stepType(FeatureStepType.NARRATIVE)
                .rendersChip(false)
                .build();

        assertThat(step.getRepeatable()).isFalse();
        assertThat(step.getIsTemporary()).isFalse();
        assertThat(step.getChoiceAllowRepeats()).isTrue();
        assertThat(step.getDamage()).isNull();
        assertThat(step.getModifierTarget()).isNull();
    }

    @Test
    void equals_SameId_ReturnsTrue() {
        FeatureActionStep a = FeatureActionStep.builder().id(1L).displayOrder(0).build();
        FeatureActionStep b = FeatureActionStep.builder().id(1L).displayOrder(2).build();

        assertThat(a).isEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
    }

    @Test
    void setters_UpdateValues() {
        FeatureActionStep step = FeatureActionStep.builder().displayOrder(0).build();

        step.setResource("HOPE");
        step.setAmount(1);
        step.setText("mark a Stress");

        assertThat(step.getResource()).isEqualTo("HOPE");
        assertThat(step.getAmount()).isEqualTo(1);
        assertThat(step.getText()).isEqualTo("mark a Stress");
    }
}
