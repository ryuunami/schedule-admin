package io.github.ryuunami.schedule.core.web;

import io.github.ryuunami.schedule.core.model.ApiResponse;
import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.ExecutionStatus;
import io.github.ryuunami.schedule.core.model.LogQuery;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.TriggerType;
import io.github.ryuunami.schedule.core.service.ExecutionLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * 任务执行日志查询控制器。
 */
@RestController
@RequestMapping("${schedule-admin.ui.path:/schedule-admin}/api/logs")
public class ScheduleAdminLogController {

    private final ExecutionLogService logService;

    public ScheduleAdminLogController(ExecutionLogService logService) {
        this.logService = logService;
    }

    @GetMapping
    public ApiResponse<PageResult<ExecutionLog>> queryLogs(
            @RequestParam(required = false) String taskName,
            @RequestParam(required = false) String taskInstance,
            @RequestParam(required = false) ExecutionStatus status,
            @RequestParam(required = false) TriggerType triggerType,
            @RequestParam(required = false) Instant startFrom,
            @RequestParam(required = false) Instant startTo,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        LogQuery query = LogQuery.builder()
                .taskName(taskName)
                .taskInstance(taskInstance)
                .status(status)
                .triggerType(triggerType)
                .startFrom(startFrom)
                .startTo(startTo)
                .keyword(keyword)
                .page(page)
                .size(size)
                .build();
        return ApiResponse.ok(logService.queryPage(query));
    }

    @GetMapping("/{id}")
    public ApiResponse<ExecutionLog> getLogDetail(@PathVariable long id) {
        return ApiResponse.ok(logService.getDetail(id));
    }
}
