package ilenreste.unpeu.recettesback.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A string whose UTF-8 encoding is at most {@link #value()} bytes. {@code @Size} counts characters, which is not what
 * a byte-bounded consumer such as BCrypt sees: 40 « é » pass a {@code @Size(max = 50)} and are 80 bytes.
 * {@code null} is valid, as for every built-in constraint.
 */
@Documented
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE,
        ElementType.ANNOTATION_TYPE, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = MaxUtf8BytesValidator.class)
public @interface MaxUtf8Bytes {

    int value();

    String message() default "must be at most {value} bytes in UTF-8 (an accented letter counts as two)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
