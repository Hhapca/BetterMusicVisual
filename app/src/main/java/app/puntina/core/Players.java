package app.puntina.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Tells players of music from players of video. */
public final class Players {
    /** Video apps whatever they say of themselves. YouTube Music is another app, and not among them. */
    private static final Set<String> VIDEO = new HashSet<>(Arrays.asList(
            "com.google.android.youtube", "com.google.android.apps.youtube.kids", "app.revanced.android.youtube"));

    /** These call themselves video apps, but many people play their music with them. */
    private static final Set<String> BOTH = new HashSet<>(Arrays.asList("org.videolan.vlc"));

    private Players() {
    }

    /** @param saysVideo the app is filed under video on this phone */
    public static boolean isVideo(String app, boolean saysVideo) {
        return VIDEO.contains(app) || saysVideo && !BOTH.contains(app);
    }
}
