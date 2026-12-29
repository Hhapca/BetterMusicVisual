package app.puntina.music;

import android.app.Notification;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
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
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import app.puntina.Prefs;
import app.puntina.core.Cover;
import app.puntina.core.Players;
import app.puntina.core.Vinyl;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Follows the media sessions of every player on the phone and keeps {@link Now} up to date.
 */
public final class MusicService extends NotificationListenerService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String TAG = "BetterMusicVisual";
    /** Between two songs players stop for a moment: do not react to that. A real pause shows sooner. */
    private static final long GAP_GRACE_MS = 2500, PAUSE_GRACE_MS = 700;
    /** Title and picture often arrive one after the other. */
    private static final long COVER_GRACE_MS = 1500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<Player> players = new ArrayList<>();

    private MediaSessionManager sessions;
    private ComponentName self;
    private Player current;
    private MediaMetadata lastSong;
    private boolean connected;
    private String songKey = "", album = "";
    private int lastState = PlaybackState.STATE_NONE;
    private Object coverSource;
    private int coverJob;
    private final MediaSessionManager.OnActiveSessionsChangedListener onSessions = this::follow;

    /** A player and the last things it said. Asking it again would copy the cover each time. */
    private final class Player extends MediaController.Callback {
        final MediaController controller;
        final boolean video;
        PlaybackState state;
        MediaMetadata song;

        Player(MediaController controller) {
            this.controller = controller;
            video = isVideoApp(controller.getPackageName());
            controller.registerCallback(this, main);
            state = controller.getPlaybackState();
            song = controller.getMetadata();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            this.state = state;
            refresh();
        }

        @Override
        public void onMetadataChanged(MediaMetadata song) {
            this.song = song;
            refresh();
        }

        @Override
        public void onSessionDestroyed() {
            state = null;
            refresh();
        }

        boolean isPlaying() {
            if (state == null || state.getState() != PlaybackState.STATE_PLAYING || song == null || title(song).isEmpty()) return false;
            return !video || Prefs.get(MusicService.this, Prefs.VIDEOS);
        }

        boolean isPaused() {
            return state != null && state.getState() == PlaybackState.STATE_PAUSED;
        }
    }

    private boolean isVideoApp(String app) {
        boolean saysVideo = false;
        try {
            saysVideo = getPackageManager().getApplicationInfo(app, 0).category == ApplicationInfo.CATEGORY_VIDEO;
        } catch (PackageManager.NameNotFoundException e) {
            // An app without an icon: nothing is known about it.
        }
        return Players.isVideo(app, saysVideo);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
        if (Prefs.VIDEOS.equals(key)) refresh();
    }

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
            Prefs.of(this).registerOnSharedPreferenceChangeListener(this);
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
        Prefs.of(this).unregisterOnSharedPreferenceChangeListener(this);
        sessions.removeOnActiveSessionsChangedListener(onSessions);
        main.removeCallbacksAndMessages(null);
        for (Player p : players) p.controller.unregisterCallback(p);
        players.clear();
        current = null;
        lastSong = null;
        settleStopped.run();
    }

    private void follow(List<MediaController> active) {
        List<Player> before = new ArrayList<>(players);
        players.clear();
        if (active != null) {
            for (MediaController c : active) {
                Player known = null;
                for (Player p : before) if (p.controller.getSessionToken().equals(c.getSessionToken())) known = p;
                if (known != null) before.remove(known);
                players.add(known != null ? known : new Player(c));
            }
        }
        for (Player p : before) p.controller.unregisterCallback(p);
        refresh();
    }

    private void refresh() {
        Player pick = null;
        for (Player p : players) {
            if (p.isPlaying()) {
                pick = p;
                break;
            }
        }
        boolean playing = pick != null;
        // Nothing plays: stay with the player that was last heard, if it is still there.
        if (pick == null && players.contains(current)) pick = current;
        current = pick;
        if (pick != null) read(pick);

        main.removeCallbacks(settleStopped);
        if (playing) {
            Now.playing = true;
        } else if (Now.playing) {
            main.postDelayed(settleStopped, current != null && current.isPaused() ? PAUSE_GRACE_MS : GAP_GRACE_MS);
        }
        Now.changed(); // also while paused: the song can change then too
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

    private void read(Player p) {
        MediaController c = p.controller;
        MediaMetadata m = p.song;
        PlaybackState s = p.state;
        if (m == null) return;
        String title = title(m);
        String artist = first(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        if (title.isEmpty()) return;
        album = first(m, MediaMetadata.METADATA_KEY_ALBUM);
        Now.title = title;
        Now.artist = artist;
        Now.app = c.getPackageName();
        if (s != null) {
            boolean moved = Now.setClock(m.getLong(MediaMetadata.METADATA_KEY_DURATION), s.getPosition(),
                    s.getLastPositionUpdateTime(), s.getPlaybackSpeed());
            if (moved || s.getState() != lastState) Now.movedAt = SystemClock.elapsedRealtime();
            lastState = s.getState();
        }
        String key = c.getPackageName() + '\n' + title + '\n' + artist;
        if (!key.equals(songKey)) {
            songKey = key;
            Now.movedAt = SystemClock.elapsedRealtime();
            coverSource = null;
            main.removeCallbacks(giveUpOnCover);
            main.postDelayed(giveUpOnCover, COVER_GRACE_MS);
        }
        if (m != lastSong || coverSource == null) findCover(c, m);
        lastSong = m;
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
        if (coverSource == null && current != null && n.getPackageName().equals(current.controller.getPackageName())) refresh();
    }

    private interface Maker {
        Cover make() throws Exception;
    }

    private void load(Object source, Maker maker) {
        coverSource = source;
        final int job = ++coverJob;
        final String by = Now.artist, from = album;
        worker.execute(() -> {
            Cover made = null;
            try {
                made = maker.make();
                if (made != null) made.with(Vinyl.pressing(by, from));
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
}
