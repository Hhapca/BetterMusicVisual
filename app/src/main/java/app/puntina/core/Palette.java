package app.puntina.core;

/** Small colour helpers. Colours are 0xRRGGBB. */
public final class Palette {
    private Palette() {
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    public static int rgb(float r, float g, float b) {
        return ((int) (clamp(r, 0, 1) * 255 + .5f) << 16)
                | ((int) (clamp(g, 0, 1) * 255 + .5f) << 8)
                | (int) (clamp(b, 0, 1) * 255 + .5f);
    }

    /** Multiplies a colour by a factor, stopping at white. */
    public static int scale(int c, float k) {
        return rgb((c >> 16 & 255) / 255f * k, (c >> 8 & 255) / 255f * k, (c & 255) / 255f * k);
    }

    public static int mix(int a, int b, float t) {
        t = clamp(t, 0, 1);
        float s = 1 - t;
        return rgb(((a >> 16 & 255) * s + (b >> 16 & 255) * t) / 255f,
                ((a >> 8 & 255) * s + (b >> 8 & 255) * t) / 255f,
                ((a & 255) * s + (b & 255) * t) / 255f);
    }

    static float luma(float r, float g, float b) {
        return 0.299f * r + 0.587f * g + 0.114f * b;
    }

    static int fromHsv(float h, float s, float v) {
        float x = h * 6;
        int i = (int) Math.floor(x);
        float f = x - i, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        switch (((i % 6) + 6) % 6) {
            case 0: return rgb(v, t, p);
            case 1: return rgb(q, v, p);
            case 2: return rgb(p, v, t);
            case 3: return rgb(p, q, v);
            case 4: return rgb(t, p, v);
            default: return rgb(v, p, q);
        }
    }
}
