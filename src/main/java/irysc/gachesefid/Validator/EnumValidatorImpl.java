package irysc.gachesefid.Validator;

import javax.validation.ConstraintValidator;
import javax.validation.ConstraintValidatorContext;

public class EnumValidatorImpl implements ConstraintValidator<EnumFieldValidator, Enum<?>> {

    @Override
    public boolean isValid(Enum<?> value, ConstraintValidatorContext context) {
        return value == null || !value.name().equalsIgnoreCase("UNKNOWN");
    }
}
