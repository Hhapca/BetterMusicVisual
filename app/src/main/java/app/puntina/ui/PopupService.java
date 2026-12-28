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
import app.puntina.core.Presence;
import app.puntina.music.Now;

/**
 * Decides when the popup is on the lock screen. The lock screen itself is never replaced: the popup is a small
 * window on top of it, and Android lets only this kind of service put one there.
 */
public final class PopupService extends AccessibilityService implements Now.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    private static PopupService running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Popup popup;
    private final Presence presence = new Presence();
    private long movedSeen;

    /** Shows the popup for a moment over whatever is open. False if the service is switched off. */
    static boolean preview() {
        if (running == null) return false;
        running.presence.preview(SystemClock.elapsedRealtime());
        running.update();
        return true;
    }

    static void placeAgain() {
        if (running != null) running.popup.restore();
    }

    private final BroadcastReceiver onScreen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            presence.screenChanged(SystemClock.elapsedRealtime(), !Intent.ACTION_SCREEN_OFF.equals(intent.getAction()));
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
        presence.touchedBeside(SystemClock.elapsedRealtime());
        update();
    }

    /** Only the name of the app and the size of its window are looked at. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence from = event.getPackageName();
        if (from == null || !locked()) return;
        String app = from.toString();
        if (app.contains("systemui")) {
            presence.uncovered();
        } else if (event.isFullScreen() && !app.equals(getPackageName()) && !app.equals(Now.app)) {
            presence.covered(); // the player itself may refresh its window behind the lock screen
        } else {
            return;
        }
        update();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onNowChanged() {
        if (Now.movedAt != movedSeen) {
            movedSeen = Now.movedAt;
            presence.musicMoved(movedSeen);
        }
        popup.refresh(presence.previewing(SystemClock.elapsedRealtime()));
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

    private void update() {
        long now = SystemClock.elapsedRealtime();
        boolean awake = getSystemService(PowerManager.class).isInteractive();
        boolean call = getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL;
        switch (presence.state(now, Prefs.get(this, Prefs.ENABLED), Now.playing, locked(), awake, call)) {
            case SHOWN:
                popup.refresh(presence.previewing(now));
                popup.show(Now.playing && Prefs.get(this, Prefs.KEEP_ON));
                break;
            case ASIDE:
                popup.hide(true);
                break;
            case READY:
                popup.hide(false);
                break;
            default:
                popup.remove();
                break;
        }
        main.removeCallbacks(later);
        long next = presence.next(now);
        if (next >= 0) main.postDelayed(later, next + 10);
    }

    private final Runnable later = this::update;
}
