package app.puntina.core;

/**
 * The tonearm in three dimensions: ridged metal bearing, brass tube, black head with a red tip.
 * It is made of turned boxes and round rods. {@link #trace} says which colour, if any, a line of sight meets.
 * The record lies flat on y = 0, with radius 1 and its centre at the origin.
 */
final class Arm {
    /** The head is drawn much larger than a real one: it is what the picture is about. */
    private static final float HEAD = 1.75f;
    private static final float PIVOT_X = 1.22f, PIVOT_Y = 0.22f, PIVOT_Z = -0.66f;
    private static final float LENGTH = 1.08f;
    private static final int MISS = -1, BLACK = 0x0B0C0D;

    private enum Part { SHELL, CARTRIDGE, HOLDER, BEARING, BASE, TUBE, COLLAR, NEEDLE, LIFT, WEIGHT }

    private static final class Box {
        final Part part;
        final float[] middle;
        final float[][] axes;
        final float[] half;

        Box(Part part, float[] middle, float[][] axes, float... half) {
            this.part = part;
            this.middle = middle;
            this.axes = axes;
            this.half = half;
        }
    }

    private static final class Rod {
        final Part part;
        final float[] from, along;
        final float radius, square;

        Rod(Part part, float[] from, float[] to, float radius) {
            this.part = part;
            this.from = from;
            along = new float[] {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
            this.radius = radius;
            square = dot(along, along);
        }
    }

    private final Box[] boxes;
    private final Rod[] rods;
    /** Where the needle is, seen from above. */
    final float needleX, needleZ;

    // Working space, so that tracing makes no garbage.
    private final float[] o = new float[3], d = new float[3], q = new float[3], place = new float[3];

    /** @param angle direction of the arm seen from above, @param lift height of the needle over the record */
    Arm(float angle, float lift) {
        float dx = (float) Math.cos(angle), dz = (float) Math.sin(angle);
        needleX = PIVOT_X + dx * LENGTH;
        needleZ = PIVOT_Z + dz * LENGTH;
        float[] needle = {needleX, lift, needleZ};
        // The head is turned inwards a little, and leans forward.
        float in = 0.30f, c = (float) Math.cos(in), s = (float) Math.sin(in);
        float[] ahead = unit(dx * c + dz * s, -0.10f, dz * c - dx * s);
        float[] side = unit(-ahead[2], 0, ahead[0]);
        float[] up = cross(side, ahead);
        if (up[1] < 0) up = new float[] {-up[0], -up[1], -up[2]};
        float[][] head = {ahead, up, side}, flat = {{dx, 0, dz}, {0, 1, 0}, {-dz, 0, dx}};
        float[] pivot = {PIVOT_X, PIVOT_Y, PIVOT_Z}, back = at(needle, head, -0.36f, 0.125f, 0);
        float[] elbow = {PIVOT_X * 0.62f + back[0] * 0.38f, Math.max(PIVOT_Y, back[1]) + 0.13f, PIVOT_Z * 0.62f + back[2] * 0.38f};

        boxes = new Box[] {
            new Box(Part.SHELL, at(needle, head, -0.145f, 0.118f, 0), head, 0.165f * HEAD, 0.022f * HEAD, 0.075f * HEAD),
            new Box(Part.CARTRIDGE, at(needle, head, -0.075f, 0.070f, 0), head, 0.095f * HEAD, 0.034f * HEAD, 0.058f * HEAD),
            new Box(Part.HOLDER, at(needle, head, -0.030f, 0.024f, 0), head, 0.070f * HEAD, 0.022f * HEAD, 0.040f * HEAD),
            new Box(Part.BEARING, new float[] {PIVOT_X + 0.02f, PIVOT_Y + 0.03f, PIVOT_Z - 0.02f}, flat, 0.15f, 0.085f, 0.115f),
            new Box(Part.BASE, new float[] {PIVOT_X + 0.05f, PIVOT_Y - 0.14f, PIVOT_Z - 0.02f}, flat, 0.20f, 0.10f, 0.17f),
        };
        rods = new Rod[] {
            // The tube rises from the bearing, then comes down to the head.
            new Rod(Part.TUBE, pivot, elbow, 0.036f),
            new Rod(Part.TUBE, elbow, back, 0.036f),
            new Rod(Part.COLLAR, back, at(needle, head, -0.30f, 0.118f, 0), 0.045f * HEAD),
            new Rod(Part.NEEDLE, at(needle, head, 0.012f, 0.020f, 0), at(needle, head, 0.030f, -0.004f, 0), 0.008f * HEAD),
            new Rod(Part.LIFT, at(needle, head, -0.02f, 0.118f, 0.07f), at(needle, head, 0.05f, 0.150f, 0.15f), 0.010f * HEAD),
            new Rod(Part.WEIGHT, new float[] {PIVOT_X - dx * 0.17f, PIVOT_Y + 0.02f, PIVOT_Z - dz * 0.17f},
                    new float[] {PIVOT_X - dx * 0.34f, PIVOT_Y + 0.02f, PIVOT_Z - dz * 0.34f}, 0.095f),
        };
    }

    interface Reach {
        /** The arm goes no further than r from this point, or on a line between two such points. */
        void at(float x, float y, float z, float r);
    }

    /** Names points that together enclose the whole arm. */
    void reach(Reach to) {
        for (Rod r : rods) {
            to.at(r.from[0], r.from[1], r.from[2], r.radius);
            to.at(r.from[0] + r.along[0], r.from[1] + r.along[1], r.from[2] + r.along[2], r.radius);
        }
        for (Box b : boxes) {
            for (int corner = 0; corner < 8; corner++) {
                float[] p = b.middle.clone();
                for (int a = 0; a < 3; a++) for (int k = 0; k < 3; k++) p[k] += b.axes[a][k] * b.half[a] * ((corner >> a & 1) * 2 - 1);
                to.at(p[0], p[1], p[2], 0);
            }
        }
    }

    /** Direction of the arm that puts the needle at this distance from the centre of the record. */
    static float angleFor(float radius) {
        double far = Math.hypot(PIVOT_X, PIVOT_Z);
        double cos = (far * far + LENGTH * LENGTH - radius * radius) / (2 * far * LENGTH);
        return (float) (Math.atan2(-PIVOT_Z, -PIVOT_X) - Math.acos(Palette.clamp((float) cos, -1, 1)));
    }

    private static float[] at(float[] needle, float[][] axes, float ahead, float up, float side) {
        float[] p = new float[3];
        for (int k = 0; k < 3; k++) p[k] = needle[k] + (axes[0][k] * ahead + axes[1][k] * up + axes[2][k] * side) * HEAD;
        return p;
    }

    /** Colour of the nearest part on the way from o in direction d, or -1. */
    int trace(float ox, float oy, float oz, float dx, float dy, float dz) {
        o[0] = ox;
        o[1] = oy;
        o[2] = oz;
        d[0] = dx;
        d[1] = dy;
        d[2] = dz;
        float best = Float.MAX_VALUE;
        int colour = MISS;
        for (Rod r : rods) {
            for (int k = 0; k < 3; k++) q[k] = o[k] - r.from[k];
            float a = dot(d, d), b = dot(d, r.along), e = dot(d, q), f = dot(r.along, q);
            float s = Palette.clamp((a * f - b * e) / (a * r.square - b * b), 0, 1), t = (b * s - e) / a, sum = 0;
            for (int k = 0; k < 3; k++) {
                q[k] = (q[k] + d[k] * t - r.along[k] * s) / r.radius;
                sum += q[k] * q[k];
            }
            if (sum > 1 || t < 0) continue;
            float in = (float) Math.sqrt(1 - sum), size = (float) Math.sqrt(a);
            t -= in * r.radius / size;
            if (t >= best) continue;
            best = t;
            float light = 0;
            for (int k = 0; k < 3; k++) light += (q[k] - d[k] / size * in) * LAMP[k];
            colour = rodColour(r.part, Palette.clamp(light, 0, 1), s);
        }
        for (Box b : boxes) {
            for (int k = 0; k < 3; k++) q[k] = o[k] - b.middle[k];
            float near = -Float.MAX_VALUE, far = Float.MAX_VALUE;
            int face = 0;
            for (int k = 0; k < 3; k++) {
                float p = dot(q, b.axes[k]), v = dot(d, b.axes[k]);
                float in = (-b.half[k] * Math.signum(v) - p) / v, out = (b.half[k] * Math.signum(v) - p) / v;
                if (in > near) {
                    near = in;
                    face = k;
                }
                far = Math.min(far, out);
            }
            if (near > far || near < 0 || near >= best) continue;
            best = near;
            int atEdge = 0;
            for (int k = 0; k < 3; k++) {
                place[k] = (dot(q, b.axes[k]) + dot(d, b.axes[k]) * near) / b.half[k];
                if (Math.abs(place[k]) > 0.90f) atEdge++;
            }
            colour = boxColour(b.part, face, atEdge > 1);
        }
        return colour;
    }

    private static final float[] LAMP = {-0.45f, 0.75f, 0.35f};

    private static int metal(float light) {
        return Palette.mix(0x17181A, 0xD4D6D9, light);
    }

    private static int rodColour(Part part, float light, float s) {
        switch (part) {
            case TUBE: return Palette.mix(0x14120C, 0xB3A56F, light * light * 1.15f);
            case COLLAR: return metal(light * light * 1.1f);
            case NEEDLE: return 0xF4F1EA;
            case LIFT: return metal(light * 1.1f);
            default: return Math.abs(s - 0.5f) < 0.12f ? metal(light * 1.2f) : Palette.mix(BLACK, 0x8A8D91, light * light);
        }
    }

    private int boxColour(Part part, int face, boolean edge) {
        boolean top = face == 1;
        float light = top ? 0.62f : face == 0 ? 0.34f : 0.20f;
        switch (part) {
            case SHELL:
                if (top && !edge) {
                    float x = place[0], z = Math.abs(place[2]);
                    if (Math.hypot((x - 0.45) * 2.2, z - 0.55) < 0.17) return 0xC3C6CA; // screws
                    if (z < 0.16f && x > -0.75f && x < 0.1f) return Palette.mix(BLACK, 0x9A9DA1, 0.12f); // slot
                }
                return edge ? Palette.mix(BLACK, 0xC9CCD0, 0.80f) : Palette.mix(BLACK, 0x8F9296, light * 0.75f);
            case CARTRIDGE:
                if (!edge && Math.abs(place[1] - 0.15f) < 0.14f) return 0x8D9094;
                return Palette.mix(BLACK, 0x7D8084, edge ? 0.62f : light * 0.7f);
            case HOLDER:
                return Palette.mix(0x6D1108, 0xFF5232, edge ? 1 : 0.35f + light);
            case BEARING:
                if (top) return metal(Math.sin(place[0] * 17) > -0.1 ? 0.86f : 0.30f); // ridges
                return metal(edge ? 0.8f : light * 1.5f);
            default:
                return metal(edge ? 0.5f : light * 0.7f);
        }
    }

    // ---- vectors ---------------------------------------------------------------------------------

    static float dot(float[] a, float[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    static float[] unit(float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        return new float[] {x / l, y / l, z / l};
    }

    static float[] cross(float[] a, float[] b) {
        return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }
}
