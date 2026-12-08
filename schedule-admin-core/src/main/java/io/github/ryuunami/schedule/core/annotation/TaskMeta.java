package io.github.ryuunami.schedule.core.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 任务蓝图元数据注解，可标注在 {@code @Bean} 工厂方法或任务实现类上，
 * 用于在管理控制台补充显示名称、分组、描述及参数示例。
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface TaskMeta {

    /**
     * 展示给用户的中文名称，缺省时使用 db-scheduler 的 taskName。
     */
    String displayName() default "";

    /**
     * 任务分组名称，便于前端分类筛选。
     */
    String group() default "default";

    /**
     * 任务业务描述。
     */
    String description() default "";

    /**
     * 参数 JSON 模板示例，新建动态实例时可供一键填充。
     */
    String paramExample() default "";
}
