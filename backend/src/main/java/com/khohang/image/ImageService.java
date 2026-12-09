package com.khohang.image;

import com.khohang.common.ErrorCode;
import com.khohang.common.exception.AppException;
import com.khohang.setting.WatermarkPosition;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Xử lý ảnh thuần, không chạm DB. Chạy được ở chế độ headless. */
@Service
public class ImageService {

    public record Dimensions(int width, int height) {
    }

    // ---------- đọc / ghi ----------

    public BufferedImage read(byte[] source) {
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(source));
            if (img == null) {
                throw new AppException(ErrorCode.UNSUPPORTED_MEDIA, "Không đọc được ảnh");
            }
            return img;
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Lỗi đọc ảnh", e);
        }
    }

    public Dimensions dimensions(byte[] source) {
        BufferedImage img = read(source);
        return new Dimensions(img.getWidth(), img.getHeight());
    }

    /**
     * Resize giữ tỉ lệ, chiều rộng tối đa maxWidth, xuất JPEG.
     * KHÔNG phóng to ảnh nhỏ hơn maxWidth.
     */
    public byte[] resize(byte[] source, int maxWidth, int quality) {
        BufferedImage img = read(source);
        int targetWidth = Math.min(img.getWidth(), Math.max(1, maxWidth));
        BufferedImage rgb = toRgb(img);

        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thumbnails.of(rgb)
                    .width(targetWidth)
                    .outputFormat("jpg")
                    .outputQuality(clampQuality(quality) / 100.0)
                    .toOutputStream(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Lỗi resize ảnh", e);
        }
    }

    public byte[] toJpeg(BufferedImage img, int quality) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            Thumbnails.of(toRgb(img))
                    .scale(1.0)
                    .outputFormat("jpg")
                    .outputQuality(clampQuality(quality) / 100.0)
                    .toOutputStream(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new AppException(ErrorCode.IO_ERROR, "Lỗi ghi JPEG", e);
        }
    }

    // ---------- watermark ----------

    /**
     * Đóng chữ vào một góc, có nền mờ để đọc được trên ảnh sáng.
     * Cần fontconfig trong container — Dockerfile đã cài sẵn.
     */
    public byte[] watermark(byte[] source, String text, WatermarkPosition position, int quality) {
        if (text == null || text.isBlank()) {
            return source;
        }
        BufferedImage img = toRgb(read(source));
        Graphics2D g = img.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int fontSize = Math.max(14, img.getWidth() / 36);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, fontSize));

            FontMetrics fm = g.getFontMetrics();
            int textW = fm.stringWidth(text);
            int textH = fm.getAscent();
            int pad = Math.max(6, fontSize / 2);

            int boxW = textW + pad * 2;
            int boxH = textH + pad * 2;
            int margin = Math.max(8, fontSize / 2);

            int boxX = switch (position == null ? WatermarkPosition.BOTTOM_RIGHT : position) {
                case TOP_LEFT, BOTTOM_LEFT -> margin;
                case TOP_RIGHT, BOTTOM_RIGHT -> img.getWidth() - boxW - margin;
            };
            int boxY = switch (position == null ? WatermarkPosition.BOTTOM_RIGHT : position) {
                case TOP_LEFT, TOP_RIGHT -> margin;
                case BOTTOM_LEFT, BOTTOM_RIGHT -> img.getHeight() - boxH - margin;
            };

            g.setColor(new Color(0, 0, 0, 110));
            g.fillRoundRect(boxX, boxY, boxW, boxH, pad, pad);

            g.setColor(Color.WHITE);
            g.drawString(text, boxX + pad, boxY + pad + textH);
        } finally {
            g.dispose();
        }
        return toJpeg(img, quality);
    }

    // ---------- nhận dạng định dạng ----------

    /**
     * Đọc magic bytes. KHÔNG tin header Content-Type của request —
     * đổi phần mở rộng file là header đổi theo.
     */
    public String detectMime(byte[] b) {
        if (b == null || b.length < 12) {
            return null;
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') {
            return "image/gif";
        }
        if (b[0] == 'B' && b[1] == 'M') {
            return "image/bmp";
        }
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') {
            return "image/webp";
        }
        // HEIC/HEIF: ftyp ở offset 4
        if (b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            return "image/heif";
        }
        return null;
    }

    /**
     * ImageIO mặc định đọc được JPEG, PNG, GIF, BMP.
     * WEBP và HEIC cần plugin — trả false để upload báo rejected với lý do rõ ràng.
     */
    public boolean isSupportedImage(byte[] source) {
        String mime = detectMime(source);
        return "image/jpeg".equals(mime)
                || "image/png".equals(mime)
                || "image/gif".equals(mime)
                || "image/bmp".equals(mime);
    }

    public String unsupportedReason(byte[] source) {
        String mime = detectMime(source);
        if (mime == null) {
            return "Không phải tệp ảnh";
        }
        return switch (mime) {
            case "image/webp" -> "WEBP chưa hỗ trợ — hãy đổi sang JPG";
            case "image/heif" -> "HEIC chưa hỗ trợ — hãy đổi sang JPG";
            default -> "Định dạng không hỗ trợ: " + mime;
        };
    }

    // ---------- nội bộ ----------

    /** JPEG không có kênh alpha. PNG trong suốt chuyển sang JPEG mà không nền sẽ thành đen. */
    private BufferedImage toRgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB) {
            return src;
        }
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, src.getWidth(), src.getHeight());
            g.drawImage(src, 0, 0, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private int clampQuality(int q) {
        return Math.max(40, Math.min(100, q));
    }
}
