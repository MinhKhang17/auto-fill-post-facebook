package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

public class NotFoundException extends ApiException {

    public NotFoundException(String message) {
        super(ErrorCode.NOT_FOUND, message);
    }

    /** NotFoundException.of("Sản phẩm", 7) -> "Không tìm thấy Sản phẩm 7" */
    public static NotFoundException of(String what, Object id) {
        return new NotFoundException("Không tìm thấy " + what + " " + id);
    }
}
