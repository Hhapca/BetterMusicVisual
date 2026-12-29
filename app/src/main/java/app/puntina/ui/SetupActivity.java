package app.puntina.ui;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import app.puntina.Prefs;
import app.puntina.R;
import app.puntina.music.MusicService;

/** Two permissions, four switches, one preview. */
public final class SetupActivity extends Activity {
    private static final int CREAM = 0xFFFFF6E8, SOFT = 0xFFC9BBA8, AMBER = 0xFFFFB562, GREEN = 0xFFA6D189, CARD = 0xFF231A13;

    private Typeface mono;
    private LinearLayout page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        mono = Typeface.createFromAsset(getAssets(), "mono.ttf");
        page = column();
        page.setPadding(dp(20), dp(20), dp(20), dp(32));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);
    }

    /** Built again each time the person comes back from the phone's settings. */
    @Override
    protected void onResume() {
        super.onResume();
        page.removeAllViews();
        boolean music = canReadMusic(), overlay = canShowPopup(), ready = music && overlay;

        TextView art = text(getString(R.string.setup_art), 13, AMBER);
        art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        middle.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(art, middle);
        TextView head = text(getString(ready ? R.string.ready_title : R.string.setup_title), 20, CREAM);
        page.addView(head, gap(18));
        page.addView(text(getString(ready ? R.string.ready_text : R.string.setup_text), 14, SOFT), gap(6));

        page.addView(step(music, R.string.step_music, R.string.step_music_why, v -> openMusicAccess()), gap(20));
        page.addView(step(overlay, R.string.step_overlay, R.string.step_overlay_why, v -> openPopupAccess()), gap(12));

        if (!ready && Build.VERSION.SDK_INT >= 33) {
            page.addView(help(R.string.blocked_title, R.string.blocked_text), gap(12));
        }

        page.addView(option(Prefs.ENABLED, R.string.option_enabled), gap(24));
        page.addView(option(Prefs.VIDEOS, R.string.option_videos), gap(4));
        page.addView(option(Prefs.KEEP_ON, R.string.option_keep_on), gap(4));
        page.addView(option(Prefs.REAL_SPEED, R.string.option_real_speed), gap(4));

        Button preview = button(getString(R.string.preview), ready);
        preview.setOnClickListener(v -> {
            if (!PopupService.preview()) Toast.makeText(this, R.string.preview_needs, Toast.LENGTH_LONG).show();
        });
        page.addView(preview, gap(20));
        page.addView(text(getString(R.string.popup_help), 13, SOFT), gap(10));
        Button reset = button(getString(R.string.reset), false);
        reset.setOnClickListener(v -> {
            Prefs.resetPlace(this);
            PopupService.placeAgain();
            Toast.makeText(this, R.string.reset_done, Toast.LENGTH_SHORT).show();
        });
        page.addView(reset, gap(14));
        page.addView(text(getString(R.string.privacy), 12, SOFT), gap(20));
    }

    private boolean canReadMusic() {
        return isOn("enabled_notification_listeners", MusicService.class);
    }

    private boolean canShowPopup() {
        return isOn(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, PopupService.class);
    }

    private boolean isOn(String setting, Class<?> service) {
        String on = Settings.Secure.getString(getContentResolver(), setting);
        if (on == null) return false;
        ComponentName self = new ComponentName(this, service);
        for (String name : on.split(":")) if (self.equals(ComponentName.unflattenFromString(name))) return true;
        return false;
    }

    private void openMusicAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            Intent direct = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    new ComponentName(this, MusicService.class).flattenToString());
            if (open(direct)) return;
        }
        open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
    }

    private void openPopupAccess() {
        // Most phones scroll to the app and highlight it; the others just open the list.
        String self = new ComponentName(this, PopupService.class).flattenToString();
        Bundle at = new Bundle();
        at.putString(":settings:fragment_args_key", self);
        open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", self).putExtra(":settings:show_fragment_args", at));
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }

    // ---- pieces of the page ---------------------------------------------------------------------

    private View step(boolean done, int title, int why, View.OnClickListener onClick) {
        LinearLayout card = card();
        card.addView(text((done ? "[x] " : "[ ] ") + getString(title), 15, done ? GREEN : CREAM));
        card.addView(text(getString(why), 13, SOFT), gap(6));
        if (!done) {
            Button b = button(getString(R.string.turn_on), true);
            b.setContentDescription(getString(R.string.turn_on) + ": " + getString(title));
            b.setOnClickListener(onClick);
            card.addView(b, gap(12));
        }
        return card;
    }

    private View help(int title, int body) {
        LinearLayout card = card();
        card.addView(text(getString(title), 14, AMBER));
        card.addView(text(getString(body), 13, SOFT), gap(6));
        Button b = button(getString(R.string.open_app_info), false);
        b.setOnClickListener(v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()))));
        card.addView(b, gap(12));
        return card;
    }

    private View option(String key, int label) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTypeface(mono);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        s.setTextColor(CREAM);
        s.setMinHeight(dp(48));
        s.setSwitchPadding(dp(16));
        s.setChecked(Prefs.get(this, key));
        s.setOnCheckedChangeListener((v, on) -> Prefs.of(this).edit().putBoolean(key, on).apply());
        return s;
    }

    private Button button(String label, boolean strong) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(mono);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTextColor(strong ? 0xFF1A120B : AMBER);
        b.setStateListAnimator(null);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(4));
        if (strong) shape.setColor(AMBER);
        else shape.setStroke(dp(1), AMBER);
        b.setBackground(shape);
        return b;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(CARD);
        shape.setCornerRadius(dp(4));
        card.setBackground(shape);
        return card;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTypeface(mono);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        return t;
    }

    private LinearLayout.LayoutParams gap(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
