package com.khohang.common;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Dạng lỗi duy nhất của toàn bộ API.
 *
 * <pre>
 * {
 *   "timestamp": "2026-12-08T17:20:00",
 *   "status": 400,
 *   "error": "VALIDATION_FAILED",
 *   "message": "Dữ liệu không hợp lệ",
 *   "fields": { "name": "không được để trống" }
 * }
 * </pre>
 *
 * {@code fields} là null khi không phải lỗi validation.
 * Muốn ẩn hẳn field null khỏi JSON thì cấu hình Jackson ở tầng app —
 * cố ý KHÔNG dùng annotation của Jackson ở đây, vì Spring Boot 4 đổi
 * namespace package của Jackson 3.
 */
public record ApiError(
        LocalDateTime timestamp,
        int status,
        String error,
        String message,
        Map<String, String> fields
) {

    public static ApiError of(ErrorCode code, String message) {
        return new ApiError(
                LocalDateTime.now(),
                code.status().value(),
                code.name(),
                message != null ? message : code.defaultMessage(),
                null
        );
    }

    public static ApiError of(ErrorCode code, String message, Map<String, String> fields) {
        return new ApiError(
                LocalDateTime.now(),
                code.status().value(),
                code.name(),
                message != null ? message : code.defaultMessage(),
                fields
        );
    }
}
