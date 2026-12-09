package com.khohang.common;

import org.springframework.http.HttpStatus;

/** Mã lỗi dùng trong field "error" của ApiError. Khớp bảng trong API_CONTRACT.md mục 0. */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Dữ liệu không hợp lệ"),
    SPINTAX_UNBALANCED(HttpStatus.BAD_REQUEST, "Dấu { } không khớp"),
    NOT_READY(HttpStatus.BAD_REQUEST, "Sản phẩm thiếu ảnh hoặc thiếu mẫu title"),
    ASSET_NOT_IN_PRODUCT(HttpStatus.BAD_REQUEST, "Ảnh không thuộc sản phẩm"),
    PATH_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Đường dẫn không được phép"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Không tìm thấy"),
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "File quá lớn"),
    UNSUPPORTED_MEDIA(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Định dạng không hỗ trợ"),
    IO_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Lỗi đọc hoặc ghi file");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
