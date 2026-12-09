package com.khohang.common.exception;

import com.khohang.common.ErrorCode;
import java.util.List;

/**
 * import-folder trỏ ra ngoài app.import-allowed-roots.
 * Chặn path traversal: không có kiểm tra này thì path = "C:/Windows/System32" sẽ được quét.
 */
public class PathNotAllowedException extends ApiException {

    public PathNotAllowedException(List<String> allowedRoots) {
        super(ErrorCode.PATH_NOT_ALLOWED,
                "Chỉ cho phép import từ: " + String.join(", ", allowedRoots));
    }
}
