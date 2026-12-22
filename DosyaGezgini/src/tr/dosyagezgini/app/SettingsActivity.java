package tr.dosyagezgini.app;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

/** Ayarlar ve kişiselleştirme. Her değişiklik hemen kaydedilir. */
public class SettingsActivity extends Activity {
    interface Pick { void done(int i); }
    private Ui ui; private SharedPreferences prefs; private LinearLayout list; private ScrollView scroll; private AlertDialog open;

    @Override protected void onCreate(Bundle b) {
        Ui.theme(this);
        super.onCreate(b);
        prefs = Ui.prefs(this); ui = new Ui(this); ui.bars();
        LinearLayout root = ui.col(), top = ui.row(); root.setBackgroundColor(ui.panel); top.setBackgroundColor(ui.bg);
        top.addView(ui.button(R.drawable.ic_back, "Geri", new View.OnClickListener() { @Override public void onClick(View v) { finish(); } }), Ui.lp(ui.dp(52), ui.dp(52)));
        top.addView(ui.label("Ayarlar", 19, ui.text), Ui.lp(0, -2, 1));
        root.addView(top);
        scroll = new ScrollView(this); scroll.setId(1); list = ui.col(); list.setPadding(0, 0, 0, ui.dp(32)); scroll.addView(list);
        root.addView(scroll, Ui.lp(-1, 0, 1));
        setContentView(root);
        fill();
        String part = getIntent().getStringExtra("bolum");
        if (b == null && part != null) { if (part.equals("kenar")) editPlaces(); else if (part.equals("cubuk")) editBar(); }
    }
    @Override protected void onDestroy() { if (open != null) open.dismiss(); super.onDestroy(); }

    private void show(AlertDialog.Builder b) { open = b.show(); }
    private void put(String k, int v) { prefs.edit().putInt(k, v).apply(); Cfg.touch(); }
    private void refill() { final int y = scroll.getScrollY(); fill(); scroll.post(new Runnable() { @Override public void run() { scroll.scrollTo(0, y); } }); }

    private void fill() {
        list.removeAllViews();
        section("Düzen");
        LinearLayout m = new LinearLayout(this); m.setPadding(ui.dp(16), 0, ui.dp(8), ui.dp(4));
        card(m, "Sade", "Az düğme, büyük alan. Komutlar gerektiğinde çıkar.", false);
        card(m, "Ayrıntılı", "Sekmeler, gezinme düğmeleri, sütunlar ve komut çubuğu hep görünür.", true);
        list.addView(m);
        if (Cfg.mode(this) < 0) note("Şu an kendi düzenini kullanıyorsun. Bir düzen seçersen aşağıdaki \"Ekranda görünenler\" ona göre ayarlanır.");

        section("Görünüm");
        pick("Tema", new String[]{"Telefonla aynı", "Açık", "Koyu"}, Cfg.num(this, "tema", 0, 3), new Pick() { @Override public void done(int i) { put("tema", i); recreate(); } });
        pick("Yazı ve simge boyutu", Cfg.SIZES, Cfg.num(this, "boyut", 1, 4), new Pick() { @Override public void done(int i) { put("boyut", i); recreate(); } });
        toggle("Yüksek karşıtlık", "Yazıları ve çizgileri belirginleştirir", "kontrast", true);
        swatches("Vurgu rengi", ui.dark ? Cfg.DARK : Cfg.LIGHT, Cfg.ACCENT, Cfg.accent(this), new Pick() { @Override public void done(int i) { put("renk", i); recreate(); } });
        swatches("Klasör rengi", Cfg.FOLDERS, Cfg.FOLDER, Cfg.num(this, "klasorrenk", 0, Cfg.FOLDERS.length), new Pick() { @Override public void done(int i) { put("klasorrenk", i); refill(); } });
        pick("Dosya görünümü", new String[]{"Liste", "Simgeler"}, prefs.getBoolean("simge", false) ? 1 : 0, new Pick() { @Override public void done(int i) { prefs.edit().putBoolean("simge", i == 1).apply(); Cfg.touch(); refill(); } });

        section("Ekranda görünenler");
        toggle("Gezinme düğmeleri", "Geri, ileri, üst klasör ve yenile", "gezinme", false);
        toggle("Sekme çubuğu", "Kapalıyken yalnız birden çok sekme varsa görünür", "sekmeler", false);
        toggle("Sütun başlıkları", "Ada, tarihe, türe ve boyuta dokunarak sırala", "basliklar", false);
        toggle("Komut çubuğu hep açık", "Kapalıyken yalnız dosya seçince çıkar", "cubuk", false);
        toggle("Durum çubuğu", "Öğe sayısı ve seçimin boyutu", "durum", false);
        toggle("Düğme yazıları", "Komut simgelerinin altındaki adlar", "yazi", false);
        toggle("Tarih ve boyut", "Dosya adının altındaki ikinci satır", "ayrinti", false);
        toggle("Gizli dosyalar", "Adı nokta ile başlayanlar", "gizli", false);

        section("Düzenle");
        row("Komut çubuğu", "Düğmeleri seç ve sırala", new View.OnClickListener() { @Override public void onClick(View v) { editBar(); } });
        row("Kenar çubuğu", "Yerleri seç ve sırala", new View.OnClickListener() { @Override public void onClick(View v) { editPlaces(); } });
        startRow();

        section("Davranış");
        toggle("Silmeden önce sor", "Kapalıyken doğrudan geri dönüşüm kutusuna taşınır; geri alınabilir", "sor", false);
        toggle("Son kullanılanları tut", "Liste yalnız telefonunda durur", "gecmis", false);
        row("Varsayılan ayarlara dön", "Dosyalarına ve sabitlediğin klasörlere dokunmaz", new View.OnClickListener() { @Override public void onClick(View v) { reset(); } });
    }

    private void section(String s) { TextView t = ui.label(s, 14, ui.accent); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); t.setPadding(ui.dp(16), ui.dp(22), ui.dp(16), ui.dp(8)); list.addView(t); }
    private void note(String s) { TextView t = ui.label(s, 13, ui.dim); t.setSingleLine(false); t.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(4)); list.addView(t); }

    private void card(LinearLayout to, String s, String d, final boolean full) {
        boolean on = Cfg.mode(this) == (full ? 1 : 0);
        LinearLayout c = ui.col(); int p = ui.dp(14); c.setPadding(p, p, p, p);
        c.setBackground(ui.ripple(ui.round(on ? ui.sel : ui.bg, 12, on ? ui.accent : ui.line)));
        TextView t = ui.label(s + (on ? "  ✓" : ""), 16.5f, ui.text); t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); c.addView(t);
        t = ui.label(d, 13, ui.dim); t.setSingleLine(false); t.setPadding(0, ui.dp(4), 0, 0); c.addView(t);
        c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { Cfg.mode(SettingsActivity.this, full); refill(); } });
        LinearLayout.LayoutParams l = Ui.lp(0, -1, 1); l.rightMargin = ui.dp(8); to.addView(c, l);
    }

    private LinearLayout base(String s, String d) {
        LinearLayout r = ui.row(); r.setMinimumHeight(ui.dp(60)); r.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9)); r.setBackground(ui.ripple(null));
        LinearLayout t = ui.col(); TextView n = ui.label(s, 16, ui.text); n.setSingleLine(false); t.addView(n);
        if (d != null) { n = ui.label(d, 13, ui.dim); n.setSingleLine(false); t.addView(n); }
        r.addView(t, Ui.lp(0, -2, 1)); list.addView(r); return r;
    }
    private void row(String s, String d, View.OnClickListener l) { base(s, d).setOnClickListener(l); }

    private void toggle(String s, String d, final String key, final boolean look) {
        LinearLayout r = base(s, d); final boolean on = Cfg.on(this, key);
        Switch w = new Switch(this); w.setChecked(on); w.setClickable(false); w.setFocusable(false);
        r.addView(w); r.setContentDescription(s + ", " + (on ? "açık" : "kapalı") + ". " + d);
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) {
            prefs.edit().putBoolean(key, !on).apply(); if (key.equals("gecmis") && on) Cfg.forget(SettingsActivity.this); Cfg.touch(); if (look) recreate(); else refill(); } });
    }

    private void pick(final String s, final String[] n, final int cur, final Pick p) {
        row(s, n[cur], new View.OnClickListener() { @Override public void onClick(View v) {
            show(new AlertDialog.Builder(SettingsActivity.this).setTitle(s).setSingleChoiceItems(n, cur, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int i) { d.dismiss(); if (i != cur) p.done(i); } }).setNegativeButton("Vazgeç", null)); } });
    }

    private void swatches(String s, int[] colors, String[] names, int cur, Pick p) {
        LinearLayout c = ui.col(); c.setPadding(ui.dp(16), ui.dp(9), 0, ui.dp(9)); c.addView(ui.label(s, 16, ui.text));
        c.addView(swatchRow(ui, colors, names, cur, p)); list.addView(c);
    }
    static View swatchRow(Ui ui, int[] colors, String[] names, int cur, final Pick p) {
        LinearLayout r = ui.row(); r.setPadding(0, ui.dp(6), 0, ui.dp(2)); HorizontalScrollView h = new HorizontalScrollView(ui.a); h.setHorizontalScrollBarEnabled(false); h.addView(r);
        for (int i = 0; i < colors.length; i++) {
            final int n = i; FrameLayout f = new FrameLayout(ui.a); View v = new View(ui.a);
            v.setBackground(ui.round(colors[i], 16, 0)); f.addView(v, new FrameLayout.LayoutParams(ui.dp(32), ui.dp(32), Gravity.CENTER));
            if (i == cur) f.setBackground(ui.round(0, 21, ui.text));
            f.setContentDescription(names[i] + (i == cur ? ", seçili" : ""));
            f.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { p.done(n); } });
            LinearLayout.LayoutParams l = Ui.lp(ui.dp(42), ui.dp(42)); l.rightMargin = ui.dp(6); r.addView(f, l);
        }
        return h;
    }

    private void startRow() {
        final List<String> names = new ArrayList<String>(), locs = new ArrayList<String>();
        names.add("Bu Bilgisayar"); locs.add(MainActivity.HOME);
        for (Places.Place p : Places.all(this).values()) { names.add(p.name); locs.add(p.loc); }
        String now = getIntent().getStringExtra("yer"), cur = prefs.getString("baslangic", MainActivity.HOME);
        if (now != null && !locs.contains(now)) { names.add("Açık klasör: " + new File(now).getName()); locs.add(now); }
        if (!locs.contains(cur)) { names.add(new File(cur).getName()); locs.add(cur); }
        pick("Açılış yeri", names.toArray(new String[0]), locs.indexOf(cur), new Pick() { @Override public void done(int i) { prefs.edit().putString("baslangic", locs.get(i)).apply(); refill(); } });
    }

    private void editBar() {
        Map<String, String> n = new HashMap<String, String>(); Map<String, Integer> ic = new HashMap<String, Integer>();
        for (Cmds.Cmd c : Cmds.ALL) { n.put(c.key, c.name); ic.put(c.key, c.icon); }
        arrange("Komut çubuğu", "cubukduzen", Cmds.bar(prefs.getString("cubukduzen", null)), n, ic);
    }
    private void editPlaces() {
        Map<String, String> n = new HashMap<String, String>(); Map<String, Integer> ic = new HashMap<String, Integer>();
        for (Places.Place p : Places.all(this).values()) { n.put(p.key, p.name); ic.put(p.key, p.icon); }
        arrange("Kenar çubuğu", "kenar", Places.order(this), n, ic);
    }

    /** İşaretle ve oklarla sırala penceresi. */
    private void arrange(String title, final String pref, LinkedHashMap<String, Boolean> m, final Map<String, String> names, final Map<String, Integer> icons) {
        final List<String> keys = new ArrayList<String>(m.keySet()); final Set<String> on = new HashSet<String>(Order.shown(m));
        final LinearLayout l = ui.col(); l.setPadding(ui.dp(12), ui.dp(8), ui.dp(4), 0); ScrollView s = new ScrollView(this); s.addView(l);
        final Runnable[] draw = new Runnable[1];
        draw[0] = new Runnable() { @Override public void run() {
            l.removeAllViews();
            for (int i = 0; i < keys.size(); i++) {
                final int n = i; final String k = keys.get(i); LinearLayout r = ui.row();
                CheckBox c = new CheckBox(SettingsActivity.this); c.setChecked(on.contains(k)); c.setText(names.get(k)); c.setTextSize(15 * ui.z); c.setTextColor(ui.text);
                c.setCompoundDrawablePadding(ui.dp(8));
                c.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() { @Override public void onCheckedChanged(CompoundButton b, boolean x) { if (x) on.add(k); else on.remove(k); } });
                r.addView(c, Ui.lp(0, -2, 1));
                ImageView g = new ImageView(SettingsActivity.this); g.setImageDrawable(ui.icon(icons.get(k), ui.dim)); r.addView(g, Ui.lp(ui.dp(20), ui.dp(20)));
                for (int d = -1; d <= 1; d += 2) {
                    final int to = i + d;
                    ImageButton b = ui.button(R.drawable.ic_up, names.get(k) + (d < 0 ? ": yukarı taşı" : ": aşağı taşı"), new View.OnClickListener() { @Override public void onClick(View v) { Collections.swap(keys, n, to); draw[0].run(); } });
                    if (d > 0) b.setRotation(180);
                    Ui.enable(b, to >= 0 && to < keys.size()); r.addView(b, Ui.lp(ui.dp(42), ui.dp(46)));
                }
                l.addView(r);
            }
        } };
        draw[0].run();
        show(new AlertDialog.Builder(this).setTitle(title).setView(s).setNegativeButton("Vazgeç", null)
            .setNeutralButton("Varsayılan", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) { prefs.edit().remove(pref).apply(); Cfg.touch(); } })
            .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                LinkedHashMap<String, Boolean> r = new LinkedHashMap<String, Boolean>(); for (String k : keys) r.put(k, on.contains(k));
                prefs.edit().putString(pref, Order.format(r)).apply(); Cfg.touch(); } }));
    }

    private void reset() {
        show(new AlertDialog.Builder(this).setTitle("Varsayılan ayarlara dönülsün mü?").setMessage("Düzen, renkler, boyut, komut çubuğu ve kenar çubuğu sırası ilk haline döner.")
            .setNegativeButton("Vazgeç", null).setPositiveButton("Varsayılana dön", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                prefs.edit().clear().putString("sabit", prefs.getString("sabit", "")).putString("son", prefs.getString("son", "")).apply(); Cfg.touch(); recreate(); } }));
    }
}
