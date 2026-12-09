package com.khohang.common;

import com.khohang.common.exception.ApiException;
import com.khohang.common.exception.ValidationFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Chuyển mọi exception thành một dạng ApiError duy nhất.
 * Nhờ đây mà service chỉ cần ném exception, không cần biết HTTP status.
 *
 * Thứ tự khai báo trong file không quan trọng — Spring luôn chọn handler
 * khớp sát nhất với kiểu exception.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ================= exception của chính mình =================

    /** Mọi exception tự định nghĩa (AppException và 7 lớp con) đi qua đây. */
    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApi(ApiException ex) {
        Map<String, String> fields = (ex instanceof ValidationFailedException v && !v.fields().isEmpty())
                ? v.fields()
                : null;

        log.debug("ApiException {}: {}", ex.code(), ex.getMessage());

        return ResponseEntity
                .status(ex.code().status())
                .body(ApiError.of(ex.code(), ex.getMessage(), fields));
    }

    // ================= validation =================

    /** @Valid trên @RequestBody thất bại. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleBeanValidation(MethodArgumentNotValidException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(fe.getField(), fe.getDefaultMessage());
        }

        return ResponseEntity
                .status(ErrorCode.VALIDATION_FAILED.status())
                .body(ApiError.of(ErrorCode.VALIDATION_FAILED, null, fields));
    }

    /** Body không phải JSON hợp lệ, hoặc enum nhận giá trị lạ. */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException ex) {
        log.debug("Body không đọc được: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.VALIDATION_FAILED.status())
                .body(ApiError.of(ErrorCode.VALIDATION_FAILED,
                        "Body không phải JSON hợp lệ, hoặc sai kiểu dữ liệu"));
    }

    /** Thiếu query param bắt buộc, ví dụ /api/drafts mà không có productId. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParam(MissingServletRequestParameterException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(ex.getParameterName(), "không được để trống");

        return ResponseEntity
                .status(ErrorCode.VALIDATION_FAILED.status())
                .body(ApiError.of(ErrorCode.VALIDATION_FAILED, "Thiếu tham số bắt buộc", fields));
    }

    /** Param sai kiểu, ví dụ ?productId=abc hoặc ?status=KHONG_TON_TAI. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(ex.getName(), "giá trị không hợp lệ");

        return ResponseEntity
                .status(ErrorCode.VALIDATION_FAILED.status())
                .body(ApiError.of(ErrorCode.VALIDATION_FAILED, "Tham số sai kiểu", fields));
    }

    // ================= lỗi MVC chuẩn của Spring =================

    /**
     * Spring ném khi không có tài nguyên tĩnh — hay gặp nhất là /favicon.ico,
     * vì trình duyệt tự xin file này mỗi khi bạn mở localhost:8080.
     *
     * Phải bắt riêng, nếu không handler Exception bên dưới sẽ biến nó thành
     * 500 kèm stack trace trong log, trông như lỗi nặng trong khi hoàn toàn vô hại.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResource(NoResourceFoundException ex) {
        log.debug("Không có tài nguyên tĩnh: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(ApiError.of(ErrorCode.NOT_FOUND, "Không có tài nguyên này"));
    }

    /** Gọi đúng path nhưng sai method, ví dụ GET vào /api/drafts/confirm. */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        log.debug("Method không hỗ trợ: {}", ex.getMessage());
        return ResponseEntity
                .status(HttpStatus.METHOD_NOT_ALLOWED)
                .body(ApiError.of(ErrorCode.VALIDATION_FAILED,
                        "Method " + ex.getMethod() + " không dùng được cho đường dẫn này"));
    }

    /** Content-Type không hỗ trợ, ví dụ gửi text/plain vào endpoint JSON. */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiError> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        log.debug("Content-Type không hỗ trợ: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.UNSUPPORTED_MEDIA.status())
                .body(ApiError.of(ErrorCode.UNSUPPORTED_MEDIA, "Content-Type không hỗ trợ"));
    }

    /** Vượt spring.servlet.multipart.max-file-size. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleTooLarge(MaxUploadSizeExceededException ex) {
        log.debug("File vượt giới hạn: {}", ex.getMessage());
        return ResponseEntity
                .status(ErrorCode.PAYLOAD_TOO_LARGE.status())
                .body(ApiError.of(ErrorCode.PAYLOAD_TOO_LARGE, null));
    }

    // ================= còn lại =================

    /**
     * Lưới an toàn cuối cùng. Chỉ những exception KHÔNG lường trước mới tới đây,
     * nên log.error ở đây mới thật sự đáng chú ý.
     *
     * Cần thêm kiểu lỗi MVC nào khác thì thêm một @ExceptionHandler ở trên,
     * đừng để nó rơi xuống đây.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnknown(Exception ex) {
        log.error("Lỗi không lường trước", ex);
        return ResponseEntity
                .status(ErrorCode.IO_ERROR.status())
                .body(ApiError.of(ErrorCode.IO_ERROR, "Lỗi hệ thống"));
    }
}