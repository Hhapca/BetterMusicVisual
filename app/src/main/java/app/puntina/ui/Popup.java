package app.puntina.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import app.puntina.Prefs;
import app.puntina.R;
import app.puntina.core.Scene;
import app.puntina.music.Now;

/**
 * The turntable in a window of its own, no larger than what is seen of it. Drag it to move it, pinch it or pull
 * its corner to resize it. Touches beside it go to whatever is underneath.
 */
final class Popup {
    /** Limits: share of the screen's width, and of its height. */
    private static final float NARROWEST = 0.45f, TALLEST = 0.5f;
    private static final long GRIP_SHOWN_MS = 3000;

    private final Context context;
    private final WindowManager windows;
    private final Runnable touchedBeside, tapped;
    private final WindowManager.LayoutParams window;
    private final DeckView deck;
    private final NamesView names;
    private final View grip;
    private final FrameLayout card, frame;
    private boolean attached, shown;

    // Place and size, in pixels.
    private float left, top, width;
    private final Point screen = new Point();

    private enum Hold { NOTHING, MOVE, CORNER, PINCH }

    private Hold hold = Hold.NOTHING;
    private float downX, downY, startLeft, startTop, startWidth, startSpan;

    Popup(Context context, Runnable touchedBeside, Runnable tapped) {
        this.context = context;
        this.touchedBeside = touchedBeside;
        this.tapped = tapped;
        windows = context.getSystemService(WindowManager.class);
        windows.getDefaultDisplay().getRealSize(screen);

        deck = new DeckView(context, Typeface.createFromAsset(context.getAssets(), "mono.ttf"),
                Math.min(screen.x, screen.y), Prefs.get(context, Prefs.REAL_SPEED));
        names = new NamesView(context, Typeface.createFromAsset(context.getAssets(), "band.ttf"));
        grip = new Grip(context);
        grip.setAlpha(0);
        card = new FrameLayout(context);
        card.setBackgroundColor(0xFF0A0A0B);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline outline) {
                outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.036f);
            }
        });
        card.setClipToOutline(true);
        card.setPivotX(0);
        card.setPivotY(0);
        card.addView(deck);
        card.addView(names);
        card.addView(grip, new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.BOTTOM | Gravity.END));
        frame = new FrameLayout(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent e) {
                return touch(e);
            }
        };
        frame.addView(card, new FrameLayout.LayoutParams(1, 1));

        window = new WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        window.gravity = Gravity.TOP | Gravity.LEFT;
        window.setTitle("BetterMusicVisual");
        if (Build.VERSION.SDK_INT >= 28) {
            window.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        if (Build.VERSION.SDK_INT >= 30) window.setFitInsetsTypes(0);
    }

    private int dp(float v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    // ---- on and off ------------------------------------------------------------------------------

    boolean isShown() {
        return shown;
    }

    boolean isAttached() {
        return attached;
    }

    /** What is playing, or sample words while nothing is. */
    void refresh(boolean preview) {
        boolean demo = preview && !Now.playing;
        deck.setDemo(demo);
        int tint = Now.cover == null ? 0xFFC98A : Now.cover.vinyl().text;
        if (demo || Now.title.isEmpty()) {
            names.setNames(context.getString(R.string.preview_title), context.getString(R.string.preview_artist), tint);
        } else {
            names.setNames(Now.title, Now.artist, tint);
        }
        deck.wake();
    }

    void show(boolean keepScreenOn) {
        int flags = window.flags & ~(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        if (keepScreenOn) flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        boolean changed = flags != window.flags;
        window.flags = flags;
        attach();
        if (changed) windows.updateViewLayout(frame, window);
        if (shown) return;
        shown = true;
        deck.setRealSpeed(Prefs.get(context, Prefs.REAL_SPEED));
        deck.setRunning(true);
        frame.setVisibility(View.VISIBLE);
        frame.animate().cancel();
        frame.setAlpha(0);
        frame.animate().alpha(1).setDuration(220).withEndAction(null);
        showGrip();
    }

    /**
     * Out of sight and out of touch, but ready to come back at once.
     * @param listen stay as an empty window, to hear when the lock screen is touched again
     */
    void hide(boolean listen) {
        attach();
        int sight = listen ? View.VISIBLE : View.INVISIBLE;
        if (!shown && frame.getVisibility() == sight && (window.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0) return;
        shown = false;
        hold = Hold.NOTHING;
        window.flags = window.flags & ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        windows.updateViewLayout(frame, window);
        deck.setRunning(false);
        frame.animate().cancel();
        frame.setAlpha(0);
        frame.setVisibility(sight);
    }

    void remove() {
        shown = false;
        hold = Hold.NOTHING;
        if (!attached) return;
        attached = false;
        deck.setRunning(false);
        frame.animate().cancel();
        windows.removeViewImmediate(frame);
    }

    private void attach() {
        if (attached) return;
        attached = true;
        measure();
        card.setLayoutParams(new FrameLayout.LayoutParams(window.width, window.height));
        frame.setVisibility(View.INVISIBLE);
        windows.addView(frame, window);
    }

    // ---- place and size --------------------------------------------------------------------------

    private float widest() {
        return Math.min(screen.x, screen.y * TALLEST / Scene.RATIO);
    }

    private float fitting(float w) {
        return Math.max(Math.min(screen.x * NARROWEST, widest()), Math.min(w, widest()));
    }

    private void measure() {
        windows.getDefaultDisplay().getRealSize(screen);
        float[] p = Prefs.place(context);
        width = fitting(p[2] * screen.x);
        left = p[0] * screen.x - width / 2;
        top = p[1] * screen.y - width * Scene.RATIO / 2;
        keepOnScreen();
        window.x = Math.round(left);
        window.y = Math.round(top);
        window.width = Math.round(width);
        window.height = Math.round(width * Scene.RATIO);
    }

    /** Back to the saved place, for example after the screen has turned. */
    void restore() {
        if (!attached) return;
        measure();
        settle();
    }

    private void keepOnScreen() {
        left = Math.max(0, Math.min(left, screen.x - width));
        top = Math.max(0, Math.min(top, screen.y - width * Scene.RATIO));
    }

    /** While fingers are down the picture is only stretched, inside a window that is large enough. */
    private void stretch() {
        keepOnScreen();
        window.x = Math.round(left);
        window.y = Math.round(top);
        if (hold == Hold.CORNER || hold == Hold.PINCH) {
            window.width = Math.round(widest());
            window.height = Math.round(widest() * Scene.RATIO);
            float k = width / card.getLayoutParams().width;
            card.setScaleX(k);
            card.setScaleY(k);
        }
        windows.updateViewLayout(frame, window);
    }

    /** Fingers up: the window shrinks to the popup, which is drawn afresh at its real size. */
    private void settle() {
        keepOnScreen();
        window.x = Math.round(left);
        window.y = Math.round(top);
        window.width = Math.round(width);
        window.height = Math.round(width * Scene.RATIO);
        card.setScaleX(1);
        card.setScaleY(1);
        card.setLayoutParams(new FrameLayout.LayoutParams(window.width, window.height));
        windows.updateViewLayout(frame, window);
    }

    private void save() {
        Prefs.setPlace(context, (left + width / 2) / screen.x, (top + width * Scene.RATIO / 2) / screen.y, width / screen.x);
    }

    // ---- touch -----------------------------------------------------------------------------------

    private void remember(MotionEvent e) {
        downX = e.getRawX();
        downY = e.getRawY();
        startLeft = left;
        startTop = top;
        startWidth = width;
    }

    private static float span(MotionEvent e) {
        return (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
    }

    private boolean touch(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_OUTSIDE:
                touchedBeside.run();
                return true;
            case MotionEvent.ACTION_DOWN: {
                remember(e);
                float near = dp(44);
                hold = e.getX() > width - near && e.getY() > width * Scene.RATIO - near ? Hold.CORNER : Hold.MOVE;
                showGrip();
                return true;
            }
            case MotionEvent.ACTION_POINTER_DOWN:
                if (hold == Hold.MOVE || hold == Hold.CORNER) {
                    remember(e);
                    hold = Hold.PINCH;
                    startSpan = Math.max(1, span(e));
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                moved(e);
                return true;
            case MotionEvent.ACTION_UP:
                if (hold == Hold.MOVE && isTap(e)) {
                    hold = Hold.NOTHING;
                    left = startLeft;
                    top = startTop;
                    settle();
                    tapped.run();
                    return true;
                }
                // fall through
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:
                if (hold != Hold.NOTHING) {
                    settle();
                    save();
                }
                hold = Hold.NOTHING; // a finger that is left does not drag the popup away
                return true;
            default:
                return true;
        }
    }

    private boolean isTap(MotionEvent e) {
        int slop = ViewConfiguration.get(context).getScaledTouchSlop();
        return Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < slop
                && e.getEventTime() - e.getDownTime() < ViewConfiguration.getLongPressTimeout();
    }

    private void moved(MotionEvent e) {
        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
        if (hold == Hold.MOVE) {
            left = startLeft + dx;
            top = startTop + dy;
        } else if (hold == Hold.CORNER) {
            width = fitting(startWidth + Math.max(dx, dy / Scene.RATIO));
        } else if (hold == Hold.PINCH && e.getPointerCount() > 1) {
            width = fitting(startWidth * span(e) / startSpan);
            left = startLeft + (startWidth - width) / 2;
            top = startTop + (startWidth - width) * Scene.RATIO / 2;
        } else {
            return;
        }
        stretch();
    }

    private final Runnable hideGrip = this::fadeGrip;

    private void fadeGrip() {
        grip.animate().alpha(0).setDuration(300);
    }

    private void showGrip() {
        grip.removeCallbacks(hideGrip);
        grip.animate().cancel();
        grip.setAlpha(1);
        grip.postDelayed(hideGrip, GRIP_SHOWN_MS);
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
}
