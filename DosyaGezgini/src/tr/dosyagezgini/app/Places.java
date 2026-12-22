package tr.dosyagezgini.app;

import android.content.*;
import android.os.Environment;
import java.io.File;
import java.util.*;

/** Kenar çubuğundaki yerler: hazır klasörler ve kullanıcının sabitledikleri, kullanıcının sırasıyla. */
final class Places {
    static final class Place {
        final String key, name, loc; final int icon; final boolean pinned;
        Place(String k, String n, String l, int i, boolean p) { key = k; name = n; loc = l; icon = i; pinned = p; }
    }

    static File pc() { return new File(Environment.getExternalStorageDirectory(), "PC"); }

    static LinkedHashMap<String, Place> all(Context c) {
        LinkedHashMap<String, Place> r = new LinkedHashMap<String, Place>();
        File e = Environment.getExternalStorageDirectory(), d = new File(pc(), "01_Masaustu");
        if (Cfg.on(c, "gecmis")) r.put("@son", new Place("@son", "Son kullanılanlar", MainActivity.RECENT, R.drawable.ic_clock, false));
        if (d.isDirectory()) r.put("@masaustu", new Place("@masaustu", "Masaüstü", d.getPath(), R.drawable.ic_pc, false));
        if (pc().isDirectory()) r.put("@pc", new Place("@pc", "PC klasörüm", pc().getPath(), R.drawable.ic_outline, false));
        int[] ic = {R.drawable.ic_download, R.drawable.ic_doc, R.drawable.ic_image, R.drawable.ic_camera, R.drawable.ic_music, R.drawable.ic_video};
        String[] n = {"İndirilenler", "Belgeler", "Resimler", "Kamera", "Müzik", "Videolar"}, f = {"Download", "Documents", "Pictures", "DCIM", "Music", "Movies"};
        for (int i = 0; i < f.length; i++) { File x = new File(e, f[i]); if (x.isDirectory()) r.put("@" + f[i], new Place("@" + f[i], n[i], x.getPath(), ic[i], false)); }
        for (String s : pins(c)) r.put(s, new Place(s, new File(s).getName(), s, R.drawable.ic_pin, true));
        return r;
    }
    static LinkedHashMap<String, Boolean> order(Context c) { return Order.parse(Ui.prefs(c).getString("kenar", null), all(c).keySet(), null); }
    static List<Place> shown(Context c) {
        Map<String, Place> a = all(c); List<Place> r = new ArrayList<Place>();
        for (String k : Order.shown(order(c))) r.add(a.get(k));
        return r;
    }

    static List<String> pins(Context c) {
        return Order.paths(Ui.prefs(c).getString("sabit", ""));
    }
    static void pin(Context c, String path, boolean on) {
        List<String> l = pins(c); l.remove(path); if (on) l.add(path);
        SharedPreferences.Editor e = Ui.prefs(c).edit().putString("sabit", Order.join(l));
        String k = Ui.prefs(c).getString("kenar", null);
        if (on && k != null) e.putString("kenar", lines(k, "-" + path, path)); // daha önce gizlenmişse yeniden göster
        e.apply();
    }
    static void hide(Context c, Place p) {
        if (p.pinned) { pin(c, p.loc, false); return; }
        LinkedHashMap<String, Boolean> m = order(c); m.put(p.key, false);
        Ui.prefs(c).edit().putString("kenar", Order.format(m)).apply();
    }
    /** Yeniden adlandırılan klasörün sabitlemesi ve rengi korunsun. */
    static void renamed(Context c, String from, String to) {
        Cfg.renamed(c, from, to);
        SharedPreferences p = Ui.prefs(c); SharedPreferences.Editor e = p.edit().putString("sabit", lines(p.getString("sabit", ""), from, to));
        String k = p.getString("kenar", null); if (k != null) e.putString("kenar", lines(k, from, to));
        e.apply();
    }
    private static String lines(String s, String from, String to) {
        List<String> l = new ArrayList<String>(); for (String x : s.split("\n")) if (x.trim().length() > 0) l.add(x.equals(from) ? to : x);
        return Order.join(l);
    }
}
