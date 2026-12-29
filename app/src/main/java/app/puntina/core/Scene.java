package app.puntina.core;

/**
 * The popup's picture as a grid of characters: a black turntable seen from the front, its whole
 * see-through record, the big head of the arm on it, and the sleeve leaning behind on the left. Below it
 * the picture fades to black, to leave a clear place for the title.
 * Plain Java, no Android in here, so the same picture can be made and tested on a computer.
 */
public final class Scene {
    /** Height of a character cell divided by its width. */
    public static final float ASPECT = 1.7f;
    /** Height of the popup divided by its width. */
    public static final float RATIO = 0.82f;
    /** Characters across the whole screen. A larger popup holds more of them, not larger ones. */
    public static final int ACROSS_SCREEN = 165;
    /** From empty to full, ordered by how much ink each character has in the bundled font. */
    private static final String RAMP = " .:~=+*znoX#H%8NW@";

    // The record lies flat, with radius 1 and its centre at the origin. The camera looks at it from the front,
    // a little from the right.
    private static final float EYE_X = 0.55f, EYE_Y = 1.75f, EYE_Z = 3.9f, ZOOM = 1.46f;
    private static final float FAR = (float) Math.sqrt(EYE_Y * EYE_Y + EYE_Z * EYE_Z), DOWN = EYE_Y / FAR, AHEAD = EYE_Z / FAR;
    /** Moves the picture so that the centre of the record falls here, in widths of the popup. */
    private static final float SHIFT_X = 0.520f - 0.5f + ZOOM * EYE_X / FAR, SHIFT_Y = 0.395f - RATIO / 2;
    /** From here down there is only black, for title and artist. */
    private static final float FADE_FROM = 0.625f, FADE_TO = 0.672f;

    // The base: a rounded slab, turned a little.
    private static final float TOP = -0.10f, BOTTOM = -0.36f, BASE_X = 0.09f, BASE_Z = -0.10f, HALF_X = 1.17f, HALF_Z = 0.98f, ROUND = 0.10f;
    private static final float TURN = 0.21f, TURN_COS = (float) Math.cos(TURN), TURN_SIN = (float) Math.sin(TURN);

    /** Corners of the sleeve in the picture, in widths of the popup: top left, top right, bottom right, bottom left. */
    private static final float[] SLEEVE = {0.030f, 0.080f, 0.395f, 0.026f, 0.432f, 0.385f, 0.050f, 0.455f};

    private static final float LABEL = 0.39f;

    public final int cols, rows;
    /** One entry per cell, row by row. Colours are 0xRRGGBB, glyphs are ASCII codes. */
    public final byte[] glyph;
    public final int[] ink, paper;

    // Two readings per cell, upper and lower half, because a cell is taller than it is wide.
    private final int n;
    private final int[] still;       // colour without the record's turning, arm not included
    private final float[] discX, discZ, wave; // place on the record; wave = where it is in the slow shimmer
    private final int[] arm;         // colour of the arm, or one of the two below
    private static final int CLEAR = -1, SHADOW = -2;
    private float armAt = Float.NaN, armLift = Float.NaN;

    /** What {@link #draw} changed. */
    public static final int NOTHING = 0, RECORD = 1, EVERYTHING = 2;
    /** The cells where the record shows: they change with every frame, all others only with the arm or the cover. */
    public final int[] turning;
    public int turningCount, firstRow, lastRow;
    private final float[] waveSin, waveCos;
    private float drawnAngle = Float.NaN;
    private boolean stale = true;
    private final float[] out = new float[3];

    /** The letter for each brightness, worked out once. */
    private static final byte[] LETTERS = new byte[1025];

    static {
        for (int i = 0; i < LETTERS.length; i++) {
            double level = Math.min(1, Math.pow(i / 1024.0, 0.62) * 1.08);
            LETTERS[i] = (byte) RAMP.charAt((int) Math.round(level * (RAMP.length() - 1)));
        }
    }

    private final float[] sleeveU, sleeveV; // place on the sleeve, NaN where it is not seen

    // What the record's colour touches is repainted when the song changes, never during a song.
    private static final byte FIXED = 0, GROOVES = 1, RUN_OUT = 2, RIM = 3, EDGE = 4, GLOW = 5;
    private final byte[] part;
    private final float[] side, gain, shine; // how much light from the left, how bright, how much sheen

    private Cover cover;

    public Scene(int cols) {
        this.cols = Math.max(20, cols);
        rows = (int) Math.ceil(this.cols * RATIO / ASPECT);
        n = this.cols * rows;
        glyph = new byte[n];
        ink = new int[n];
        paper = new int[n];
        still = new int[n * 2];
        discX = new float[n * 2];
        discZ = new float[n * 2];
        wave = new float[n * 2];
        arm = new int[n * 2];
        sleeveU = new float[n * 2];
        sleeveV = new float[n * 2];
        part = new byte[n * 2];
        side = new float[n * 2];
        gain = new float[n * 2];
        shine = new float[n * 2];
        turning = new int[n];
        waveSin = new float[n * 2];
        waveCos = new float[n * 2];
        for (int k = 0; k < n * 2; k++) {
            paintStill(k);
            if (Float.isNaN(wave[k])) continue;
            waveSin[k] = (float) Math.sin(wave[k]);
            waveCos[k] = (float) Math.cos(wave[k]);
        }
        setCover(Cover.generated(""));
    }

    public void setCover(Cover cover) {
        this.cover = cover;
        stale = true;
        for (int k = 0; k < n * 2; k++) {
            if (part[k] != FIXED) still[k] = vinylColour(k, cover.vinyl());
            if (Float.isNaN(sleeveU[k])) continue;
            float u = sleeveU[k], v = sleeveV[k];
            cover.sample(u, v, out);
            // Light falls from the left. The far edge of the cardboard catches a little of it.
            float light = u > 0.975f || v < -0.975f ? 1.1f : 0.86f - 0.16f * u - 0.10f * v;
            still[k] = Palette.rgb(out[0] * light + 0.01f, out[1] * light + 0.01f, out[2] * light + 0.01f);
        }
    }

    /** Makes the next {@link #draw} draw everything, for a new surface. */
    public void refresh() {
        stale = true;
    }

    private float x(int k) {
        return (k / 2 % cols + 0.5f) / cols;
    }

    private float y(int k) {
        return (k / 2 / cols + (k % 2 == 0 ? 0.25f : 0.75f)) * ASPECT / cols;
    }

    /** Direction, along one axis, of the line of sight through a reading. */
    private float sight(int k, int axis) {
        float up = (RATIO / 2 + SHIFT_Y - y(k)) / ZOOM;
        if (axis == 0) return (x(k) - 0.5f - SHIFT_X) / ZOOM;
        return axis == 1 ? AHEAD * up - DOWN : -AHEAD - DOWN * up;
    }

    // ---- what never moves ------------------------------------------------------------------------

    /** Distance to the outline of the base seen from above, negative inside. */
    private static float toBase(float x, float z) {
        float dx = x - BASE_X, dz = z - BASE_Z;
        float a = Math.abs(dx * TURN_COS + dz * TURN_SIN) - HALF_X + ROUND, b = Math.abs(dz * TURN_COS - dx * TURN_SIN) - HALF_Z + ROUND;
        if (a <= 0 || b <= 0) return Math.max(a, b) - ROUND;
        return (float) Math.sqrt(a * a + b * b) - ROUND;
    }

    private void paintStill(int k) {
        float dx = sight(k, 0), dy = sight(k, 1), dz = sight(k, 2);
        wave[k] = sleeveU[k] = Float.NaN;
        float far = -EYE_Y / dy, x = EYE_X + dx * far, z = EYE_Z + dz * far, q = (float) Math.sqrt(x * x + z * z);
        discX[k] = dy < 0 ? x : 99;
        discZ[k] = z;
        if (dy < 0 && q <= 1) {
            double turn = Math.atan2(z, x);
            wave[k] = (float) (turn * 3 + q * 8);
            if (q > LABEL) light(k, q, turn, x);
            return;
        }
        if (dy < 0) {
            // The edge of the record has some thickness, and glows.
            float low = (-0.022f - EYE_Y) / dy;
            if (Math.hypot(EYE_X + dx * low, EYE_Z + dz * low) < 1) {
                part[k] = EDGE;
                side[k] = 0.5f + x * 0.5f;
                return;
            }
            if (paintBase(k, dx, dy, dz)) return;
        }
        if (paintSleeve(k)) return;
        // The room: nearly black, with a table just light enough to stand on.
        float wall = 0.052f - 0.02f * y(k) / RATIO, grain = (noise(k, 3) - 0.5f) * 0.012f;
        still[k] = fade(k, Palette.rgb(wall + grain, wall + grain, wall + grain + 0.003f));
    }

    private int fade(int k, int c) {
        return Palette.mix(c, 0x0A0A0B, (y(k) - FADE_FROM) / (FADE_TO - FADE_FROM));
    }

    private boolean paintBase(int k, float dx, float dy, float dz) {
        float from = (TOP - EYE_Y) / dy, to = (BOTTOM - EYE_Y) / dy;
        float x = EYE_X + dx * from, z = EYE_Z + dz * from, edge = toBase(x, z);
        if (edge <= 0) {
            float r = (float) Math.sqrt(x * x + z * z), grain = (noise((int) Math.floor(x * 200), (int) Math.floor(z * 200)) - 0.5f) * 0.022f;
            float light = 0.118f - 0.022f * x + grain;
            int c = 0;
            if (r > 1.05f && r < 1.085f) c = 0x55585D;                                      // rim of the platter
            else if (r < 1.05f) c = 0x070707;                                                // shadow under the record
            else {
                part[k] = GLOW; // its colour falls on the base
                gain[k] = light;
                shine[k] = 0.36f * (float) Math.exp(-(r - 1.085f) * 8);
            }
            if (edge > -0.022f) {
                part[k] = FIXED;
                c = 0x8B8F94;
            }
            still[k] = fade(k, c);
            return true;
        }
        for (int step = 1; step <= 40; step++) {
            float t = from + (to - from) * step / 40, px = EYE_X + dx * t, pz = EYE_Z + dz * t;
            if (toBase(px, pz) > 0) continue;
            float faceRight = (toBase(px + 0.02f, pz) - toBase(px - 0.02f, pz)) / 0.04f, depth = step / 40f;
            float light = (0.085f - 0.050f * Palette.clamp(faceRight, 0, 1)) * (1.1f - 0.6f * depth);
            boolean corner = faceRight > 0.35f && faceRight < 0.93f;
            still[k] = fade(k, corner ? Palette.scale(0x6C7075, 1.15f - 0.5f * depth) : Palette.rgb(light, light, light + 0.004f));
            return true;
        }
        float x2 = EYE_X + dx * to, z2 = EYE_Z + dz * to, near = toBase(x2, z2);
        if (near < 0.30f && dy < 0) {
            float light = 0.040f * Palette.clamp(near / 0.30f, 0, 1);
            if (!paintSleeve(k)) still[k] = fade(k, Palette.rgb(light, light, light));
            return true;
        }
        return false;
    }

    private boolean paintSleeve(int k) {
        // Turns the leaning square back into a straight one.
        float[] p = SLEEVE;
        float x = x(k), y = y(k), u = 0.5f, v = 0.5f;
        if (x < 0.02f || x > 0.45f || y < 0.02f || y > 0.47f) return false; // nowhere near it
        for (int i = 0; i < 6; i++) {
            float ax = p[0] + (p[2] - p[0]) * u, ay = p[1] + (p[3] - p[1]) * u, bx = p[6] + (p[4] - p[6]) * u, by = p[7] + (p[5] - p[7]) * u;
            float ex = ax + (bx - ax) * v - x, ey = ay + (by - ay) * v - y;
            float ux = (p[2] - p[0]) * (1 - v) + (p[4] - p[6]) * v, uy = (p[3] - p[1]) * (1 - v) + (p[5] - p[7]) * v;
            float vx = bx - ax, vy = by - ay, det = ux * vy - uy * vx;
            u -= (ex * vy - ey * vx) / det;
            v -= (ey * ux - ex * uy) / det;
        }
        if (u < 0 || u > 1 || v < 0 || v > 1) return false;
        sleeveU[k] = u * 2 - 1;
        sleeveV[k] = v * 2 - 1;
        return true;
    }

    private static float noise(int a, int b) {
        double h = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return (float) (h - Math.floor(h));
    }

    /** How the light falls on the grooves: strong on the left, weak on the right, with two sheens. */
    private void light(int k, float q, double turn, float x) {
        float glint = (float) (0.55 + 0.45 * Math.sin(q * 171) * Math.sin(q * 47 + 1));
        float near = (float) Math.pow(Math.max(0, Math.cos(turn - 1.95)), 16);
        float far = (float) Math.pow(Math.max(0, Math.cos(turn + 1.10)), 10);
        float band = (float) (0.84 + 0.10 * Math.sin(q * 41) + 0.07 * Math.sin(q * 97 + 2) + 0.05 * Math.sin(q * 260));
        for (float gap : new float[] {0.53f, 0.625f, 0.70f, 0.79f, 0.885f}) if (Math.abs(q - gap) < 0.006f) band *= 0.55f;
        part[k] = q < 0.515f ? RUN_OUT : q > 0.972f ? RIM : GROOVES;
        side[k] = Palette.clamp((float) (0.50 - x * 0.50 + 0.08 * Math.sin(turn * 2 + 1)), 0, 1);
        gain[k] = band * (0.86f + 0.22f * side[k]) * (part[k] == RUN_OUT ? 0.60f : 1);
        shine[k] = (near * 0.46f + far * 0.24f) * glint * (part[k] == RUN_OUT ? 0.4f : 1);
    }

    private int vinylColour(int k, Vinyl v) {
        if (part[k] == EDGE) return Palette.mix(v.edgeLight, v.edgeDark, side[k]);
        if (part[k] == GLOW) return fade(k, Palette.mix(Palette.rgb(gain[k], gain[k], gain[k] + 0.006f), v.glow, shine[k]));
        int c = Palette.mix(Palette.mix(v.deep, v.middle, side[k] * 1.7f), v.light, side[k] * 1.5f - 0.55f);
        if (part[k] == RUN_OUT) c = Palette.mix(c, v.runOut, 0.62f);
        c = Palette.mix(Palette.scale(c, gain[k]), v.sheen, shine[k]);
        return part[k] == RIM ? Palette.mix(c, v.rim, 0.35f + 0.35f * side[k]) : c;
    }

    // ---- the arm ---------------------------------------------------------------------------------

    /** @return true if the arm has moved enough to see */
    private boolean placeArm(Deck deck) {
        float travel = deck.travel(), angle = REST + (FIRST + (LAST - FIRST) * deck.groove() - REST) * travel;
        // In between, the arm is raised.
        float lift = 0.10f * (float) Math.sin(Math.PI * travel);
        if (Math.abs(angle - armAt) < 0.004f && Math.abs(lift - armLift) < 0.002f) return false;
        armAt = angle;
        armLift = lift;
        Arm shape = new Arm(angle, lift);
        float sx = shape.needleX + 0.10f + lift, sz = shape.needleZ + 0.06f + lift;
        for (int k = 0; k < n * 2; k++) {
            float dx = (discX[k] - sx) * 0.62f, dz = discZ[k] - sz;
            arm[k] = dx * dx + dz * dz < 0.17f * 0.17f ? SHADOW : CLEAR;
        }
        // Lines of sight are only followed where the arm can be.
        float[] box = {1, 1, 0, 0};
        shape.reach((x, y, z, r) -> {
            float depth = (EYE_Y - y) * DOWN + (EYE_Z - z) * AHEAD, m = r * ZOOM / depth * 1.1f + 1.5f / cols;
            float px = 0.5f + SHIFT_X + ZOOM * (x - EYE_X) / depth;
            float py = RATIO / 2 + SHIFT_Y - ZOOM * ((y - EYE_Y) * AHEAD - (z - EYE_Z) * DOWN) / depth;
            box[0] = Math.min(box[0], px - m);
            box[1] = Math.min(box[1], py - m);
            box[2] = Math.max(box[2], px + m);
            box[3] = Math.max(box[3], py + m);
        });
        int c0 = Math.max(0, (int) (box[0] * cols)), c1 = Math.min(cols - 1, (int) (box[2] * cols));
        int r0 = Math.max(0, (int) (box[1] * cols / ASPECT)), r1 = Math.min(rows - 1, (int) (box[3] * cols / ASPECT));
        for (int r = r0; r <= r1; r++) {
            for (int k = (r * cols + c0) * 2; k <= (r * cols + c1) * 2 + 1; k++) {
                int c = shape.trace(EYE_X, EYE_Y, EYE_Z, sight(k, 0), sight(k, 1), sight(k, 2));
                if (c >= 0) arm[k] = c;
            }
        }
        return true;
    }

    private static final float FIRST = Arm.angleFor(0.84f), LAST = Arm.angleFor(0.46f), REST = Arm.angleFor(1.13f);

    // ---- each frame ------------------------------------------------------------------------------

    public int draw(Deck deck) {
        boolean everything = placeArm(deck) | stale;
        float a = deck.angle();
        if (!everything && a == drawnAngle) return NOTHING;
        stale = false;
        drawnAngle = a;
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
        float cos3 = (float) Math.cos(a * 3) * 0.06f, sin3 = (float) Math.sin(a * 3) * 0.06f;
        if (everything) {
            turningCount = 0;
            for (int i = 0; i < n; i++) {
                cell(i, cos, sin, cos3, sin3);
                if (turns(i * 2) || turns(i * 2 + 1)) turning[turningCount++] = i;
            }
            firstRow = turningCount == 0 ? 0 : turning[0] / cols;
            lastRow = turningCount == 0 ? 0 : turning[turningCount - 1] / cols;
            return EVERYTHING;
        }
        for (int t = 0; t < turningCount; t++) cell(turning[t], cos, sin, cos3, sin3);
        return RECORD;
    }

    private boolean turns(int k) {
        return arm[k] < 0 && !Float.isNaN(wave[k]);
    }

    private void cell(int i, float cos, float sin, float cos3, float sin3) {
        letter(i, colour(i * 2, cos, sin, cos3, sin3), colour(i * 2 + 1, cos, sin, cos3, sin3));
    }

    private int colour(int k, float cos, float sin, float cos3, float sin3) {
        if (arm[k] >= 0) return arm[k];
        int c = still[k];
        if (turns(k)) {
            float x = discX[k], z = discZ[k];
            // A slow shimmer that turns with the record: 1 + 0.06 sin(wave - 3 angle)
            if (x * x + z * z > LABEL * LABEL) c = Palette.scale(c, 1 + waveSin[k] * cos3 - waveCos[k] * sin3);
            else c = label((float) Math.sqrt(x * x + z * z) / LABEL, (x * cos + z * sin) / LABEL, (z * cos - x * sin) / LABEL);
        }
        return arm[k] == SHADOW ? Palette.scale(c, 0.5f) : c;
    }

    /** The cover, a thin black ring, and a glow where the vinyl shows at the paper's edge. */
    private int label(float q, float u, float v) {
        if (q > 0.975f) return cover.vinyl().labelEdge;
        if (q > 0.915f && q < 0.95f) return 0x111010;
        if (q < 0.055f) return q < 0.035f ? 0xE8E6E2 : 0x77736E;
        cover.sample(u, v, out);
        return Palette.rgb(out[0] * 0.94f, out[1] * 0.94f, out[2] * 0.94f);
    }

    /** Brightness picks the letter. The paper keeps most of the colour, so the whole reads like a photograph. */
    private void letter(int i, int above, int below) {
        int r = (above >> 16 & 255) + (below >> 16 & 255) + 1 >> 1, g = (above >> 8 & 255) + (below >> 8 & 255) + 1 >> 1;
        int b = (above & 255) + (below & 255) + 1 >> 1;
        glyph[i] = LETTERS[(r * 299 + g * 587 + b * 114) * 1024 / 255000];
        ink[i] = Math.min(255, (r * 397 >> 8) + 10) << 16 | Math.min(255, (g * 397 >> 8) + 9) << 8 | Math.min(255, (b * 397 >> 8) + 8);
        paper[i] = (r * 154 >> 8) << 16 | (g * 154 >> 8) << 8 | b * 154 >> 8;
    }
}
