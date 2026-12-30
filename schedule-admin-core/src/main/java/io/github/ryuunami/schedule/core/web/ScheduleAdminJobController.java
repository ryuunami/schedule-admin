package io.github.ryuunami.schedule.core.web;

import io.github.ryuunami.schedule.core.model.ApiResponse;
import io.github.ryuunami.schedule.core.model.BlueprintType;
import io.github.ryuunami.schedule.core.model.CronPreviewResult;
import io.github.ryuunami.schedule.core.model.DashboardSummary;
import io.github.ryuunami.schedule.core.model.InstanceStatus;
import io.github.ryuunami.schedule.core.model.JobInstanceRequest;
import io.github.ryuunami.schedule.core.model.JobInstanceView;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.TaskBlueprint;
import io.github.ryuunami.schedule.core.security.ScheduleAdminAuthFilter;
import io.github.ryuunami.schedule.core.service.CronScheduleService;
import io.github.ryuunami.schedule.core.service.DashboardService;
import io.github.ryuunami.schedule.core.service.JobManagementService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.List;

/**
 * 概览仪表盘、任务蓝图、任务实例管理与 Cron 预览接口控制器。
 */
@RestController
@RequestMapping("${schedule-admin.ui.path:/schedule-admin}/api")
public class ScheduleAdminJobController {

    private final DashboardService dashboardService;
    private final JobManagementService jobManagementService;
    private final CronScheduleService cronScheduleService;

    public ScheduleAdminJobController(DashboardService dashboardService,
                                      JobManagementService jobManagementService,
                                      CronScheduleService cronScheduleService) {
        this.dashboardService = dashboardService;
        this.jobManagementService = jobManagementService;
        this.cronScheduleService = cronScheduleService;
    }

    @GetMapping("/dashboard/summary")
    public ApiResponse<DashboardSummary> dashboardSummary() {
        return ApiResponse.ok(dashboardService.getSummary());
    }

    @GetMapping("/blueprints")
    public ApiResponse<List<TaskBlueprint>> listBlueprints(
            @RequestParam(defaultValue = "false") boolean includeInternal) {
        return ApiResponse.ok(jobManagementService.listBlueprints(includeInternal));
    }

    @GetMapping("/blueprints/page")
    public ApiResponse<PageResult<TaskBlueprint>> queryBlueprintsPage(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String group,
            @RequestParam(required = false) BlueprintType type,
            @RequestParam(required = false) Boolean dynamicConfigurable,
            @RequestParam(defaultValue = "false") boolean includeInternal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(jobManagementService.queryBlueprintsPage(
                keyword, group, type, dynamicConfigurable, includeInternal, page, size));
    }

    @GetMapping("/instances")
    public ApiResponse<PageResult<JobInstanceView>> queryInstances(
            @RequestParam(required = false) String taskName,
            @RequestParam(required = false) InstanceStatus status,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean includeInternal,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(jobManagementService.queryInstances(
                taskName, status, enabled, keyword, includeInternal, page, size));
    }

    @GetMapping("/instances/{taskName}/{taskInstance}")
    public ApiResponse<JobInstanceView> getInstanceDetail(
            @PathVariable String taskName,
            @PathVariable String taskInstance) {
        return ApiResponse.ok(jobManagementService.getInstanceDetail(taskName, taskInstance));
    }

    @PostMapping("/instances")
    public ApiResponse<JobInstanceView> createInstance(
            @RequestBody JobInstanceRequest body,
            HttpServletRequest request) {
        return ApiResponse.ok(jobManagementService.createInstance(body, operator(request)));
    }

    @PutMapping("/instances/{taskName}/{taskInstance}")
    public ApiResponse<JobInstanceView> updateInstance(
            @PathVariable String taskName,
            @PathVariable String taskInstance,
            @RequestBody JobInstanceRequest body,
            HttpServletRequest request) {
        return ApiResponse.ok(jobManagementService.updateInstance(taskName, taskInstance, body, operator(request)));
    }

    @PostMapping("/instances/{taskName}/{taskInstance}/enable")
    public ApiResponse<JobInstanceView> enableInstance(
            @PathVariable String taskName,
            @PathVariable String taskInstance,
            HttpServletRequest request) {
        return ApiResponse.ok(jobManagementService.enableInstance(taskName, taskInstance, operator(request)));
    }

    @PostMapping("/instances/{taskName}/{taskInstance}/disable")
    public ApiResponse<JobInstanceView> disableInstance(
            @PathVariable String taskName,
            @PathVariable String taskInstance,
            HttpServletRequest request) {
        return ApiResponse.ok(jobManagementService.disableInstance(taskName, taskInstance, operator(request)));
    }

    @PostMapping("/instances/{taskName}/{taskInstance}/trigger")
    public ApiResponse<Void> triggerInstance(
            @PathVariable String taskName,
            @PathVariable String taskInstance) {
        jobManagementService.triggerNow(taskName, taskInstance);
        return ApiResponse.ok();
    }

    @DeleteMapping("/instances/{taskName}/{taskInstance}")
    public ApiResponse<Void> deleteInstance(
            @PathVariable String taskName,
            @PathVariable String taskInstance) {
        jobManagementService.deleteInstance(taskName, taskInstance);
        return ApiResponse.ok();
    }

    @PostMapping("/cron/preview")
    public ApiResponse<CronPreviewResult> previewCron(@RequestBody CronPreviewRequest request) {
        String cron = request != null ? request.cronExpression() : null;
        String zone = request != null ? request.timeZone() : null;
        int count = (request != null && request.count() != null) ? request.count() : 5;
        return ApiResponse.ok(cronScheduleService.preview(cron, zone, count));
    }

    private static String operator(HttpServletRequest request) {
        Object principalAttr = request.getAttribute(ScheduleAdminAuthFilter.PRINCIPAL_ATTRIBUTE);
        if (principalAttr != null) {
            String value = principalAttr.toString().trim();
            if (!value.isEmpty() && !"anonymous".equals(value)) {
                return value;
            }
        }
        Principal userPrincipal = request.getUserPrincipal();
        if (userPrincipal != null) {
            String name = userPrincipal.getName();
            if (name != null && !name.isBlank() && !"anonymousUser".equals(name)) {
                return name.trim();
            }
        }
        if (principalAttr != null && !principalAttr.toString().isBlank()) {
            return principalAttr.toString().trim();
        }
        return "system";
    }

    public record CronPreviewRequest(String cronExpression, String timeZone, Integer count) {
    }
}
