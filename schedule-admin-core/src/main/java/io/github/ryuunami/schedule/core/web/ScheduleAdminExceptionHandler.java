package io.github.ryuunami.schedule.core.web;

import com.github.kagkarlsson.scheduler.exceptions.TaskInstanceCurrentlyExecutingException;
import io.github.ryuunami.schedule.core.model.ApiResponse;
import io.github.ryuunami.schedule.core.model.ScheduleAdminException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 仅作用域限定在 Schedule Admin 自身控制器包的异常处理器，避免干扰宿主项目全局异常处理。
 */
@Slf4j
@RestControllerAdvice(basePackageClasses = ScheduleAdminAuthController.class)
public class ScheduleAdminExceptionHandler {

    @ExceptionHandler(ScheduleAdminException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(ScheduleAdminException ex) {
        HttpStatus status = HttpStatus.resolve(ex.getHttpStatus());
        return ResponseEntity
                .status(status != null ? status : HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error(ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return ResponseEntity
                .badRequest()
                .body(ApiResponse.error(400, "请求参数格式错误: " + ex.getMostSpecificCause().getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity
                .badRequest()
                .body(ApiResponse.error(400, ex.getMessage()));
    }

    @ExceptionHandler(TaskInstanceCurrentlyExecutingException.class)
    public ResponseEntity<ApiResponse<Void>> handleTaskCurrentlyExecuting(TaskInstanceCurrentlyExecutingException ex) {
        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(ApiResponse.error(409, "任务实例正在执行中，请待本次执行结束后再操作"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        log.error("Unhandled exception in Schedule Admin API", ex);
        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiResponse.error(500, "服务端内部错误: " + ex.getMessage()));
    }
}
