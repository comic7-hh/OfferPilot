package com.offerpilot.server.annotation;

import java.lang.annotation.*;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface LogAudit {
    String module() default "系统管理";
    String action() default "OPERATE";
    String description() default "";
}
