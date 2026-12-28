package app.puntina.ui;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import app.puntina.Prefs;
import app.puntina.music.Now;

/**
 * Decides when the popup is on the lock screen. The lock screen itself is never replaced: the popup is a small
 * window on top of it, and Android lets only this kind of service put one there.
 */
public final class PopupService extends AccessibilityService implements Now.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    /** After a touch beside the popup: time for a PIN, a swipe, a look at the notifications. */
    private static final long ASIDE_MS = 6000;
    /** The tap that wakes the phone is not meant for the lock screen. */
    private static final long WAKE_TAP_MS = 700;
    /** Time to see the arm go back to its rest when the music stops. */
    private static final long GOODBYE_MS = 2200;
    private static final long PREVIEW_MS = 30000;

    private static PopupService running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Popup popup;
    private long awakeSince, asideUntil, stoppedAt, previewUntil;
    /** Something else is on top of the lock screen: the camera, a call, an alarm. */
    private boolean covered;

    /** Shows the popup for a moment over whatever is open. False if the service is switched off. */
    static boolean preview() {
        if (running == null) return false;
        running.previewUntil = SystemClock.elapsedRealtime() + PREVIEW_MS;
        running.update();
        return true;
    }

    static void placeAgain() {
        if (running != null) running.popup.restore();
    }

    private final BroadcastReceiver onScreen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            covered = false;
            asideUntil = previewUntil = 0;
            awakeSince = SystemClock.elapsedRealtime();
            update();
        }
    };

    @Override
    protected void onServiceConnected() {
        popup = new Popup(this, this::touchedBeside);
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        screen.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(onScreen, screen);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(this);
        Now.listen(this);
        running = this;
        update();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (running == this) {
            running = null;
            main.removeCallbacksAndMessages(null);
            Now.unlisten(this);
            Prefs.of(this).unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(onScreen);
            popup.remove();
        }
        return super.onUnbind(intent);
    }

    private void touchedBeside() {
        long now = SystemClock.elapsedRealtime();
        if (now - awakeSince < WAKE_TAP_MS) return;
        asideUntil = now + ASIDE_MS;
        previewUntil = 0;
        update();
    }

    /** Only the name of the app and the size of its window are looked at. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence from = event.getPackageName();
        if (from == null || !locked()) return;
        String app = from.toString();
        if (app.equals(getPackageName()) || app.contains("systemui") || !event.isFullScreen()) return;
        covered = true;
        update();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onNowChanged() {
        stoppedAt = Now.playing ? 0 : stoppedAt == 0 ? SystemClock.elapsedRealtime() : stoppedAt;
        popup.refresh(previewing());
        update();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        update();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (popup != null) popup.restore();
    }

    private boolean locked() {
        return getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private boolean previewing() {
        return SystemClock.elapsedRealtime() < previewUntil;
    }

    private void update() {
        long now = SystemClock.elapsedRealtime();
        boolean awake = getSystemService(PowerManager.class).isInteractive(), locked = locked();
        boolean leaving = stoppedAt > 0 && now - stoppedAt < GOODBYE_MS && popup.isShown();
        boolean music = Prefs.get(this, Prefs.ENABLED) && (Now.playing || leaving);
        boolean call = getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL;

        if (previewing() && awake) {
            popup.refresh(true);
            popup.show(false);
        } else if (music && locked && awake && !covered && !call && now >= asideUntil) {
            popup.refresh(false);
            popup.show(Now.playing && Prefs.get(this, Prefs.KEEP_ON));
        } else if (music && (locked || !awake)) {
            popup.hide(awake && !covered && !call); // stays ready, out of sight
        } else {
            popup.remove();
        }

        main.removeCallbacks(later);
        long next = Long.MAX_VALUE;
        if (asideUntil > now) next = asideUntil - now;
        if (previewUntil > now) next = Math.min(next, previewUntil - now);
        if (leaving) next = Math.min(next, stoppedAt + GOODBYE_MS - now);
        if (next != Long.MAX_VALUE) main.postDelayed(later, next + 20);
    }

    private final Runnable later = this::update;
}
