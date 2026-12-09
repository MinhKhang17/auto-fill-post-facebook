package com.khohang.common.exception;

import com.khohang.common.ErrorCode;

/** assetIds gửi lên không thuộc productId. Dùng ở POST /api/drafts/confirm và PUT .../assets/order. */
public class AssetNotInProductException extends ApiException {

    public AssetNotInProductException(Long assetId, Long productId) {
        super(ErrorCode.ASSET_NOT_IN_PRODUCT,
                "Ảnh " + assetId + " không thuộc sản phẩm " + productId);
    }
}
