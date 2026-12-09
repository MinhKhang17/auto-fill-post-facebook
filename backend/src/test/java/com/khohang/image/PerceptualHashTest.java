package com.khohang.image;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.*;

class PerceptualHashTest {

    private final PerceptualHash phash = new PerceptualHash();

    private BufferedImage gradient(int w, int h, boolean flip) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int v = (int) (255.0 * (flip ? (w - x) : x) / w);
                img.setRGB(x, y, new Color(v, v, v).getRGB());
            }
        }
        return img;
    }

    private BufferedImage blocks(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w / 2, h / 2);
        g.fillRect(w / 2, h / 2, w / 2, h / 2);
        g.dispose();
        return img;
    }

    @Test
    @DisplayName("Cùng một ảnh thì hash giống nhau, khoảng cách 0")
    void sameImageSameHash() {
        long a = phash.hash(gradient(300, 200, false));
        long b = phash.hash(gradient(300, 200, false));
        assertEquals(a, b);
        assertEquals(0, phash.distance(a, b));
        assertTrue(phash.isDuplicate(a, b));
    }

    @Test
    @DisplayName("Cùng ảnh ở kích thước khác vẫn bị coi là trùng")
    void resizedStillDuplicate() {
        long a = phash.hash(gradient(600, 400, false));
        long b = phash.hash(gradient(300, 200, false));
        assertTrue(phash.isDuplicate(a, b),
                "khoảng cách " + phash.distance(a, b) + " vượt ngưỡng "
                        + PerceptualHash.DUPLICATE_THRESHOLD);
    }

    @Test
    @DisplayName("Hai ảnh khác hẳn thì KHÔNG bị coi là trùng")
    void differentImagesNotDuplicate() {
        long a = phash.hash(gradient(300, 200, false));
        long b = phash.hash(blocks(300, 200));
        assertFalse(phash.isDuplicate(a, b),
                "khoảng cách chỉ " + phash.distance(a, b) + " — ngưỡng quá rộng");
    }

    @Test
    @DisplayName("Ảnh đảo chiều gradient khác hash")
    void flippedDiffers() {
        long a = phash.hash(gradient(300, 200, false));
        long b = phash.hash(gradient(300, 200, true));
        assertNotEquals(a, b);
    }

    @Test
    @DisplayName("hex đi và về nguyên vẹn, luôn 16 ký tự")
    void hexRoundTrip() {
        for (long v : new long[]{0L, 1L, -1L, 0x0123456789abcdefL, Long.MIN_VALUE}) {
            String hex = phash.toHex(v);
            assertEquals(16, hex.length(), "hex phải đúng 16 ký tự: " + hex);
            assertEquals(v, phash.fromHex(hex));
        }
    }

    @Test
    @DisplayName("distance đối xứng và bằng số bit khác nhau")
    void distanceIsHamming() {
        assertEquals(0, phash.distance(0b1010L, 0b1010L));
        assertEquals(2, phash.distance(0b1010L, 0b0000L));
        assertEquals(phash.distance(5L, 9L), phash.distance(9L, 5L));
    }
}
