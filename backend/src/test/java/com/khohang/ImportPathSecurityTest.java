package com.khohang;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm tra các lớp bảo mật khi BẬT app.security-enabled=true.
 * (Bản MVP chạy với false nên ApiIntegrationTest không kiểm tra những thứ này.)
 */
@SpringBootTest(properties = "app.security-enabled=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ImportPathSecurityTest {

    @Autowired
    MockMvc mvc;

    // Tài khoản spring.security.user.* trong application.yml (user / 123)
    private static final String BASIC = "Basic " + java.util.Base64.getEncoder()
            .encodeToString("user:123".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    @Test
    @DisplayName("Bật bảo mật: chưa đăng nhập -> 401")
    void requiresLogin() throws Exception {
        mvc.perform(post("/api/assets/import-folder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":1,\"path\":\"/etc\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Bật bảo mật: import-folder ngoài gốc cho phép -> 400 PATH_NOT_ALLOWED")
    void importPathBlocked() throws Exception {
        String body = mvc.perform(post("/api/products")
                        .header("Authorization", BASIC)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Thử path\",\"type\":\"FOOD\",\"status\":\"DRAFT\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = Long.parseLong(body.replaceAll("(?s)^\\{\"id\":(\\d+).*", "$1"));

        mvc.perform(post("/api/assets/import-folder")
                        .header("Authorization", BASIC)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":%d,\"path\":\"/etc\"}".formatted(id)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PATH_NOT_ALLOWED"));
    }
}
