package com.khohang;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Trang quản lý sau tunnel HTTPS vẫn lưu được; trang lạ vẫn bị chặn. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminOriginCorsTest {

    @Autowired MockMvc mvc;

    private static final String BODY = "{\"name\":\"Thử CORS\",\"type\":\"FOOD\",\"status\":\"DRAFT\"}";

    @Test
    void adminPageBehindHttpsTunnelCanSave() throws Exception {
        mvc.perform(post("http://localhost:8081/api/products")
                        .header("Host", "abc.trycloudflare.com")
                        .header("Origin", "https://abc.trycloudflare.com")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void adminPageViaForwardedHostCanSave() throws Exception {
        mvc.perform(post("http://localhost:8081/api/products")
                        .header("X-Forwarded-Host", "kho.example.com")
                        .header("Origin", "https://kho.example.com")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }

    @Test
    void foreignSiteStillBlocked() throws Exception {
        mvc.perform(post("http://localhost:8081/api/products")
                        .header("Host", "abc.trycloudflare.com")
                        .header("Origin", "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void extensionStillAllowed() throws Exception {
        mvc.perform(post("http://localhost:8081/api/products")
                        .header("Origin", "chrome-extension://jeeeapkjhchlgdognhogfnjdkjgelhad")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated());
    }
}
