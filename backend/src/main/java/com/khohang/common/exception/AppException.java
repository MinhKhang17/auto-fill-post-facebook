package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/**
 * Exception dùng chung — quăng trực tiếp ở bất kỳ đâu, không cần tạo lớp con.
 *
 * <pre>
 * throw new AppException(ErrorCode.NOT_READY, "Sản phẩm 7 chưa có ảnh nào");
 * throw new AppException(ErrorCode.NOT_FOUND);              // dùng message mặc định
 * throw new AppException(ErrorCode.IO_ERROR, "Ghi thumb lỗi", e);
 * </pre>
 *
 * Các lớp con trong cùng package (NotFoundException, NotReadyException, ...) chỉ là
 * lối tắt cho những trường hợp hay gặp. Dùng cái nào cũng ra cùng một ApiError.
 */
public class AppException extends ApiException {

    public AppException(ErrorCode code) {
        super(code, null);
    }

    public AppException(ErrorCode code, String message) {
        super(code, message);
    }

    public AppException(ErrorCode code, String message, Throwable cause) {
        super(code, message, cause);
    }

    /** Ghép message có tham số: AppException.of(NOT_FOUND, "Sản phẩm %d", id) */
    public static AppException of(ErrorCode code, String format, Object... args) {
        return new AppException(code, String.format(format, args));
    }
}
