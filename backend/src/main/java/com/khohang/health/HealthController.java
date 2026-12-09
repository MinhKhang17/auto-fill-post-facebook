package com.khohang.health;

import com.khohang.asset.AssetRepository;
import com.khohang.product.ProductRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A1. Đèn trạng thái trong popup extension.
 * Endpoint duy nhất đã cài đặt đầy đủ — để bạn kiểm tra khung chạy được.
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    private final ProductRepository products;
    private final AssetRepository assets;

    public HealthController(ProductRepository products, AssetRepository assets) {
        this.products = products;
        this.assets = assets;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("version", "1.0.0");
        body.put("productCount", products.count());
        body.put("assetCount", assets.count());
        return body;
    }
}
