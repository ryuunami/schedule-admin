package io.github.ryuunami.schedule.core.service;

import io.github.ryuunami.schedule.core.model.ExecutionLog;
import io.github.ryuunami.schedule.core.model.LogQuery;
import io.github.ryuunami.schedule.core.model.PageResult;
import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import io.github.ryuunami.schedule.core.repository.ExecutionLogRepository;

/**
 * 任务执行日志检索服务。
 */
public class ExecutionLogService {

    private final ExecutionLogRepository logRepository;

    public ExecutionLogService(ExecutionLogRepository logRepository) {
        this.logRepository = logRepository;
    }

    public PageResult<ExecutionLog> queryPage(LogQuery query) {
        return logRepository.queryPage(query != null ? query : new LogQuery());
    }

    public ExecutionLog getDetail(long id) {
        return logRepository.findById(id)
                .orElseThrow(() -> ScheduleAdminException.notFound("执行日志不存在: " + id));
    }
}
