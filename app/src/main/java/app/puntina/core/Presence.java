package app.puntina.core;

/**
 * Decides when the popup is seen, from what happens around it. Plain Java with the time passed in, so that
 * every case can be tested without a phone. Times are in milliseconds.
 */
public final class Presence {
    public enum State {
        /** No window at all. */
        GONE,
        /** Ready to appear at once, for example while the screen is off. */
        READY,
        /** Out of sight because the lock screen is in use, listening for the next touch. */
        ASIDE,
        SHOWN
    }

    /** The tap that wakes the phone is not meant for the lock screen. */
    static final long WAKE_TAP = 700;
    /** A touch beside the popup may be a PIN or a swipe, but also a music button: wait this long to find out. */
    static final long DOUBT = 450, DOUBT_AFTER_MUSIC = 1500;
    /** How long after the last touch the popup comes back. */
    static final long REST = 6000;
    /** This long after a touch beside the popup, a tap on the popup itself means that it is in the way. */
    static final long BUSY = 60000;
    /** Music that moves this soon after a touch was moved by that touch. */
    static final long ANSWER = 3000;
    /** Someone who pressed one music button often presses more. */
    static final long MORE_BUTTONS = 8000;
    static final long PREVIEW = 30000;
    /** After the screen or the app in front has changed, the app under the lock screen may stir as well. */
    static final long SETTLING = 5000;
    /** The phone app may still show "call ended" for a while: that is no reason to stay away. */
    static final long FAREWELL = 30000;

    private static final long NEVER = Long.MIN_VALUE / 2;

    private long wokeAt = NEVER, touchedAt = NEVER, asideFrom = NEVER, asideUntil = NEVER, musicButtonAt = NEVER, previewUntil = NEVER, changedAt = NEVER, busyAt = NEVER;
    private String beneath; // the app that was open when the phone was locked
    private String rang; // the app of the last call or alarm
    private long rangUntil = NEVER;
    private String covering; // the app that is in front of the lock screen
    private boolean seen;

    /** The screen went on or off, or the phone was unlocked. */
    public void screenChanged(long now, boolean on) {
        wokeAt = changedAt = now;
        touchedAt = asideFrom = asideUntil = musicButtonAt = previewUntil = busyAt = NEVER;
        if (on) return; // what has opened since the screen went off, such as a camera started by a key, is still there
        covering = null;
        seen = false;
    }

    public void touchedBeside(long now) {
        previewUntil = NEVER;
        if (now - wokeAt < WAKE_TAP) return;
        touchedAt = busyAt = now;
        if (now >= asideUntil) asideFrom = now + (now - musicButtonAt < MORE_BUTTONS ? DOUBT_AFTER_MUSIC : DOUBT);
        asideUntil = now + REST;
    }

    /**
     * A tap on the popup, without moving it. The PIN page cannot be told from the rest of the lock screen, so the
     * popup can come back over its keys while someone thinks: the first tap on it then makes room.
     */
    public void tapped(long now) {
        if (now - busyAt > BUSY) return;
        busyAt = asideFrom = now;
        asideUntil = now + REST;
    }

    /** The song changed, or it was paused, started or moved. */
    public void musicMoved(long now) {
        if (now - touchedAt > ANSWER) return;
        // The touch was on a music button of the lock screen, so the lock screen is what is in front.
        musicButtonAt = now;
        touchedAt = asideFrom = asideUntil = busyAt = NEVER;
        covering = null;
    }

    /**
     * An app has opened a window.
     * @param camera true while a camera is in use
     */
    public void opened(long now, String app, boolean locked, boolean camera) {
        if (!locked) beneath = app;
        else if (app.equals(rang) && now < rangUntil && !camera) return;
        else if (!app.equals(beneath) || camera || now - changedAt > SETTLING) covering = app;
    }

    /** That app is known to be done. If another one has come in front since, nothing changes. */
    public void uncovered(long now, String app) {
        if (app == null || !app.equals(covering)) return;
        covering = null;
        changedAt = now;
    }

    /** The call or the alarm of that app is over. */
    public void rangOut(long now, String app) {
        uncovered(now, app);
        rang = app;
        rangUntil = now + FAREWELL;
    }

    public String covering() {
        return covering;
    }

    public void preview(long now) {
        previewUntil = now + PREVIEW;
    }

    public boolean previewing(long now) {
        return now < previewUntil;
    }

    /** @param ringing true during a call, and while the phone or an alarm rings */
    public State state(long now, boolean enabled, boolean playing, boolean locked, boolean awake, boolean ringing) {
        if (awake && previewing(now)) return State.SHOWN;
        // Once seen it stays while the music is paused, until the screen goes off.
        if (!enabled || !(playing || seen && locked) || awake && !locked) {
            if (!locked) seen = false;
            return State.GONE;
        }
        if (!awake || covering != null || ringing) return State.READY;
        if (now >= asideFrom && now < asideUntil) return State.ASIDE;
        seen = true;
        return State.SHOWN;
    }

    /** Milliseconds until the state can change by itself, or -1. */
    public long next(long now) {
        long next = Long.MAX_VALUE;
        for (long t : new long[] {asideFrom, asideUntil, previewUntil}) if (t > now) next = Math.min(next, t - now);
        return next == Long.MAX_VALUE ? -1 : next;
    }
}
