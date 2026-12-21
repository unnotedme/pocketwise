package com.pocketwise.common.money;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.math.BigDecimal;

/**
 * Validates a money amount sent as a decimal string ("12.34"). Strings avoid floating-point
 * rounding in JSON clients. Null is valid; combine with {@code @NotNull} when required.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = MoneyAmount.Validator.class)
public @interface MoneyAmount {

    /** Largest accepted absolute value. */
    String MAX = "9999999999.99";

    boolean positive() default true;

    String message() default "must be an amount like 12.34";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<MoneyAmount, String> {
        private boolean positive;

        @Override
        public void initialize(MoneyAmount annotation) {
            positive = annotation.positive();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null) {
                return true;
            }
            BigDecimal amount;
            try {
                amount = MoneyMath.parse(value.strip());
            } catch (IllegalArgumentException e) {
                return false;
            }
            if (amount.abs().compareTo(new BigDecimal(MAX)) > 0) {
                return reject(context, "must be at most " + MAX);
            }
            if (positive && amount.signum() <= 0) {
                return reject(context, "must be greater than zero");
            }
            return true;
        }

        private static boolean reject(ConstraintValidatorContext context, String message) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
            return false;
        }
    }
}
