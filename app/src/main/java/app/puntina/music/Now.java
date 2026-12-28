package app.puntina.music;

import android.os.SystemClock;
import app.puntina.core.Cover;
import java.util.ArrayList;
import java.util.List;

/** What is playing right now. Written by MusicService, read by the turntable. Main thread, except the volatile fields. */
public final class Now {
    private Now() {
    }

    public interface Listener {
        void onNowChanged();
    }

    public static String title = "", artist = "";
    /** Package of the player. */
    public static String app = "";
    /** When the song last changed, was paused, started or moved. On the clock of SystemClock.elapsedRealtime(). */
    public static long movedAt;
    public static volatile boolean playing;
    /** Null until something has played. */
    public static volatile Cover cover;

    private static volatile Clock clock = new Clock(0, 0, 0, 0);
    private static final List<Listener> listeners = new ArrayList<>();

    private static final class Clock {
        final long duration, position, at;
        final float speed;

        Clock(long duration, long position, long at, float speed) {
            this.duration = duration;
            this.position = position;
            this.at = at;
            this.speed = speed;
        }
    }

    /** @return true if the song is not where it would be by now: someone moved it */
    static boolean setClock(long duration, long position, long at, float speed) {
        Clock old = clock;
        clock = new Clock(duration, position, at, speed);
        if (old.at == 0 || at == 0 || old.duration != duration) return false;
        double expected = old.position + (at - old.at) * (double) old.speed;
        return Math.abs(position - expected) > 2500;
    }

    /** How far into the song, 0..1. Players that give no length (radio) stay near the start. */
    public static float progress() {
        Clock c = clock;
        if (c.duration <= 0) return 0.1f;
        double p = c.position;
        if (playing && c.at > 0) p += (SystemClock.elapsedRealtime() - c.at) * (double) c.speed;
        return (float) Math.max(0, Math.min(1, p / c.duration));
    }

    public static void listen(Listener l) {
        listeners.add(l);
    }

    public static void unlisten(Listener l) {
        listeners.remove(l);
    }

    static void changed() {
        for (Listener l : new ArrayList<>(listeners)) l.onNowChanged();
    }
}
