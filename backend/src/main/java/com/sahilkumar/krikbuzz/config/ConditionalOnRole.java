package com.sahilkumar.krikbuzz.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Arrays;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.core.type.AnnotatedTypeMetadata;

/** Registers a bean only when this process runs the given role (krikbuzz.roles / APP_ROLES). */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Conditional(ConditionalOnRole.RoleCondition.class)
public @interface ConditionalOnRole {

    String value();

    class RoleCondition implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String role = (String) metadata.getAnnotationAttributes(ConditionalOnRole.class.getName()).get("value");
            String roles = context.getEnvironment().getProperty("krikbuzz.roles", "");
            return Arrays.stream(roles.split(",")).map(String::trim).anyMatch(role::equals);
        }
    }
}
