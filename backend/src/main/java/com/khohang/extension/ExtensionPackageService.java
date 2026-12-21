package com.khohang.extension;

import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Đóng gói thư mục extension (extension_ui) thành file .zip để trang tải
 * (landing/ trên Vercel) phát cho người dùng. Gói nằm ngay trên server, không lấy từ GitHub.
 *
 * Thư mục lấy từ app.extension-dir:
 *   - chạy trong IntelliJ (thư mục làm việc là backend/): ../extension_ui
 *   - Docker: mount ../extension_ui vào /app/extension (xem docker-compose.yml)
 *
 * Zip được tạo lại mỗi khi có file trong thư mục đổi (so tên, cỡ, giờ sửa), nên
 * chỉ cần git pull là trang tải phát bản mới, không phải build lại image.
 *
 * Không bao giờ đưa vào gói: file/thư mục ẩn (.git, .env...), khoá riêng (*.pem,
 * *.key, *.crx), file zip, log, và mọi symlink.
 */
@Service
public class ExtensionPackageService {

    private static final Logger log = LoggerFactory.getLogger(ExtensionPackageService.class);

    private static final Set<String> BLOCKED_EXTENSIONS =
            Set.of("pem", "key", "crx", "p12", "pfx", "zip", "log", "bak", "tmp");
    private static final Pattern VERSION =
            Pattern.compile("\"version\"\\s*:\\s*\"([^\"]+)\"");
    private static final String ZIP_ROOT = "kho-hang-fb-extension";

    private final Path dir;
    private Package cached;

    public ExtensionPackageService(@Value("${app.extension-dir:../extension_ui}") String extensionDir) {
        this.dir = Path.of(extensionDir).toAbsolutePath().normalize();
        log.info("Gói extension lấy từ {}", dir);
    }

    /** Gói zip hiện tại; tạo lại nếu thư mục đã đổi kể từ lần trước. */
    public synchronized Package currentPackage() {
        List<Path> files = listFiles();
        String signature = signature(files);
        if (cached == null || !cached.signature.equals(signature)) {
            cached = build(files, signature);
            log.info("Đã đóng gói extension v{}: {} file, {} byte",
                    cached.version, files.size(), cached.bytes.length);
        }
        return cached;
    }

    private List<Path> listFiles() {
        if (!Files.isDirectory(dir) || !Files.isRegularFile(dir.resolve("manifest.json"))) {
            throw new AppException(ErrorCode.NOT_FOUND,
                    "Server chưa có gói extension (thiếu manifest.json)");
        }
        List<Path> out = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(dir)) { // walk không đi theo symlink
            walk.filter(p -> !p.equals(dir))
                .filter(this::allowed)
                .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .sorted(Comparator.comparing(p -> rel(p)))
                .forEach(out::add);
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không đọc được thư mục extension", e);
        }
        return out;
    }

    /** Bỏ mọi đường dẫn có một phần bắt đầu bằng "." và các đuôi file nhạy cảm. */
    boolean allowed(Path p) {
        Path relative = dir.relativize(p);
        for (Path part : relative) {
            String name = part.toString();
            if (name.startsWith(".") || name.startsWith("~")) return false;
        }
        if (Files.isSymbolicLink(p)) return false;
        String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        String ext = dot >= 0 ? name.substring(dot + 1) : "";
        return !BLOCKED_EXTENSIONS.contains(ext);
    }

    private String rel(Path p) {
        return dir.relativize(p).toString().replace('\\', '/');
    }

    private String signature(List<Path> files) {
        StringBuilder sb = new StringBuilder();
        for (Path p : files) {
            try {
                BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                sb.append(rel(p)).append('|').append(a.size()).append('|')
                  .append(a.lastModifiedTime().toMillis()).append('\n');
            } catch (IOException e) {
                throw new AppException(ErrorCode.IO_ERROR, "Không đọc được " + rel(p), e);
            }
        }
        return sb.toString();
    }

    private Package build(List<Path> files, String signature) {
        String version = "0.0.0";
        Instant updatedAt = Instant.EPOCH;
        ByteArrayOutputStream buf = new ByteArrayOutputStream(256 * 1024);
        try (ZipOutputStream zip = new ZipOutputStream(buf, StandardCharsets.UTF_8)) {
            for (Path p : files) {
                byte[] data = Files.readAllBytes(p);
                String name = rel(p);
                if (name.equals("manifest.json")) {
                    Matcher m = VERSION.matcher(new String(data, StandardCharsets.UTF_8));
                    if (m.find()) version = m.group(1);
                }
                Instant modified = Files.getLastModifiedTime(p).toInstant();
                if (modified.isAfter(updatedAt)) updatedAt = modified;
                ZipEntry entry = new ZipEntry(ZIP_ROOT + "/" + name);
                entry.setTime(modified.toEpochMilli());
                zip.putNextEntry(entry);
                zip.write(data);
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Không đóng gói được extension", e);
        }
        String safeVersion = version.replaceAll("[^0-9A-Za-z._-]", "");
        String fileName = ZIP_ROOT + "-v" + safeVersion + ".zip";
        return new Package(buf.toByteArray(), version, fileName, files.size(), updatedAt, signature);
    }

    public record Package(byte[] bytes, String version, String fileName, int fileCount,
                          Instant updatedAt, String signature) {
    }
}
