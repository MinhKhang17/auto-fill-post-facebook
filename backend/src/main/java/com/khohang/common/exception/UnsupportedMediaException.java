package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/** File upload không phải ảnh. Phát hiện bằng magic bytes, không tin header Content-Type. */
public class UnsupportedMediaException extends ApiException {

    public UnsupportedMediaException(String fileName) {
        super(ErrorCode.UNSUPPORTED_MEDIA, "Định dạng không hỗ trợ: " + fileName);
    }
}
