package com.khohang.common.exception;

import com.khohang.common.ErrorCode;
import java.util.LinkedHashMap;
import java.util.Map;

/** Validation thủ công trong service (ngoài @Valid của controller). */
public class ValidationFailedException extends ApiException {

    private final Map<String, String> fields = new LinkedHashMap<>();

    public ValidationFailedException(String message) {
        super(ErrorCode.VALIDATION_FAILED, message);
    }

    public ValidationFailedException(String message, Map<String, String> fields) {
        super(ErrorCode.VALIDATION_FAILED, message);
        if (fields != null) {
            this.fields.putAll(fields);
        }
    }

    public ValidationFailedException add(String field, String reason) {
        fields.put(field, reason);
        return this;
    }

    public Map<String, String> fields() {
        return fields;
    }
}
