package app.puntina.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.util.Locale;

/** Title and artist in the dark space beside the sleeve. Everything grows with the popup. */
final class NamesView extends View {
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint artistPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private String title = "", artist = "";

    NamesView(Context context, Typeface font) {
        super(context);
        titlePaint.setTypeface(font);
        titlePaint.setColor(0xFFF0EDE6);
        artistPaint.setTypeface(font);
        artistPaint.setColor(0xFFB0ABA1);
        titlePaint.setShadowLayer(8, 0, 1, 0xCC000000);
        artistPaint.setShadowLayer(8, 0, 1, 0xCC000000);
    }

    void setNames(String title, String artist) {
        String t = title.toUpperCase(Locale.getDefault());
        this.title = t.length() <= 24 ? t.trim().replaceAll("\\s+", ".") : t;
        this.artist = artist.toUpperCase(Locale.getDefault());
        setContentDescription(title + ", " + artist);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), left = w * 0.468f, room = w * 0.487f;
        CharSequence t = fit(title, titlePaint, w * 0.092f, w * 0.060f, room);
        CharSequence a = fit(artist, artistPaint, w * 0.054f, w * 0.044f, room);
        canvas.drawText(t, 0, t.length(), left, w * 0.128f, titlePaint);
        canvas.drawText(a, 0, a.length(), left, w * 0.186f, artistPaint);
    }

    /** Long names get smaller letters first, and are cut only after that. */
    private static CharSequence fit(String s, TextPaint paint, float large, float small, float room) {
        paint.setTextSize(large);
        float wide = paint.measureText(s);
        if (wide <= room) return s;
        paint.setTextSize(Math.max(small, large * room / wide * 0.99f));
        return TextUtils.ellipsize(s, paint, room, TextUtils.TruncateAt.END);
    }
}
