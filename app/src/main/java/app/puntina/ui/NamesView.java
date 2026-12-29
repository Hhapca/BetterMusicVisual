package app.puntina.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import java.util.Locale;

/** Title and artist on the black strip under the record. Everything grows with the popup. */
final class NamesView extends View {
    private final TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint artistPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private String title = "", artist = "";

    NamesView(Context context, Typeface font) {
        super(context);
        titlePaint.setTypeface(font);
        titlePaint.setColor(0xFFFFFFFF);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        artistPaint.setTypeface(font);
        artistPaint.setTextAlign(Paint.Align.CENTER);
    }

    /** @param tint colour of the record, for the artist's name */
    void setNames(String title, String artist, int tint) {
        String newTitle = title.trim().toUpperCase(Locale.getDefault()), newArtist = artist.trim().toUpperCase(Locale.getDefault());
        if (newTitle.equals(this.title) && newArtist.equals(this.artist) && artistPaint.getColor() == (0xFF000000 | tint)) return;
        this.title = newTitle;
        this.artist = newArtist;
        artistPaint.setColor(0xFF000000 | tint);
        setContentDescription(title + ", " + artist);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth(), room = w * 0.92f;
        CharSequence t = fit(title, titlePaint, w * 0.092f, w * 0.062f, room);
        CharSequence a = fit(artist, artistPaint, w * 0.054f, w * 0.046f, room);
        canvas.drawText(t, 0, t.length(), w / 2, w * (artist.isEmpty() ? 0.768f : 0.745f), titlePaint);
        canvas.drawText(a, 0, a.length(), w / 2, w * 0.797f, artistPaint);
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
