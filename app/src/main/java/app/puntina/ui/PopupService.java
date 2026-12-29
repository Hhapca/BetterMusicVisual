package app.puntina.ui;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.hardware.camera2.CameraManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import app.puntina.Prefs;
import app.puntina.core.Presence;
import app.puntina.music.Now;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides when the popup is on the lock screen. The lock screen itself is never replaced: the popup is a small
 * window on top of it, and Android lets only this kind of service put one there.
 */
public final class PopupService extends AccessibilityService implements Now.Listener,
        SharedPreferences.OnSharedPreferenceChangeListener {
    /** Quiet unless asked with: adb shell setprop log.tag.BetterMusicVisual DEBUG */
    private static final String TAG = "BetterMusicVisual";

    private static PopupService running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Popup popup;
    private final Presence presence = new Presence();
    private long movedSeen;
    private Presence.State last;
    private Object onCall; // AudioManager.OnModeChangedListener, from Android 12

    private static final long CAMERA_REST_MS = 1000;
    private final Set<String> camerasInUse = new HashSet<>();
    private final Map<String, Boolean> withIcon = new HashMap<>();
    private String cameraApp, ringingApp;
    private boolean alarmRings;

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
        popup = new Popup(this, this::touchedBeside, this::tapped);
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        screen.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(onScreen, screen);
        Prefs.of(this).registerOnSharedPreferenceChangeListener(this);
        Now.listen(this);
        if (Build.VERSION.SDK_INT >= 31) {
            AudioManager.OnModeChangedListener listener = this::callChanged;
            onCall = listener;
            getSystemService(AudioManager.class).addOnModeChangedListener(getMainExecutor(), listener);
        }
        getSystemService(CameraManager.class).registerAvailabilityCallback(onCamera, main);
        getSystemService(AudioManager.class).registerAudioPlaybackCallback(onSounds, main);
        running = this;
        update();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (running == this) {
            running = null;
            main.removeCallbacksAndMessages(null);
            Now.unlisten(this);
            if (Build.VERSION.SDK_INT >= 31) {
                getSystemService(AudioManager.class).removeOnModeChangedListener((AudioManager.OnModeChangedListener) onCall);
            }
            Prefs.of(this).unregisterOnSharedPreferenceChangeListener(this);
            unregisterReceiver(onScreen);
            getSystemService(CameraManager.class).unregisterAvailabilityCallback(onCamera);
            getSystemService(AudioManager.class).unregisterAudioPlaybackCallback(onSounds);
            popup.remove();
        }
        return super.onUnbind(intent);
    }

    private void callChanged(int mode) {
        debug("call mode " + mode);
        ringingChanged();
    }

    /** Which kinds of sound are playing on the phone. The app only looks for an alarm. */
    private final AudioManager.AudioPlaybackCallback onSounds = new AudioManager.AudioPlaybackCallback() {
        @Override
        public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> sounds) {
            boolean alarm = false;
            for (AudioPlaybackConfiguration sound : sounds) {
                alarm |= sound.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM;
            }
            if (alarm == alarmRings) return;
            alarmRings = alarm;
            debug(alarm ? "alarm rings" : "alarm is over");
            ringingChanged();
        }
    };

    private boolean ringing() {
        return alarmRings || getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL;
    }

    private void ringingChanged() {
        if (!ringing()) {
            presence.rangOut(SystemClock.elapsedRealtime(), ringingApp);
            ringingApp = null;
        }
        update();
    }

    private void touchedBeside() {
        debug("touched beside");
        presence.touchedBeside(SystemClock.elapsedRealtime());
        update();
    }

    private void tapped() {
        presence.tapped(SystemClock.elapsedRealtime());
        update();
    }

    /** Only the name of the app is looked at. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence from = event.getPackageName();
        if (from == null) return;
        String app = from.toString();
        // The player may refresh its own window behind the lock screen.
        if (app.equals(getPackageName()) || app.equals(Now.app) || !hasIcon(app)) return;
        boolean locked = locked();
        presence.opened(SystemClock.elapsedRealtime(), app, locked, !camerasInUse.isEmpty());
        if (!locked) return;
        debug("window of " + app + ", in front: " + presence.covering());
        if (ringing()) ringingApp = presence.covering();
        if (!camerasInUse.isEmpty()) cameraApp = presence.covering();
        update();
    }

    /** Parts of the system, such as the fingerprint light, open windows on the lock screen too. Real apps have an icon. */
    private boolean hasIcon(String app) {
        Boolean known = withIcon.get(app);
        if (known == null) {
            known = getPackageManager().getLaunchIntentForPackage(app) != null;
            withIcon.put(app, known);
        }
        return known;
    }

    /** Tells when the camera app is done. It says only that a camera is free or in use. */
    private final CameraManager.AvailabilityCallback onCamera = new CameraManager.AvailabilityCallback() {
        @Override
        public void onCameraUnavailable(String id) {
            camerasInUse.add(id);
            cameraApp = presence.covering();
        }

        @Override
        public void onCameraAvailable(String id) {
            if (camerasInUse.remove(id) && camerasInUse.isEmpty()) main.postDelayed(PopupService.this::cameraClosed, CAMERA_REST_MS);
        }
    };

    private void cameraClosed() {
        if (!camerasInUse.isEmpty()) return; // only turned from front to back
        debug("camera closed");
        presence.uncovered(SystemClock.elapsedRealtime(), cameraApp);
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
        Presence.State state = presence.state(now, Prefs.get(this, Prefs.ENABLED), Now.playing, locked(), awake, ringing());
        if (state != last) debug(last + " -> " + state);
        last = state;
        switch (state) {
            case SHOWN:
                if (!popup.isShown()) popup.refresh(presence.previewing(now));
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

    private static void debug(String what) {
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, what);
    }
}
