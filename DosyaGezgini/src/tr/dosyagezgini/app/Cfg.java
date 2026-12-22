package tr.dosyagezgini.app;

import android.content.*;
import java.util.*;

/** Kişiselleştirme ayarları. Değişiklikten sonra touch() çağrılır; ana ekran dönüşte kendini yeniden kurar. */
final class Cfg {
    /** Sade ve Ayrıntılı düzenin tek seferde değiştirdiği anahtarlar; Sade'de hepsi kapalı, Ayrıntılı'da hepsi açık. */
    static final String[] MODE = {"gezinme", "sekmeler", "basliklar", "cubuk", "durum"};
    static final String[] SIZES = {"Küçük", "Normal", "Büyük", "Çok büyük"};
    static final float[] ZOOM = {.88f, 1f, 1.18f, 1.4f};
    static final String[] ACCENT = {"Mavi", "Yeşil", "Turkuaz", "Mor", "Pembe", "Turuncu", "Gri"};
    static final int[] LIGHT = {0xFF1565C0, 0xFF2E7D32, 0xFF00796B, 0xFF6A3FB5, 0xFFC2185B, 0xFFB84A00, 0xFF455A64};
    static final int[] DARK = {0xFF7AB8FF, 0xFF81C784, 0xFF4DB6AC, 0xFFB39DDB, 0xFFF48FB1, 0xFFFFB74D, 0xFFB0BEC5};
    static final String[] FOLDER = {"Sarı", "Mavi", "Yeşil", "Turkuaz", "Mor", "Pembe", "Kırmızı", "Gri"};
    static final int[] FOLDERS = {0xFFFFCA45, 0xFF64B5F6, 0xFF81C784, 0xFF4DB6AC, 0xFFB39DDB, 0xFFF48FB1, 0xFFE57373, 0xFFB0BEC5};
    private static final Set<String> ON = new HashSet<String>(Arrays.asList("yazi", "ayrinti", "sor", "gecmis"));
    static int version;

    static void touch() { version++; }
    static boolean on(Context c, String k) { return Ui.prefs(c).getBoolean(k, ON.contains(k)); }
    static int num(Context c, String k, int def, int count) { int v = Ui.prefs(c).getInt(k, def); return v < 0 || v >= count ? def : v; }
    static float zoom(Context c) { return ZOOM[num(c, "boyut", 1, ZOOM.length)]; }
    static int accent(Context c) { return num(c, "renk", 0, LIGHT.length); }

    /** 0 sade, 1 ayrıntılı, -1 kullanıcının kendi karışımı */
    static int mode(Context c) {
        int n = 0; for (String k : MODE) if (on(c, k)) n++;
        return n == 0 ? 0 : n == MODE.length ? 1 : -1;
    }
    static void mode(Context c, boolean full) {
        SharedPreferences.Editor e = Ui.prefs(c).edit(); for (String k : MODE) e.putBoolean(k, full); e.apply(); touch();
    }

    // ---- klasör renkleri ----
    private static SharedPreferences colors(Context c) { return c.getSharedPreferences("klasor", 0); }
    static int folder(Context c, String path) {
        int i = colors(c).getInt(path, -1);
        return FOLDERS[i < 0 || i >= FOLDERS.length ? num(c, "klasorrenk", 0, FOLDERS.length) : i];
    }
    /** @param i renk sırası; -1 genel renge döndürür */
    static void folder(Context c, String path, int i) {
        SharedPreferences.Editor e = colors(c).edit(); if (i < 0) e.remove(path); else e.putInt(path, i); e.apply();
    }
    static void renamed(Context c, String from, String to) {
        int i = colors(c).getInt(from, -1);
        if (i >= 0) { folder(c, from, -1); folder(c, to, i); }
    }

    // ---- son kullanılanlar ----
    static List<String> recent(Context c) {
        return Order.paths(Ui.prefs(c).getString("son", ""));
    }
    static void used(Context c, String path) {
        if (!on(c, "gecmis") || path.indexOf('\n') >= 0) return;
        List<String> l = recent(c); l.remove(path); l.add(0, path);
        Ui.prefs(c).edit().putString("son", Order.join(l.subList(0, Math.min(50, l.size())))).apply();
    }
    static void forget(Context c) { Ui.prefs(c).edit().remove("son").apply(); }
}
