package io.github.ryuunami.schedule.core.blueprint;

import com.github.kagkarlsson.scheduler.task.Task;
import com.github.kagkarlsson.scheduler.task.helper.CustomTask;
import com.github.kagkarlsson.scheduler.task.helper.OneTimeTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTask;
import com.github.kagkarlsson.scheduler.task.helper.RecurringTaskWithPersistentSchedule;
import io.github.ryuunami.schedule.core.annotation.TaskMeta;
import io.github.ryuunami.schedule.core.model.BlueprintType;
import io.github.ryuunami.schedule.core.model.TaskBlueprint;
import io.github.ryuunami.schedule.core.task.DynamicTaskData;
import io.github.ryuunami.schedule.core.task.ScheduleAdminTasks;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.MethodMetadata;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 自动扫描 Spring 容器中所有 db-scheduler {@link Task} Bean，解析其任务类型与 {@link TaskMeta} 元数据，
 * 形成任务蓝图注册中心。
 */
public class TaskBlueprintRegistry {

    private final Map<String, RegisteredBlueprint> blueprints = new LinkedHashMap<>();

    public TaskBlueprintRegistry(ApplicationContext applicationContext) {
        scanFromContext(applicationContext);
    }

    public TaskBlueprintRegistry(Collection<Task<?>> tasks) {
        if (tasks != null) {
            tasks.stream()
                    .sorted(Comparator.comparing(Task::getName))
                    .forEach(task -> register(task, AnnotatedElementUtils.findMergedAnnotation(task.getClass(), TaskMeta.class)));
        }
    }

    private void scanFromContext(ApplicationContext context) {
        Map<String, Task> taskBeans = context.getBeansOfType(Task.class);
        ConfigurableListableBeanFactory beanFactory = (context instanceof ConfigurableApplicationContext cac)
                ? cac.getBeanFactory()
                : null;

        taskBeans.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getValue().getName()))
                .forEach(entry -> {
                    String beanName = entry.getKey();
                    Task<?> task = entry.getValue();
                    TaskMeta meta = resolveTaskMeta(context, beanFactory, beanName, task);
                    register(task, meta);
                });
    }

    private TaskMeta resolveTaskMeta(ApplicationContext context,
                                     ConfigurableListableBeanFactory beanFactory,
                                     String beanName,
                                     Task<?> task) {
        TaskMeta meta = context.findAnnotationOnBean(beanName, TaskMeta.class);
        if (meta != null) {
            return meta;
        }
        if (beanFactory != null && beanFactory.containsBeanDefinition(beanName)) {
            BeanDefinition bd = beanFactory.getBeanDefinition(beanName);
            if (bd.getSource() instanceof MethodMetadata methodMetadata
                    && methodMetadata.isAnnotated(TaskMeta.class.getName())) {
                Map<String, Object> attrs = methodMetadata.getAnnotationAttributes(TaskMeta.class.getName());
                if (attrs != null) {
                    return new MapBackedTaskMeta(attrs);
                }
            }
        }
        return AnnotatedElementUtils.findMergedAnnotation(task.getClass(), TaskMeta.class);
    }

    private void register(Task<?> task, TaskMeta meta) {
        String name = task.getName();
        BlueprintType type = classify(task);
        boolean dynamic = type == BlueprintType.DYNAMIC_RECURRING;
        boolean internal = ScheduleAdminTasks.isInternalTask(name);

        String displayName = (meta != null && !meta.displayName().isBlank()) ? meta.displayName() : name;
        String group = (meta != null && !meta.group().isBlank()) ? meta.group() : (internal ? "system" : "default");
        String description = (meta != null) ? meta.description() : "";
        String paramExample = (meta != null) ? meta.paramExample() : "";

        TaskBlueprint snapshot = TaskBlueprint.builder()
                .taskName(name)
                .displayName(displayName)
                .group(group)
                .description(description)
                .paramExample(paramExample)
                .type(type)
                .dataClass(task.getDataClass() != null ? task.getDataClass().getName() : Void.class.getName())
                .dynamicConfigurable(dynamic)
                .systemInternal(internal)
                .build();

        blueprints.put(name, new RegisteredBlueprint(task, snapshot));
    }

    private BlueprintType classify(Task<?> task) {
        if (task instanceof RecurringTaskWithPersistentSchedule<?>) {
            if (DynamicTaskData.class.isAssignableFrom(task.getDataClass())) {
                return BlueprintType.DYNAMIC_RECURRING;
            }
            return BlueprintType.PERSISTENT_CUSTOM;
        }
        if (task instanceof RecurringTask<?>) {
            return BlueprintType.STATIC_RECURRING;
        }
        if (task instanceof OneTimeTask<?>) {
            return BlueprintType.ONE_TIME;
        }
        if (task instanceof CustomTask<?>) {
            return BlueprintType.CUSTOM;
        }
        return BlueprintType.CUSTOM;
    }

    public List<TaskBlueprint> listBlueprints(boolean includeInternal) {
        return blueprints.values().stream()
                .map(RegisteredBlueprint::blueprintCopy)
                .filter(bp -> includeInternal || !bp.isSystemInternal())
                .toList();
    }

    public Optional<TaskBlueprint> findBlueprint(String taskName) {
        RegisteredBlueprint reg = blueprints.get(taskName);
        return reg == null ? Optional.empty() : Optional.of(reg.blueprintCopy());
    }

    public Optional<Task<?>> findTask(String taskName) {
        RegisteredBlueprint reg = blueprints.get(taskName);
        return reg == null ? Optional.empty() : Optional.of(reg.task());
    }

    @SuppressWarnings("unchecked")
    public Optional<RecurringTaskWithPersistentSchedule<DynamicTaskData>> findDynamicTask(String taskName) {
        RegisteredBlueprint reg = blueprints.get(taskName);
        if (reg == null || reg.blueprint().getType() != BlueprintType.DYNAMIC_RECURRING) {
            return Optional.empty();
        }
        return Optional.of((RecurringTaskWithPersistentSchedule<DynamicTaskData>) reg.task());
    }

    public record RegisteredBlueprint(Task<?> task, TaskBlueprint blueprint) {
        public TaskBlueprint blueprintCopy() {
            return TaskBlueprint.builder()
                    .taskName(blueprint.getTaskName())
                    .displayName(blueprint.getDisplayName())
                    .group(blueprint.getGroup())
                    .description(blueprint.getDescription())
                    .paramExample(blueprint.getParamExample())
                    .type(blueprint.getType())
                    .dataClass(blueprint.getDataClass())
                    .dynamicConfigurable(blueprint.isDynamicConfigurable())
                    .systemInternal(blueprint.isSystemInternal())
                    .build();
        }
    }

    @SuppressWarnings("ClassExplicitlyAnnotation")
    private record MapBackedTaskMeta(Map<String, Object> attrs) implements TaskMeta {
        @Override
        public String displayName() {
            return String.valueOf(attrs.getOrDefault("displayName", ""));
        }

        @Override
        public String group() {
            return String.valueOf(attrs.getOrDefault("group", "default"));
        }

        @Override
        public String description() {
            return String.valueOf(attrs.getOrDefault("description", ""));
        }

        @Override
        public String paramExample() {
            return String.valueOf(attrs.getOrDefault("paramExample", ""));
        }

        @Override
        public Class<? extends java.lang.annotation.Annotation> annotationType() {
            return TaskMeta.class;
        }
    }
}
