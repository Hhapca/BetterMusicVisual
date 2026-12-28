package app.puntina.music;

import android.app.KeyguardManager;
import android.app.Notification;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import app.puntina.Prefs;
import app.puntina.core.Cover;
import app.puntina.ui.DeckActivity;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Follows the media sessions of every player on the phone, and puts the turntable
 * over the lock screen when the screen goes off while music plays.
 */
public final class MusicService extends NotificationListenerService {
    private static final String TAG = "BetterMusicVisual";
    /** Between two songs players stop for a moment: do not react to that. A real pause shows sooner. */
    private static final long GAP_GRACE_MS = 2500, PAUSE_GRACE_MS = 700;
    /** Title and picture often arrive one after the other. */
    private static final long COVER_GRACE_MS = 1500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<MediaController> controllers = new ArrayList<>();

    private MediaSessionManager sessions;
    private ComponentName self;
    private MediaController current;
    private boolean connected;
    private String songKey = "";
    private Object coverSource;
    private int coverJob;
    /** The person went back to the normal lock screen: leave them there until the screen goes off again. */
    private static boolean dismissed;

    public static void dismissUntilScreenOff() {
        dismissed = true;
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener onSessions = this::follow;

    private final MediaController.Callback onPlayer = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            refresh();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            refresh();
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    private final BroadcastReceiver onScreen = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            dismissed = false;
            refresh();
            if (Now.playing) show();
        }
    };

    private final Runnable settleStopped = () -> {
        Now.playing = false;
        Now.changed();
    };

    @Override
    public void onListenerConnected() {
        if (connected) return;
        self = new ComponentName(this, MusicService.class);
        sessions = getSystemService(MediaSessionManager.class);
        try {
            sessions.addOnActiveSessionsChangedListener(onSessions, self, main);
            connected = true;
            registerReceiver(onScreen, new IntentFilter(Intent.ACTION_SCREEN_OFF));
            follow(sessions.getActiveSessions(self));
        } catch (SecurityException e) {
            // Some phones connect the service a moment before the access is really there.
            Log.w(TAG, "No access to media sessions yet", e);
        }
    }

    @Override
    public void onListenerDisconnected() {
        disconnect();
        requestRebind(new ComponentName(this, MusicService.class));
    }

    @Override
    public void onDestroy() {
        disconnect();
        worker.shutdownNow();
        super.onDestroy();
    }

    private void disconnect() {
        if (!connected) return;
        connected = false;
        sessions.removeOnActiveSessionsChangedListener(onSessions);
        unregisterReceiver(onScreen);
        main.removeCallbacksAndMessages(null);
        for (MediaController c : controllers) c.unregisterCallback(onPlayer);
        controllers.clear();
        current = null;
        settleStopped.run();
    }

    private void follow(List<MediaController> active) {
        for (MediaController c : controllers) c.unregisterCallback(onPlayer);
        controllers.clear();
        if (active != null) controllers.addAll(active);
        for (MediaController c : controllers) c.registerCallback(onPlayer, main);
        refresh();
    }

    private void refresh() {
        MediaController pick = null;
        for (MediaController c : controllers) {
            if (isPlaying(c)) {
                pick = c;
                break;
            }
        }
        boolean playing = pick != null;
        if (pick == null && current != null) {
            // Nothing plays: stay with the player that was last heard, if it is still there.
            for (MediaController c : controllers) {
                if (c.getSessionToken().equals(current.getSessionToken())) pick = c;
            }
        }
        current = pick;
        if (pick != null) read(pick);

        main.removeCallbacks(settleStopped);
        if (playing) {
            boolean started = !Now.playing;
            Now.playing = true;
            Now.changed();
            if (started && isLockedOrDark()) show();
        } else if (Now.playing) {
            main.postDelayed(settleStopped, isPaused(current) ? PAUSE_GRACE_MS : GAP_GRACE_MS);
            Now.changed();
        }
    }

    private static boolean isPlaying(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        MediaMetadata m = c.getMetadata();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING && m != null && !title(m).isEmpty();
    }

    private static boolean isPaused(MediaController c) {
        PlaybackState s = c == null ? null : c.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PAUSED;
    }

    private static String title(MediaMetadata m) {
        return first(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
    }

    private static String first(MediaMetadata m, String... keys) {
        for (String k : keys) {
            CharSequence v = m.getText(k);
            if (v != null && v.toString().trim().length() > 0) return v.toString().trim();
        }
        return "";
    }

    private void read(MediaController c) {
        MediaMetadata m = c.getMetadata();
        PlaybackState s = c.getPlaybackState();
        if (m == null) return;
        String title = title(m);
        String artist = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        if (title.isEmpty()) return;
        Now.title = title;
        Now.artist = artist;
        if (s != null) {
            Now.setClock(m.getLong(MediaMetadata.METADATA_KEY_DURATION), s.getPosition(),
                    s.getLastPositionUpdateTime(), s.getPlaybackSpeed());
        }
        String key = c.getPackageName() + '\n' + title + '\n' + artist;
        if (!key.equals(songKey)) {
            songKey = key;
            coverSource = null;
            main.removeCallbacks(giveUpOnCover);
            main.postDelayed(giveUpOnCover, COVER_GRACE_MS);
        }
        findCover(c, m);
    }

    // ---- the cover ------------------------------------------------------------------------------

    private final Runnable giveUpOnCover = () -> {
        if (coverSource != null) return;
        final String seed = Now.title;
        load(null, () -> Cover.generated(seed));
    };

    private void findCover(MediaController c, MediaMetadata m) {
        for (String k : new String[] {MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            Bitmap b = m.getBitmap(k);
            if (b != null) {
                if (!sameSource(b)) load(b, () -> toCover(b));
                return;
            }
        }
        if (coverSource != null) return;
        for (String k : new String[] {MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI}) {
            String uri = m.getString(k);
            // Web addresses are left alone: this app has no internet access.
            if (uri != null && uri.startsWith("content:")) {
                load(uri, () -> {
                    try (InputStream in = getContentResolver().openInputStream(Uri.parse(uri))) {
                        return toCover(BitmapFactory.decodeStream(in));
                    }
                });
                return;
            }
        }
        Icon icon = notificationIcon(c);
        if (icon != null) {
            load(icon, () -> {
                Drawable d = icon.loadDrawable(this);
                Bitmap b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, 256, 256);
                d.draw(new Canvas(b));
                return toCover(b);
            });
        }
    }

    /** Players send the same picture again with every update: only a new one is worth the work. */
    private boolean sameSource(Bitmap b) {
        return coverSource == b || (coverSource instanceof Bitmap && b.sameAs((Bitmap) coverSource));
    }

    /** The picture on the player's own notification, for players that put it only there. */
    private Icon notificationIcon(MediaController c) {
        try {
            StatusBarNotification[] all = getActiveNotifications();
            if (all == null) return null;
            for (StatusBarNotification n : all) {
                if (!n.getPackageName().equals(c.getPackageName())) continue;
                MediaSession.Token token = n.getNotification().extras.getParcelable(Notification.EXTRA_MEDIA_SESSION);
                if (Objects.equals(token, c.getSessionToken())) return n.getNotification().getLargeIcon();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not read the player's notification", e);
        }
        return null;
    }

    @Override
    public void onNotificationPosted(StatusBarNotification n) {
        // Only of interest while a song still has no cover.
        if (coverSource == null && current != null && n.getPackageName().equals(current.getPackageName())) refresh();
    }

    private interface Maker {
        Cover make() throws Exception;
    }

    private void load(Object source, Maker maker) {
        coverSource = source;
        final int job = ++coverJob;
        worker.execute(() -> {
            Cover made = null;
            try {
                made = maker.make();
            } catch (Exception e) {
                Log.w(TAG, "Could not read the cover", e);
            }
            final Cover cover = made;
            main.post(() -> {
                if (job != coverJob) return; // a newer song is already on its way
                if (cover == null) {
                    coverSource = null;
                    main.postDelayed(giveUpOnCover, COVER_GRACE_MS);
                    return;
                }
                Now.cover = cover;
                Now.changed();
            });
        });
    }

    private static Cover toCover(Bitmap b) {
        if (b == null) return null;
        int w = b.getWidth(), h = b.getHeight();
        float k = Math.min(1, 264f / Math.min(w, h));
        // Pictures that live on the graphics chip have to be copied before their pixels can be read.
        Bitmap soft = b.getConfig() == Bitmap.Config.ARGB_8888 ? b : b.copy(Bitmap.Config.ARGB_8888, false);
        if (soft == null) return null;
        if (k < 1) soft = Bitmap.createScaledBitmap(soft, Math.round(w * k), Math.round(h * k), true);
        w = soft.getWidth();
        h = soft.getHeight();
        int[] px = new int[w * h];
        soft.getPixels(px, 0, w, 0, 0, w, h);
        return new Cover(px, w, h);
    }

    // ---- the lock screen ------------------------------------------------------------------------

    private boolean isLockedOrDark() {
        return !getSystemService(PowerManager.class).isInteractive()
                || getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    private void show() {
        if (dismissed || !Prefs.get(this, Prefs.ENABLED) || !Settings.canDrawOverlays(this)) return;
        try {
            startActivity(new Intent(this, DeckActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | Intent.FLAG_ACTIVITY_NO_USER_ACTION));
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not open the turntable", e);
        }
    }
}
