package com.khohang.filllog;

/**
 * Kết quả extension báo về ở POST /api/drafts/confirm.
 * Extension không bao giờ gửi FAILED — khi điền lỗi nó không gọi confirm.
 */
public enum FillResult { FILLED, PARTIAL, FALLBACK_COPY }
