package tr.dosyagezgini.app;

import android.app.Activity;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Renkler ve küçük arayüz yardımcıları. */
final class Ui {
    final Activity a; final boolean dark; final float d;
    final int bg, panel, line, text, dim, accent, sel;

    Ui(Activity a) {
        this.a = a;
        dark = isDark(a);
        d = a.getResources().getDisplayMetrics().density;
        bg = dark ? 0xFF1B1D21 : 0xFFEEF2F7;
        panel = dark ? 0xFF25282D : 0xFFFFFFFF;
        line = dark ? 0xFF383C43 : 0xFFD9DFE7;
        text = dark ? 0xFFECEEF1 : 0xFF1C2430;
        dim = dark ? 0xFFA3AAB5 : 0xFF5C6878;
        accent = dark ? 0xFF7AB8FF : 0xFF1565C0;
        sel = dark ? 0xFF2F4865 : 0xFFD3E6FB;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("ayar", 0); }

    static boolean isDark(Context c) {
        int t = prefs(c).getInt("tema", 0);
        if (t != 0) return t == 2;
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    void bars() {
        Window w = a.getWindow();
        w.setStatusBarColor(bg);
        int f = 0;
        if (!dark) f |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            w.setNavigationBarColor(bg);
            if (!dark) f |= 0x10; // SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        w.getDecorView().setSystemUiVisibility(f);
    }

    int dp(float v) { return Math.round(v * d); }

    Drawable icon(int res, int color) {
        Drawable x = a.getDrawable(res).mutate();
        x.setTint(color);
        return x;
    }

    GradientDrawable round(int color, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(dp(r));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    Drawable ripple(Drawable base) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x33FFFFFF : 0x22000000), base, round(0xFFFFFFFF, 6, 0));
    }

    TextView label(String s, float sp, int color) {
        TextView t = new TextView(a);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return t;
    }

    ImageButton button(int res, String desc, View.OnClickListener l) {
        ImageButton b = new ImageButton(a);
        b.setImageDrawable(icon(res, text));
        b.setBackground(ripple(null));
        b.setContentDescription(desc);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        return b;
    }

    static void enable(View v, boolean on) { v.setEnabled(on); v.setAlpha(on ? 1f : .35f); }

    LinearLayout row() { LinearLayout l = new LinearLayout(a); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    LinearLayout col() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lp(int w, int h, float g) { return new LinearLayout.LayoutParams(w, h, g); }

    void toast(String s) { Toast.makeText(a, s, Toast.LENGTH_LONG).show(); }

    /** Dosya türünü renk ve uzantı yazısıyla gösteren sayfa simgesi. */
    static final class FileIcon extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final Path path = new Path(); final int color; final String ext;
        FileIcon(int color, String ext) { this.color = color; this.ext = ext.length() > 4 ? ext.substring(0, 4) : ext; }
        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            float s = Math.min(b.width(), b.height()) / 48f;
            c.save();
            c.translate(b.left + (b.width() - 48 * s) / 2, b.top + (b.height() - 48 * s) / 2);
            c.scale(s, s);
            path.reset(); path.moveTo(10, 4); path.lineTo(29, 4); path.lineTo(39, 14); path.lineTo(39, 44); path.lineTo(10, 44); path.close();
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); c.drawPath(path, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.4f); p.setColor(0xFFAEB8C4); c.drawPath(path, p);
            p.setStyle(Paint.Style.FILL);
            path.reset(); path.moveTo(29, 4); path.lineTo(39, 14); path.lineTo(29, 14); path.close(); c.drawPath(path, p);
            p.setColor(color); c.drawRect(6, 23, 42, 38, p);
            if (ext.length() > 0) {
                p.setColor(0xFFFFFFFF); p.setTypeface(Typeface.DEFAULT_BOLD); p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(ext.length() > 3 ? 11.5f : 13f);
                c.drawText(ext.toUpperCase(java.util.Locale.ROOT), 24, 35, p);
            }
            c.restore();
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
