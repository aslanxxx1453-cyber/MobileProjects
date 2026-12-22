package tr.dosyagezgini.app;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.text.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final String HOME = "::pc", TRASH = "::kutu";
    static final String[] LAYOUT = {"00_Gelen", "01_Masaustu", "02_Belgeler/Kimlik_Resmi", "02_Belgeler/Finans/Faturalar", "02_Belgeler/Finans/Banka",
        "02_Belgeler/Finans/Vergi", "02_Belgeler/Saglik", "02_Belgeler/Ev_Arac/Kira", "02_Belgeler/Ev_Arac/Sigorta", "02_Belgeler/Ev_Arac/Garanti",
        "02_Belgeler/Notlar", "03_Is_Okul/Aktif", "03_Is_Okul/Biten", "03_Is_Okul/Sablonlar", "04_Resimler/Aile", "04_Resimler/Seyahat",
        "04_Resimler/Ekran_Goruntuleri", "04_Resimler/Duvar_Kagitlari", "05_Videolar/Kisisel", "05_Videolar/Film_Dizi", "06_Muzik_Ses/Muzik",
        "06_Muzik_Ses/Podcast", "06_Muzik_Ses/Ses_Kayitlari", "07_Kitaplar", "08_Programlar/APK", "08_Programlar/Ayarlar", "09_Yedekler/WhatsApp",
        "09_Yedekler/Rehber", "09_Yedekler/Telefon", "99_Arsiv/2025", "99_Arsiv/2026"};

    static final class Tab {
        final ArrayList<String> hist = new ArrayList<String>(); int pos; String query;
        final HashMap<String, Integer> scroll = new HashMap<String, Integer>();
        Tab(String l) { hist.add(l); }
        String loc() { return hist.get(pos); }
        void go(String l) { while (hist.size() > pos + 1) hist.remove(hist.size() - 1); hist.add(l); pos++; }
    }
    static final class Entry {
        final File file; final String name, ext; final boolean dir; final long len, mod; String sub; FileOps.Trashed trashed;
        Entry(File f) { file = f; name = f.getName(); dir = f.isDirectory(); ext = dir ? "" : FileOps.ext(name); len = dir ? 0 : f.length(); mod = f.lastModified(); }
        String key() { return file.getPath(); }
    }
    interface Op { void run(FileOps.Progress p) throws Exception; }
    interface Text { String done(String s); }

    // Etkinlik yeniden oluşsa da sekmeler ve pano korunur.
    static final List<Tab> tabs = new ArrayList<Tab>(); static int cur;
    /** Ana ekran kısayolundan gelen, açılmayı bekleyen klasör yolu. */
    static String pending;
    static final List<File> clip = new ArrayList<File>(); static boolean clipCut;

    private Ui ui; private SharedPreferences prefs; private boolean wide, built, hidden, grid, desc; private int sort;
    private List<Volumes.Vol> vols = new ArrayList<Volumes.Vol>();
    private List<Entry> items = new ArrayList<Entry>();
    private final LinkedHashSet<String> sel = new LinkedHashSet<String>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(), work = Executors.newSingleThreadExecutor(), finder = Executors.newSingleThreadExecutor();
    private final Handler h = new Handler(Looper.getMainLooper());
    private FileOps.Progress searching; private int gen, meta, anchorPos = -1; private boolean busy, dead;
    private final DateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", new Locale("tr"));

    private FrameLayout root, body, drawer; private LinearLayout tabRow, address, header, cmdRow, navPane; private HorizontalScrollView addrScroll, tabScroll;
    private EditText edit; private boolean editSearch; private FrameLayout addrBox; private ScrollView home;
    private Files list; private TextView empty, status; private final Adapter adapter = new Adapter();
    private ImageButton bBack, bFwd, bUp;

    // ================= yaşam döngüsü =================
    @Override protected void onCreate(Bundle b) {
        setTheme(Ui.isDark(this) ? R.style.Dark : R.style.Light);
        super.onCreate(b);
        prefs = Ui.prefs(this);
        hidden = prefs.getBoolean("gizli", false); grid = prefs.getBoolean("simge", false); sort = prefs.getInt("sira", 0); desc = prefs.getBoolean("ters", false);
        ui = new Ui(this); ui.bars();
        if (tabs.isEmpty()) { tabs.add(new Tab(HOME)); cur = 0; }
        showCrash();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!access()) { built = false; gate(); return; }
        vols = Volumes.list(this);
        String p = pending; pending = null;
        if (p != null && !new File(p).isDirectory()) { ui.toast("Klasör bulunamadı: " + p + "\nTaşınmış, silinmiş ya da kartı çıkarılmış olabilir."); p = null; }
        if (p != null) { if (built) { keepScroll(); drawer(false); } stopSearch(); shortcutTab(p); }
        if (!built) build(); else if (p != null) moved(); else { fillNav(); load(); }
    }

    @Override protected void onDestroy() {
        dead = true;
        if (searching != null) searching.cancelled = true;
        io.shutdown(); work.shutdown(); finder.shutdown();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (Ui.isDark(this) != ui.dark && !busy) { recreate(); return; }
        if (built) { keepScroll(); build(); }
    }

    private void showCrash() {
        final File f = new File(getFilesDir(), "crash.txt");
        if (!f.exists()) return;
        try {
            final String s = FileOps.readText(f);
            f.delete();
            new AlertDialog.Builder(this).setTitle("Uygulama geçen sefer beklenmedik biçimde kapandı")
                .setMessage(s.length() > 1500 ? s.substring(0, 1500) : s).setNegativeButton("Kapat", null)
                .setPositiveButton("Hatayı kopyala", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) { toClipboard(s); } }).show();
        } catch (Exception ignored) { }
    }

    // ================= izin =================
    private boolean access() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { return (Boolean) Environment.class.getMethod("isExternalStorageManager").invoke(null); } catch (Exception e) { return false; }
        }
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void gate() {
        LinearLayout l = ui.col();
        l.setGravity(Gravity.CENTER); l.setBackgroundColor(ui.bg);
        int p = ui.dp(28); l.setPadding(p, p, p, p);
        ImageView i = new ImageView(this); i.setImageResource(R.drawable.folder);
        l.addView(i, Ui.lp(ui.dp(96), ui.dp(96)));
        TextView t = ui.label("Dosyalarına erişim izni gerekiyor", 20, ui.text);
        t.setSingleLine(false); t.setGravity(Gravity.CENTER); t.setTypeface(Typeface.DEFAULT_BOLD); l.addView(t);
        t = ui.label(Build.VERSION.SDK_INT >= 30 ? "Açılan ekranda \"Tüm dosyaları yönetme erişimine izin ver\" anahtarını aç ve geri dön. Uygulamanın internet izni yoktur; dosyaların telefonundan çıkmaz."
            : "Klasörlerini gösterebilmek için depolama iznine ihtiyaç var. Uygulamanın internet izni yoktur; dosyaların telefonundan çıkmaz.", 15, ui.dim);
        t.setSingleLine(false); t.setGravity(Gravity.CENTER); t.setPadding(0, ui.dp(12), 0, ui.dp(20)); l.addView(t);
        Button b = new Button(this); b.setText("İzin ver");
        b.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { ask(); } });
        l.addView(b, Ui.lp(-2, -2));
        setContentView(l);
    }

    private void ask() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Uri.parse("package:" + getPackageName()))); }
            catch (Exception e) {
                try { startActivity(new Intent("android.settings.MANAGE_ALL_FILES_ACCESS_PERMISSION")); }
                catch (Exception x) { ui.toast("Ayarlar > Uygulamalar > Özel erişim > Tüm dosyalara erişim bölümünden izin ver."); }
            }
        } else requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
    }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        if (!access() && !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); } catch (Exception ignored) { }
        }
    }

    // ================= komutlar =================
    static final int BACK = 1, FWD = 2, UP = 3, REFRESH = 4, MENU = 5, SEARCH = 6, NEWTAB = 7, NEW = 8, CUT = 9, COPY = 10, PASTE = 11, RENAME = 12, SHARE = 13, DEL = 14,
        SORT = 15, VIEW = 16, MORE = 17, RESTORE = 18, PURGE = 19, EMPTY = 20, ALL = 21, INVERT = 22, ZIP = 23, UNZIP = 24, OPENWITH = 25, PIN = 26, PATH = 27, PROPS = 28,
        HIDDEN = 29, THEME = 30, SETUP = 31, EDITPATH = 32, NEWDIR = 33, NEWTXT = 34, OPEN = 35, OPENTAB = 36, UNPIN = 37, NOTEPAD = 38, TOHOME = 39;

    private View.OnClickListener cmd(final int id) { return new View.OnClickListener() { @Override public void onClick(View v) { run(id, v); } }; }

    private void run(int id, View v) {
        Tab t = tab();
        switch (id) {
            case BACK: if (t.query != null) endSearch(); else if (t.pos > 0) { keepScroll(); t.pos--; moved(); } break;
            case FWD: if (t.pos < t.hist.size() - 1) { keepScroll(); endQuery(); t.pos++; moved(); } break;
            case UP: up(); break;
            case REFRESH: vols = Volumes.list(this); fillNav(); if (t.query != null) search(t.query); else load(); break;
            case MENU: drawer(drawer.getVisibility() != View.VISIBLE); break;
            case SEARCH: editMode(true); break;
            case EDITPATH: editMode(false); break;
            case NEWTAB: openTab(HOME); break;
            case NEW: { PopupMenu m = popup(v); add(m, NEWDIR, "Klasör"); add(m, NEWTXT, "Metin belgesi"); m.show(); break; }
            case NEWDIR: create(true); break;
            case NEWTXT: create(false); break;
            case CUT: case COPY:
                if (sel.isEmpty()) break;
                clip.clear(); for (Entry e : chosen()) clip.add(e.file);
                clipCut = id == CUT; ui.toast(clip.size() + " öğe " + (clipCut ? "kesildi" : "kopyalandı") + ". Hedef klasörde Yapıştır'a dokun."); clearSel(); break;
            case PASTE: paste(); break;
            case RENAME: rename(); break;
            case SHARE: share(); break;
            case DEL: delete(false); break;
            case PURGE: delete(true); break;
            case RESTORE: restore(); break;
            case EMPTY: emptyTrash(); break;
            case SORT: sortMenu(v); break;
            case VIEW: keepScroll(); grid = !grid; prefs.edit().putBoolean("simge", grid).apply(); applyView(); refreshCmds(); break;
            case MORE: more(v); break;
            case ALL: sel.clear(); for (Entry e : items) sel.add(e.key()); selChanged(); break;
            case INVERT: { LinkedHashSet<String> n = new LinkedHashSet<String>(); for (Entry e : items) if (!sel.contains(e.key())) n.add(e.key()); sel.clear(); sel.addAll(n); selChanged(); break; }
            case ZIP: zip(); break;
            case UNZIP: if (single() != null) unzip(single().file); break;
            case OPEN: if (single() != null) open(single()); break;
            case OPENTAB: if (single() != null) openTab(single().file.getPath()); break;
            case OPENWITH: if (single() != null) view(single().file, true); break;
            case NOTEPAD: if (single() != null) notepad(single().file); break;
            case PIN: for (Entry e : chosen()) if (e.dir) pin(e.file.getPath(), true); clearSel(); break;
            case UNPIN: for (Entry e : chosen()) if (e.dir) pin(e.file.getPath(), false); clearSel(); break;
            case TOHOME: toHome(); break;
            case PATH: { StringBuilder b = new StringBuilder(); if (sel.isEmpty()) b.append(t.loc()); else for (String s : sel) b.append(b.length() > 0 ? "\n" : "").append(s); toClipboard(b.toString()); break; }
            case PROPS: props(); break;
            case HIDDEN: hidden = !hidden; prefs.edit().putBoolean("gizli", hidden).apply(); if (t.query != null) search(t.query); else load(); break;
            case THEME: theme(); break;
            case SETUP: setup(); break;
        }
    }

    private Tab tab() { return tabs.get(cur); }
    private boolean isDir(String l) { return !l.startsWith("::"); }
    private boolean canWrite() { return isDir(tab().loc()) && tab().query == null; }
    private List<Entry> chosen() { List<Entry> r = new ArrayList<Entry>(); for (Entry e : items) if (sel.contains(e.key())) r.add(e); return r; }
    private Entry single() { List<Entry> c = chosen(); return c.size() == 1 ? c.get(0) : null; }
    private static List<File> files(List<Entry> l) { List<File> r = new ArrayList<File>(); for (Entry e : l) r.add(e.file); return r; }

    // ================= gezinme =================
    void go(String loc) {
        drawer(false);
        keepScroll(); endQuery();
        if (!tab().loc().equals(loc)) tab().go(loc);
        moved();
    }
    private void openTab(String loc) { drawer(false); keepScroll(); stopSearch(); tabs.add(new Tab(loc)); cur = tabs.size() - 1; moved(); }
    /** Kısayolun klasörü açık bir sekmedeyse ona geçer, değilse yeni sekme açar. */
    private void shortcutTab(String p) {
        for (int i = 0; i < tabs.size(); i++) if (tabs.get(i).query == null && tabs.get(i).loc().equals(p)) { cur = i; return; }
        Tab t = tab();
        if (tabs.size() == 1 && t.hist.size() == 1 && t.query == null && t.loc().equals(HOME)) { tabs.set(0, new Tab(p)); return; }
        tabs.add(new Tab(p)); cur = tabs.size() - 1;
    }
    private void closeTab(int i) {
        if (tabs.size() == 1) { stopSearch(); tabs.set(0, new Tab(HOME)); finish(); return; }
        stopSearch(); tabs.remove(i);
        if (cur > i || cur >= tabs.size()) cur--;
        moved();
    }
    private void up() {
        if (tab().query != null) { endSearch(); return; }
        String l = tab().loc();
        if (l.equals(HOME)) return;
        if (!isDir(l)) { go(HOME); return; }
        Volumes.Vol v = Volumes.of(vols, l);
        File p = new File(l).getParentFile();
        go(v == null || v.root.getPath().equals(l) || p == null ? HOME : p.getPath());
    }
    private void keepScroll() { if (list != null && tab().query == null) tab().scroll.put(tab().loc(), list.getFirstVisiblePosition()); }
    private void stopSearch() { if (searching != null) { searching.cancelled = true; searching = null; } }
    private void endQuery() { stopSearch(); tab().query = null; }
    private void endSearch() { endQuery(); moved(); }

    /** Konum değişti: seçimi temizle, içeriği ve üst çubukları yenile. */
    private void moved() {
        sel.clear(); anchorPos = -1; items = new ArrayList<Entry>(); adapter.notifyDataSetChanged();
        editing(false); fillTabs(); fillAddress(); fillNav();
        if (tab().query != null) search(tab().query); else { restoreScroll = true; load(); }
    }
    private boolean restoreScroll;

    private String title(String l) {
        if (l.equals(HOME)) return "Bu Bilgisayar";
        if (l.equals(TRASH)) return "Geri Dönüşüm Kutusu";
        Volumes.Vol v = Volumes.of(vols, l);
        return v != null && v.root.getPath().equals(l) ? v.name : new File(l).getName();
    }

    private void load() {
        if (tab().query != null) { selChanged(); return; } // süren aramayı bozma
        final int g = ++gen; final String loc = tab().loc();
        boolean isHome = loc.equals(HOME);
        home.setVisibility(isHome ? View.VISIBLE : View.GONE);
        list.setVisibility(isHome ? View.GONE : View.VISIBLE);
        header.setVisibility(isHome || grid ? View.GONE : View.VISIBLE);
        empty.setVisibility(View.GONE);
        if (isHome) { items = new ArrayList<Entry>(); fillHome(); selChanged(); return; }
        final int so = sort; final boolean de = desc, hi = hidden; final List<Volumes.Vol> vs = vols;
        io.execute(new Runnable() { @Override public void run() {
            final List<Entry> r = new ArrayList<Entry>(); String msg = "Bu klasör boş.";
            if (loc.equals(TRASH)) {
                msg = "Geri dönüşüm kutusu boş.";
                for (Volumes.Vol v : vs) for (FileOps.Trashed t : FileOps.listTrash(v.root)) {
                    Entry e = new Entry(t.file); e.trashed = t; e.sub = "Eski yeri: " + new File(t.original).getParent() + "  ·  " + df.format(new Date(t.when)); r.add(e);
                }
            } else {
                File[] l = new File(loc).listFiles();
                if (l == null) msg = !new File(loc).exists() ? "Klasör bulunamadı." : "Bu klasör açılamıyor. Android, uygulamaların özel klasörlerini (Android/data gibi) korur.";
                else for (File f : l) if (hi || !f.getName().startsWith(".")) r.add(new Entry(f));
            }
            order(r, so, de);
            final String m = msg;
            h.post(new Runnable() { @Override public void run() { if (g == gen && !dead) show(r, m); } });
        } });
    }

    private void show(List<Entry> r, String msg) {
        items = r;
        HashSet<String> k = new HashSet<String>(); for (Entry e : r) k.add(e.key());
        sel.retainAll(k);
        adapter.notifyDataSetChanged();
        empty.setText(msg); empty.setVisibility(r.isEmpty() ? View.VISIBLE : View.GONE);
        if (restoreScroll) { restoreScroll = false; Integer p = tab().query == null ? tab().scroll.get(tab().loc()) : null; list.setSelection(p == null ? 0 : p); }
        selChanged();
    }

    private static void order(List<Entry> l, final int key, final boolean de) {
        final Collator co = Collator.getInstance(new Locale("tr"));
        Collections.sort(l, new Comparator<Entry>() { @Override public int compare(Entry a, Entry b) {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            int c = 0;
            if (key == 1) c = Long.compare(a.mod, b.mod); else if (key == 2) c = a.ext.compareTo(b.ext); else if (key == 3) c = Long.compare(a.len, b.len);
            if (c == 0) c = FileOps.natural(co, a.name, b.name);
            if (c == 0) c = a.key().compareTo(b.key());
            return de ? -c : c;
        } });
    }

    private void search(final String q) {
        stopSearch();
        final int g = ++gen; final FileOps.Progress p = searching = new FileOps.Progress();
        tab().query = q; sel.clear(); restoreScroll = true;
        fillAddress(); home.setVisibility(View.GONE); list.setVisibility(View.VISIBLE); header.setVisibility(grid ? View.GONE : View.VISIBLE);
        items = new ArrayList<Entry>(); adapter.notifyDataSetChanged();
        empty.setText("Aranıyor…"); empty.setVisibility(View.VISIBLE); selChanged();
        final List<File> from = new ArrayList<File>();
        if (isDir(tab().loc())) from.add(new File(tab().loc())); else for (Volumes.Vol v : vols) from.add(v.root);
        final int so = sort; final boolean de = desc, hi = hidden;
        finder.execute(new Runnable() { @Override public void run() {
            List<File> out = new ArrayList<File>();
            try { for (File f : from) FileOps.search(f, FileOps.fold(q.trim()), hi, out, 3000, p); } catch (IOException e) { return; }
            final List<Entry> r = new ArrayList<Entry>();
            for (File f : out) { Entry e = new Entry(f); e.sub = f.getParent(); r.add(e); }
            order(r, so, de);
            h.post(new Runnable() { @Override public void run() {
                if (g != gen || dead) return;
                searching = null; show(r, "\"" + q + "\" için sonuç bulunamadı.");
                if (r.size() >= 3000) ui.toast("İlk 3000 sonuç gösteriliyor. Aramayı daralt.");
            } });
        } });
    }

    // ================= arayüz =================
    private void build() {
        built = true;
        Configuration c = getResources().getConfiguration();
        wide = c.screenWidthDp >= 640;
        ui = new Ui(this); ui.bars();
        root = new FrameLayout(this); root.setBackgroundColor(ui.bg);
        LinearLayout main = ui.col();
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // sekmeler
        tabRow = ui.row(); tabScroll = new HorizontalScrollView(this); tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        LinearLayout tl = ui.row(); tl.setPadding(ui.dp(6), ui.dp(4), 0, 0);
        tl.addView(tabScroll, Ui.lp(0, ui.dp(38), 1));
        tl.addView(ui.button(R.drawable.ic_plus, "Yeni sekme", cmd(NEWTAB)), Ui.lp(ui.dp(44), ui.dp(38)));
        main.addView(tl);

        // gezinme + adres
        LinearLayout nav = ui.row(); nav.setBackgroundColor(ui.panel); nav.setPadding(ui.dp(4), ui.dp(3), ui.dp(4), ui.dp(3));
        int s = ui.dp(44);
        if (!wide) nav.addView(ui.button(R.drawable.ic_menu, "Gezinti bölmesi", cmd(MENU)), Ui.lp(s, s));
        nav.addView(bBack = ui.button(R.drawable.ic_back, "Geri", cmd(BACK)), Ui.lp(s, s));
        nav.addView(bFwd = ui.button(R.drawable.ic_forward, "İleri", cmd(FWD)), Ui.lp(s, s));
        nav.addView(bUp = ui.button(R.drawable.ic_up, "Üst klasör", cmd(UP)), Ui.lp(s, s));
        nav.addView(ui.button(R.drawable.ic_refresh, "Yenile", cmd(REFRESH)), Ui.lp(s, s));
        addrBox = new FrameLayout(this); addrBox.setBackground(ui.round(ui.bg, 8, ui.line));
        addrScroll = new HorizontalScrollView(this); addrScroll.setHorizontalScrollBarEnabled(false); addrScroll.setFillViewport(true);
        address = ui.row(); addrScroll.addView(address, new FrameLayout.LayoutParams(-2, -1));
        addrBox.addView(addrScroll, new FrameLayout.LayoutParams(-1, -1));
        edit = new EditText(this); edit.setBackground(null); edit.setTextSize(15); edit.setTextColor(ui.text); edit.setHintTextColor(ui.dim);
        edit.setSingleLine(true); edit.setPadding(ui.dp(12), 0, ui.dp(12), 0); edit.setVisibility(View.GONE); edit.setSaveEnabled(false);
        edit.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int a, KeyEvent e) {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (edit.getVisibility() == View.VISIBLE) submitEdit();
            return true;
        } });
        addrBox.addView(edit, new FrameLayout.LayoutParams(-1, -1));
        if (wide) {
            LinearLayout.LayoutParams p = Ui.lp(0, ui.dp(40), 1); p.leftMargin = ui.dp(6); p.rightMargin = ui.dp(6);
            nav.addView(addrBox, p);
        } else nav.addView(new Space(this), Ui.lp(0, 1, 1));
        nav.addView(ui.button(R.drawable.ic_search, "Ara", cmd(SEARCH)), Ui.lp(s, s));
        nav.addView(ui.button(R.drawable.ic_settings, "Ayarlar ve diğer komutlar", cmd(MORE)), Ui.lp(s, s));
        main.addView(nav);
        if (!wide) {
            LinearLayout w = ui.row(); w.setBackgroundColor(ui.panel); w.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(6));
            w.addView(addrBox, Ui.lp(-1, ui.dp(40)));
            main.addView(w);
        }
        cmdRow = ui.row(); cmdRow.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        HorizontalScrollView cs = new HorizontalScrollView(this); cs.setHorizontalScrollBarEnabled(false); cs.setFillViewport(true); cs.setBackgroundColor(ui.panel); cs.addView(cmdRow);
        if (wide) { main.addView(line(true)); main.addView(cs, Ui.lp(-1, ui.dp(54))); }
        main.addView(line(true));

        // gövde
        navPane = ui.col(); navPane.setPadding(ui.dp(6), ui.dp(8), ui.dp(6), ui.dp(16));
        ScrollView ns = new ScrollView(this); ns.addView(navPane); ns.setBackgroundColor(ui.bg);
        LinearLayout mid = new LinearLayout(this);
        if (wide) { mid.addView(ns, Ui.lp(ui.dp(232), -1)); mid.addView(line(false)); }
        LinearLayout content = ui.col(); content.setBackgroundColor(ui.panel);
        header = ui.row(); content.addView(header);
        body = new FrameLayout(this); content.addView(body, Ui.lp(-1, 0, 1));
        mid.addView(content, Ui.lp(0, -1, 1));
        main.addView(mid, Ui.lp(-1, 0, 1));
        list = new Files(this); body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        home = new ScrollView(this); body.addView(home, new FrameLayout.LayoutParams(-1, -1));
        empty = ui.label("", 15, ui.dim); empty.setSingleLine(false); empty.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER); ep.leftMargin = ep.rightMargin = ui.dp(32);
        body.addView(empty, ep);

        status = ui.label("", 12.5f, ui.dim); status.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
        main.addView(line(true)); main.addView(status);
        if (!wide) { main.addView(line(true)); main.addView(cs, Ui.lp(-1, ui.dp(58))); }

        // dar ekranda açılır gezinti bölmesi
        drawer = new FrameLayout(this); drawer.setVisibility(View.GONE); drawer.setBackgroundColor(0x88000000); drawer.setOnClickListener(cmd(MENU));
        if (!wide) { ns.setClickable(true); drawer.addView(ns, new FrameLayout.LayoutParams(Math.min(ui.dp(290), ui.dp(c.screenWidthDp - 56)), -1)); }
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        applyView(); fillTabs(); fillAddress(); fillNav();
        if (tab().query != null) search(tab().query); else { restoreScroll = true; load(); }
    }

    private View line(boolean horizontal) {
        View v = new View(this); v.setBackgroundColor(ui.line);
        v.setLayoutParams(horizontal ? Ui.lp(-1, Math.max(1, ui.dp(1))) : Ui.lp(Math.max(1, ui.dp(1)), -1)); return v;
    }

    private void drawer(boolean on) { if (drawer != null) drawer.setVisibility(on && !wide ? View.VISIBLE : View.GONE); }

    private void fillTabs() {
        tabRow.removeAllViews();
        for (int i = 0; i < tabs.size(); i++) {
            final int n = i; final boolean on = i == cur;
            LinearLayout c = ui.row();
            c.setBackground(ui.ripple(ui.round(on ? ui.panel : 0x00000000, 7, on ? ui.line : 0)));
            TextView t = ui.label(title(tabs.get(i).loc()), 13.5f, on ? ui.text : ui.dim);
            t.setMaxWidth(ui.dp(150)); t.setPadding(ui.dp(12), 0, ui.dp(4), 0);
            if (on) t.setTypeface(Typeface.DEFAULT_BOLD);
            c.addView(t, Ui.lp(-2, -2));
            ImageButton x = ui.button(R.drawable.ic_close, "Sekmeyi kapat", new View.OnClickListener() { @Override public void onClick(View v) { closeTab(n); } });
            x.setScaleType(ImageView.ScaleType.FIT_CENTER); int p = ui.dp(9); x.setPadding(p, p, p, p);
            c.addView(x, Ui.lp(ui.dp(34), ui.dp(34)));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (cur != n) { keepScroll(); stopSearch(); cur = n; moved(); } } });
            LinearLayout.LayoutParams lp = Ui.lp(-2, ui.dp(34)); lp.rightMargin = ui.dp(4);
            tabRow.addView(c, lp);
        }
        tabScroll.post(new Runnable() { @Override public void run() { View v = tabRow.getChildAt(cur); if (v != null) tabScroll.smoothScrollTo(Math.max(0, v.getLeft() - ui.dp(40)), 0); } });
        Ui.enable(bBack, tab().pos > 0 || tab().query != null); Ui.enable(bFwd, tab().pos < tab().hist.size() - 1); Ui.enable(bUp, !tab().loc().equals(HOME));
    }

    private void crumb(String s, final String loc, boolean first) {
        if (!first) { TextView a = ui.label("›", 16, ui.dim); address.addView(a, Ui.lp(-2, -2)); }
        TextView t = ui.label(s, 14.5f, ui.text);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(ui.dp(9), 0, ui.dp(9), 0); t.setBackground(ui.ripple(null));
        t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { if (loc != null) go(loc); } });
        address.addView(t, Ui.lp(-2, -1));
    }

    private void fillAddress() {
        address.removeAllViews();
        String l = tab().loc();
        if (tab().query != null) crumb("\"" + tab().query + "\" araması · " + title(l), null, true);
        else {
            crumb("Bu Bilgisayar", HOME, true);
            if (l.equals(TRASH)) crumb(title(l), TRASH, false);
            else if (isDir(l)) {
                Volumes.Vol v = Volumes.of(vols, l);
                String base = v == null ? "" : v.root.getPath();
                if (v != null) crumb(v.name, base, false);
                String rest = l.substring(base.length());
                for (String p : rest.split("/")) if (p.length() > 0) { base = base + "/" + p; crumb(p, base, false); }
            }
        }
        View tail = new View(this); tail.setContentDescription("Yolu düzenle"); tail.setOnClickListener(cmd(EDITPATH));
        tail.setMinimumWidth(ui.dp(36));
        address.addView(tail, Ui.lp(ui.dp(36), -1, 1));
        addrScroll.post(new Runnable() { @Override public void run() { addrScroll.fullScroll(View.FOCUS_RIGHT); } });
        Ui.enable(bBack, tab().pos > 0 || tab().query != null);
    }

    private void editing(boolean on) {
        edit.setVisibility(on ? View.VISIBLE : View.GONE); addrScroll.setVisibility(on ? View.GONE : View.VISIBLE);
        final InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (on) { edit.requestFocus(); edit.post(new Runnable() { @Override public void run() { im.showSoftInput(edit, 0); } }); }
        else { im.hideSoftInputFromWindow(edit.getWindowToken(), 0); if (list != null) list.requestFocus(); }
    }

    private void editMode(boolean search) {
        editSearch = search;
        String l = tab().loc();
        edit.setInputType(InputType.TYPE_CLASS_TEXT | (search ? 0 : InputType.TYPE_TEXT_VARIATION_URI));
        edit.setImeOptions((search ? EditorInfo.IME_ACTION_SEARCH : EditorInfo.IME_ACTION_GO) | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        edit.setHint(search ? "Ara: " + title(l) : "Klasör yolu");
        edit.setText(search ? (tab().query == null ? "" : tab().query) : isDir(l) ? l : "");
        edit.selectAll();
        editing(true);
    }

    private void submitEdit() {
        String s = edit.getText().toString().trim();
        editing(false);
        if (s.length() == 0) return;
        if (editSearch) { keepScroll(); search(s); return; }
        File f = new File(s);
        if (f.isDirectory()) go(s.length() > 1 && s.endsWith("/") ? s.substring(0, s.length() - 1) : s);
        else if (f.isFile()) open(new Entry(f));
        else ui.toast("Bulunamadı: " + s);
    }

    // ---- gezinti bölmesi ----
    private void section(String s) {
        TextView t = ui.label(s, 12, ui.dim); t.setTypeface(Typeface.DEFAULT_BOLD); t.setPadding(ui.dp(10), ui.dp(14), 0, ui.dp(5)); navPane.addView(t);
    }
    private void navItem(int icon, String s, final String loc, boolean pinned) {
        boolean on = tab().loc().equals(loc);
        LinearLayout r = ui.row(); r.setBackground(ui.ripple(on ? ui.round(ui.sel, 6, 0) : null)); r.setPadding(ui.dp(10), 0, ui.dp(8), 0);
        ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(icon, ui.accent)); r.addView(i, Ui.lp(ui.dp(22), ui.dp(22)));
        TextView t = ui.label(s, 14.5f, ui.text); t.setPadding(ui.dp(12), 0, 0, 0); r.addView(t, Ui.lp(0, -2, 1));
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(loc); } });
        if (isDir(loc)) r.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { openTab(loc); return true; } });
        if (pinned) {
            ImageButton x = ui.button(R.drawable.ic_close, "Sabitlemeyi kaldır", new View.OnClickListener() { @Override public void onClick(View v) { pin(loc, false); } });
            x.setScaleType(ImageView.ScaleType.FIT_CENTER); int p = ui.dp(12); x.setPadding(p, p, p, p); r.addView(x, Ui.lp(ui.dp(40), ui.dp(40)));
        }
        navPane.addView(r, Ui.lp(-1, ui.dp(wide ? 40 : 46)));
    }
    private void navCmd(int icon, String s, final int id) {
        LinearLayout r = ui.row(); r.setBackground(ui.ripple(null)); r.setPadding(ui.dp(10), 0, ui.dp(8), 0);
        ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(icon, ui.dim)); r.addView(i, Ui.lp(ui.dp(22), ui.dp(22)));
        TextView t = ui.label(s, 14.5f, ui.text); t.setPadding(ui.dp(12), 0, 0, 0); r.addView(t, Ui.lp(0, -2, 1));
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { drawer(false); run(id, v); } });
        navPane.addView(r, Ui.lp(-1, ui.dp(wide ? 40 : 46)));
    }

    private File pc() { return new File(Environment.getExternalStorageDirectory(), "PC"); }
    private Object[][] places() {
        List<Object[]> r = new ArrayList<Object[]>();
        File e = Environment.getExternalStorageDirectory();
        File d = new File(pc(), "01_Masaustu");
        if (d.isDirectory()) r.add(new Object[]{R.drawable.ic_pc, "Masaüstü", d.getPath()});
        if (pc().isDirectory()) r.add(new Object[]{R.drawable.ic_outline, "PC klasörüm", pc().getPath()});
        Object[][] std = {{R.drawable.ic_download, "İndirilenler", "Download"}, {R.drawable.ic_doc, "Belgeler", "Documents"}, {R.drawable.ic_image, "Resimler", "Pictures"},
            {R.drawable.ic_camera, "Kamera", "DCIM"}, {R.drawable.ic_music, "Müzik", "Music"}, {R.drawable.ic_video, "Videolar", "Movies"}};
        for (Object[] x : std) { File f = new File(e, (String) x[2]); if (f.isDirectory()) r.add(new Object[]{x[0], x[1], f.getPath()}); }
        return r.toArray(new Object[0][]);
    }
    private List<String> pins() { List<String> r = new ArrayList<String>(); for (String s : prefs.getString("sabit", "").split("\n")) if (s.length() > 0) r.add(s); return r; }
    private void pin(String p, boolean on) {
        List<String> l = pins(); l.remove(p); if (on) l.add(p);
        StringBuilder b = new StringBuilder(); for (String s : l) b.append(s).append('\n');
        prefs.edit().putString("sabit", b.toString()).apply(); fillNav();
        ui.toast(on ? "Hızlı erişime eklendi." : "Hızlı erişimden kaldırıldı.");
    }

    private void fillNav() {
        navPane.removeAllViews();
        section("HIZLI ERİŞİM");
        for (Object[] p : places()) navItem((Integer) p[0], (String) p[1], (String) p[2], false);
        for (String s : pins()) navItem(R.drawable.ic_pin, new File(s).getName(), s, true);
        section("AYGITLAR");
        navItem(R.drawable.ic_pc, "Bu Bilgisayar", HOME, false);
        for (Volumes.Vol v : vols) navItem(v.removable ? R.drawable.ic_sd : R.drawable.ic_drive, v.name, v.root.getPath(), false);
        navItem(R.drawable.ic_delete, "Geri Dönüşüm Kutusu", TRASH, false);
        section("AYARLAR");
        navCmd(R.drawable.ic_eye, hidden ? "Gizli dosyaları sakla" : "Gizli dosyaları göster", HIDDEN);
        navCmd(R.drawable.ic_moon, "Tema", THEME);
        navCmd(R.drawable.ic_outline, "PC klasör düzenini kur", SETUP);
    }

    // ---- Bu Bilgisayar sayfası ----
    private void fillHome() {
        LinearLayout l = ui.col(); l.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(20));
        homeTitle(l, "Aygıtlar ve sürücüler");
        for (final Volumes.Vol v : vols) {
            long tot = v.root.getTotalSpace(), free = v.root.getUsableSpace();
            LinearLayout c = ui.row(); c.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12)); c.setBackground(ui.ripple(ui.round(ui.bg, 10, ui.line)));
            ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(v.removable ? R.drawable.ic_sd : R.drawable.ic_drive, ui.accent)); c.addView(i, Ui.lp(ui.dp(40), ui.dp(40)));
            LinearLayout t = ui.col(); t.setPadding(ui.dp(14), 0, 0, 0);
            t.addView(ui.label(v.name, 16, ui.text));
            ProgressBar b = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); b.setMax(1000); b.setProgress(tot <= 0 ? 0 : (int) ((tot - free) * 1000 / tot));
            if (tot > 0 && free * 10 < tot) b.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFFD32F2F));
            t.addView(b, Ui.lp(-1, ui.dp(18)));
            t.addView(ui.label(FileOps.size(free) + " boş, toplam " + FileOps.size(tot), 13, ui.dim));
            c.addView(t, Ui.lp(0, -2, 1));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { go(v.root.getPath()); } });
            LinearLayout.LayoutParams p = Ui.lp(wide ? ui.dp(420) : -1, -2); p.bottomMargin = ui.dp(8); l.addView(c, p);
        }
        homeTitle(l, "Klasörler");
        int n = wide ? 4 : 2, k = 0; LinearLayout row = null;
        for (final Object[] p : places()) {
            if (k % n == 0) { row = new LinearLayout(this); l.addView(row, Ui.lp(-1, -2)); }
            LinearLayout c = ui.row(); c.setPadding(ui.dp(12), 0, ui.dp(8), 0); c.setBackground(ui.ripple(ui.round(ui.bg, 10, ui.line)));
            ImageView i = new ImageView(this); i.setImageDrawable(ui.icon((Integer) p[0], ui.accent)); c.addView(i, Ui.lp(ui.dp(26), ui.dp(26)));
            TextView t = ui.label((String) p[1], 14.5f, ui.text); t.setPadding(ui.dp(10), 0, 0, 0); c.addView(t, Ui.lp(0, -2, 1));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { go((String) p[2]); } });
            LinearLayout.LayoutParams q = Ui.lp(0, ui.dp(58), 1); q.setMargins(k % n == 0 ? 0 : ui.dp(8), 0, 0, ui.dp(8)); row.addView(c, q); k++;
        }
        while (row != null && k++ % n != 0) { LinearLayout.LayoutParams q = Ui.lp(0, 1, 1); q.leftMargin = ui.dp(8); row.addView(new Space(this), q); }
        if (!pc().isDirectory()) {
            Button b = new Button(this); b.setText("PC klasör düzenini kur"); b.setAllCaps(false); b.setOnClickListener(cmd(SETUP));
            LinearLayout.LayoutParams p = Ui.lp(-2, -2); p.topMargin = ui.dp(10); l.addView(b, p);
        }
        home.removeAllViews(); home.addView(l);
    }
    private void homeTitle(LinearLayout l, String s) { TextView t = ui.label(s, 15, ui.dim); t.setPadding(0, ui.dp(14), 0, ui.dp(8)); l.addView(t); }

    // ---- liste ----
    private void applyView() {
        list.setNumColumns(grid ? GridView.AUTO_FIT : 1);
        if (grid) list.setColumnWidth(ui.dp(98));
        list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        list.setAdapter(adapter);
        header.removeAllViews();
        head("Ad", 0, 0);
        if (wide) { head("Değiştirme tarihi", 1, 150); head("Tür", 2, 150); head("Boyut", 3, 90); }
        else { head("Tarih", 1, 76); head("Tür", 2, 62); head("Boyut", 3, 78); }
        header.setVisibility(grid || tab().loc().equals(HOME) && tab().query == null ? View.GONE : View.VISIBLE);
    }
    private void head(String s, final int k, int w) {
        TextView t = ui.label(s + (sort == k ? desc ? " ▼" : " ▲" : ""), 13, sort == k ? ui.accent : ui.dim);
        t.setGravity(Gravity.CENTER_VERTICAL); t.setPadding(ui.dp(k == 0 ? 14 : 8), 0, 0, 0); t.setBackground(ui.ripple(null));
        t.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { sortBy(k, sort == k ? !desc : k == 1 || k == 3); } });
        header.addView(t, w == 0 ? Ui.lp(0, ui.dp(36), 1) : Ui.lp(ui.dp(w), ui.dp(36)));
    }
    private void sortBy(int k, boolean d) {
        sort = k; desc = d; prefs.edit().putInt("sira", k).putBoolean("ters", d).apply();
        List<Entry> n = new ArrayList<Entry>(items); order(n, sort, desc); items = n; anchorPos = -1;
        applyView(); refreshCmds();
    }

    private static final class Row { ImageView icon, check; TextView name, sub, date, type, size; }

    private final class Adapter extends BaseAdapter {
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(final int i, View v, ViewGroup g) {
            if (v == null) v = make();
            Row r = (Row) v.getTag();
            Entry e = items.get(i);
            boolean on = sel.contains(e.key());
            r.name.setText(e.name);
            if (r.sub != null) r.sub.setText(e.sub != null ? e.sub : wide ? "" : df.format(new Date(e.mod)) + (e.dir ? "" : "  ·  " + FileOps.size(e.len)));
            if (r.sub != null) r.sub.setVisibility(wide && e.sub == null ? View.GONE : View.VISIBLE);
            if (r.date != null) { r.date.setText(df.format(new Date(e.mod))); r.type.setText(Types.name(e.dir, e.ext)); r.size.setText(e.dir ? "" : FileOps.size(e.len)); }
            r.icon.setTag(null);
            r.icon.setImageDrawable(e.dir ? getDrawable(R.drawable.folder) : new Ui.FileIcon(Types.color(e.ext), e.ext));
            int ty = Types.of(e.ext);
            if (!e.dir && (ty == Types.IMAGE && !e.ext.equals("svg") || ty == Types.VIDEO)) Thumbs.load(r.icon, e.file, e.mod, ty, ui.dp(grid ? 64 : 40));
            boolean ghost = e.name.startsWith(".") || clipCut && clip.contains(e.file);
            r.icon.setAlpha(ghost ? .5f : 1f);
            r.check.setVisibility(on ? View.VISIBLE : View.GONE);
            v.setBackground(on ? ui.round(ui.sel, 6, 0) : null);
            r.icon.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { toggle(i); } });
            r.icon.setFocusable(false);
            v.setContentDescription(e.name + ", " + Types.name(e.dir, e.ext) + (on ? ", seçili" : ""));
            return v;
        }
        private View make() {
            Row r = new Row(); LinearLayout l = grid ? ui.col() : ui.row();
            l.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            FrameLayout f = new FrameLayout(MainActivity.this);
            int s = ui.dp(grid ? 64 : 40);
            r.icon = new ImageView(MainActivity.this); f.addView(r.icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            r.check = new ImageView(MainActivity.this); r.check.setBackground(ui.round(ui.accent, 10, 0)); r.check.setImageDrawable(ui.icon(R.drawable.ic_check, ui.dark ? 0xFF10243A : 0xFFFFFFFF));
            f.addView(r.check, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.BOTTOM | Gravity.END));
            r.name = ui.label("", grid ? 12.5f : 15, ui.text);
            if (grid) {
                l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(4));
                l.addView(f, Ui.lp(ui.dp(70), ui.dp(70)));
                r.name.setSingleLine(false); r.name.setMaxLines(2); r.name.setGravity(Gravity.CENTER); l.addView(r.name, Ui.lp(-1, -2));
                l.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(122)));
            } else {
                l.setPadding(ui.dp(8), 0, ui.dp(10), 0);
                l.addView(f, Ui.lp(ui.dp(48), ui.dp(48)));
                LinearLayout t = ui.col(); t.setPadding(ui.dp(8), 0, 0, 0);
                r.name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); t.addView(r.name, Ui.lp(-1, -2));
                r.sub = ui.label("", 12.5f, ui.dim); t.addView(r.sub, Ui.lp(-1, -2));
                l.addView(t, Ui.lp(0, -2, 1));
                if (wide) {
                    r.date = ui.label("", 13, ui.dim); r.type = ui.label("", 13, ui.dim); r.size = ui.label("", 13, ui.dim);
                    int p = ui.dp(8); r.date.setPadding(p, 0, 0, 0); r.type.setPadding(p, 0, 0, 0); r.size.setPadding(p, 0, 0, 0);
                    l.addView(r.date, Ui.lp(ui.dp(150), -2)); l.addView(r.type, Ui.lp(ui.dp(150), -2)); l.addView(r.size, Ui.lp(ui.dp(80), -2));
                }
                l.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(wide ? 52 : 60)));
            }
            l.setTag(r); return l;
        }
    }

    /** Fare sağ tuşu ile bağlam menüsü açan liste. */
    private final class Files extends GridView {
        private boolean right;
        Files(Context c) {
            super(c);
            setVerticalScrollBarEnabled(true); setFastScrollEnabled(true);
            setOnItemClickListener(new AdapterView.OnItemClickListener() { @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) { tap(i); } });
            setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() { @Override public boolean onItemLongClick(AdapterView<?> a, View v, int i, long id) { toggle(i); return true; } });
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            meta = e.getMetaState();
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                right = (e.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0;
                if (right) {
                    int i = pointToPosition((int) e.getX(), (int) e.getY());
                    if (i >= 0 && i < items.size()) { if (!sel.contains(items.get(i).key())) { sel.clear(); sel.add(items.get(i).key()); anchorPos = i; selChanged(); } }
                    else clearSel();
                    final View a = new View(MainActivity.this);
                    FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(1, 1); p.leftMargin = (int) e.getX(); p.topMargin = (int) e.getY();
                    body.addView(a, p);
                    a.post(new Runnable() { @Override public void run() { more(a); } });
                }
            }
            return right || super.dispatchTouchEvent(e);
        }
    }

    private void tap(int i) {
        if (i >= items.size()) return;
        int m = meta; meta = 0;
        if ((m & KeyEvent.META_SHIFT_ON) != 0 && anchorPos >= 0 && anchorPos < items.size()) {
            sel.clear(); for (int k = Math.min(i, anchorPos); k <= Math.max(i, anchorPos); k++) sel.add(items.get(k).key());
            selChanged();
        } else if ((m & (KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON)) != 0 || !sel.isEmpty()) toggle(i);
        else open(items.get(i));
    }
    private void toggle(int i) { if (i >= items.size()) return; String k = items.get(i).key(); if (!sel.remove(k)) { sel.add(k); anchorPos = i; } selChanged(); }
    private void clearSel() { sel.clear(); selChanged(); }

    private void selChanged() {
        adapter.notifyDataSetChanged();
        if (tab().loc().equals(HOME) && tab().query == null) status.setText(vols.size() + " aygıt");
        else {
            long b = 0; for (Entry e : chosen()) b += e.len;
            status.setText(items.size() + " öğe" + (sel.isEmpty() ? "" : "   |   " + sel.size() + " öğe seçili" + (b > 0 ? "  " + FileOps.size(b) : "")));
        }
        refreshCmds();
    }

    private void command(int icon, String s, int id, boolean on) {
        LinearLayout b = ui.col(); b.setGravity(Gravity.CENTER); b.setBackground(ui.ripple(null)); b.setPadding(ui.dp(4), 0, ui.dp(4), 0); b.setMinimumWidth(ui.dp(62));
        ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(icon, ui.text)); b.addView(i, Ui.lp(ui.dp(23), ui.dp(23)));
        TextView t = ui.label(s, 11.5f, ui.text); t.setPadding(0, ui.dp(2), 0, 0); b.addView(t, Ui.lp(-2, -2));
        b.setOnClickListener(cmd(id)); Ui.enable(b, on); b.setContentDescription(s);
        cmdRow.addView(b, Ui.lp(-2, -1));
    }
    private void refreshCmds() {
        cmdRow.removeAllViews();
        boolean any = !sel.isEmpty(), dir = canWrite();
        if (tab().loc().equals(TRASH) && tab().query == null) {
            command(R.drawable.ic_restore, "Geri yükle", RESTORE, any); command(R.drawable.ic_delete, "Kalıcı sil", PURGE, any);
            command(R.drawable.ic_close, "Kutuyu boşalt", EMPTY, !items.isEmpty()); command(R.drawable.ic_check, "Tümünü seç", ALL, !items.isEmpty());
            return;
        }
        command(R.drawable.ic_plus, "Yeni", NEW, dir); command(R.drawable.ic_cut, "Kes", CUT, any); command(R.drawable.ic_copy, "Kopyala", COPY, any);
        command(R.drawable.ic_paste, "Yapıştır", PASTE, dir && !clip.isEmpty()); command(R.drawable.ic_rename, "Adlandır", RENAME, sel.size() == 1);
        command(R.drawable.ic_delete, "Sil", DEL, any); command(R.drawable.ic_share, "Paylaş", SHARE, any);
        command(R.drawable.ic_sort, "Sırala", SORT, true); command(grid ? R.drawable.ic_list : R.drawable.ic_grid, grid ? "Ayrıntılar" : "Simgeler", VIEW, true); command(R.drawable.ic_more, "Diğer", MORE, true);
    }

    // ---- menüler ----
    private PopupMenu popup(View v) {
        final View anchor = v;
        PopupMenu m = new PopupMenu(this, v);
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() { @Override public boolean onMenuItemClick(MenuItem i) { run(i.getItemId(), addrBox); return true; } });
        m.setOnDismissListener(new PopupMenu.OnDismissListener() { @Override public void onDismiss(PopupMenu x) { if (anchor.getParent() == body) body.removeView(anchor); } });
        return m;
    }
    private static MenuItem add(PopupMenu m, int id, String s) { return m.getMenu().add(0, id, Menu.NONE, s); }

    private void more(View v) {
        PopupMenu m = popup(v);
        Entry e = single(); boolean any = !sel.isEmpty(), trash = tab().loc().equals(TRASH) && tab().query == null, isHome = tab().loc().equals(HOME) && tab().query == null;
        if (trash) { if (any) { add(m, RESTORE, "Geri yükle"); add(m, PURGE, "Kalıcı olarak sil"); } }
        else if (any) {
            if (e != null) {
                add(m, OPEN, "Aç");
                if (e.dir) add(m, OPENTAB, "Yeni sekmede aç"); else { add(m, OPENWITH, "Birlikte aç…"); if (e.len <= EditorActivity.MAX) add(m, NOTEPAD, "Not defterinde aç"); }
                if (e.ext.equals("zip")) add(m, UNZIP, "Buraya ayıkla");
            }
            add(m, CUT, "Kes"); add(m, COPY, "Kopyala");
            if (e != null) add(m, RENAME, "Yeniden adlandır");
            add(m, ZIP, "ZIP olarak sıkıştır"); add(m, DEL, "Sil"); add(m, PURGE, "Kalıcı olarak sil");
            boolean dirs = true; for (Entry x : chosen()) dirs &= x.dir;
            if (dirs) add(m, pins().containsAll(sel) ? UNPIN : PIN, pins().containsAll(sel) ? "Hızlı erişimden kaldır" : "Hızlı erişime sabitle");
            if (e != null && e.dir) add(m, TOHOME, "Ana ekrana ekle");
            add(m, PATH, "Yolu kopyala"); add(m, PROPS, "Özellikler");
        } else if (!isHome) {
            if (canWrite()) { add(m, NEWDIR, "Yeni klasör"); add(m, NEWTXT, "Yeni metin belgesi"); if (!clip.isEmpty()) add(m, PASTE, "Yapıştır"); }
            if (canWrite()) add(m, TOHOME, "Bu klasörü ana ekrana ekle");
            if (isDir(tab().loc())) { add(m, PATH, "Yolu kopyala"); if (canWrite()) add(m, PROPS, "Klasör özellikleri"); }
        }
        if (!items.isEmpty()) { add(m, ALL, "Tümünü seç"); if (any) add(m, INVERT, "Seçimi ters çevir"); }
        add(m, HIDDEN, "Gizli dosyalar").setCheckable(true).setChecked(hidden);
        add(m, THEME, "Tema…");
        if (isHome) add(m, SETUP, "PC klasör düzenini kur");
        m.show();
    }

    private void sortMenu(View v) {
        PopupMenu m = new PopupMenu(this, v);
        String[] n = {"Ad", "Tarih", "Tür", "Boyut"};
        for (int i = 0; i < 4; i++) m.getMenu().add(1, i, 0, n[i]).setChecked(sort == i);
        m.getMenu().setGroupCheckable(1, true, true);
        m.getMenu().add(2, 10, 0, "Artan").setChecked(!desc); m.getMenu().add(2, 11, 0, "Azalan").setChecked(desc); m.getMenu().setGroupCheckable(2, true, true);
        m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() { @Override public boolean onMenuItemClick(MenuItem i) {
            int k = i.getItemId(); if (k >= 10) sortBy(sort, k == 11); else sortBy(k, desc); return true; } });
        m.show();
    }

    private void theme() {
        new AlertDialog.Builder(this).setTitle("Tema").setSingleChoiceItems(new String[]{"Telefonla aynı", "Açık", "Koyu"}, prefs.getInt("tema", 0), new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) { prefs.edit().putInt("tema", i).apply(); d.dismiss(); recreate(); } }).show();
    }

    // ================= dosya işlemleri =================
    private void open(Entry e) {
        if (e.trashed != null) { ui.toast("Açmak için önce geri yükle."); return; }
        if (e.dir) { go(e.file.getPath()); return; }
        if (e.ext.equals("zip")) { askZip(e.file); return; }
        if (Types.editable(e.ext) && e.len <= EditorActivity.MAX) { notepad(e.file); return; }
        view(e.file, false);
    }
    private void askZip(final File f) {
        new AlertDialog.Builder(this).setTitle(f.getName()).setItems(new String[]{"Buraya ayıkla", "Başka uygulamayla aç"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) { if (i == 0) unzip(f); else view(f, true); } }).show();
    }
    private void notepad(File f) { startActivity(new Intent(this, EditorActivity.class).putExtra("path", f.getPath())); }

    private void view(File f, boolean choose) {
        Uri u = FilesProvider.uri(f);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, FilesProvider.mime(f.getName()));
        i.setClipData(ClipData.newRawUri(f.getName(), u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { startActivity(choose ? Intent.createChooser(i, "Birlikte aç") : i); }
        catch (ActivityNotFoundException e) {
            try { startActivity(Intent.createChooser(i.setDataAndType(u, "*/*"), "Birlikte aç")); } catch (Exception x) { ui.toast("Bu dosyayı açabilecek uygulama yok."); }
        } catch (Exception e) { ui.toast("Dosya açılamadı: " + e.getMessage()); }
    }

    private void share() {
        ArrayList<Uri> u = new ArrayList<Uri>(); String type = null;
        for (Entry e : chosen()) {
            if (e.dir) { ui.toast("Klasörler doğrudan paylaşılamaz. Önce ZIP olarak sıkıştır."); return; }
            u.add(FilesProvider.uri(e.file));
            String m = FilesProvider.mime(e.name); type = type == null || type.equals(m) ? m : "*/*";
        }
        if (u.isEmpty()) return;
        if (u.size() > 500) { ui.toast("Tek seferde en çok 500 dosya paylaşılabilir."); return; }
        Intent i = new Intent(u.size() == 1 ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE).setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (u.size() == 1) i.putExtra(Intent.EXTRA_STREAM, u.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, u);
        ClipData c = ClipData.newRawUri("dosyalar", u.get(0)); for (int k = 1; k < u.size(); k++) c.addItem(new ClipData.Item(u.get(k)));
        i.setClipData(c);
        startActivity(Intent.createChooser(i, "Paylaş"));
    }

    private void prompt(String title, String init, int select, String ok, final Text cb) {
        final EditText e = new EditText(this); e.setSingleLine(true); e.setText(init); e.setSelection(0, Math.max(0, Math.min(select, init.length())));
        FrameLayout f = new FrameLayout(this); f.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), 0); f.addView(e);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(f).setPositiveButton(ok, null).setNegativeButton("Vazgeç", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show(); e.requestFocus();
        final Runnable go = new Runnable() { @Override public void run() { String err = cb.done(e.getText().toString().trim()); if (err == null) d.dismiss(); else e.setError(err); } };
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go.run(); } });
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int a, KeyEvent k) {
            if ((k == null || k.getAction() == KeyEvent.ACTION_DOWN) && d.isShowing()) go.run(); return true; } });
    }

    private void create(final boolean dir) {
        if (!canWrite()) return;
        final File p = new File(tab().loc()); String n = FileOps.unique(new File(p, dir ? "Yeni klasör" : "Yeni metin belgesi.txt"), dir).getName();
        prompt(dir ? "Yeni klasör" : "Yeni metin belgesi", n, dir ? n.length() : n.lastIndexOf('.'), "Oluştur", new Text() { @Override public String done(String s) {
            String b = FileOps.badName(s); if (b != null) return b;
            File f = new File(p, s); if (f.exists()) return "Bu adda bir öğe zaten var.";
            try { if (!(dir ? f.mkdir() : f.createNewFile())) return "Oluşturulamadı."; } catch (IOException e) { return "Oluşturulamadı: " + e.getMessage(); }
            if (!dir) scan(Collections.singletonList(f));
            load(); return null;
        } });
    }

    private void rename() {
        final Entry e = single(); if (e == null) return;
        int dot = e.dir ? -1 : e.name.lastIndexOf('.');
        prompt("Yeniden adlandır", e.name, dot > 0 ? dot : e.name.length(), "Tamam", new Text() { @Override public String done(String s) {
            String b = FileOps.badName(s); if (b != null) return b;
            File t = new File(e.file.getParentFile(), s);
            if (t.exists() && !s.equalsIgnoreCase(e.name)) return "Bu adda bir öğe zaten var.";
            if (!FileOps.rename(e.file, t)) return "Yeniden adlandırılamadı.";
            scan(Arrays.asList(e.file, t)); done1(); return null;
        } });
    }
    /** Seçili klasörü, seçim yoksa açık klasörü telefonun ana ekranına ekler. */
    private void toHome() {
        final Entry e = single();
        if (e == null ? !sel.isEmpty() || !canWrite() : !e.dir) return;
        final String path = e == null ? tab().loc() : e.file.getPath(); String n = title(path);
        prompt("Ana ekrana ekle", n, n.length(), "Ekle", new Text() { @Override public String done(String s) {
            if (s.length() == 0) return "Bir ad yaz.";
            String err = Shortcuts.add(MainActivity.this, path, s);
            if (err != null) alert("Ana ekrana eklenemedi", err); else clearSel();
            return null;
        } });
    }
    /** İşlem bitti: seçimi kaldır, görünümü tazele. */
    private void done1() { sel.clear(); if (tab().query != null) search(tab().query); else load(); }

    private void paste() {
        if (!canWrite() || clip.isEmpty()) return;
        final File dest = new File(tab().loc()); final List<File> src = new ArrayList<File>(clip); final boolean mv = clipCut;
        op(mv ? "Taşınıyor" : "Kopyalanıyor", new Op() { @Override public void run(final FileOps.Progress p) throws Exception {
            final int[] all = {0};
            FileOps.transfer(src, dest, mv, new FileOps.Conflict() { @Override public int ask(File s, File t) { return all[0] != 0 ? all[0] : conflict(s, t, all); } }, p);
            List<File> n = new ArrayList<File>(); for (File f : src) { n.add(new File(dest, f.getName())); if (mv) n.add(f); } scan(n);
        } }, mv ? new Runnable() { @Override public void run() { clip.clear(); } } : null);
    }

    /** İş parçacığında çağrılır; kullanıcı yanıtlayana kadar bekler. */
    private int conflict(final File s, final File t, final int[] all) {
        final CountDownLatch l = new CountDownLatch(1); final int[] r = {FileOps.SKIP};
        h.post(new Runnable() { @Override public void run() {
            if (dead || isFinishing()) { l.countDown(); return; }
            final CheckBox c = new CheckBox(MainActivity.this); c.setText("Tüm çakışmalar için uygula");
            FrameLayout f = new FrameLayout(MainActivity.this); f.setPadding(ui.dp(18), 0, ui.dp(18), 0); f.addView(c);
            DialogInterface.OnClickListener k = new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int w) {
                r[0] = w == DialogInterface.BUTTON_POSITIVE ? FileOps.REPLACE : w == DialogInterface.BUTTON_NEGATIVE ? FileOps.SKIP : FileOps.KEEP_BOTH;
                if (c.isChecked()) all[0] = r[0];
                l.countDown(); } };
            new AlertDialog.Builder(MainActivity.this).setTitle("Bu adda bir öğe zaten var")
                .setMessage(t.getName() + "\n\nYeni: " + FileOps.size(s.length()) + ", " + df.format(new Date(s.lastModified())) + "\nHedefteki: " + FileOps.size(t.length()) + ", " + df.format(new Date(t.lastModified())))
                .setView(f).setCancelable(false).setPositiveButton("Değiştir", k).setNegativeButton("Atla", k).setNeutralButton("İkisini de koru", k).show();
        } });
        try { while (!l.await(500, TimeUnit.MILLISECONDS)) if (dead) break; } catch (InterruptedException e) { }
        return r[0];
    }

    private void op(String title, final Op o, final Runnable after) {
        if (busy) { ui.toast("Önce süren işlemin bitmesini bekle."); return; }
        busy = true;
        final FileOps.Progress p = new FileOps.Progress();
        LinearLayout l = ui.col(); l.setPadding(ui.dp(22), ui.dp(12), ui.dp(22), 0);
        final TextView t = ui.label("Hazırlanıyor…", 14, ui.dim); l.addView(t);
        final ProgressBar b = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal); b.setMax(1000); b.setIndeterminate(true); l.addView(b, Ui.lp(-1, ui.dp(28)));
        final TextView n = ui.label("", 13, ui.dim); l.addView(n);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(l).setCancelable(false).setNegativeButton("İptal", null).create();
        final Runnable tick = new Runnable() { @Override public void run() {
            if (!busy || dead) return;
            t.setText(p.cancelled ? "İptal ediliyor…" : p.current);
            if (p.total > 0) { b.setIndeterminate(false); b.setProgress((int) Math.min(1000, p.done * 1000 / p.total)); n.setText(FileOps.size(p.done) + " / " + FileOps.size(p.total)); }
            h.postDelayed(this, 150);
        } };
        // Kısa işlemlerde pencere yanıp sönmesin.
        final Runnable open = new Runnable() { @Override public void run() {
            if (!busy || dead) return;
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            d.show();
            d.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { p.cancelled = true; v.setEnabled(false); } });
            tick.run();
        } };
        h.postDelayed(open, 250);
        work.execute(new Runnable() { @Override public void run() {
            String err = null;
            try { o.run(p); } catch (Throwable e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String x = err;
            h.post(new Runnable() { @Override public void run() {
                busy = false; h.removeCallbacks(open);
                if (dead) return;
                if (d.isShowing()) d.dismiss();
                if (x == null && p.failed == 0 && after != null) after.run();
                if (p.cancelled) ui.toast("İşlem iptal edildi. O ana kadar tamamlananlar duruyor.");
                else if (x != null) alert("İşlem tamamlanamadı", x);
                else if (p.failed > 0) alert(p.failed + " öğede sorun oldu", p.firstError);
                if (Ui.isDark(MainActivity.this) != ui.dark) { recreate(); return; }
                if (built) done1();
            } });
        } });
    }
    private void alert(String t, String m) { new AlertDialog.Builder(this).setTitle(t).setMessage(m).setPositiveButton("Tamam", null).show(); }

    private void delete(final boolean forever) {
        final List<Entry> c = chosen(); if (c.isEmpty()) return;
        String w = c.size() == 1 ? "\"" + c.get(0).name + "\"" : c.size() + " öğe";
        new AlertDialog.Builder(this).setTitle(forever ? "Kalıcı olarak silinsin mi?" : "Silinsin mi?")
            .setMessage(forever ? w + " kalıcı olarak silinecek. Bu işlem geri alınamaz." : w + " geri dönüşüm kutusuna taşınacak.")
            .setNegativeButton("Vazgeç", null).setPositiveButton("Sil", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) { doDelete(c, forever); } }).show();
    }
    private void doDelete(final List<Entry> c, final boolean forever) {
        final List<Volumes.Vol> vs = vols;
        op("Siliniyor", new Op() { @Override public void run(FileOps.Progress p) throws Exception {
            if (forever) { for (Entry e : c) FileOps.deleteTree(e.trashed != null ? e.trashed.box : e.file, p); }
            else {
                Map<File, List<File>> m = new LinkedHashMap<File, List<File>>();
                for (Entry e : c) {
                    Volumes.Vol v = Volumes.of(vs, e.file.getPath());
                    if (v == null) throw new IOException(e.name + ": bu konumda geri dönüşüm kutusu yok");
                    if (!m.containsKey(v.root)) m.put(v.root, new ArrayList<File>());
                    m.get(v.root).add(e.file);
                }
                for (Map.Entry<File, List<File>> x : m.entrySet()) FileOps.trash(x.getValue(), x.getKey(), p);
            }
            scan(files(c));
        } }, null);
    }
    private void restore() {
        final List<Entry> c = chosen(); if (c.isEmpty()) return;
        op("Geri yükleniyor", new Op() { @Override public void run(FileOps.Progress p) {
            List<File> f = new ArrayList<File>();
            for (Entry e : c) if (e.trashed != null) { FileOps.restore(e.trashed, p); f.add(new File(e.trashed.original)); }
            scan(f);
        } }, null);
    }
    private void emptyTrash() {
        final List<Entry> c = new ArrayList<Entry>(items);
        new AlertDialog.Builder(this).setTitle("Geri dönüşüm kutusu boşaltılsın mı?").setMessage(c.size() + " öğe kalıcı olarak silinecek. Bu işlem geri alınamaz.")
            .setNegativeButton("Vazgeç", null).setPositiveButton("Boşalt", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) { doDelete(c, true); } }).show();
    }

    private void zip() {
        final List<File> f = files(chosen()); if (f.isEmpty()) return;
        final File dir = f.get(0).getParentFile(); String b = f.size() == 1 ? f.get(0).getName() : dir.getName();
        int i = f.size() == 1 && !f.get(0).isDirectory() ? b.lastIndexOf('.') : -1; if (i > 0) b = b.substring(0, i);
        String n = FileOps.unique(new File(dir, b + ".zip"), false).getName();
        prompt("ZIP olarak sıkıştır", n, n.length() - 4, "Sıkıştır", new Text() { @Override public String done(String s) {
            String bad = FileOps.badName(s); if (bad != null) return bad;
            final File out = new File(dir, FileOps.ext(s).equals("zip") ? s : s + ".zip"); if (out.exists()) return "Bu adda bir öğe zaten var.";
            op("Sıkıştırılıyor", new Op() { @Override public void run(FileOps.Progress p) throws Exception { FileOps.zip(f, out, p); scan(Collections.singletonList(out)); } }, null);
            return null;
        } });
    }
    private void unzip(final File z) {
        String n = z.getName(); final File out = FileOps.unique(new File(z.getParentFile(), n.substring(0, n.length() - 4)), true);
        op("Ayıklanıyor", new Op() { @Override public void run(FileOps.Progress p) throws Exception { FileOps.unzip(z, out, p); scan(Collections.singletonList(out)); } }, null);
    }

    private void props() {
        final List<File> f = sel.isEmpty() ? Collections.singletonList(new File(tab().loc())) : files(chosen());
        if (f.isEmpty()) return;
        final File o = f.get(0); final StringBuilder b = new StringBuilder(); final boolean one = f.size() == 1;
        if (one) b.append("Tür: ").append(Types.name(o.isDirectory(), o.isDirectory() ? "" : FileOps.ext(o.getName()))).append("\nKonum: ").append(o.getParent()).append("\nDeğiştirme: ").append(df.format(new Date(o.lastModified()))).append('\n');
        final TextView t = ui.label(b + "Boyut: hesaplanıyor…", 15, ui.text); t.setSingleLine(false); t.setTextIsSelectable(true); t.setPadding(ui.dp(24), ui.dp(14), ui.dp(24), 0);
        final FileOps.Progress p = new FileOps.Progress();
        new AlertDialog.Builder(this).setTitle(one ? title(o.getPath()) : f.size() + " öğe").setView(t).setPositiveButton("Kapat", null)
            .setOnDismissListener(new DialogInterface.OnDismissListener() { @Override public void onDismiss(DialogInterface d) { p.cancelled = true; } }).show();
        new Thread() { @Override public void run() {
            final long[] r = new long[3];
            try { for (File x : f) { long[] m = FileOps.measure(x, p); for (int i = 0; i < 3; i++) r[i] += m[i]; } } catch (IOException e) { return; }
            if (one && o.isDirectory()) r[2]--;
            h.post(new Runnable() { @Override public void run() {
                t.setText(b + "Boyut: " + FileOps.size(r[0]) + " (" + NumberFormat.getInstance(new Locale("tr")).format(r[0]) + " bayt)" + (one && !o.isDirectory() ? "" : "\nİçerik: " + r[1] + " dosya, " + r[2] + " klasör"));
            } });
        } }.start();
    }

    private void setup() {
        new AlertDialog.Builder(this).setTitle("PC klasör düzeni").setMessage("Dahili depolamada PC klasörü ve içinde Belgeler, İş/Okul, Resimler, Yedekler gibi düzenli alt klasörler oluşturulacak. Mevcut dosyalarına dokunulmaz.")
            .setNegativeButton("Vazgeç", null).setPositiveButton("Kur", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                int bad = 0; for (String s : LAYOUT) { File f = new File(pc(), s); if (!f.isDirectory() && !f.mkdirs()) bad++; }
                if (bad > 0) ui.toast(bad + " klasör oluşturulamadı."); go(pc().getPath());
            } }).show();
    }

    private void toClipboard(String s) { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("metin", s)); ui.toast("Kopyalandı."); }

    /** Eski Android sürümlerinde galerinin değişiklikleri görmesini sağlar (11+ kendisi yapar). */
    private void scan(List<File> l) {
        if (Build.VERSION.SDK_INT >= 30) return;
        List<String> r = new ArrayList<String>(); for (File f : l) collect(f, r);
        if (!r.isEmpty()) MediaScannerConnection.scanFile(getApplicationContext(), r.toArray(new String[0]), null, null);
    }
    private static void collect(File f, List<String> r) {
        if (r.size() >= 1000) return;
        File[] l = f.listFiles();
        if (l == null) r.add(f.getPath()); else for (File x : l) collect(x, r);
    }

    // ================= tuşlar =================
    @Override public void onBackPressed() {
        if (!built) { super.onBackPressed(); return; }
        if (drawer.getVisibility() == View.VISIBLE) drawer(false);
        else if (edit.getVisibility() == View.VISIBLE) editing(false);
        else if (!sel.isEmpty()) clearSel();
        else if (tab().query != null || tab().pos > 0) run(BACK, null);
        else super.onBackPressed();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (built && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && !(getCurrentFocus() instanceof EditText)) {
            int id = 0, k = e.getKeyCode(); boolean trash = tab().loc().equals(TRASH);
            if (e.isCtrlPressed()) switch (k) {
                case KeyEvent.KEYCODE_C: if (!trash) id = COPY; break;
                case KeyEvent.KEYCODE_X: if (!trash) id = CUT; break;
                case KeyEvent.KEYCODE_V: id = PASTE; break; case KeyEvent.KEYCODE_A: id = ALL; break; case KeyEvent.KEYCODE_F: id = SEARCH; break;
                case KeyEvent.KEYCODE_L: id = EDITPATH; break; case KeyEvent.KEYCODE_T: id = NEWTAB; break;
                case KeyEvent.KEYCODE_W: closeTab(cur); return true;
                case KeyEvent.KEYCODE_N: if (e.isShiftPressed()) id = NEWDIR; break;
            } else if (e.isAltPressed()) switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: id = BACK; break; case KeyEvent.KEYCODE_DPAD_RIGHT: id = FWD; break; case KeyEvent.KEYCODE_DPAD_UP: id = UP; break;
            } else switch (k) {
                case KeyEvent.KEYCODE_F2: if (!trash) id = RENAME; break; case KeyEvent.KEYCODE_F5: id = REFRESH; break;
                case KeyEvent.KEYCODE_FORWARD_DEL: id = trash || e.isShiftPressed() ? PURGE : DEL; break;
                case KeyEvent.KEYCODE_DEL: id = UP; break;
            }
            if (id != 0) { run(id, addrBox); return true; }
        }
        return super.dispatchKeyEvent(e);
    }
}
