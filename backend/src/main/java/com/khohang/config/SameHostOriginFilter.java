package com.khohang.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * Trang quản lý do chính backend phục vụ nên gọi API cùng origin. Nhưng khi chạy
 * sau tunnel/reverse proxy (Cloudflare Tunnel, nginx có HTTPS...), trình duyệt gửi
 * Origin "https://ten-mien" còn backend nhận request qua "http://localhost:8081".
 * Spring thấy khác scheme/host nên coi là gọi chéo origin, và vì origin đó không
 * nằm trong app.cors-allowed-origins nên trả 403 "Invalid CORS request" cho mọi
 * POST/PUT/DELETE của trang quản lý.
 *
 * Bộ lọc này bỏ header Origin khi tên máy (host[:port]) trong Origin trùng với
 * Host hoặc X-Forwarded-Host mà trình duyệt đã gọi tới, tức là request đến từ
 * chính trang của backend. Origin khác (facebook.com, trang lạ...) vẫn giữ nguyên
 * và vẫn bị CORS chặn như cũ; chỉ extension được phép.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SameHostOriginFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin != null && isSameHost(origin, request)) {
            chain.doFilter(new WithoutOrigin(request), response);
            return;
        }
        chain.doFilter(request, response);
    }

    static boolean isSameHost(String origin, HttpServletRequest request) {
        String originHost = hostOf(origin);
        if (originHost == null) return false;
        String fwd = request.getHeader("X-Forwarded-Host");
        if (fwd != null) {
            for (String h : fwd.split(",")) {
                if (originHost.equals(normalize(h))) return true;
            }
        }
        String host = request.getHeader(HttpHeaders.HOST);
        return host != null && originHost.equals(normalize(host));
    }

    private static String hostOf(String origin) {
        try {
            URI u = URI.create(origin.trim());
            if (u.getHost() == null || u.getScheme() == null) return null;
            String scheme = u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) return null;
            int port = u.getPort();
            boolean defaultPort = port == -1
                    || (scheme.equals("http") && port == 80)
                    || (scheme.equals("https") && port == 443);
            return u.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String normalize(String hostHeader) {
        String h = hostHeader.trim().toLowerCase(Locale.ROOT);
        if (h.endsWith(":80") || h.endsWith(":443")) h = h.substring(0, h.lastIndexOf(':'));
        return h;
    }

    private static final class WithoutOrigin extends HttpServletRequestWrapper {
        WithoutOrigin(HttpServletRequest request) { super(request); }

        private static boolean isOrigin(String name) { return HttpHeaders.ORIGIN.equalsIgnoreCase(name); }

        @Override public String getHeader(String name) { return isOrigin(name) ? null : super.getHeader(name); }

        @Override public Enumeration<String> getHeaders(String name) {
            return isOrigin(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
        }

        @Override public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames());
            names.removeIf(WithoutOrigin::isOrigin);
            return Collections.enumeration(names);
        }
    }
}
