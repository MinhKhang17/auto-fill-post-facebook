package com.khohang.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * CORS cho /api/**: chỉ origin trong app.cors-allowed-origins được gọi API từ
 * trình duyệt — mặc định là chính extension (chrome-extension://<id>).
 *
 * - Popup và service worker của extension mang origin chrome-extension://<id>.
 * - content.js KHÔNG gọi backend trực tiếp nữa; nó nhờ background.js tải ảnh,
 *   nên không cần cho phép facebook.com.
 * - Trang quản lý do chính backend phục vụ (cùng origin) nên không bị CORS chặn.
 *
 * Origin không nằm trong danh sách sẽ bị Spring trả 403 "Invalid CORS request".
 * Lưu ý: CORS chỉ chặn trình duyệt; curl/Postman không gửi Origin vẫn gọi được.
 * Danh sách để trống = cho mọi origin (chỉ dùng khi thử trên máy).
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    private final AppProperties props;

    public CorsConfig(AppProperties props) {
        this.props = props;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // Trang tải extension (host trên Vercel, khác tên miền) đọc phiên bản gói.
        // Chỉ GET, không cookie: dữ liệu công khai. Phải đăng ký TRƯỚC /api/**
        // vì Spring lấy mapping khớp đầu tiên.
        registry.addMapping("/api/extension/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "HEAD", "OPTIONS")
                .allowCredentials(false)
                .maxAge(3600);

        var mapping = registry.addMapping("/api/**");
        var origins = props.getCorsAllowedOrigins();
        if (origins == null || origins.isEmpty()) {
            mapping.allowedOriginPatterns("*");
        } else {
            mapping.allowedOriginPatterns(origins.toArray(String[]::new));
        }
        mapping.allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}
