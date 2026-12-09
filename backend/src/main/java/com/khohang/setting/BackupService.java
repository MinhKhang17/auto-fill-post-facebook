package com.khohang.setting;

import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import com.khohang.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Nén DB + folder ảnh ra app.backup-dir.
 *
 * File H2 đang mở KHÔNG nén trực tiếp được — phải chạy BACKUP TO của H2 trước
 * để lấy bản chụp nhất quán, rồi nén bản chụp đó cùng folder ảnh.
 */
@Service
public class BackupService {

    private static final Logger log = LoggerFactory.getLogger(BackupService.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm");

    private final AppProperties props;
    private final SettingService settings;
    private final JdbcTemplate jdbc;

    public BackupService(AppProperties props, SettingService settings, JdbcTemplate jdbc) {
        this.props = props;
        this.settings = settings;
        this.jdbc = jdbc;
    }

    public SettingDtos.BackupResponse backupNow() {
        LocalDateTime now = LocalDateTime.now();
        String name = "kho-" + now.format(STAMP) + ".zip";

        Path backupDir = Path.of(props.getBackupDir()).toAbsolutePath();
        Path target = backupDir.resolve(name);
        Path snapshot = backupDir.resolve("h2-snapshot.zip");

        try {
            Files.createDirectories(backupDir);

            // 1. bản chụp DB nhất quán, do chính H2 tạo
            jdbc.execute("BACKUP TO '" + snapshot.toString().replace("'", "''") + "'");

            // 2. nén bản chụp + folder ảnh
            try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
                addFile(zip, snapshot, "h2-snapshot.zip");

                Path images = Path.of(props.getImageRoot()).toAbsolutePath();
                if (Files.isDirectory(images)) {
                    addTree(zip, images, "images");
                }
            }

            Files.deleteIfExists(snapshot);

            long bytes = Files.size(target);
            settings.put(SettingService.KEY_LAST_BACKUP_AT, now.toString());

            log.info("Đã sao lưu {} ({} byte)", target, bytes);
            return new SettingDtos.BackupResponse(true, name, bytes, now);

        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Sao lưu thất bại: " + e.getMessage(), e);
        }
    }

    private void addFile(ZipOutputStream zip, Path file, String entryName) throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        zip.putNextEntry(new ZipEntry(entryName));
        Files.copy(file, (OutputStream) zip);
        zip.closeEntry();
    }

    /** Bỏ qua _thumbs và _deleted — tái tạo được, không cần sao lưu. */
    private void addTree(ZipOutputStream zip, Path root, String prefix) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                String n = dir.getFileName().toString();
                if (n.equals("_thumbs") || n.equals("_deleted")) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                String entry = prefix + "/" + root.relativize(file).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(entry));
                Files.copy(file, (OutputStream) zip);
                zip.closeEntry();
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
