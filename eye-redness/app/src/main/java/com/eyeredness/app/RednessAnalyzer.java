package com.eyeredness.app;

import android.graphics.Bitmap;

/**
 * Measures redness of the white of the eye (sclera) inside an oval region of a photo.
 *
 * Each pixel is converted to CIELAB. The a* channel runs from green (negative) to red
 * (positive): a clean white sclera sits near 0, a bloodshot one is clearly positive.
 * Dark pixels (iris, pupil, lashes, shadows) are left out so they do not dilute the result.
 */
public final class RednessAnalyzer {

    /** a* above which a pixel counts as a visibly red vessel / red patch. */
    static final float VESSEL_A_THRESHOLD = 12f;
    private static final int MAX_SAMPLES = 300_000;

    public static final class Result {
        public int score;            // 0..100
        public float meanA;          // mean a* of sclera pixels
        public float vesselPercent;  // % of sclera pixels that are red
        public float meanL;          // mean lightness of sclera pixels
        public float ignoredPercent; // % of oval left out as too dark
        public int samples;
        public String warning;       // null when the photo looks fine
        /** Overlay covering the oval's bounding box; draw at (maskLeft, maskTop) in image pixels. */
        public Bitmap mask;
        public int maskLeft, maskTop;

        public String category() {
            if (score < 25) return "Clear / normal";
            if (score < 50) return "Mild redness";
            if (score < 75) return "Moderate redness";
            return "Severe redness";
        }

        public int color() {
            if (score < 25) return 0xFF2E7D32;
            if (score < 50) return 0xFFF9A825;
            if (score < 75) return 0xFFEF6C00;
            return 0xFFC62828;
        }
    }

    private static final float[] LINEAR = new float[256];
    static {
        for (int i = 0; i < 256; i++) {
            double c = i / 255.0;
            LINEAR[i] = (float) (c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
        }
    }

    private static float f(float t) {
        return t > 0.008856f ? (float) Math.cbrt(t) : (7.787f * t + 16f / 116f);
    }

    /** Ellipse given in image pixel coordinates. Returns null when the oval misses the image. */
    public static Result analyze(Bitmap bmp, float cx, float cy, float rx, float ry) {
        int left = Math.max(0, (int) Math.floor(cx - rx));
        int top = Math.max(0, (int) Math.floor(cy - ry));
        int right = Math.min(bmp.getWidth(), (int) Math.ceil(cx + rx));
        int bottom = Math.min(bmp.getHeight(), (int) Math.ceil(cy + ry));
        int w = right - left, h = bottom - top;
        if (w < 4 || h < 4 || rx < 2 || ry < 2) return null;

        int[] px = new int[w * h];
        bmp.getPixels(px, 0, w, left, top, w, h);

        int step = 1;
        while ((long) (w / step) * (h / step) > MAX_SAMPLES) step++;

        int cap = (w / step + 1) * (h / step + 1);
        float[] Ls = new float[cap];
        float[] As = new float[cap];
        int[] idx = new int[cap];
        int n = 0;

        float irx2 = 1f / (rx * rx), iry2 = 1f / (ry * ry);
        for (int y = 0; y < h; y += step) {
            float dy = (top + y + 0.5f) - cy;
            for (int x = 0; x < w; x += step) {
                float dx = (left + x + 0.5f) - cx;
                if (dx * dx * irx2 + dy * dy * iry2 > 1f) continue;
                int c = px[y * w + x];
                float r = LINEAR[(c >> 16) & 0xFF];
                float g = LINEAR[(c >> 8) & 0xFF];
                float b = LINEAR[c & 0xFF];
                float X = (0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.95047f;
                float Y = (0.2126f * r + 0.7152f * g + 0.0722f * b);
                float Z = (0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.08883f;
                float fx = f(X), fy = f(Y);
                Ls[n] = 116f * fy - 16f;
                As[n] = 500f * (fx - fy);
                idx[n] = y * w + x;
                n++;
            }
        }
        if (n < 50) return null;

        // Lightness threshold: keep pixels at least half as bright as the brightest 10%.
        float[] sorted = new float[n];
        System.arraycopy(Ls, 0, sorted, 0, n);
        java.util.Arrays.sort(sorted);
        float p90 = sorted[(int) (n * 0.9f)];
        float lThr = Math.max(25f, 0.5f * p90);

        double sumA = 0, sumL = 0;
        int kept = 0, vessels = 0;
        int[] mask = new int[w * h];
        for (int i = 0; i < n; i++) {
            int color;
            if (Ls[i] < lThr) {
                color = 0x99000000;                 // ignored: too dark
            } else {
                kept++;
                sumA += As[i];
                sumL += Ls[i];
                if (As[i] > VESSEL_A_THRESHOLD) {
                    vessels++;
                    color = 0xD000E5FF;             // red vessel -> cyan highlight
                } else {
                    color = 0;
                }
            }
            if (color != 0) {
                int p = idx[i], py = p / w, pxx = p % w;
                for (int yy = py; yy < Math.min(h, py + step); yy++)
                    for (int xx = pxx; xx < Math.min(w, pxx + step); xx++)
                        mask[yy * w + xx] = color;
            }
        }

        Result res = new Result();
        res.samples = kept;
        res.ignoredPercent = 100f * (n - kept) / n;
        res.maskLeft = left;
        res.maskTop = top;
        res.mask = Bitmap.createBitmap(mask, w, h, Bitmap.Config.ARGB_8888);
        if (kept == 0) {
            res.warning = "The oval contains no bright (white) area. Place it on the white of the eye.";
            return res;
        }
        res.meanA = (float) (sumA / kept);
        res.meanL = (float) (sumL / kept);
        res.vesselPercent = 100f * vessels / kept;

        float aScore = clamp((res.meanA - 2f) / 16f);
        float vScore = clamp(res.vesselPercent / 30f);
        res.score = Math.round(100f * (0.6f * aScore + 0.4f * vScore));

        if (kept < 300) {
            res.warning = "Very few eye-white pixels were measured. Zoom in and make the oval larger.";
        } else if (res.ignoredPercent > 50f) {
            res.warning = "Over half the oval was dark (iris, lashes or shadow) and ignored. Keep the oval on the white of the eye only.";
        } else if (res.meanL < 45f) {
            res.warning = "The photo looks dim. Use daylight or flash for a reliable reading.";
        } else if (res.meanA > 20f && res.vesselPercent > 80f) {
            res.warning = "Almost everything in the oval is red. Check that it is not covering the eyelid or skin.";
        }
        return res;
    }

    private static float clamp(float v) {
        return v < 0f ? 0f : (v > 1f ? 1f : v);
    }

    private RednessAnalyzer() {}
}
