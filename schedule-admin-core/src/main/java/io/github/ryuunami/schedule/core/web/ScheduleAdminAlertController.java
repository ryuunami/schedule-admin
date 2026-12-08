package io.github.ryuunami.schedule.core.web;

import io.github.ryuunami.schedule.core.alert.AlertService;
import io.github.ryuunami.schedule.core.model.AlertChannel;
import io.github.ryuunami.schedule.core.model.AlertChannelRequest;
import io.github.ryuunami.schedule.core.model.ApiResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 告警通知通道管理与测试控制器。
 */
@RestController
@RequestMapping("${schedule-admin.ui.path:/schedule-admin}/api/alert/channels")
public class ScheduleAdminAlertController {

    private final AlertService alertService;

    public ScheduleAdminAlertController(AlertService alertService) {
        this.alertService = alertService;
    }

    @GetMapping
    public ApiResponse<List<AlertChannel>> listChannels() {
        return ApiResponse.ok(alertService.listChannelsMasked());
    }

    @PostMapping
    public ApiResponse<AlertChannel> createChannel(@RequestBody AlertChannelRequest request) {
        return ApiResponse.ok(alertService.createChannel(request != null ? request.toAlertChannel() : null));
    }

    @PutMapping("/{channelId}")
    public ApiResponse<AlertChannel> updateChannel(@PathVariable String channelId,
                                                   @RequestBody AlertChannelRequest request) {
        return ApiResponse.ok(alertService.updateChannel(channelId, request != null ? request.toAlertChannel() : null));
    }

    @DeleteMapping("/{channelId}")
    public ApiResponse<Void> deleteChannel(@PathVariable String channelId) {
        alertService.deleteChannel(channelId);
        return ApiResponse.ok();
    }

    @PostMapping("/{channelId}/test")
    public ApiResponse<Void> testChannel(@PathVariable String channelId) {
        alertService.sendTestNotification(channelId);
        return ApiResponse.ok();
    }
}
