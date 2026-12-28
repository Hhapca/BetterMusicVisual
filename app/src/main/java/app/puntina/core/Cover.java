package app.puntina.core;

/** The album cover, shrunk to about one pixel per character and levelled so dark covers still read. */
public final class Cover {
    public static final int SIZE = 88;

    final float[] r = new float[SIZE * SIZE];
    final float[] g = new float[SIZE * SIZE];
    final float[] b = new float[SIZE * SIZE];
    private Vinyl vinyl;

    /** @param px pixels as 0xRRGGBB, row by row. The centred square of a non-square picture is used. */
    public Cover(int[] px, int w, int h) {
        int side = Math.min(w, h), ox = (w - side) / 2, oy = (h - side) / 2;
        for (int y = 0; y < SIZE; y++) {
            int y0 = oy + y * side / SIZE, y1 = Math.max(y0 + 1, oy + (y + 1) * side / SIZE);
            for (int x = 0; x < SIZE; x++) {
                int x0 = ox + x * side / SIZE, x1 = Math.max(x0 + 1, ox + (x + 1) * side / SIZE);
                long sr = 0, sg = 0, sb = 0;
                for (int j = y0; j < y1; j++) {
                    for (int i = x0; i < x1; i++) {
                        int c = px[j * w + i];
                        sr += c >> 16 & 255;
                        sg += c >> 8 & 255;
                        sb += c & 255;
                    }
                }
                float n = (y1 - y0) * (x1 - x0) * 255f;
                int k = y * SIZE + x;
                r[k] = sr / n;
                g[k] = sg / n;
                b[k] = sb / n;
            }
        }
        vinyl = Vinyl.matching(r, g, b);
        level();
    }

    public Vinyl vinyl() {
        return vinyl;
    }

    /** Puts a record of a known colour in the sleeve. Call it before the cover is shown. */
    public Cover with(Vinyl vinyl) {
        if (vinyl != null) this.vinyl = vinyl;
        return this;
    }

    /** Stretches the brightness part of the way to the full range: enough to read, still the same picture. */
    private void level() {
        int[] hist = new int[256];
        for (int i = 0; i < r.length; i++) hist[(int) (Palette.luma(r[i], g[i], b[i]) * 255)]++;
        float lo = percentile(hist, 0.02f), hi = percentile(hist, 0.98f);
        if (hi - lo < 0.04f) return; // one flat colour: nothing to stretch
        lo *= 0.7f;
        hi += (1 - hi) * 0.35f;
        float k = 1 / (hi - lo);
        for (int i = 0; i < r.length; i++) {
            float l = Palette.luma(r[i], g[i], b[i]);
            float t = Palette.clamp((l - lo) * k, 0, 1);
            float gain = l < 0.004f ? 1 : t / l;
            r[i] = Math.min(1, r[i] * gain);
            g[i] = Math.min(1, g[i] * gain);
            b[i] = Math.min(1, b[i] * gain);
        }
    }

    private static float percentile(int[] hist, float p) {
        int total = 0;
        for (int n : hist) total += n;
        int want = (int) (total * p), seen = 0;
        for (int i = 0; i < 256; i++) {
            seen += hist[i];
            if (seen > want) return i / 255f;
        }
        return 1;
    }

    /** Reads the picture at u, v in -1..1, smoothly, into out[0..2]. */
    void sample(float u, float v, float[] out) {
        float x = Palette.clamp((u + 1) * 0.5f * SIZE - 0.5f, 0, SIZE - 1.001f);
        float y = Palette.clamp((v + 1) * 0.5f * SIZE - 0.5f, 0, SIZE - 1.001f);
        int x0 = (int) x, y0 = (int) y, k = y0 * SIZE + x0;
        float fx = x - x0, fy = y - y0;
        float a = (1 - fx) * (1 - fy), bb = fx * (1 - fy), c = (1 - fx) * fy, d = fx * fy;
        out[0] = r[k] * a + r[k + 1] * bb + r[k + SIZE] * c + r[k + SIZE + 1] * d;
        out[1] = g[k] * a + g[k + 1] * bb + g[k + SIZE] * c + g[k + SIZE + 1] * d;
        out[2] = b[k] * a + b[k + 1] * bb + b[k + SIZE] * c + b[k + SIZE + 1] * d;
    }

    /**
     * An original sleeve drawn from the song's title, for players that give no picture.
     * The same title always gets the same sleeve.
     */
    public static Cover generated(String seed) {
        int h = 17;
        String s = seed == null ? "" : seed;
        for (int i = 0; i < s.length(); i++) h = h * 31 + s.charAt(i);
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        float hue = s.isEmpty() ? 0.06f : (h & 0xffff) / 65536f;
        int sky = Palette.fromHsv(hue, 0.72f, 0.42f);
        int low = Palette.fromHsv(hue + 0.09f, 0.70f, 0.95f);
        int sun = Palette.fromHsv(hue + 0.13f, 0.30f, 1f);
        int sea = Palette.fromHsv(hue + 0.55f, 0.65f, 0.30f);
        int n = 176;
        float horizon = 0.60f, sx = 0.5f + ((h >>> 16 & 255) / 255f - 0.5f) * 0.3f, sr = 0.25f;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) {
            float v = (y + .5f) / n;
            for (int x = 0; x < n; x++) {
                float u = (x + .5f) / n;
                int c;
                if (v < horizon) {
                    c = Palette.mix(sky, low, (float) Math.pow(v / horizon, 1.6));
                    if (Math.hypot(u - sx, v - horizon + 0.05f) < sr) c = sun;
                } else {
                    float d = (v - horizon) / (1 - horizon);
                    c = Palette.scale(sea, 1.25f - 0.6f * d);
                    float half = sr * (0.95f - 0.55f * d);
                    if (Math.abs(u - sx) < half && ((int) (d * 9)) % 2 == 0) c = Palette.mix(sun, low, d);
                }
                px[y * n + x] = c;
            }
        }
        return new Cover(px, n, n);
    }
}
