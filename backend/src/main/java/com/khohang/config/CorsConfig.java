package com.khohang.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Extension fetch từ trang facebook.com. Content script trong MV3 không có
 * quyền cross-origin, nên backend phải cho phép origin này.
 *
 * Phải phủ cả /api/assets/{id}/raw — đó là nơi extension tải byte ảnh.
 * Trang quản lý ở localhost:8080 là same-origin, không cần CORS.
 *
 * Không có Spring Security, không JWT. Backend chỉ chạy trong máy/mạng nội bộ.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final AppProperties props;

    public CorsConfig(AppProperties props) {
        this.props = props;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        var mapping = registry.addMapping("/api/**");
        if (props.isSecurityEnabled()) {
            mapping.allowedOrigins(
                    "https://www.facebook.com",
                    "https://web.facebook.com");
        } else {
            // MVP thử nghiệm: cho mọi origin (extension, máy khác trong LAN...)
            mapping.allowedOriginPatterns("*");
        }
        mapping.allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}
