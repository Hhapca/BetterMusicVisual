package app.puntina.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextClock;
import android.widget.TextView;
import app.puntina.Prefs;
import app.puntina.R;
import app.puntina.core.Scene;
import app.puntina.music.MusicService;
import app.puntina.music.Now;
import java.util.Locale;

/**
 * The popup over the lock screen, with the phone's wallpaper and a clock around it.
 * Drag it to move it, pinch it or pull its corner to resize it. Swipe up beside it to unlock,
 * go back for the normal lock screen.
 */
public final class DeckActivity extends Activity implements Now.Listener {
    public static final String PREVIEW = "preview";

    /** Limits of the popup: share of the screen's width, and of its height. */
    private static final float NARROWEST = 0.45f, TALLEST = 0.5f;
    private static final long GRIP_SHOWN_MS = 3000;

    private DeckView deck;
    private NamesView names;
    private FrameLayout root, popup;
    private View grip;
    private TextView hint;
    private boolean preview, unlocking;

    // Popup, in pixels.
    private float left, top, width;

    private enum Hold { NOTHING, MOVE, CORNER, PINCH, SWIPE }

    private Hold hold = Hold.NOTHING;
    private float downX, downY, startLeft, startTop, startWidth, startSpan;
    private VelocityTracker velocity;

    private final BroadcastReceiver onUnlocked = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        preview = getIntent().getBooleanExtra(PREVIEW, false);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }

        root = new FrameLayout(this);
        TextClock time = new TextClock(this), date = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        String day = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM");
        date.setFormat12Hour(day);
        date.setFormat24Hour(day);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        root.addView(onWallpaper(time, 76), wide(Gravity.TOP));
        root.addView(onWallpaper(date, 17), wide(Gravity.TOP));

        int side = Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels);
        deck = new DeckView(this, Typeface.createFromAsset(getAssets(), "mono.ttf"), side, Prefs.get(this, Prefs.REAL_SPEED));
        names = new NamesView(this, Typeface.createFromAsset(getAssets(), "band.ttf"));
        popup = new FrameLayout(this);
        popup.setBackgroundColor(0xFF0A0A0B);
        popup.setElevation(dp(16));
        popup.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.036f);
            }
        });
        popup.setClipToOutline(true);
        popup.setPivotX(0);
        popup.setPivotY(0);
        popup.addView(deck);
        popup.addView(names);
        grip = new Grip(this);
        popup.addView(grip, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.END));
        root.addView(popup, new FrameLayout.LayoutParams(1, 1));

        hint = new TextView(this);
        hint.setText(R.string.swipe_hint);
        root.addView(onWallpaper(hint, 13), wide(Gravity.BOTTOM));
        hint.setVisibility(preview ? View.GONE : View.VISIBLE);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int up = insets.getSystemWindowInsetTop();
            time.setPadding(0, up + dp(36), 0, 0);
            date.setPadding(0, up + dp(130), 0, 0);
            hint.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom() + dp(16));
            return insets;
        });
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) root.post(this::restore);
        });
        setContentView(root);
        showGrip();

        registerReceiver(onUnlocked, new IntentFilter(Intent.ACTION_USER_PRESENT));
        Now.listen(this);
        onNowChanged();
    }

    private static FrameLayout.LayoutParams wide(int gravity) {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
    }

    /** White with a soft shadow, to read on any wallpaper. */
    private TextView onWallpaper(TextView t, int dp) {
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, dp);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setShadowLayer(dp(6), 0, dp(1), 0x99000000);
        return t;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** The corner that can be pulled. Shown for a moment after each touch. */
    private static final class Grip extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

        Grip(Context context) {
            super(context);
            line.setColor(0xFFFFFFFF);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth(), in = w * 0.68f, out = w * 0.18f;
            line.setStrokeWidth(w * 0.10f);
            canvas.drawLine(in, out, in, in, line);
            canvas.drawLine(out, in, in, in, line);
        }
    }

    private final Runnable hideGrip = () -> grip.animate().alpha(0).setDuration(300);

    private void showGrip() {
        grip.removeCallbacks(hideGrip);
        grip.animate().cancel();
        grip.setAlpha(1);
        if (!preview) grip.postDelayed(hideGrip, GRIP_SHOWN_MS);
    }

    // ---- place and size --------------------------------------------------------------------------

    private float widest() {
        return Math.min(root.getWidth(), root.getHeight() * TALLEST / Scene.RATIO);
    }

    private float fitting(float w) {
        return Math.max(Math.min(root.getWidth() * NARROWEST, widest()), Math.min(w, widest()));
    }

    private void restore() {
        if (root.getWidth() == 0 || root.getHeight() == 0) return;
        float[] p = Prefs.place(this);
        width = fitting(p[2] * root.getWidth());
        left = p[0] * root.getWidth() - width / 2;
        top = p[1] * root.getHeight() - width * Scene.RATIO / 2;
        settle();
    }

    /** Keeps the popup on the screen and shows it there. While fingers are down it is only stretched. */
    private void show() {
        float height = width * Scene.RATIO;
        left = Math.max(0, Math.min(left, root.getWidth() - width));
        top = Math.max(0, Math.min(top, root.getHeight() - height));
        popup.setX(left);
        popup.setY(top);
        float stretch = width / popup.getLayoutParams().width;
        popup.setScaleX(stretch);
        popup.setScaleY(stretch);
    }

    /** Fingers up: draw the popup afresh at its real size. */
    private void settle() {
        ViewGroup.LayoutParams lp = popup.getLayoutParams();
        lp.width = Math.round(width);
        lp.height = Math.round(width * Scene.RATIO);
        popup.setLayoutParams(lp);
        show();
    }

    private void save() {
        Prefs.setPlace(this, (left + width / 2) / root.getWidth(),
                (top + width * Scene.RATIO / 2) / root.getHeight(), width / root.getWidth());
    }

    // ---- touch -----------------------------------------------------------------------------------

    private static float span(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private void remember(MotionEvent e) {
        downX = e.getX();
        downY = e.getY();
        startLeft = left;
        startTop = top;
        startWidth = width;
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (unlocking) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                remember(e);
                float right = left + width, bottom = top + width * Scene.RATIO, near = dp(32);
                if (Math.abs(downX - right) < near && Math.abs(downY - bottom) < near) hold = Hold.CORNER;
                else if (downX > left && downX < right && downY > top && downY < bottom) hold = Hold.MOVE;
                else hold = Hold.SWIPE;
                if (hold != Hold.SWIPE) showGrip();
                velocity = VelocityTracker.obtain();
                break;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (hold == Hold.MOVE || hold == Hold.CORNER) {
                    remember(e);
                    hold = Hold.PINCH;
                    startSpan = Math.max(1, span(e));
                }
                break;
            case MotionEvent.ACTION_MOVE:
                moved(e);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                if (hold == Hold.PINCH) {
                    settle();
                    save();
                    hold = Hold.NOTHING; // the finger that is left does not drag the popup away
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                lifted(e);
                break;
            default:
                break;
        }
        return true;
    }

    private void moved(MotionEvent e) {
        float dx = e.getX() - downX, dy = e.getY() - downY;
        if (velocity != null) velocity.addMovement(e);
        switch (hold) {
            case MOVE:
                left = startLeft + dx;
                top = startTop + dy;
                show();
                break;
            case CORNER:
                width = fitting(startWidth + Math.max(dx, dy / Scene.RATIO));
                show();
                break;
            case PINCH:
                width = fitting(startWidth * span(e) / startSpan);
                left = startLeft + (startWidth - width) / 2;
                top = startTop + (startWidth - width) * Scene.RATIO / 2;
                show();
                break;
            case SWIPE:
                root.setTranslationY(Math.min(0, dy) * 0.3f);
                root.setAlpha(Math.max(0.2f, 1 - Math.max(0, -dy) / root.getHeight() * 1.5f));
                break;
            default:
                break;
        }
    }

    private void lifted(MotionEvent e) {
        if (hold == Hold.SWIPE) {
            velocity.computeCurrentVelocity(1000);
            float up = downY - e.getY(), slop = ViewConfiguration.get(this).getScaledTouchSlop();
            boolean far = up > root.getHeight() * 0.18f, flung = up > slop * 3 && -velocity.getYVelocity() > dp(500);
            if (e.getActionMasked() == MotionEvent.ACTION_UP && (far || flung)) unlock();
            else swipeBack();
        } else if (hold != Hold.NOTHING) {
            settle();
            save();
        }
        hold = Hold.NOTHING;
        if (velocity != null) velocity.recycle();
        velocity = null;
    }

    private void unlock() {
        if (preview || !locked()) {
            finish();
            return;
        }
        unlocking = true;
        getSystemService(KeyguardManager.class).requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                finish();
            }

            @Override
            public void onDismissCancelled() {
                swipeBack();
            }

            @Override
            public void onDismissError() {
                swipeBack();
            }
        });
    }

    private void swipeBack() {
        unlocking = false;
        root.animate().translationY(0).alpha(1).setDuration(180);
    }

    // ---- music and screen ------------------------------------------------------------------------

    @Override
    public void onNowChanged() {
        boolean demo = preview && !Now.playing;
        deck.setDemo(demo);
        if (demo || Now.title.isEmpty()) names.setNames(getString(R.string.preview_title), getString(R.string.preview_artist));
        else names.setNames(Now.title, Now.artist);
        if ((Now.playing || demo) && Prefs.get(this, Prefs.KEEP_ON)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        // Music that stopped while the screen was dark: next time show the normal lock screen.
        if (!Now.playing && !preview && !interactive()) finish();
        else deck.wake();
    }

    private boolean interactive() {
        return getSystemService(PowerManager.class).isInteractive();
    }

    private boolean locked() {
        return getSystemService(KeyguardManager.class).isKeyguardLocked();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        preview = intent.getBooleanExtra(PREVIEW, false);
        hint.setVisibility(preview ? View.GONE : View.VISIBLE);
        swipeBack();
        onNowChanged();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!preview && interactive() && !locked()) {
            // The phone was not locked after all, for example when it is woken right away.
            finish();
            return;
        }
        deck.setRunning(true);
    }

    @Override
    protected void onPause() {
        deck.setRunning(false);
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (preview || !Now.playing) finish();
    }

    @Override
    protected void onDestroy() {
        Now.unlisten(this);
        unregisterReceiver(onUnlocked);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (!preview) MusicService.dismissUntilScreenOff();
        finish();
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
