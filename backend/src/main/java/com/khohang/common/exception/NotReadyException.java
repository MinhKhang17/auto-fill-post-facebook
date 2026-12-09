package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/** GET /api/drafts gọi vào sản phẩm chưa đủ ảnh hoặc chưa có mẫu title. */
public class NotReadyException extends ApiException {

    public NotReadyException(String message) {
        super(ErrorCode.NOT_READY, message);
    }

    public NotReadyException() {
        super(ErrorCode.NOT_READY, null);
    }
}
