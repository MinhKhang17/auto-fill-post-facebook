package com.khohang.image;

import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Component;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * dHash 64 bit để chống trùng ảnh khi import.
 * Chỉ so trong CÙNG một sản phẩm — so toàn kho sẽ chậm và báo trùng sai
 * (hai món cùng đĩa trắng).
 */
@Component
public class PerceptualHash {

    /** Khoảng cách Hamming tối đa để coi là trùng. */
    public static final int DUPLICATE_THRESHOLD = 5;

    private static final int W = 9;
    private static final int H = 8;

    public long hash(BufferedImage img) {
        BufferedImage small;
        try {
            // forceSize bỏ qua tỉ lệ — đúng ý dHash
            small = Thumbnails.of(img).forceSize(W, H).asBufferedImage();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        int[][] gray = new int[H][W];
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W; x++) {
                int rgb = small.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                gray[y][x] = (int) Math.round(0.299 * r + 0.587 * g + 0.114 * b);
            }
        }

        long bits = 0L;
        int i = 0;
        for (int y = 0; y < H; y++) {
            for (int x = 0; x < W - 1; x++) {
                if (gray[y][x] > gray[y][x + 1]) {
                    bits |= (1L << i);
                }
                i++;
            }
        }
        return bits;
    }

    public String toHex(long hash) {
        return String.format("%016x", hash);
    }

    public long fromHex(String hex) {
        return Long.parseUnsignedLong(hex, 16);
    }

    public int distance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    public boolean isDuplicate(long a, long b) {
        return distance(a, b) <= DUPLICATE_THRESHOLD;
    }
}
