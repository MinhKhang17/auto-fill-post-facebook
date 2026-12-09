package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/** Mẫu title có dấu { } không khớp. Xem API_CONTRACT.md mục B7 và 5.1. */
public class SpintaxUnbalancedException extends ApiException {

    private final int position;

    public SpintaxUnbalancedException(int position) {
        super(ErrorCode.SPINTAX_UNBALANCED, "Dấu { } không khớp ở vị trí " + position);
        this.position = position;
    }

    public int position() {
        return position;
    }
}
