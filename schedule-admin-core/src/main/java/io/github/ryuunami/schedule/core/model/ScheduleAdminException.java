package io.github.ryuunami.schedule.core.model;

/**
 * Schedule Admin 业务异常。
 */
public class ScheduleAdminException extends RuntimeException {

    private final int httpStatus;
    private final int code;

    public ScheduleAdminException(int httpStatus, int code, String message) {
        super(message);
        this.httpStatus = httpStatus;
        this.code = code;
    }

    public ScheduleAdminException(int httpStatus, String message) {
        this(httpStatus, httpStatus, message);
    }

    public static ScheduleAdminException badRequest(String message) {
        return new ScheduleAdminException(400, 400, message);
    }

    public static ScheduleAdminException unauthorized(String message) {
        return new ScheduleAdminException(401, 401, message);
    }

    public static ScheduleAdminException notFound(String message) {
        return new ScheduleAdminException(404, 404, message);
    }

    public static ScheduleAdminException conflict(String message) {
        return new ScheduleAdminException(409, 409, message);
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public int getCode() {
        return code;
    }
}
