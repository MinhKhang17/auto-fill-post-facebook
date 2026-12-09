package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/** Lỗi đọc/ghi file ảnh, thumbnail hoặc backup. */
public class StorageException extends ApiException {

    public StorageException(String message, Throwable cause) {
        super(ErrorCode.IO_ERROR, message, cause);
    }
}
