package com.khohang.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Bật/tắt bảo mật bằng một cờ: app.security-enabled trong application.yml.
 *
 * false (mặc định cho bản MVP thử nghiệm): mọi request đều được phép, không cần
 *   đăng nhập — extension và trang quản lý gọi API thẳng như trước khi thêm
 *   spring-boot-starter-security.
 *
 * true: mọi request phải đăng nhập bằng tài khoản spring.security.user.*
 *   (HTTP Basic hoặc form login). Lưu ý: extension hiện CHƯA gửi thông tin đăng
 *   nhập, nên bật lại thì phải bổ sung phía extension.
 *
 * CSRF tắt ở cả hai chế độ: API là JSON gọi từ extension/trang tĩnh, không dùng
 * cookie phiên của form.
 */
@Configuration
public class SecurityConfig {

    private final AppProperties props;

    public SecurityConfig(AppProperties props) {
        this.props = props;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable());
        http.cors(Customizer.withDefaults());

        if (!props.isSecurityEnabled()) {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
            return http.build();
        }

        http.authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/health", "/api/extension/**").permitAll()
                        .anyRequest().authenticated())
                .httpBasic(Customizer.withDefaults())
                .formLogin(Customizer.withDefaults());
        return http.build();
    }
}
