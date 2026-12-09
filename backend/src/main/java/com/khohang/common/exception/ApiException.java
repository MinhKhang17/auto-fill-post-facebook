package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/**
 * Lớp cha của mọi exception có mã lỗi.
 * GlobalExceptionHandler chỉ cần bắt lớp này là ra đúng HTTP status.
 */
public abstract class ApiException extends RuntimeException {

    private final ErrorCode code;

    protected ApiException(ErrorCode code, String message) {
        super(message != null ? message : code.defaultMessage());
        this.code = code;
    }

    protected ApiException(ErrorCode code, String message, Throwable cause) {
        super(message != null ? message : code.defaultMessage(), cause);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
