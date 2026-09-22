package com.playerrenderer.debug;

import com.playerrenderer.ModInfo;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * A captured frame of the doll alone, over a transparent background: pixels with alpha are the doll.
 * Rows run top to bottom, like the screen.
 */
final class DollImage {
    final int width, height;
    final int[] argb;

    DollImage(int width, int height, int[] argb) {
        this.width = width;
        this.height = height;
        this.argb = argb;
    }

    int alpha(int x, int y) {
        return argb[y * width + x] >>> 24;
    }

    boolean covered(int x, int y) {
        return alpha(x, y) > 0;
    }

    /** {minX, minY, maxX, maxY} of the doll's pixels, inclusive, or null for an empty frame. */
    int[] bbox() {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = -1, maxY = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (covered(x, y)) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        return maxX < 0 ? null : new int[]{minX, minY, maxX, maxY};
    }

    int coveredCount() {
        int n = 0;
        for (int v : argb) if ((v >>> 24) > 0) n++;
        return n;
    }

    /** Mean of R, G, B over the doll's pixels, 0..255. */
    double[] meanRgb() {
        double r = 0, g = 0, b = 0;
        int n = 0;
        for (int v : argb) {
            if ((v >>> 24) == 0) continue;
            r += (v >> 16) & 255;
            g += (v >> 8) & 255;
            b += v & 255;
            n++;
        }
        return n == 0 ? new double[]{0, 0, 0} : new double[]{r / n, g / n, b / n};
    }

    double meanLuma() {
        double[] rgb = meanRgb();
        return 0.299 * rgb[0] + 0.587 * rgb[1] + 0.114 * rgb[2];
    }

    /** Mirror image about the vertical pixel edge at x = {@code axis2 / 2} (axis given doubled, so it is integral). */
    DollImage flipAbout(int axis2) {
        int[] out = new int[argb.length];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int mx = axis2 - x - 1;
                if (mx >= 0 && mx < width) {
                    out[y * width + mx] = argb[y * width + x];
                }
            }
        }
        return new DollImage(width, height, out);
    }

    /**
     * Share of pixels, among those covered in either image, that differ: coverage differs or a channel is off by
     * more than {@code tolerance}.
     */
    static double mismatch(DollImage a, DollImage b, int tolerance) {
        int union = 0, differ = 0;
        for (int i = 0; i < a.argb.length; i++) {
            int va = a.argb[i], vb = b.argb[i];
            boolean ca = (va >>> 24) > 0, cb = (vb >>> 24) > 0;
            if (!ca && !cb) continue;
            union++;
            if (ca != cb) {
                differ++;
                continue;
            }
            for (int shift = 0; shift <= 16; shift += 8) {
                if (Math.abs(((va >> shift) & 255) - ((vb >> shift) & 255)) > tolerance) {
                    differ++;
                    break;
                }
            }
        }
        return union == 0 ? 0 : differ / (double) union;
    }

    /** Same as {@link #mismatch} but only within rows [top, bottom). */
    static double mismatchRows(DollImage a, DollImage b, int top, int bottom, int tolerance) {
        int union = 0, differ = 0;
        for (int y = Math.max(0, top); y < Math.min(a.height, bottom); y++) {
            for (int x = 0; x < a.width; x++) {
                int i = y * a.width + x;
                int va = a.argb[i], vb = b.argb[i];
                boolean ca = (va >>> 24) > 0, cb = (vb >>> 24) > 0;
                if (!ca && !cb) continue;
                union++;
                if (ca != cb) {
                    differ++;
                    continue;
                }
                for (int shift = 0; shift <= 16; shift += 8) {
                    if (Math.abs(((va >> shift) & 255) - ((vb >> shift) & 255)) > tolerance) {
                        differ++;
                        break;
                    }
                }
            }
        }
        return union == 0 ? 0 : differ / (double) union;
    }

    /** Writes the frame (cropped to the doll plus a margin) for a human to look at. */
    void save(File file) {
        int[] box = bbox();
        int x0 = 0, y0 = 0, x1 = width - 1, y1 = height - 1;
        if (box != null) {
            x0 = Math.max(0, box[0] - 16);
            y0 = Math.max(0, box[1] - 16);
            x1 = Math.min(width - 1, box[2] + 16);
            y1 = Math.min(height - 1, box[3] + 16);
        }
        BufferedImage image = new BufferedImage(x1 - x0 + 1, y1 - y0 + 1, BufferedImage.TYPE_INT_ARGB);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                image.setRGB(x - x0, y - y0, argb[y * width + x]);
            }
        }
        try {
            file.getParentFile().mkdirs();
            ImageIO.write(image, "png", file);
        } catch (Exception e) {
            ModInfo.LOGGER.warn("[autotest] could not save " + file, e);
        }
    }
}
