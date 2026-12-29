package app.puntina.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.view.TextureView;
import app.puntina.core.Cover;
import app.puntina.core.Deck;
import app.puntina.core.Scene;
import app.puntina.music.Now;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * Shows the character grid. The scene fills two tiny pictures, one pixel per character, and the
 * graphics chip draws the letters: that keeps the work, and the battery use, small.
 * All drawing happens on a thread of its own.
 */
public final class DeckView extends TextureView implements TextureView.SurfaceTextureListener {
    private static final String TAG = "BetterMusicVisual";
    /** The slow turn needs no more than a film; the real speed gets a little more. */
    private static final long SLOW_FRAME_MS = 40, REAL_FRAME_MS = 32;

    private static final String VERTEX =
            "attribute vec2 p; uniform vec2 grid; varying vec2 at;"
                    + "void main() { gl_Position = vec4(p, 0.0, 1.0);"
                    + " at = vec2((p.x + 1.0) * 0.5, (1.0 - p.y) * 0.5) * grid; }";
    private static final String FRAGMENT =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n"
                    + "varying vec2 at; uniform vec2 size; uniform vec2 edge;"
                    + "uniform sampler2D ink; uniform sampler2D paper; uniform sampler2D letters;"
                    + "void main() {"
                    + " vec2 cell = floor(at); vec2 look = (cell + 0.5) / size;"
                    + " vec4 i = texture2D(ink, look);"
                    + " float code = floor(i.a * 255.0 + 0.5) - 32.0;"
                    + " float line = floor(code / 16.0);"
                    + " vec2 slot = vec2(code - line * 16.0, line);"
                    + " float a = texture2D(letters, (slot + clamp(at - cell, edge, 1.0 - edge)) / vec2(16.0, 6.0)).a;"
                    + " gl_FragColor = vec4(mix(texture2D(paper, look).rgb, i.rgb, a), 1.0); }";

    private final Typeface font;
    private final int screenWidth;
    private final Deck deck = new Deck();
    private volatile Handler thread; // null while there is no surface
    private volatile boolean running;
    /** Set for the preview on the setup screen, when no music plays. */
    private volatile boolean demo;
    private volatile long frameMs = SLOW_FRAME_MS;
    /** Nothing moves, so nothing is drawn until {@link #wake}. */
    private volatile boolean resting = true;

    // Used on the drawing thread only.
    private EGLDisplay display;
    private EGLContext context;
    private EGLSurface surface;
    private int program, inkTexture, paperTexture;
    private FloatBuffer quad; // kept here because the graphics chip goes on reading it
    private Scene scene;
    private Cover shown;
    private ByteBuffer inkBytes, paperBytes;
    private long last;
    private boolean fresh = true, open;

    public DeckView(Context context, Typeface font, int screenWidth, boolean realSpeed) {
        super(context);
        this.font = font;
        this.screenWidth = screenWidth;
        setRealSpeed(realSpeed);
        setSurfaceTextureListener(this);
    }

    public void setRealSpeed(boolean real) {
        deck.setRpm(real ? Deck.REAL : Deck.SLOW);
        frameMs = real ? REAL_FRAME_MS : SLOW_FRAME_MS;
    }

    public void setDemo(boolean demo) {
        this.demo = demo;
    }

    /** Draws only while the screen shows it. */
    public void setRunning(boolean running) {
        this.running = running;
        if (thread == null) return;
        thread.removeCallbacks(frame);
        if (running) {
            thread.post(() -> fresh = true);
            thread.post(frame);
        }
    }

    /** Goes on drawing, for example when music starts again. */
    public void wake() {
        if (thread == null || !running || !resting) return;
        thread.removeCallbacks(frame);
        thread.post(frame);
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
        HandlerThread t = new HandlerThread("turntable");
        t.start();
        thread = new Handler(t.getLooper());
        thread.post(() -> {
            open(texture);
            resize(w, h);
        });
        setRunning(running);
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
        if (thread == null) return;
        thread.post(() -> resize(w, h));
        thread.removeCallbacks(frame);
        if (running) thread.post(frame);
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        Handler old = thread;
        thread = null;
        old.removeCallbacksAndMessages(null);
        old.post(this::close);
        old.getLooper().quitSafely();
        try {
            old.getLooper().getThread().join(500); // a frame at most: the next surface must not meet this one
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture texture) {
    }

    // ---- drawing thread --------------------------------------------------------------------------

    private void open(SurfaceTexture texture) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        EGL14.eglInitialize(display, new int[1], 0, new int[1], 0);
        EGLConfig[] config = new EGLConfig[1];
        EGL14.eglChooseConfig(display, new int[] {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE},
                0, config, 0, 1, new int[1], 0);
        context = EGL14.eglCreateContext(display, config[0], EGL14.EGL_NO_CONTEXT,
                new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        surface = EGL14.eglCreateWindowSurface(display, config[0], texture, new int[] {EGL14.EGL_NONE}, 0);
        if (!EGL14.eglMakeCurrent(display, surface, surface, context)) {
            throw new IllegalStateException("No drawing surface: " + EGL14.eglGetError());
        }

        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT));
        GLES20.glLinkProgram(program);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(program));
        GLES20.glUseProgram(program);
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        int p = GLES20.glGetAttribLocation(program, "p");
        GLES20.glEnableVertexAttribArray(p);
        GLES20.glVertexAttribPointer(p, 2, GLES20.GL_FLOAT, false, 0, quad);

        int[] t = new int[3];
        GLES20.glGenTextures(3, t, 0);
        inkTexture = t[0];
        paperTexture = t[1];
        GLES20.glUniform1i(at("ink"), 0);
        GLES20.glUniform1i(at("paper"), 1);
        GLES20.glUniform1i(at("letters"), 2);

        // Letters are drawn at twice their size, then halved on screen, for clean edges.
        float cell = screenWidth / (float) Scene.ACROSS_SCREEN;
        int cellW = Math.max(8, Math.round(cell * 2)), cellH = Math.max(12, Math.round(cell * Scene.ASPECT * 2));
        bind(2, t[2], GLES20.GL_LINEAR);
        Bitmap letters = letters(cellW, cellH);
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, letters, 0);
        letters.recycle();
        GLES20.glUniform2f(at("edge"), 0.5f / cellW, 0.5f / cellH);
    }

    private int at(String uniform) {
        return GLES20.glGetUniformLocation(program, uniform);
    }

    private static int shader(int type, String source) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, source);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private static void bind(int unit, int id, int filter) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0 + unit);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, filter);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, filter);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
    }

    /** All printable characters, 16 across and 6 down. */
    private Bitmap letters(int cellW, int cellH) {
        Bitmap b = Bitmap.createBitmap(cellW * 16, cellH * 6, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(font);
        paint.setColor(Color.WHITE);
        paint.setTextSize(100);
        paint.setTextSize(100 * cellW / paint.measureText("M"));
        for (int k = 0; k < 95; k++) {
            int x = k % 16 * cellW, y = k / 16 * cellH;
            canvas.save();
            canvas.clipRect(x, y, x + cellW, y + cellH);
            canvas.drawText(String.valueOf((char) (32 + k)), x, y + cellH * 0.76f, paint);
            canvas.restore();
        }
        return b;
    }

    /** A new size gets a new grid with letters of the same size. The same size again keeps the old one. */
    private void resize(int w, int h) {
        int cols = Math.round(Scene.ACROSS_SCREEN * w / (float) screenWidth);
        if (scene == null || scene.cols != cols) {
            scene = new Scene(cols);
            shown = null;
            inkBytes = ByteBuffer.allocateDirect(scene.cols * scene.rows * 4);
            paperBytes = ByteBuffer.allocateDirect(scene.cols * scene.rows * 4);
        }
        scene.refresh();
        bind(0, inkTexture, GLES20.GL_NEAREST);
        room();
        bind(1, paperTexture, GLES20.GL_NEAREST);
        room();
        GLES20.glViewport(0, 0, w, h);
        GLES20.glUniform2f(at("grid"), scene.cols, scene.cols * Scene.RATIO / Scene.ASPECT);
        GLES20.glUniform2f(at("size"), scene.cols, scene.rows);
        open = true;
    }

    private void room() {
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, scene.cols, scene.rows, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
    }

    private final Runnable frame = new Runnable() {
        @Override
        public void run() {
            Handler mine = thread;
            if (mine == null || !open || !running) return;
            long began = SystemClock.uptimeMillis();
            boolean playing = demo || Now.playing;
            resting = false;
            draw(playing);
            mine.removeCallbacks(this);
            if (playing || !deck.still()) {
                mine.postAtTime(this, began + frameMs);
                return;
            }
            resting = true;
            // Music or a new cover that came in just now found the drawing busy and did not wake it.
            if (demo || Now.playing || Now.cover != null && Now.cover != shown) mine.post(this);
        }
    };

    private void draw(boolean playing) {
        float progress = demo ? 0.3f : Now.progress();
        long now = System.nanoTime();
        if (fresh) {
            fresh = false;
            deck.settle(playing, progress); // lit up in the middle of a song: the record is already turning
        } else {
            deck.step((now - last) / 1e9f, playing, progress);
        }
        last = now;
        Cover cover = Now.cover;
        if (cover != null && cover != shown) {
            shown = cover;
            scene.setCover(cover);
        }
        int changed = scene.draw(deck);
        if (changed == Scene.NOTHING) return;
        if (changed == Scene.EVERYTHING) {
            for (int i = 0; i < scene.glyph.length; i++) pack(i);
            upload(0, scene.rows);
        } else {
            for (int t = 0; t < scene.turningCount; t++) pack(scene.turning[t]);
            upload(scene.firstRow, scene.lastRow - scene.firstRow + 1);
        }
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        if (!EGL14.eglSwapBuffers(display, surface)) Log.w(TAG, "Picture not shown: " + EGL14.eglGetError());
    }

    private void pack(int i) {
        inkBytes.putInt(i * 4, scene.ink[i] << 8 | scene.glyph[i]);
        paperBytes.putInt(i * 4, scene.paper[i] << 8 | 255);
    }

    private void upload(int row, int rows) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        send(inkBytes, row, rows);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        send(paperBytes, row, rows);
    }

    private void send(ByteBuffer pixels, int row, int rows) {
        pixels.position(row * scene.cols * 4);
        GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D, 0, 0, row, scene.cols, rows, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
        pixels.position(0);
    }

    private void close() {
        open = false; // the grid is kept: next time the popup is there at once
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        EGL14.eglDestroySurface(display, surface);
        EGL14.eglDestroyContext(display, context);
        EGL14.eglReleaseThread();
    }
}
