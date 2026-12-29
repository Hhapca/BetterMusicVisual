package app.puntina;

import android.content.Context;
import android.content.SharedPreferences;

/** The four switches on the setup screen, and where the popup was left. */
public final class Prefs {
    private Prefs() {
    }

    public static final String ENABLED = "enabled", KEEP_ON = "keep_on", REAL_SPEED = "real_speed", VIDEOS = "videos";

    /** Middle of the popup and its width, as shares of the screen. */
    private static final String X = "x", Y = "y", WIDTH = "width";

    public static float[] place(Context c) {
        SharedPreferences p = of(c);
        return new float[] {p.getFloat(X, 0.5f), p.getFloat(Y, 0.5f), p.getFloat(WIDTH, 0.9f)};
    }

    public static void setPlace(Context c, float x, float y, float width) {
        of(c).edit().putFloat(X, x).putFloat(Y, y).putFloat(WIDTH, width).apply();
    }

    public static void resetPlace(Context c) {
        of(c).edit().remove(X).remove(Y).remove(WIDTH).apply();
    }

    public static SharedPreferences of(Context c) {
        return c.getSharedPreferences("puntina", Context.MODE_PRIVATE);
    }

    public static boolean get(Context c, String key) {
        return of(c).getBoolean(key, key.equals(ENABLED));
    }
}
