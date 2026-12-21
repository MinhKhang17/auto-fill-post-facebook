package com.khohang.extension;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExtensionApiTest {

    private static final Path EXT_DIR = createFakeExtension();

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.extension-dir", EXT_DIR::toString);
    }

    @Autowired
    private MockMvc mvc;

    private static Path createFakeExtension() {
        try {
            Path dir = Files.createTempDirectory("ext-test");
            Files.writeString(dir.resolve("manifest.json"),
                    "{\"manifest_version\":3,\"name\":\"Kho\",\"version\":\"1.2.3\"}");
            Files.writeString(dir.resolve("popup.js"), "console.log(1)");
            Files.createDirectories(dir.resolve("icons"));
            Files.write(dir.resolve("icons/icon16.png"), new byte[]{1, 2, 3});
            // Những thứ KHÔNG được lọt vào gói
            Files.writeString(dir.resolve("extension-key-PRIVATE.pem"), "-----BEGIN PRIVATE KEY-----");
            Files.writeString(dir.resolve("signing.KEY"), "secret");
            Files.writeString(dir.resolve(".env"), "TOKEN=1");
            Files.createDirectories(dir.resolve(".git"));
            Files.writeString(dir.resolve(".git/config"), "[core]");
            return dir;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void infoReportsVersionAndFileName() throws Exception {
        mvc.perform(get("/api/extension/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("1.2.3"))
                .andExpect(jsonPath("$.fileName").value("kho-hang-fb-extension-v1.2.3.zip"))
                .andExpect(jsonPath("$.fileCount").value(3))
                .andExpect(jsonPath("$.downloadUrl").value("/api/extension/download"));
    }

    @Test
    void downloadIsZipWithoutPrivateKeysOrHiddenFiles() throws Exception {
        byte[] body = mvc.perform(get("/api/extension/download"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/zip"))
                .andExpect(header().string("Content-Disposition",
                        containsString("kho-hang-fb-extension-v1.2.3.zip")))
                .andReturn().getResponse().getContentAsByteArray();

        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(body))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) names.add(e.getName());
        }
        assertThat(names).containsExactly(
                "kho-hang-fb-extension/icons/icon16.png",
                "kho-hang-fb-extension/manifest.json",
                "kho-hang-fb-extension/popup.js");
    }

    @Test
    void infoIsReadableFromAnyOrigin() throws Exception {
        // Trang tải host trên Vercel gọi từ tên miền khác
        mvc.perform(get("/api/extension/info").header("Origin", "https://kho-hang-fb.vercel.app"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://kho-hang-fb.vercel.app"));
    }

    @Test
    void otherApisStayLockedToExtensionOrigin() throws Exception {
        mvc.perform(get("/api/products").header("Origin", "https://kho-hang-fb.vercel.app"))
                .andExpect(status().isForbidden());
    }
}
