package app.puntina.core;

/**
 * The colour of the see-through record. It is chosen once for each cover, so that the two belong together:
 * a second colour of the cover if it has one, else the opposite of its only colour. Covers in black and
 * white get amber.
 */
public final class Vinyl {
    private static final int BINS = 36;
    private static final float AMBER = 23f / 360;

    // Shades for the different places on the record, from the shadow side to the light.
    final int deep, middle, light, runOut, sheen, rim, edgeLight, edgeDark, glow, labelEdge;
    /** Light version of the colour, for text on black. */
    public final int text;
    final float hue;

    Vinyl(float hue, float sat) {
        this.hue = hue = avoidOlive(hue - (float) Math.floor(hue));
        // Blue and violet shine more than other hues at the same brightness: hold them back.
        float cool = Math.max(0, 1 - Math.abs(hue * 360 - 240) / 60);
        sat *= 1 - 0.14f * cool;
        // Shadows lean towards blue, lights away from it, as in the real thing.
        float lean = (hue < 60f / 360 || hue > 240f / 360 ? -1 : 1) / 360f;
        deep = tone(hue + lean * 11, sat * 1.05f, 0.095f);
        runOut = tone(hue + lean * 17, sat * 1.05f, 0.085f);
        middle = tone(hue + lean * 8, sat * 1.02f, 0.22f);
        light = tone(hue - lean * 8, sat * 0.98f, 0.42f - 0.07f * cool);
        glow = tone(hue, sat, 0.38f - 0.05f * cool);
        rim = tone(hue, sat, 0.46f - 0.06f * cool);
        edgeLight = tone(hue - lean * 3, sat * 0.95f, 0.55f);
        edgeDark = tone(hue + lean * 3, sat, 0.30f);
        labelEdge = tone(hue + lean * 11, sat, 0.33f);
        sheen = tone(hue - lean * 9, sat * 0.45f, 0.86f);
        text = tone(hue, sat * 0.55f, 0.72f);
    }

    static Vinyl amber() {
        return new Vinyl(AMBER, 0.85f);
    }

    /** Dark greenish yellows look like mud: use the gold or the green beside them. */
    private static float avoidOlive(float hue) {
        float deg = hue * 360;
        return deg > 46 && deg < 92 ? (deg < 68 ? 44 : 100) / 360f : hue;
    }

    /** A colour of this hue that looks as bright as asked, whatever the hue. */
    private static int tone(float hue, float sat, float bright) {
        int c = Palette.fromHsv(hue, Palette.clamp(sat, 0, 0.95f), 1);
        float l = Palette.luma((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f);
        return bright <= l ? Palette.scale(c, bright / l) : Palette.mix(c, 0xFFFFFF, (bright - l) / (1 - l));
    }

    /** Looks at the cover's pixels, each channel 0..1. */
    static Vinyl matching(float[] r, float[] g, float[] b) {
        float[] weight = new float[BINS], sat = new float[BINS];
        double[] x = new double[BINS], y = new double[BINS];
        int[] count = new int[BINS];
        float total = 0;
        int coloured = 0;
        for (int i = 0; i < r.length; i++) {
            float max = Math.max(r[i], Math.max(g[i], b[i])), min = Math.min(r[i], Math.min(g[i], b[i])), d = max - min;
            float s = max == 0 ? 0 : d / max;
            if (s < 0.25f || max < 0.18f) continue; // greys and near blacks have no say
            float h = max == r[i] ? (g[i] - b[i]) / d : max == g[i] ? (b[i] - r[i]) / d + 2 : (r[i] - g[i]) / d + 4;
            h = (h / 6 + 1) % 1;
            float w = s * s * max; // vivid colours count more than skin and sand
            int bin = Math.min(BINS - 1, (int) (h * BINS));
            weight[bin] += w;
            sat[bin] += w * s;
            x[bin] += w * Math.cos(h * 2 * Math.PI);
            y[bin] += w * Math.sin(h * 2 * Math.PI);
            count[bin]++;
            total += w;
            coloured++;
        }
        if (coloured < r.length * 0.015f) return amber();

        int first = strongest(weight, -1);
        // Mostly black, white or grey with one touch of colour: that touch is the colour.
        if (coloured < r.length * 0.20f) return from(first, weight, sat, x, y, 0);
        int second = strongest(weight, first);
        boolean clear = second >= 0 && around(weight, second) > total * 0.07f && around(count, second) > r.length * 0.02f;
        return clear ? from(second, weight, sat, x, y, 0) : from(first, weight, sat, x, y, 0.5f);
    }

    /** The strongest hue, or the strongest one at least 80 degrees away from another. */
    private static int strongest(float[] weight, int from) {
        int best = -1;
        float most = 0;
        for (int i = 0; i < BINS; i++) {
            if (from >= 0) {
                int apart = Math.abs(i - from);
                if (Math.min(apart, BINS - apart) < 8) continue;
            }
            float w = around(weight, i);
            if (w > most) {
                most = w;
                best = i;
            }
        }
        return best;
    }

    private static float around(float[] a, int i) {
        return a[(i + BINS - 1) % BINS] + a[i] + a[(i + 1) % BINS];
    }

    private static int around(int[] a, int i) {
        return a[(i + BINS - 1) % BINS] + a[i] + a[(i + 1) % BINS];
    }

    private static Vinyl from(int bin, float[] weight, float[] sat, double[] x, double[] y, float turn) {
        double sx = 0, sy = 0;
        float w = 0, s = 0;
        for (int k = -1; k <= 1; k++) {
            int i = (bin + k + BINS) % BINS;
            sx += x[i];
            sy += y[i];
            w += weight[i];
            s += sat[i];
        }
        float hue = (float) (Math.atan2(sy, sx) / (2 * Math.PI)) + turn;
        return new Vinyl(hue, Palette.clamp(s / w * 1.15f, 0.68f, 0.88f));
    }

    // ---- records whose real colour is known ------------------------------------------------------

    /**
     * Pressings with a colour of their own. There is no complete list anywhere that could be used without
     * internet access, so this one is kept by hand: artist, album, hue in degrees, saturation.
     * Names are compared without spaces, signs and capitals, with $ read as s.
     */
    private static final Object[][] PRESSINGS = {
        {"asaprocky", "longliveasap", 23f, 0.88f}, // orange, see-through
    };

    /** The real colour of this album's record, or null if it is not in the list. */
    public static Vinyl pressing(String artist, String album) {
        String a = plain(artist), b = plain(album);
        if (a.isEmpty() || b.isEmpty()) return null;
        for (Object[] p : PRESSINGS) {
            if (a.contains((String) p[0]) && b.startsWith((String) p[1])) return new Vinyl((float) p[2] / 360, (float) p[3]);
        }
        return null;
    }

    private static String plain(String s) {
        return s == null ? "" : s.toLowerCase(java.util.Locale.ROOT).replace('$', 's').replaceAll("[^\\p{L}\\p{N}]", "");
    }
}
