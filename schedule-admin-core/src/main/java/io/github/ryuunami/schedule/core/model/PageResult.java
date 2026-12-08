package io.github.ryuunami.schedule.core.model;

import java.util.List;

/**
 * 统一分页返回结构。
 */
public record PageResult<T>(List<T> records, long total, int page, int size) {

    public static <T> PageResult<T> empty(int page, int size) {
        return new PageResult<>(List.of(), 0L, page, size);
    }
}
