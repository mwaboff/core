package com.aboff.core.model.dto.dh.request;

import com.aboff.core.model.enums.RollType;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks that a {@link FeatureActionStepInput} has the fields its step type cannot do without.
 * Each missing field is reported under its own name, e.g. {@code steps[1].resource}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = RequiredStepFields.Validator.class)
public @interface RequiredStepFields {

    /** @return unused; each missing field gets its own message */
    String message() default "a field this step type needs is missing";

    /** @return the validation groups */
    Class<?>[] groups() default {};

    /** @return the constraint payload */
    Class<? extends Payload>[] payload() default {};

    /**
     * Holds the required fields of every step type.
     */
    class Validator implements ConstraintValidator<RequiredStepFields, FeatureActionStepInput> {

        @Override
        public boolean isValid(FeatureActionStepInput step, ConstraintValidatorContext context) {
            if (step == null || step.getStepType() == null) {
                return true;
            }

            Map<String, Object> required = new LinkedHashMap<>();
            switch (step.getStepType()) {
                case SPEND_RESOURCE, GAIN_RESOURCE, CLEAR_RESOURCE -> {
                    required.put("resource", step.getResource());
                    required.put("amount", step.getAmount() != null ? step.getAmount() : step.getAmountExpression());
                    required.put("payer", step.getPayer());
                }
                case ROLL -> {
                    required.put("roller", step.getRoller());
                    required.put("rollType", step.getRollType());
                    if (step.getRollType() == RollType.TRAIT) {
                        required.put("trait", step.getTrait());
                    }
                    if (step.getRollType() == RollType.FLAT) {
                        required.put("damage", step.getDamage());
                    }
                }
                case DAMAGE -> {
                    required.put("payer", step.getPayer());
                    required.put("roller", step.getRoller());
                    required.put("damage", step.getDamage());
                }
                case APPLY_CONDITION -> {
                    required.put("payer", step.getPayer());
                    required.put("conditionApplied", step.getConditionApplied());
                }
                case MODIFY_STAT -> {
                    required.put("payer", step.getPayer());
                    required.put("modifier", step.getModifier());
                }
                case CRAFT -> required.put("materials", step.getMaterials());
                // Nothing else says what these do.
                default -> required.put("text", step.getText());
            }

            context.disableDefaultConstraintViolation();
            boolean valid = true;
            for (Map.Entry<String, Object> field : required.entrySet()) {
                if (isMissing(field.getValue())) {
                    context.buildConstraintViolationWithTemplate(
                                    field.getKey() + " is required on a " + step.getStepType() + " step")
                            .addPropertyNode(field.getKey())
                            .addConstraintViolation();
                    valid = false;
                }
            }
            return valid;
        }

        private static boolean isMissing(Object value) {
            return value == null
                    || value instanceof String text && text.isBlank()
                    || value instanceof List<?> list && list.isEmpty();
        }
    }
}
