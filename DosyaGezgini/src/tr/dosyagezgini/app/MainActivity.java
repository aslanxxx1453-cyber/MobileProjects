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
    static final String HOME = "::pc", TRASH = "::kutu", RECENT = "::son", DRV = "::drive"; // Drive klasörü: ::drive/<kimlik>/<kimlik>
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
        final File file; final String name, ext; final boolean dir; final long len, mod; String sub; FileOps.Trashed trashed; final Drive.Item cloud;
        /** Drive öğesi. file yalnız anahtardır, telefonda karşılığı yoktur: yerel dosya işlemine verilmez. */
        Entry(Drive.Item i) { cloud = i; file = new File(DRV, i.own); name = i.name; dir = i.dir; String x = i.exportExt(); ext = dir ? "" : x == null ? FileOps.ext(name) : x; len = dir ? 0 : Math.max(0, i.size); mod = i.mod; }
        Entry(File f) { cloud = null; file = f; name = f.getName(); dir = f.isDirectory(); ext = dir ? "" : FileOps.ext(name); len = dir ? 0 : f.length(); mod = f.lastModified(); }
        String key() { return file.getPath(); }
    }
    interface Op { void run(FileOps.Progress p) throws Exception; }
    interface Text { String done(String s); }
    private static final class Undo { final String what; final Op op; Undo(String w, Op o) { what = w; op = o; } }

    // Etkinlik yeniden oluşsa da sekmeler ve pano korunur.
    static final List<Tab> tabs = new ArrayList<Tab>(); static int cur;
    /** Ana ekran kısayolundan gelen, açılmayı bekleyen klasör yolu. */
    static String pending;
    static final List<File> clip = new ArrayList<File>(); static boolean clipCut;
    /** Panodaki Drive öğeleri. İki panodan aynı anda yalnız biri doludur. */
    static final List<Drive.Item> cloudClip = new ArrayList<Drive.Item>();
    private static int clips() { return clip.size() + cloudClip.size(); }
    /** Dışarıdan (Google girişinden) gelen, gösterilmeyi bekleyen ileti. */
    static String notice;
    private static final Map<String, String> driveNames = new ConcurrentHashMap<String, String>();

    private Ui ui; private SharedPreferences prefs; private boolean wide, built, hidden, grid, desc, fixedBar; private int sort, seen, look;
    private List<Volumes.Vol> vols = new ArrayList<Volumes.Vol>();
    private List<Entry> items = new ArrayList<Entry>();
    private final LinkedHashSet<String> sel = new LinkedHashSet<String>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(), work = Executors.newSingleThreadExecutor(), finder = Executors.newSingleThreadExecutor(), net = Executors.newCachedThreadPool();
    private final Handler h = new Handler(Looper.getMainLooper());
    private FileOps.Progress searching; private int gen, meta, anchorPos = -1; private boolean busy, dead;
    private final DateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm", new Locale("tr"));

    private FrameLayout root, body, drawer; private LinearLayout tabRow, address, header, cmdRow, moreBox, navPane; private HorizontalScrollView addrScroll, tabScroll;
    private AutoCompleteTextView edit; private boolean editSearch; private FrameLayout addrBox; private ScrollView home;
    private Files list; private TextView empty, status, selText, snackText; private View cmdBox, navBar, selBar, fab, snack, tabBar; private Undo undo; private final Adapter adapter = new Adapter();
    private ImageButton bBack, bFwd, bUp;

    // ================= yaşam döngüsü =================
    @Override protected void onCreate(Bundle b) {
        Ui.theme(this);
        super.onCreate(b);
        prefs = Ui.prefs(this);
        readPrefs();
        ui = new Ui(this); ui.bars();
        if (tabs.isEmpty()) { tabs.add(new Tab(start())); cur = 0; }
        showCrash();
    }

    private void readPrefs() {
        seen = Cfg.version; look = look();
        hidden = Cfg.on(this, "gizli"); grid = prefs.getBoolean("simge", false); sort = prefs.getInt("sira", 0); desc = prefs.getBoolean("ters", false);
    }
    private int look() { return Cfg.accent(this) * 2 + (Ui.isDark(this) ? 1 : 0); }
    /** Yeni pencerenin ve ilk sekmenin açılacağı yer. */
    private String start() { String s = prefs.getString("baslangic", HOME); return isDir(s) && access() && !new File(s).isDirectory() ? HOME : s; }

    @Override protected void onResume() {
        super.onResume();
        if (seen != Cfg.version && !busy) { // ayarlardan dönüldü
            if (look != look()) { recreate(); return; }
            readPrefs(); if (built) keepScroll(); built = false;
        }
        if (!access()) { built = false; gate(); return; }
        vols = Volumes.list(this);
        String p = pending; pending = null;
        boolean linked = DRV.equals(p);
        if (p != null && !linked && !new File(p).isDirectory()) { ui.toast("Klasör bulunamadı: " + p + "\nTaşınmış, silinmiş ya da kartı çıkarılmış olabilir."); p = null; }
        if (p != null) { if (built) keepScroll(); if (drawer != null) drawer(false); stopSearch(); shortcutTab(p); }
        if (!built) build(); else if (p != null) moved(); else { fillNav(); load(); }
        if (linked) say("Google Drive bağlandı.");
        if (notice != null) { String n = notice; notice = null; alert("Google Drive bağlanamadı", n); }
    }

    @Override protected void onDestroy() {
        dead = true;
        if (searching != null) searching.cancelled = true;
        io.shutdown(); work.shutdown(); finder.shutdown(); net.shutdown();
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
        t = ui.label(Build.VERSION.SDK_INT >= 30 ? "Açılan ekranda \"Tüm dosyaları yönetme erişimine izin ver\" anahtarını aç ve geri dön. İnternet yalnız sen Google Drive'ı bağlarsan kullanılır."
            : "Klasörlerini gösterebilmek için depolama iznine ihtiyaç var. İnternet yalnız sen Google Drive'ı bağlarsan kullanılır.", 15, ui.dim);
        t.setSingleLine(false); t.setGravity(Gravity.CENTER); t.setPadding(0, ui.dp(12), 0, ui.dp(20)); l.addView(t);
        Button b = new Button(this); b.setText("İzin ver"); b.setAllCaps(false);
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
        HIDDEN = 29, THEME = 30, SETUP = 31, EDITPATH = 32, NEWDIR = 33, NEWTXT = 34, OPEN = 35, OPENTAB = 36, UNPIN = 37, NOTEPAD = 38, TOHOME = 39,
        ALLCMDS = 40, SETTINGS = 41, UNDO = 42, COLOR = 43, CLEARCLIP = 44, CLEARREC = 45, GORECENT = 46, GOPC = 47, GOTRASH = 48, ZOOMIN = 49, ZOOMOUT = 50, CLEARSEL = 51, CLOSETAB = 52, EDITNAV = 53, TOCLOUD = 54, FROMCLOUD = 55, CLOUD = 56, DOWNLOAD = 57, UNLINK = 58;

    /** Komut şu anki seçimde ve klasörde kullanılabilir mi. Çubuk, menü, tuşlar ve komut arama hep buna bakar. */
    private boolean can(int id) {
        Tab t = tab(); boolean q = t.query != null, any = !sel.isEmpty(), trash = !q && t.loc().equals(TRASH), dir = canWrite(), isHome = !q && t.loc().equals(HOME);
        Entry e = trash ? null : single();
        if (onDrive()) switch (id) {
            case NOTEPAD: case UNZIP: case SHARE: case ZIP: case TOCLOUD: case FROMCLOUD: case PURGE: case RESTORE: case EMPTY: case NEWTXT: case PIN: case UNPIN: case COLOR: case TOHOME: case PATH: return false;
            case PROPS: return e != null;
            case DOWNLOAD: return any;
            case NEW: case NEWDIR: return !q;
            case PASTE: return !q && clips() > 0;
        }
        switch (id) {
            case DOWNLOAD: return false;
            case UNLINK: return DriveAuth.on(this);
            case OPEN: case RENAME: return e != null;
            case OPENTAB: return e != null && e.dir;
            case OPENWITH: return e != null && !e.dir;
            case NOTEPAD: return e != null && !e.dir && e.len <= EditorActivity.MAX;
            case UNZIP: return e != null && e.ext.equals("zip");
            case CUT: case COPY: case DEL: case SHARE: case ZIP: case TOCLOUD: return any && !trash;
            case PURGE: case INVERT: case CLEARSEL: return any;
            case RESTORE: return any && trash;
            case EMPTY: return trash && !items.isEmpty();
            case PASTE: return dir && clips() > 0;
            case CLEARCLIP: return clips() > 0;
            case NEW: case NEWDIR: case NEWTXT: return dir;
            case PIN: case UNPIN: case COLOR: {
                List<String> l = folders(); if (trash || l.isEmpty()) return false;
                return id == COLOR || Places.pins(this).containsAll(l) == (id == UNPIN);
            }
            case TOHOME: return any ? e != null && e.dir : dir;
            case PATH: return !trash && (any || isDir(t.loc()));
            case PROPS: return any || dir;
            case ALL: return !items.isEmpty();
            case SORT: case VIEW: return !isHome;
            case BACK: return q || t.pos > 0;
            case FWD: return t.pos < t.hist.size() - 1;
            case UP: return !isHome;
            case UNDO: return undo != null;
            case CLEARREC: return !q && t.loc().equals(RECENT) && !items.isEmpty();
            case GORECENT: return Cfg.on(this, "gecmis");
            case GOPC: return !isHome;
            case SETUP: return !Places.pc().isDirectory();
            case ZOOMIN: return Cfg.num(this, "boyut", 1, Cfg.ZOOM.length) < Cfg.ZOOM.length - 1;
            case ZOOMOUT: return Cfg.num(this, "boyut", 1, Cfg.ZOOM.length) > 0;
        }
        return true;
    }
    /** Seçili klasörler; seçim yoksa açık klasör. Seçimde dosya varsa boş. */
    private List<String> folders() {
        List<String> r = new ArrayList<String>();
        if (sel.isEmpty()) { if (canWrite()) r.add(tab().loc()); return r; }
        for (Entry e : chosen()) { if (!e.dir) return new ArrayList<String>(); r.add(e.file.getPath()); }
        return r;
    }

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
            case NEWTAB: openTab(start()); break;
            case NEW: if (onDrive()) { create(true); break; } else { PopupMenu m = popup(v); add(m, NEWDIR, "Klasör"); add(m, NEWTXT, "Metin belgesi"); m.show(); break; }
            case NEWDIR: create(true); break;
            case NEWTXT: create(false); break;
            case CUT: case COPY:
                if (sel.isEmpty()) break;
                toClip();
                clipCut = id == CUT; say(clips() + " öğe " + (clipCut ? "taşınacak" : "kopyalanacak") + ". Hedef klasöre gidip Yapıştır'a dokun."); clearSel(); break;
            case PASTE: paste(); break;
            case RENAME: rename(); break;
            case SHARE: share(null); break;
            case TOCLOUD: if (DriveAuth.on(this)) { toClip(); clipCut = false; go(DRV); say("Drive klasörünü aç, sonra Buraya yapıştır'a dokun."); } else share(DRIVE); break;
            case DOWNLOAD: download(cloudItems(), new File(Environment.getExternalStorageDirectory(), "Download"), false); break;
            case UNLINK: unlink(); break;
            case FROMCLOUD: fromCloud(); break;
            case CLOUD: cloud(); break;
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
            case OPENTAB: if (single() != null) openTab(place(single())); break;
            case OPENWITH: if (single() != null) if (single().cloud != null) openCloud(single(), true); else view(single().file, true); break;
            case NOTEPAD: if (single() != null) notepad(single().file); break;
            case PIN: case UNPIN: for (String p : folders()) Places.pin(this, p, id == PIN); fillNav(); clearSel(); say(id == PIN ? "Kenar çubuğuna sabitlendi." : "Kenar çubuğundan kaldırıldı."); break;
            case COLOR: colors(folders()); break;
            case ALLCMDS: palette(); break;
            case SETTINGS: settings(null); break;
            case EDITNAV: settings("kenar"); break;
            case UNDO: if (undo != null) { Undo u = undo; op("Geri alınıyor", u.op, new Runnable() { @Override public void run() { say("Geri alındı."); } }); } break;
            case CLEARCLIP: clip.clear(); cloudClip.clear(); selChanged(); break;
            case CLEARSEL: clearSel(); break;
            case CLEARREC: Cfg.forget(this); load(); break;
            case GORECENT: go(RECENT); break;
            case GOPC: go(HOME); break;
            case GOTRASH: go(TRASH); break;
            case CLOSETAB: closeTab(cur); break;
            case ZOOMIN: case ZOOMOUT: if (can(id)) { prefs.edit().putInt("boyut", Cfg.num(this, "boyut", 1, Cfg.ZOOM.length) + (id == ZOOMIN ? 1 : -1)).apply(); keepScroll(); build(); } break;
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
    private static boolean isDrive(String l) { return l.startsWith(DRV); }
    private boolean onDrive() { return isDrive(tab().loc()); }
    /** Drive konumundaki son klasörün kimliği. */
    private static String driveId(String l) { return l.equals(DRV) ? "root" : l.substring(l.lastIndexOf('/') + 1); }
    private String place(Entry e) {
        if (e.cloud == null) return e.file.getPath();
        driveNames.put(e.cloud.id, e.name); return (tab().query != null ? DRV : tab().loc()) + "/" + e.cloud.id;
    }
    private void toClip() { clip.clear(); cloudClip.clear(); for (Entry e : chosen()) if (e.cloud != null) cloudClip.add(e.cloud); else clip.add(e.file); }
    private List<Drive.Item> cloudItems() { List<Drive.Item> r = new ArrayList<Drive.Item>(); for (Entry e : chosen()) if (e.cloud != null) r.add(e.cloud); return r; }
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
        if (tabs.size() == 1) { stopSearch(); tabs.set(0, new Tab(start())); finish(); return; }
        stopSearch(); tabs.remove(i);
        if (cur > i || cur >= tabs.size()) cur--;
        moved();
    }
    private void up() {
        if (tab().query != null) { endSearch(); return; }
        String l = tab().loc();
        if (l.equals(HOME)) return;
        if (isDrive(l) && !l.equals(DRV)) { go(l.substring(0, l.lastIndexOf('/'))); return; }
        if (!isDir(l)) { go(HOME); return; }
        Volumes.Vol v = Volumes.of(vols, l);
        File p = new File(l).getParentFile();
        go(v == null || v.root.getPath().equals(l) || p == null ? HOME : p.getPath());
    }
    private boolean heads() { return wide || Cfg.on(this, "basliklar"); }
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
        if (l.equals(RECENT)) return "Son kullanılanlar";
        if (isDrive(l)) { String n = l.equals(DRV) ? "Google Drive" : driveNames.get(driveId(l)); return n == null ? "Klasör" : n; }
        Volumes.Vol v = Volumes.of(vols, l);
        return v != null && v.root.getPath().equals(l) ? v.name : new File(l).getName();
    }

    private void load() {
        if (tab().query != null) { selChanged(); return; } // süren aramayı bozma
        final int g = ++gen; final String loc = tab().loc();
        boolean isHome = loc.equals(HOME);
        home.setVisibility(isHome ? View.VISIBLE : View.GONE);
        list.setVisibility(isHome ? View.GONE : View.VISIBLE);
        header.setVisibility(isHome || grid || !heads() ? View.GONE : View.VISIBLE);
        empty.setVisibility(View.GONE);
        if (isHome) { items = new ArrayList<Entry>(); fillHome(); selChanged(); return; }
        if (isDrive(loc)) { fromDrive(loc, null, g); return; }
        final int so = sort; final boolean de = desc, hi = hidden; final List<Volumes.Vol> vs = vols;
        io.execute(new Runnable() { @Override public void run() {
            final List<Entry> r = new ArrayList<Entry>(); String msg = "Bu klasör boş.";
            if (loc.equals(TRASH)) {
                msg = "Geri dönüşüm kutusu boş.";
                for (Volumes.Vol v : vs) for (FileOps.Trashed t : FileOps.listTrash(v.root)) {
                    Entry e = new Entry(t.file); e.trashed = t; e.sub = "Eski yeri: " + new File(t.original).getParent() + "  ·  " + df.format(new Date(t.when)); r.add(e);
                }
            } else if (loc.equals(RECENT)) {
                msg = "Açtığın dosyalar burada listelenir.";
                for (String p : Cfg.recent(MainActivity.this)) { File f = new File(p); if (f.isFile()) { Entry e = new Entry(f); e.sub = FileOps.tilde(f.getParent(), homeDir()); r.add(e); } }
            } else {
                File[] l = new File(loc).listFiles();
                if (l == null) msg = !new File(loc).exists() ? "Klasör bulunamadı." : "Bu klasör açılamıyor. Android, uygulamaların özel klasörlerini (Android/data gibi) korur.";
                else for (File f : l) if (hi || !f.getName().startsWith(".")) r.add(new Entry(f));
            }
            if (!loc.equals(RECENT)) order(r, so, de);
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
        fillAddress(); home.setVisibility(View.GONE); list.setVisibility(View.VISIBLE); header.setVisibility(grid || !heads() ? View.GONE : View.VISIBLE);
        items = new ArrayList<Entry>(); adapter.notifyDataSetChanged();
        empty.setText("Aranıyor…"); empty.setVisibility(View.VISIBLE); selChanged();
        if (onDrive()) { searching = null; fromDrive(null, q, g); return; }
        final List<File> from = new ArrayList<File>();
        if (isDir(tab().loc())) from.add(new File(tab().loc())); else for (Volumes.Vol v : vols) from.add(v.root);
        final int so = sort; final boolean de = desc, hi = hidden;
        finder.execute(new Runnable() { @Override public void run() {
            List<File> out = new ArrayList<File>();
            try { for (File f : from) FileOps.search(f, FileOps.fold(q.trim()), hi, out, 3000, p); } catch (IOException e) { return; }
            final List<Entry> r = new ArrayList<Entry>();
            for (File f : out) { Entry e = new Entry(f); e.sub = FileOps.tilde(f.getParent(), homeDir()); r.add(e); }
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
        ui = new Ui(this); wide = c.screenWidthDp / ui.z >= 640; ui.bars();
        root = new FrameLayout(this); root.setBackgroundColor(ui.bg);
        LinearLayout main = ui.col();
        root.addView(main, new FrameLayout.LayoutParams(-1, -1));

        // sekmeler: sade düzende yalnız birden çok sekme varken görünür
        tabRow = ui.row(); tabScroll = new HorizontalScrollView(this); tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        LinearLayout tl = ui.row(); tl.setPadding(ui.dp(6), ui.dp(4), 0, 0);
        tl.addView(tabScroll, Ui.lp(0, ui.dp(38), 1));
        tl.addView(ui.button(R.drawable.ic_plus, "Yeni sekme", cmd(NEWTAB)), Ui.lp(ui.dp(44), ui.dp(38)));
        main.addView(tabBar = tl);

        // gezinme + adres
        boolean navs = wide || Cfg.on(this, "gezinme"), own = navs && !wide; // own: adres kendi satırında
        LinearLayout nav = ui.row(), bars = ui.col(); bars.setBackgroundColor(ui.panel); nav.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        int s = ui.dp(46);
        bBack = bFwd = bUp = null;
        if (!wide) nav.addView(ui.button(R.drawable.ic_menu, "Yerler", cmd(MENU)), Ui.lp(s, s));
        if (navs) {
            nav.addView(bBack = ui.button(R.drawable.ic_back, "Geri", cmd(BACK)), Ui.lp(s, s));
            nav.addView(bFwd = ui.button(R.drawable.ic_forward, "İleri", cmd(FWD)), Ui.lp(s, s));
            nav.addView(bUp = ui.button(R.drawable.ic_up, "Üst klasör", cmd(UP)), Ui.lp(s, s));
            nav.addView(ui.button(R.drawable.ic_refresh, "Yenile", cmd(REFRESH)), Ui.lp(s, s));
        }
        addrBox = new FrameLayout(this); addrBox.setBackground(ui.round(ui.bg, 10, ui.line));
        addrScroll = new HorizontalScrollView(this); addrScroll.setHorizontalScrollBarEnabled(false); addrScroll.setFillViewport(true);
        address = ui.row(); addrScroll.addView(address, new FrameLayout.LayoutParams(-2, -1));
        addrBox.addView(addrScroll, new FrameLayout.LayoutParams(-1, -1));
        edit = new AutoCompleteTextView(this); edit.setBackground(null); edit.setTextSize(15 * ui.z); edit.setTextColor(ui.text); edit.setHintTextColor(ui.dim);
        edit.setSingleLine(true); edit.setPadding(ui.dp(12), 0, ui.dp(12), 0); edit.setVisibility(View.GONE); edit.setSaveEnabled(false);
        edit.setThreshold(1); edit.setDropDownBackgroundDrawable(ui.round(ui.panel, 8, ui.line));
        edit.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int a, KeyEvent e) {
            if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
            if (edit.getVisibility() == View.VISIBLE) submitEdit();
            return true;
        } });
        // Öneriye dokunmak ya da Tab, Linux kabuğundaki gibi adı tamamlar; Enter klasörü açar.
        edit.setOnItemClickListener(new AdapterView.OnItemClickListener() { @Override public void onItemClick(AdapterView<?> a, View v, int i, long id) { again(edit.getText().toString()); } });
        edit.setOnKeyListener(new View.OnKeyListener() { @Override public boolean onKey(View v, int k, KeyEvent e) {
            if (k != KeyEvent.KEYCODE_TAB || editSearch) return false;
            ListAdapter a = edit.getAdapter(); if (e.getAction() == KeyEvent.ACTION_DOWN && a != null && a.getCount() > 0) again((String) a.getItem(0));
            return true;
        } });
        addrBox.addView(edit, new FrameLayout.LayoutParams(-1, -1));
        if (own) nav.addView(new Space(this), Ui.lp(0, 1, 1));
        else { LinearLayout.LayoutParams p = Ui.lp(0, ui.dp(42), 1); p.leftMargin = p.rightMargin = ui.dp(4); nav.addView(addrBox, p); }
        nav.addView(ui.button(R.drawable.ic_search, "Ara", cmd(SEARCH)), Ui.lp(s, s));
        nav.addView(ui.button(R.drawable.ic_more, "Menü", cmd(MORE)), Ui.lp(s, s));
        bars.addView(nav);
        if (own) { LinearLayout w = ui.row(); w.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(6)); w.addView(addrBox, Ui.lp(-1, ui.dp(42))); bars.addView(w); }
        FrameLayout topBox = new FrameLayout(this); topBox.addView(navBar = bars, new FrameLayout.LayoutParams(-1, -2));

        // seçim sırasında adres satırının yerine geçen çubuk
        LinearLayout sb = ui.row(); sb.setBackgroundColor(ui.sel); sb.setPadding(ui.dp(4), 0, ui.dp(4), 0); sb.setClickable(true);
        sb.addView(ui.button(R.drawable.ic_close, "Seçimi kaldır", cmd(CLEARSEL)), Ui.lp(s, s));
        selText = ui.label("", 16, ui.text); selText.setPadding(ui.dp(8), 0, 0, 0); sb.addView(selText, Ui.lp(0, -2, 1));
        sb.addView(ui.button(R.drawable.ic_all, "Tümünü seç", cmd(ALL)), Ui.lp(s, s));
        sb.setVisibility(View.GONE); topBox.addView(selBar = sb, new FrameLayout.LayoutParams(-1, -1));
        main.addView(topBox);

        fixedBar = wide || Cfg.on(this, "cubuk");
        cmdRow = ui.row(); cmdRow.setPadding(ui.dp(4), 0, ui.dp(4), 0);
        HorizontalScrollView cs = new HorizontalScrollView(this); cs.setHorizontalScrollBarEnabled(false); cs.setFillViewport(true); cs.addView(cmdRow);
        moreBox = ui.row(); LinearLayout ch = new LinearLayout(this); ch.setBackgroundColor(ui.panel); ch.addView(cs, Ui.lp(0, -1, 1)); ch.addView(moreBox, Ui.lp(-2, -1)); // "Diğer" kaymaz, hep görünür
        LinearLayout cb = ui.col(); cb.addView(line(true)); cb.addView(ch, Ui.lp(-1, ui.dp(Cfg.on(this, "yazi") ? 58 : 50))); cmdBox = cb;
        if (wide) main.addView(cb);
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
        ImageButton plus = ui.button(R.drawable.ic_plus, "Yeni klasör veya belge", cmd(NEW)); plus.setImageDrawable(ui.sized(R.drawable.ic_plus, ui.onAccent));
        plus.setBackground(ui.ripple(ui.round(ui.accent, 18, 0))); plus.setElevation(ui.dp(4)); plus.setVisibility(View.GONE); fab = plus;
        FrameLayout.LayoutParams fp = new FrameLayout.LayoutParams(ui.dp(58), ui.dp(58), Gravity.BOTTOM | Gravity.END); fp.setMargins(0, 0, ui.dp(16), ui.dp(16)); body.addView(fab, fp);
        if (!fixedBar) { list.setClipToPadding(false); list.setPadding(0, 0, 0, ui.dp(84)); }

        // kısa bilgi ve "Geri al"
        LinearLayout sn = ui.row(); sn.setBackground(ui.round(ui.dark ? 0xFFE6E9EE : 0xFF263040, 10, 0)); sn.setElevation(ui.dp(6)); sn.setPadding(ui.dp(16), ui.dp(4), ui.dp(6), ui.dp(4)); sn.setMinimumHeight(ui.dp(50));
        snackText = ui.label("", 14, ui.dark ? 0xFF1C2430 : 0xFFFFFFFF); snackText.setSingleLine(false); sn.addView(snackText, Ui.lp(0, -2, 1));
        TextView ub = ui.label("Geri al", 14, (ui.dark ? Cfg.LIGHT : Cfg.DARK)[Cfg.accent(this)]); ub.setTypeface(Typeface.DEFAULT_BOLD); ub.setGravity(Gravity.CENTER); ub.setPadding(ui.dp(12), 0, ui.dp(12), 0);
        ub.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { snack.setVisibility(View.GONE); run(UNDO, v); } }); sn.addView(ub, Ui.lp(-2, ui.dp(42)));
        sn.setVisibility(View.GONE); snack = sn;
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM); np.setMargins(ui.dp(12), 0, ui.dp(fixedBar ? 12 : 86), ui.dp(16)); body.addView(sn, np);

        status = ui.label("", 12.5f, ui.dim); status.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
        if (Cfg.on(this, "durum")) { main.addView(line(true)); main.addView(status); }
        if (!wide) main.addView(cb);

        // dar ekranda açılır gezinti bölmesi
        drawer = new FrameLayout(this); drawer.setVisibility(View.GONE); drawer.setBackgroundColor(0x88000000); drawer.setOnClickListener(cmd(MENU));
        if (!wide) { ns.setClickable(true); drawer.addView(ns, new FrameLayout.LayoutParams(Math.min(ui.dp(290), Math.round((c.screenWidthDp - 56) * ui.d / ui.z)), -1)); }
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
        tabBar.setVisibility(tabs.size() > 1 || Cfg.on(this, "sekmeler") ? View.VISIBLE : View.GONE);
        navState();
    }

    private void navState() { if (bBack != null) { Ui.enable(bBack, can(BACK)); Ui.enable(bFwd, can(FWD)); Ui.enable(bUp, can(UP)); } }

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
            if (l.equals(HOME)) crumb(title(l), HOME, true);
            else {
                ImageButton b = ui.button(R.drawable.ic_pc, "Bu Bilgisayar", cmd(GOPC)); b.setImageDrawable(ui.sized(R.drawable.ic_pc, ui.accent)); address.addView(b, Ui.lp(ui.dp(42), -1));
            }
            if (isDrive(l)) {
                String at = DRV; crumb(title(DRV), DRV, false);
                if (!l.equals(DRV)) for (String p : l.substring(DRV.length() + 1).split("/")) { at += "/" + p; crumb(title(at), at, false); }
            }
            else if (l.equals(TRASH) || l.equals(RECENT)) crumb(title(l), l, false);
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
        navState();
    }

    private void editing(boolean on) {
        edit.setVisibility(on ? View.VISIBLE : View.GONE); addrScroll.setVisibility(on ? View.GONE : View.VISIBLE);
        final InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (on) { edit.requestFocus(); edit.post(new Runnable() { @Override public void run() { im.showSoftInput(edit, 0); } }); }
        else { im.hideSoftInputFromWindow(edit.getWindowToken(), 0); if (list != null) list.requestFocus(); }
    }

    private void hideKeys(View v) { ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0); }

    private void editMode(boolean search) {
        editSearch = search;
        String l = tab().loc();
        edit.setInputType(InputType.TYPE_CLASS_TEXT | (search ? 0 : InputType.TYPE_TEXT_VARIATION_URI));
        edit.setImeOptions((search ? EditorInfo.IME_ACTION_SEARCH : EditorInfo.IME_ACTION_GO) | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        edit.setHint(search ? "Ara: " + title(l) + "  (ör. *.pdf)" : "Klasör yolu, ör. ~/Download");
        edit.setAdapter((PathAdapter) null);
        edit.setText(search ? (tab().query == null ? "" : tab().query) : isDir(l) ? FileOps.tilde(l, homeDir()) : "~/");
        if (search) edit.selectAll(); else { edit.setSelection(edit.length()); edit.setAdapter(new PathAdapter(isDir(l) ? l : homeDir(), hidden)); }
        editing(true);
    }

    private void submitEdit() {
        String s = edit.getText().toString().trim();
        editing(false);
        if (s.length() == 0) return;
        if (editSearch) { keepScroll(); search(s); return; }
        File f = new File(FileOps.resolve(s, isDir(tab().loc()) ? tab().loc() : homeDir(), homeDir()));
        if (f.isDirectory()) go(f.getPath());
        else if (f.isFile()) open(new Entry(f));
        else ui.toast("Bulunamadı: " + s);
    }

    private static String homeDir() { return Environment.getExternalStorageDirectory().getPath(); }
    /** Metni yazıp önerileri yeniden açar. */
    private void again(final String s) { edit.post(new Runnable() { @Override public void run() { edit.setText(s); edit.setSelection(edit.length()); } }); }

    /** Adres çubuğunda klasör adı tamamlama. Süzgeç kendi iş parçacığında çalışır. */
    private final class PathAdapter extends BaseAdapter implements Filterable {
        private final String cwd; private final boolean hid; private List<String> l = new ArrayList<String>();
        PathAdapter(String cwd, boolean hid) { this.cwd = cwd; this.hid = hid; }
        @Override public int getCount() { return l.size(); }
        @Override public Object getItem(int i) { return l.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View v, ViewGroup g) {
            TextView t = v instanceof TextView ? (TextView) v : ui.label("", 15, ui.text);
            t.setEllipsize(android.text.TextUtils.TruncateAt.START); t.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12)); t.setText(l.get(i)); return t;
        }
        @Override public Filter getFilter() {
            return new Filter() {
                @Override protected FilterResults performFiltering(CharSequence c) {
                    FilterResults r = new FilterResults(); List<String> x = c == null ? new ArrayList<String>() : FileOps.complete(c.toString(), cwd, homeDir(), hid, 30);
                    r.values = x; r.count = x.size(); return r;
                }
                @SuppressWarnings("unchecked") @Override protected void publishResults(CharSequence c, FilterResults r) {
                    l = r.values == null ? new ArrayList<String>() : (List<String>) r.values;
                    if (l.isEmpty()) notifyDataSetInvalidated(); else notifyDataSetChanged();
                }
            };
        }
    }

    // ---- gezinti bölmesi ----
    private void section(String s) {
        TextView t = ui.label(s, 12, ui.dim); t.setTypeface(Typeface.DEFAULT_BOLD); t.setPadding(ui.dp(10), ui.dp(14), 0, ui.dp(5)); navPane.addView(t);
    }
    private void navItem(int icon, String s, final String loc, final Places.Place place) {
        boolean on = tab().loc().equals(loc);
        LinearLayout r = ui.row(); r.setBackground(ui.ripple(on ? ui.round(ui.sel, 6, 0) : null)); r.setPadding(ui.dp(10), 0, ui.dp(8), 0);
        ImageView i = new ImageView(this); i.setImageDrawable(place != null && place.pinned ? new Ui.FolderIcon(Cfg.folder(this, loc)) : ui.icon(icon, ui.accent)); r.addView(i, Ui.lp(ui.dp(22), ui.dp(22)));
        TextView t = ui.label(s, 14.5f, ui.text); t.setPadding(ui.dp(12), 0, 0, 0); r.addView(t, Ui.lp(0, -2, 1));
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go(loc); } });
        r.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) {
            PopupMenu m = new PopupMenu(MainActivity.this, v);
            m.getMenu().add(0, 1, 0, "Yeni sekmede aç");
            if (isDir(loc)) m.getMenu().add(0, 2, 0, "Telefonun ana ekranına ekle");
            if (place != null) m.getMenu().add(0, 3, 0, "Kenar çubuğundan kaldır");
            if (loc.equals(DRV)) m.getMenu().add(0, 5, 0, "Drive bağlantısını kes");
            m.getMenu().add(0, 4, 0, "Kenar çubuğunu düzenle…");
            m.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() { @Override public boolean onMenuItemClick(MenuItem x) {
                if (x.getItemId() == 1) openTab(loc);
                else if (x.getItemId() == 2) toHome(loc);
                else if (x.getItemId() == 3) { Places.hide(MainActivity.this, place); fillNav(); }
                else if (x.getItemId() == 5) unlink();
                else settings("kenar");
                return true; } });
            m.show(); return true; } });
        navPane.addView(r, Ui.lp(-1, ui.dp(wide ? 40 : 46)));
    }
    private void navCmd(int icon, String s, final int id) {
        LinearLayout r = ui.row(); r.setBackground(ui.ripple(null)); r.setPadding(ui.dp(10), 0, ui.dp(8), 0);
        ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(icon, ui.dim)); r.addView(i, Ui.lp(ui.dp(22), ui.dp(22)));
        TextView t = ui.label(s, 14.5f, ui.text); t.setPadding(ui.dp(12), 0, 0, 0); r.addView(t, Ui.lp(0, -2, 1));
        r.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { drawer(false); run(id, v); } });
        navPane.addView(r, Ui.lp(-1, ui.dp(wide ? 40 : 46)));
    }

    private void fillNav() {
        navPane.removeAllViews();
        section("YERLER");
        for (Places.Place p : Places.shown(this)) navItem(p.icon, p.name, p.loc, p);
        section("AYGITLAR");
        navItem(R.drawable.ic_pc, "Bu Bilgisayar", HOME, null);
        for (Volumes.Vol v : vols) navItem(v.removable ? R.drawable.ic_sd : R.drawable.ic_drive, v.name, v.root.getPath(), null);
        navItem(R.drawable.ic_delete, "Geri Dönüşüm Kutusu", TRASH, null);
        if (DriveAuth.on(this)) navItem(R.drawable.ic_cloud, "Google Drive", DRV, null); else navCmd(R.drawable.ic_cloud, "Google Drive", CLOUD);
        section("ARAÇLAR");
        navCmd(R.drawable.ic_settings, "Ayarlar ve kişiselleştirme", SETTINGS);
        navCmd(R.drawable.ic_cmd, "Tüm komutlar", ALLCMDS);
    }

    private void settings(String part) { startActivity(new Intent(this, SettingsActivity.class).putExtra("bolum", part).putExtra("yer", isDir(tab().loc()) ? tab().loc() : null)); }

    /** Kısa bilgi; son işlem geri alınabiliyorsa düğmesiyle. */
    private void say(String s) { say(s, null); }
    private void say(String s, Op back) {
        undo = back == null ? undo : new Undo(s, back);
        snackText.setText(s); ((ViewGroup) snack).getChildAt(1).setVisibility(back == null ? View.GONE : View.VISIBLE); snack.setVisibility(View.VISIBLE);
        h.removeCallbacks(hush); h.postDelayed(hush, back == null ? 3500 : 8000);
    }
    private final Runnable hush = new Runnable() { @Override public void run() { if (snack != null) snack.setVisibility(View.GONE); } };

    /** Yazarak komut bulma penceresi: o an kullanılabilen her komut burada. */
    private void palette() {
        final List<Cmds.Cmd> all = new ArrayList<Cmds.Cmd>(), now = new ArrayList<Cmds.Cmd>();
        for (Cmds.Cmd c : Cmds.ALL) if (c.id != ALLCMDS && can(c.id)) all.add(c);
        now.addAll(all);
        LinearLayout l = ui.col(); l.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), 0);
        final EditText q = new EditText(this); q.setHint("Komut ara"); q.setSingleLine(true); q.setTextSize(16 * ui.z); l.addView(q, Ui.lp(-1, -2));
        final ListView v = new ListView(this); v.setDivider(null); l.addView(v, Ui.lp(-1, ui.dp(420)));
        final BaseAdapter a = new BaseAdapter() {
            @Override public int getCount() { return now.size(); }
            @Override public Object getItem(int i) { return now.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View x, ViewGroup g) {
                Cmds.Cmd c = now.get(i); LinearLayout r = ui.row(); r.setMinimumHeight(ui.dp(48)); r.setPadding(ui.dp(6), 0, ui.dp(6), 0);
                ImageView m = new ImageView(MainActivity.this); m.setImageDrawable(ui.icon(c.icon, ui.accent)); r.addView(m, Ui.lp(ui.dp(22), ui.dp(22)));
                TextView t = ui.label(c.name, 15, ui.text); t.setSingleLine(false); t.setPadding(ui.dp(14), 0, ui.dp(6), 0); r.addView(t, Ui.lp(0, -2, 1));
                r.addView(ui.label(c.hint, 12, ui.dim), Ui.lp(-2, -2)); return r;
            }
        };
        v.setAdapter(a);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Tüm komutlar").setView(l).setNegativeButton("Kapat", null).create();
        final AdapterView.OnItemClickListener pick = new AdapterView.OnItemClickListener() { @Override public void onItemClick(AdapterView<?> p, View x, int i, long id) { if (i < now.size()) { hideKeys(q); d.dismiss(); run(now.get(i).id, addrBox); } } };
        v.setOnItemClickListener(pick);
        q.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                String f = FileOps.fold(s.toString().trim()); now.clear(); for (Cmds.Cmd c : all) if (FileOps.fold(c.name + " " + c.label).contains(f)) now.add(c);
                a.notifyDataSetChanged();
            }
        });
        q.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView t, int x, KeyEvent k) { if ((k == null || k.getAction() == KeyEvent.ACTION_DOWN) && d.isShowing()) pick.onItemClick(null, null, 0, 0); return true; } });
        d.show();
    }

    private void colors(final List<String> l) {
        if (l.isEmpty()) return;
        LinearLayout c = ui.col(); c.setPadding(ui.dp(20), ui.dp(12), ui.dp(12), 0);
        final AlertDialog[] d = new AlertDialog[1]; final int now = Cfg.folder(this, l.get(0)); int k = 0; while (Cfg.FOLDERS[k] != now) k++;
        c.addView(SettingsActivity.swatchRow(ui, Cfg.FOLDERS, Cfg.FOLDER, k, new SettingsActivity.Pick() { @Override public void done(int i) { paint(l, i); d[0].dismiss(); } }));
        d[0] = new AlertDialog.Builder(this).setTitle("Klasör rengi").setView(c).setNegativeButton("Vazgeç", null)
            .setNeutralButton("Genel renk", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { paint(l, -1); } }).show();
    }
    private void paint(List<String> l, int i) { for (String p : l) Cfg.folder(this, p, i); fillNav(); clearSel(); }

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
        homeTitle(l, "Yerler");
        int n = wide ? 4 : 2, k = 0; LinearLayout row = null;
        for (final Places.Place p : Places.shown(this)) {
            if (k % n == 0) { row = new LinearLayout(this); l.addView(row, Ui.lp(-1, -2)); }
            LinearLayout c = ui.row(); c.setPadding(ui.dp(12), 0, ui.dp(8), 0); c.setBackground(ui.ripple(ui.round(ui.bg, 10, ui.line)));
            ImageView i = new ImageView(this); i.setImageDrawable(p.pinned ? new Ui.FolderIcon(Cfg.folder(this, p.loc)) : ui.icon(p.icon, ui.accent)); c.addView(i, Ui.lp(ui.dp(26), ui.dp(26)));
            TextView t = ui.label(p.name, 14.5f, ui.text); t.setSingleLine(false); t.setMaxLines(2); t.setPadding(ui.dp(10), 0, 0, 0); c.addView(t, Ui.lp(0, -2, 1));
            c.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View x) { go(p.loc); } });
            LinearLayout.LayoutParams q = Ui.lp(0, ui.dp(58), 1); q.setMargins(k % n == 0 ? 0 : ui.dp(8), 0, 0, ui.dp(8)); row.addView(c, q); k++;
        }
        while (row != null && k++ % n != 0) { LinearLayout.LayoutParams q = Ui.lp(0, 1, 1); q.leftMargin = ui.dp(8); row.addView(new Space(this), q); }
        if (!Places.pc().isDirectory()) {
            TextView b = ui.label("PC klasör düzenini kur", 14.5f, ui.accent); b.setGravity(Gravity.CENTER); b.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12)); b.setBackground(ui.ripple(ui.round(ui.panel, 10, ui.accent))); b.setOnClickListener(cmd(SETUP));
            LinearLayout.LayoutParams p = Ui.lp(-2, -2); p.topMargin = ui.dp(10); l.addView(b, p);
        }
        home.removeAllViews(); home.addView(l);
    }
    private void homeTitle(LinearLayout l, String s) { TextView t = ui.label(s, 15, ui.dim); t.setPadding(0, ui.dp(14), 0, ui.dp(8)); l.addView(t); }

    // ---- liste ----
    private boolean detail;
    private void applyView() {
        detail = Cfg.on(this, "ayrinti");
        list.setNumColumns(grid ? GridView.AUTO_FIT : 1);
        if (grid) list.setColumnWidth(ui.dp(98));
        list.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        list.setAdapter(adapter);
        header.removeAllViews();
        head("Ad", 0, 0);
        if (wide) { head("Değiştirme tarihi", 1, 150); head("Tür", 2, 150); head("Boyut", 3, 90); }
        else { head("Tarih", 1, 76); head("Tür", 2, 62); head("Boyut", 3, 78); }
        header.setVisibility(grid || !heads() || tab().loc().equals(HOME) && tab().query == null ? View.GONE : View.VISIBLE);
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
            if (r.sub != null) r.sub.setText(e.sub != null ? e.sub : wide || !detail ? "" : df.format(new Date(e.mod)) + (e.dir || e.cloud != null && e.cloud.size < 0 ? "" : "  ·  " + FileOps.size(e.len)));
            if (r.sub != null) r.sub.setVisibility((wide || !detail) && e.sub == null ? View.GONE : View.VISIBLE);
            if (r.date != null) { r.date.setText(df.format(new Date(e.mod))); r.type.setText(Types.name(e.dir, e.ext)); r.size.setText(e.dir || e.cloud != null && e.cloud.size < 0 ? "" : FileOps.size(e.len)); }
            r.icon.setTag(null);
            r.icon.setImageDrawable(e.dir ? new Ui.FolderIcon(Cfg.folder(MainActivity.this, e.key())) : new Ui.FileIcon(Types.color(e.ext), e.ext));
            int ty = Types.of(e.ext);
            if (!e.dir && e.cloud == null && (ty == Types.IMAGE && !e.ext.equals("svg") || ty == Types.VIDEO)) Thumbs.load(r.icon, e.file, e.mod, ty, ui.dp(grid ? 64 : 40));
            boolean ghost = e.name.startsWith(".") || clipCut && (e.cloud == null ? clip.contains(e.file) : cut(e.cloud));
            r.icon.setAlpha(ghost ? .5f : 1f);
            r.check.setVisibility(on ? View.VISIBLE : View.GONE);
            v.setBackground(on ? ui.round(ui.sel, 6, 0) : null);
            v.setContentDescription(e.name + ", " + Types.name(e.dir, e.ext) + (on ? ", seçili" : ""));
            return v;
        }
        private boolean cut(Drive.Item i) { for (Drive.Item x : cloudClip) if (x.own.equals(i.own)) return true; return false; }
        private View make() {
            Row r = new Row(); LinearLayout l = grid ? ui.col() : ui.row();
            l.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            FrameLayout f = new FrameLayout(MainActivity.this);
            int s = ui.dp(grid ? 64 : 40);
            r.icon = new ImageView(MainActivity.this); f.addView(r.icon, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            r.check = new ImageView(MainActivity.this); r.check.setBackground(ui.round(ui.accent, 10, 0)); r.check.setImageDrawable(ui.icon(R.drawable.ic_check, ui.onAccent));
            f.addView(r.check, new FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.BOTTOM | Gravity.END));
            r.name = ui.label("", grid ? 12.5f : 15, ui.text);
            if (grid) {
                l.setGravity(Gravity.CENTER_HORIZONTAL); l.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(4));
                l.addView(f, Ui.lp(ui.dp(70), ui.dp(70)));
                r.name.setSingleLine(false); r.name.setMaxLines(2); r.name.setGravity(Gravity.CENTER); l.addView(r.name, Ui.lp(-1, -2));
                l.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp(78 + 44 * ui.tall)));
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
                l.setLayoutParams(new AbsListView.LayoutParams(-1, ui.dp((wide || !detail ? 54 : 62) * ui.tall)));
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
            selText.setText(sel.size() + " seçili" + (b > 0 ? "  ·  " + FileOps.size(b) : ""));
            status.setText(items.size() + " öğe" + (sel.isEmpty() ? "" : "   |   " + sel.size() + " öğe seçili" + (b > 0 ? "  " + FileOps.size(b) : "")));
        }
        refreshCmds();
    }

    private void command(int icon, String s, int id, boolean on) {
        LinearLayout b = ui.col(); b.setGravity(Gravity.CENTER); b.setBackground(ui.ripple(null)); b.setPadding(ui.dp(3), 0, ui.dp(3), 0); b.setMinimumWidth(ui.dp(wide ? 64 : 54));
        ImageView i = new ImageView(this); i.setImageDrawable(ui.icon(icon, ui.text)); b.addView(i, Ui.lp(ui.dp(23), ui.dp(23)));
        if (Cfg.on(this, "yazi")) { TextView t = ui.label(s, 11.5f, ui.text); t.setPadding(0, ui.dp(2), 0, 0); b.addView(t, Ui.lp(-2, -2)); }
        b.setOnClickListener(cmd(id)); Ui.enable(b, on); b.setContentDescription(s);
        b.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { settings("cubuk"); return true; } });
        if (id == MORE) moreBox.addView(b, Ui.lp(ui.dp(62), -1)); else cmdRow.addView(b, wide ? Ui.lp(-2, -1) : Ui.lp(-2, -1, 1));
    }
    /** Yalnız seçimle çalışan komutlar: sade düzende seçim çubuğunda bunlar çıkar. */
    private static final List<Integer> ONSEL = Arrays.asList(OPEN, OPENTAB, OPENWITH, NOTEPAD, UNZIP, COPY, CUT, RENAME, DEL, PURGE, SHARE, TOCLOUD, ZIP, PIN, UNPIN, TOHOME, COLOR, PATH, PROPS, DOWNLOAD);

    private void refreshCmds() {
        cmdRow.removeAllViews(); moreBox.removeAllViews();
        boolean any = !sel.isEmpty(), trash = tab().loc().equals(TRASH) && tab().query == null, show = true;
        if (trash) {
            show = fixedBar || !items.isEmpty();
            command(R.drawable.ic_restore, "Geri yükle", RESTORE, any); command(R.drawable.ic_close, "Kalıcı sil", PURGE, any); command(R.drawable.ic_delete, "Kutuyu boşalt", EMPTY, !items.isEmpty());
        } else if (!fixedBar && !any) {
            show = clips() > 0;
            if (show) { command(R.drawable.ic_paste, can(PASTE) ? "Buraya yapıştır (" + clips() + ")" : "Bir klasör aç", PASTE, can(PASTE)); command(R.drawable.ic_close, "Vazgeç", CLEARCLIP, true); }
        } else {
            for (String k : Order.shown(Cmds.bar(prefs.getString("cubukduzen", null)))) {
                Cmds.Cmd c = Cmds.of(k); boolean can = can(c.id);
                if (!can && (c.id == DOWNLOAD || !fixedBar) || !fixedBar && !ONSEL.contains(c.id)) continue; // İndir yalnız Drive'da çıkar
                command(c.id == VIEW && grid ? R.drawable.ic_list : c.icon, c.id == VIEW ? grid ? "Liste" : "Simgeler" : c.label, c.id, can);
            }
            command(R.drawable.ic_more, "Diğer", MORE, true);
        }
        cmdBox.setVisibility(show ? View.VISIBLE : View.GONE);
        boolean pick = any && !fixedBar;
        selBar.setVisibility(pick ? View.VISIBLE : View.GONE); navBar.setVisibility(pick ? View.INVISIBLE : View.VISIBLE);
        fab.setVisibility(!fixedBar && !any && can(NEW) ? View.VISIBLE : View.GONE);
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
        PopupMenu m = popup(v); boolean any = !sel.isEmpty(), mouse = v != null && v.getParent() == body; // sağ tıkta her şey, düğmede yalnız çubukta olmayanlar
        List<String> bar = any && !mouse ? Order.shown(Cmds.bar(prefs.getString("cubukduzen", null))) : new ArrayList<String>();
        int[] l = any ? new int[]{RESTORE, DOWNLOAD, OPEN, OPENTAB, OPENWITH, UNZIP, COPY, CUT, RENAME, DEL, PURGE, SHARE, TOCLOUD, ZIP, PIN, UNPIN, COLOR, TOHOME, PROPS}
            : new int[]{EMPTY, CLEARREC, NEWDIR, NEWTXT, PASTE, FROMCLOUD, UNDO, SORT, VIEW, HIDDEN, NEWTAB, PIN, TOHOME, PROPS, SETUP, SETTINGS};
        for (int id : l) {
            Cmds.Cmd c = Cmds.of(id);
            if (!can(id) || bar.contains(c.key) || id == PURGE && !tab().loc().equals(TRASH) || id == SETUP && !tab().loc().equals(HOME)) continue;
            if (!any && !mouse && !fixedBar && (id == NEWDIR || id == NEWTXT || id == PASTE)) continue; // + düğmesi ve yapıştırma çubuğu zaten ekranda
            String s = c.name;
            if (id == VIEW) s = grid ? "Liste görünümü" : "Simge görünümü"; else if (id == HIDDEN) s = "Gizli dosyalar";
            else if (id == PROPS && !any) s = "Klasör özellikleri"; else if (id == PIN && !any) s = "Bu klasörü sabitle"; else if (id == TOHOME && !any) s = "Bu klasörü ana ekrana ekle";
            MenuItem i = add(m, id, s); if (id == HIDDEN) i.setCheckable(true).setChecked(hidden);
        }
        add(m, ALLCMDS, "Tüm komutlar…");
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
        if (e.dir) { go(place(e)); return; }
        if (e.cloud != null) { openCloud(e, false); return; }
        Cfg.used(this, e.file.getPath());
        if (e.ext.equals("zip")) { askZip(e.file); return; }
        if (Types.editable(e.ext) && e.len <= EditorActivity.MAX) { notepad(e.file); return; }
        view(e.file, false);
    }
    private void askZip(final File f) {
        new AlertDialog.Builder(this).setTitle(f.getName()).setItems(new String[]{"Buraya ayıkla", "Başka uygulamayla aç"}, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) { if (i == 0) unzip(f); else view(f, true); } }).show();
    }
    private void notepad(File f) { startActivity(new Intent(this, EditorActivity.class).putExtra("path", f.getPath())); }

    private void view(File f, boolean choose) { view(f, choose, true); }
    private void view(File f, boolean choose, boolean write) {
        Uri u = FilesProvider.uri(f);
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, FilesProvider.mime(f.getName()));
        i.setClipData(ClipData.newRawUri(f.getName(), u));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | (write ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0));
        try { startActivity(choose ? Intent.createChooser(i, "Birlikte aç") : i); }
        catch (ActivityNotFoundException e) {
            try { startActivity(Intent.createChooser(i.setDataAndType(u, "*/*"), "Birlikte aç")); } catch (Exception x) { ui.toast("Bu dosyayı açabilecek uygulama yok."); }
        } catch (Exception e) { ui.toast("Dosya açılamadı: " + e.getMessage()); }
    }

    // ---- Google Drive (doğrudan bağlantı) ----
    /** İzin düşmüşse bağlantıyı da temizleyen Drive işi. */
    private Op driveOp(final Op o) { return new Op() { @Override public void run(FileOps.Progress p) throws Exception { try { o.run(p); } catch (Drive.Lost e) { DriveAuth.lost(MainActivity.this); throw e; } } }; }
    private Drive drive() { return new Drive(DriveAuth.get(this)); }

    /** Klasörü (loc) ya da aramayı (q) ağdan getirir. */
    private void fromDrive(final String loc, final String q, final int g) {
        if (!DriveAuth.on(this)) { show(new ArrayList<Entry>(), "Google Drive bağlı değil. Yerler menüsünden Google Drive'a dokunup bağla."); return; }
        if (items.isEmpty()) { empty.setText(q == null ? "Yükleniyor…" : "Aranıyor…"); empty.setVisibility(View.VISIBLE); }
        final Drive d = drive(); final int so = sort; final boolean de = desc;
        net.execute(new Runnable() { @Override public void run() {
            final List<Entry> r = new ArrayList<Entry>(); String msg = q == null ? "Bu klasör boş." : "\"" + q + "\" için sonuç bulunamadı."; boolean lost = false;
            try { for (Drive.Item i : q == null ? d.list(driveId(loc)) : d.search(q.replace("*", " ").trim(), 1000)) r.add(new Entry(i)); order(r, so, de); }
            catch (Drive.Lost e) { lost = true; DriveAuth.lost(MainActivity.this); msg = e.getMessage(); }
            catch (Exception e) { msg = e.getMessage() == null ? e.toString() : e.getMessage(); }
            final String m = msg; final boolean x = lost;
            h.post(new Runnable() { @Override public void run() { if (g != gen || dead) return; show(r, m); if (x) { fillNav(); connect(); } } });
        } });
    }

    private void connect() {
        LinearLayout l = ui.col(); l.setPadding(ui.dp(22), ui.dp(8), ui.dp(22), 0);
        TextView t = ui.label("Google, her uygulamanın bir kez kaydedilmesini istiyor. Kaydı Google Cloud'da yaptıktan sonra indirdiğin istemci dosyasını (client_secret….json) seç ya da bilgileri elle yaz. Ardından tarayıcıda Google hesabına girip izin vereceksin; şifreni bu uygulama görmez.", 14, ui.dim); t.setSingleLine(false); l.addView(t);
        final Drive.Auth a = DriveAuth.get(this);
        final EditText id = new EditText(this), se = new EditText(this); id.setHint("İstemci kimliği"); id.setSingleLine(true); id.setText(a.id); l.addView(id, Ui.lp(-1, -2));
        se.setHint("Gizli anahtar"); se.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); se.setText(a.secret); l.addView(se, Ui.lp(-1, -2));
        ScrollView v = new ScrollView(this); v.addView(l);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Google Drive'ı bağla").setView(v).setPositiveButton("Bağlan", null).setNeutralButton("Dosya seç", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) {
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), KEYFILE); } catch (ActivityNotFoundException e) { alert("Dosya seçici açılamadı", "Bilgileri elle yaz."); }
        } }).setNegativeButton("Vazgeç", null).show();
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View b) {
            String x = id.getText().toString().trim();
            if (!x.endsWith(".apps.googleusercontent.com")) { id.setError(".apps.googleusercontent.com ile biten kimliği yaz"); return; }
            hideKeys(id); d.dismiss(); DriveAuth.start(MainActivity.this, x, se.getText().toString());
        } });
    }
    private void keyFile(Uri u) {
        try {
            InputStream in = getContentResolver().openInputStream(u); if (in == null) throw new IOException("Dosya açılamadı.");
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            try { while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > 100000) throw new IOException("Bu, Google'dan indirilen istemci dosyası değil."); } } finally { in.close(); }
            String[] c = Drive.client(o.toString("UTF-8")); DriveAuth.start(this, c[0], c[1]);
        } catch (Exception e) { alert("Dosya okunamadı", e.getMessage()); }
    }
    private void unlink() {
        new AlertDialog.Builder(this).setTitle("Drive bağlantısı kesilsin mi?").setMessage("Drive'daki ve telefondaki dosyalarına dokunulmaz. İstediğinde yeniden bağlayabilirsin.").setNegativeButton("Vazgeç", null).setPositiveButton("Kes", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
            DriveAuth.disconnect(MainActivity.this); cloudClip.clear(); if (onDrive()) go(HOME); else { fillNav(); selChanged(); } say("Drive bağlantısı kesildi.");
        } }).show();
    }

    /** Geçici kopyayı indirip salt okunur açar: başka uygulamada yapılan değişiklik Drive'a dönmez. */
    private void openCloud(final Entry e, final boolean choose) {
        final File base = new File(getCacheDir(), "drive"), to = new File(base, String.valueOf(System.currentTimeMillis())); final File[] f = new File[1]; final Drive d = drive();
        op("Drive'dan açılıyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception {
            File[] old = base.listFiles(); if (old != null) for (File x : old) if (System.currentTimeMillis() - x.lastModified() > 86400000L) FileOps.deleteTree(x, new FileOps.Progress());
            if (!to.mkdirs()) throw new IOException("Geçici klasör oluşturulamadı.");
            p.total = e.len; f[0] = d.download(e.cloud, to, p);
        } }), new Runnable() { @Override public void run() { if (f[0] != null) view(f[0], choose, false); } });
    }

    private void download(final List<Drive.Item> l, final File to, final boolean mv) {
        if (l.isEmpty()) return;
        final Drive d = drive();
        op(mv ? "Drive'dan taşınıyor" : "Drive'dan indiriliyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException("Hedef klasör oluşturulamadı.");
            long n = 0; boolean known = true; for (Drive.Item i : l) { if (i.size >= 0) n += i.size; else known = false; }
            if (n > to.getUsableSpace()) throw new IOException("Yeterli yer yok. Gereken: " + FileOps.size(n));
            if (known) p.total = n;
            List<File> done = new ArrayList<File>();
            for (Drive.Item i : l) {
                int bad = p.failed; File f = d.download(i, to, p); if (f != null) done.add(f);
                if (mv && f != null && p.failed == bad) d.trash(i.own, true); // yalnız eksiksiz inen
            }
            scan(done);
        } }), new Runnable() { @Override public void run() { if (mv) cloudClip.clear(); say(l.size() + " öğe \"" + title(to.getPath()) + "\" klasörüne " + (mv ? "taşındı. Asılları Drive'ın çöp kutusunda." : "indirildi.")); } });
    }

    private void pasteToDrive() {
        final String to = driveId(tab().loc()); final boolean mv = clipCut; final Drive d = drive();
        final List<File> f = new ArrayList<File>(clip); final List<Drive.Item> c = new ArrayList<Drive.Item>(cloudClip); final List<Volumes.Vol> vs = vols;
        op(f.isEmpty() ? mv ? "Taşınıyor" : "Kopyalanıyor" : "Drive'a yükleniyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception {
            if (!f.isEmpty()) { long n = 0; for (File x : f) n += FileOps.measure(x, p)[0]; p.total = n; }
            Set<String> taken = mv && f.isEmpty() ? null : d.names(to);
            for (Drive.Item i : c) { p.check(); p.current = i.name; try { if (mv) d.move(i, to); else d.copy(i, to, taken); } catch (Drive.Lost e) { throw e; } catch (IOException e) { p.fail(i.name + ": " + e.getMessage()); } }
            for (File x : f) {
                if (!x.exists()) { p.fail(x.getName() + ": bulunamadı"); continue; }
                int bad = p.failed; d.upload(x, to, taken, p);
                if (!mv || p.failed != bad) continue;
                Volumes.Vol v = Volumes.of(vs, x.getPath()); if (v == null) p.fail(x.getName() + ": yüklendi, telefondaki kopyası silinemedi"); else FileOps.trash(Collections.singletonList(x), v.root, new FileOps.Progress());
            }
            if (mv) scan(f);
        } }), new Runnable() { @Override public void run() {
            if (mv) { clip.clear(); cloudClip.clear(); }
            say((f.size() + c.size()) + " öğe " + (f.isEmpty() ? mv ? "taşındı." : "kopyalandı." : mv ? "Drive'a taşındı. Asılları geri dönüşüm kutusunda." : "Drive'a yüklendi."));
        } });
    }

    // ---- Drive uygulaması ve diğer bulutlar: aktarımı o uygulama yapar, bağlantı gerekmez ----
    static final String DRIVE = "com.google.android.apps.docs"; private static final int PICK = 2, KEYFILE = 3;
    private static File cloudTo; // seçici açıkken etkinlik yeniden kurulabilir

    private void cloud() {
        final Intent app = getPackageManager().getLaunchIntentForPackage(DRIVE);
        final String[] n = {"Drive'ı bağla ve klasör gibi aç", "Drive'dan dosya al", "Drive'a dosya yükle", app == null ? "Drive uygulaması kurulu değil" : "Drive uygulamasını aç"};
        new AlertDialog.Builder(this).setTitle("Google Drive").setItems(n, new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
            if (i == 0) connect();
            else if (i == 1) fromCloud();
            else if (i == 3) { if (app != null) startActivity(app); }
            else if (can(TOCLOUD)) share(DRIVE);
            else alert("Drive'a yükle", "Göndermek istediğin dosyalara basılı tutarak seç, sonra Diğer > Drive'a yükle'ye dokun.");
        } }).setNegativeButton("Kapat", null).show();
    }

    /** Android'in dosya seçicisini açar; Drive, kurulu ve oturumu açıksa seçicinin yan menüsündedir. */
    private void fromCloud() {
        cloudTo = canWrite() ? new File(tab().loc()) : new File(Environment.getExternalStorageDirectory(), "Download");
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK);
            Toast.makeText(this, "Sol üstteki ☰ menüsünden Drive'ı seç. Dosyalar \"" + title(cloudTo.getPath()) + "\" klasörüne kopyalanacak.", Toast.LENGTH_LONG).show();
        } catch (ActivityNotFoundException e) { alert("Dosya seçici açılamadı", "Bu telefonda Android'in dosya seçicisi yok."); }
    }

    @Override protected void onActivityResult(int req, int res, Intent d) {
        if (req == KEYFILE && res == RESULT_OK && d != null && d.getData() != null) { keyFile(d.getData()); return; }
        if (req != PICK || res != RESULT_OK || d == null || cloudTo == null) return;
        final List<Uri> u = new ArrayList<Uri>(); ClipData c = d.getClipData();
        if (c != null) for (int i = 0; i < c.getItemCount(); i++) u.add(c.getItemAt(i).getUri()); else if (d.getData() != null) u.add(d.getData());
        final File to = cloudTo;
        if (!u.isEmpty()) h.post(new Runnable() { @Override public void run() { if (!dead && built) receive(u, to); } }); // onResume arayüzü kurduktan sonra
    }

    private void receive(final List<Uri> l, final File to) {
        op("Dosyalar alınıyor", new Op() { @Override public void run(FileOps.Progress p) throws Exception {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException("Hedef klasör oluşturulamadı.");
            String[] name = new String[l.size()]; long total = 0;
            for (int i = 0; i < name.length; i++) {
                android.database.Cursor q = null;
                try {
                    q = getContentResolver().query(l.get(i), new String[]{android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE}, null, null, null);
                    if (q != null && q.moveToFirst()) { name[i] = q.getString(0); if (q.isNull(1)) total = -1; else if (total >= 0) total += q.getLong(1); } else total = -1;
                } catch (RuntimeException e) { total = -1; } finally { if (q != null) q.close(); }
            }
            if (total > to.getUsableSpace()) throw new IOException("Yeterli yer yok. Gereken: " + FileOps.size(total));
            p.total = Math.max(0, total);
            List<File> done = new ArrayList<File>();
            for (int i = 0; i < name.length; i++) {
                p.check(); if (name[i] != null) p.current = name[i];
                try {
                    InputStream in = getContentResolver().openInputStream(l.get(i));
                    if (in == null) throw new IOException("açılamadı");
                    try { done.add(FileOps.receive(in, to, name[i], p)); } finally { in.close(); }
                } catch (FileOps.Cancelled e) { throw e; }
                catch (Exception e) { p.fail((name[i] == null ? "Dosya" : name[i]) + ": alınamadı. İnternet bağlantını kontrol et. (" + e.getMessage() + ")"); }
            }
            scan(done);
        } }, new Runnable() { @Override public void run() { say(l.size() + " dosya \"" + title(to.getPath()) + "\" klasörüne alındı."); } });
    }

    /** @param app null ise paylaşma penceresi; değilse doğrudan o uygulama (kuruluysa) */
    private void share(String app) {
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
        if (app != null) {
            try { startActivity(new Intent(i).setPackage(app)); return; } catch (ActivityNotFoundException e) { ui.toast("Drive uygulaması kurulu değil. Başka bir uygulama seçebilirsin."); }
        }
        startActivity(Intent.createChooser(i, "Paylaş"));
    }

    private void prompt(String title, String init, int select, String ok, final Text cb) {
        final EditText e = new EditText(this); e.setSingleLine(true); e.setText(init); e.setSelection(0, Math.max(0, Math.min(select, init.length())));
        FrameLayout f = new FrameLayout(this); f.setPadding(ui.dp(20), ui.dp(10), ui.dp(20), 0); f.addView(e);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle(title).setView(f).setPositiveButton(ok, null).setNegativeButton("Vazgeç", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show(); e.requestFocus();
        final Runnable go = new Runnable() { @Override public void run() { String err = cb.done(e.getText().toString().trim()); if (err == null) { hideKeys(e); d.dismiss(); } else e.setError(err); } };
        d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { go.run(); } });
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() { @Override public boolean onEditorAction(TextView v, int a, KeyEvent k) {
            if ((k == null || k.getAction() == KeyEvent.ACTION_DOWN) && d.isShowing()) go.run(); return true; } });
    }

    private void create(final boolean dir) {
        if (onDrive()) {
            final String at = driveId(tab().loc()); final Drive d = drive();
            prompt("Drive'da yeni klasör", "Yeni klasör", 11, "Oluştur", new Text() { @Override public String done(final String s) {
                if (s.length() == 0) return "Bir ad yaz.";
                op("Oluşturuluyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception { d.mkdir(s, at); } }), null); return null;
            } });
            return;
        }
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
        prompt("Yeniden adlandır", e.name, dot > 0 ? dot : e.name.length(), "Tamam", new Text() { @Override public String done(final String s) {
            if (e.cloud != null) {
                if (s.length() == 0) return "Bir ad yaz.";
                if (s.equals(e.name)) return null;
                final Drive d = drive();
                op("Adlandırılıyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception { d.rename(e.cloud.own, s); } }), new Runnable() { @Override public void run() {
                    say("Yeni ad: " + s, driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception { d.rename(e.cloud.own, e.name); } })); } });
                return null;
            }
            String b = FileOps.badName(s); if (b != null) return b;
            final File t = new File(e.file.getParentFile(), s);
            if (t.exists() && !s.equalsIgnoreCase(e.name)) return "Bu adda bir öğe zaten var.";
            if (!FileOps.rename(e.file, t)) return "Yeniden adlandırılamadı.";
            scan(Arrays.asList(e.file, t)); if (e.dir) moveMarks(e.file, t); done1();
            if (!s.equals(e.name)) say("Yeni ad: " + s, new Op() { @Override public void run(FileOps.Progress p) throws Exception {
                if (!FileOps.rename(t, e.file)) throw new IOException("Eski ad geri verilemedi.");
                scan(Arrays.asList(e.file, t)); if (e.dir) h.post(new Runnable() { @Override public void run() { moveMarks(t, e.file); } });
            } });
            return null;
        } });
    }
    private void moveMarks(File a, File b) { Places.renamed(this, a.getPath(), b.getPath()); if (!dead && navPane != null) fillNav(); }
    /** Seçili klasörü, seçim yoksa açık klasörü telefonun ana ekranına ekler. */
    private void toHome() {
        final Entry e = single();
        if (e == null ? !sel.isEmpty() || !canWrite() : !e.dir) return;
        toHome(e == null ? tab().loc() : e.file.getPath());
    }
    private void toHome(final String path) {
        String n = title(path);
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
        if (!can(PASTE)) return;
        if (onDrive()) { pasteToDrive(); return; }
        if (!cloudClip.isEmpty()) { download(new ArrayList<Drive.Item>(cloudClip), new File(tab().loc()), clipCut); return; }
        final File dest = new File(tab().loc()); final List<File> src = new ArrayList<File>(clip); final boolean mv = clipCut;
        // Taşımayı geri alabilmek için: hedefte aynı adlı öğe yoksa {yeni yer, eski klasör}
        final List<File[]> back = new ArrayList<File[]>();
        if (mv) for (File f : src) { File t = new File(dest, f.getName()); if (!t.exists()) back.add(new File[]{t, f.getParentFile()}); }
        final boolean all1 = mv && back.size() == src.size();
        op(mv ? "Taşınıyor" : "Kopyalanıyor", new Op() { @Override public void run(final FileOps.Progress p) throws Exception {
            final int[] all = {0};
            FileOps.transfer(src, dest, mv, new FileOps.Conflict() { @Override public int ask(File s, File t) { return all[0] != 0 ? all[0] : conflict(s, t, all); } }, p);
            List<File> n = new ArrayList<File>(); for (File f : src) { n.add(new File(dest, f.getName())); if (mv) n.add(f); } scan(n);
        } }, new Runnable() { @Override public void run() {
            if (mv) clip.clear();
            say(src.size() + " öğe " + (mv ? "taşındı." : "kopyalandı."), !all1 ? null : new Op() { @Override public void run(FileOps.Progress p) throws Exception {
                List<File> n = new ArrayList<File>();
                for (File[] x : back) {
                    FileOps.transfer(Collections.singletonList(x[0]), x[1], true, new FileOps.Conflict() { @Override public int ask(File s, File t) { return FileOps.KEEP_BOTH; } }, p);
                    n.add(x[0]); n.add(new File(x[1], x[0].getName()));
                }
                scan(n);
            } });
        } });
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
        busy = true; undo = null; hush.run();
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
        if (!forever && !Cfg.on(this, "sor")) { doDelete(c, false); return; }
        String w = c.size() == 1 ? "\"" + c.get(0).name + "\"" : c.size() + " öğe";
        new AlertDialog.Builder(this).setTitle(forever ? "Kalıcı olarak silinsin mi?" : "Silinsin mi?")
            .setMessage(forever ? w + " kalıcı olarak silinecek. Bu işlem geri alınamaz." : w + (c.get(0).cloud != null ? " Drive'ın çöp kutusuna taşınacak. Google 30 gün sonra kalıcı siler." : " geri dönüşüm kutusuna taşınacak."))
            .setNegativeButton("Vazgeç", null).setPositiveButton("Sil", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) { doDelete(c, forever); } }).show();
    }
    private void doDelete(final List<Entry> c, final boolean forever) {
        if (c.get(0).cloud != null) {
            final Drive d = drive();
            op("Siliniyor", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception { for (Entry e : c) { p.check(); p.current = e.name; d.trash(e.cloud.own, true); } } }), new Runnable() { @Override public void run() {
                say(c.size() + " öğe Drive'ın çöp kutusuna taşındı.", driveOp(new Op() { @Override public void run(FileOps.Progress p) throws Exception { for (Entry e : c) d.trash(e.cloud.own, false); } })); } });
            return;
        }
        final List<Volumes.Vol> vs = vols; final long since = System.currentTimeMillis();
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
        } }, forever ? null : new Runnable() { @Override public void run() {
            say(c.size() + " öğe geri dönüşüm kutusuna taşındı.", new Op() { @Override public void run(FileOps.Progress p) {
                Set<String> want = new HashSet<String>(); for (Entry e : c) want.add(e.file.getAbsolutePath());
                for (Volumes.Vol v : vs) for (FileOps.Trashed t : FileOps.listTrash(v.root)) if (t.when >= since && want.contains(t.original)) FileOps.restore(t, p);
                scan(files(c));
            } });
        } });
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
        Entry s = single();
        if (s != null && s.cloud != null) { alert(s.name, "Konum: Google Drive\nTür: " + Types.name(s.dir, s.ext) + "\nDeğiştirme: " + df.format(new Date(s.mod)) + (s.cloud.size < 0 ? "" : "\nBoyut: " + FileOps.size(s.len)) + (s.cloud.exportExt() != null ? "\nGoogle belgesi" + (s.ext.isEmpty() ? "; indirilemez." : "; " + s.ext.toUpperCase(Locale.US) + " olarak indirilir.") : "")); return; }
        final List<File> f = sel.isEmpty() ? Collections.singletonList(new File(tab().loc())) : files(chosen());
        if (f.isEmpty()) return;
        final File o = f.get(0); final StringBuilder b = new StringBuilder(); final boolean one = f.size() == 1;
        if (one) b.append("Tür: ").append(Types.name(o.isDirectory(), o.isDirectory() ? "" : FileOps.ext(o.getName()))).append("\nKonum: ").append(o.getParent()).append("\nDeğiştirme: ").append(df.format(new Date(o.lastModified()))).append('\n').append(perms(o));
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

    /** Linux bilgileri: izinler, sahip ve sembolik bağlantının hedefi. */
    private static String perms(File f) {
        try {
            android.system.StructStat s = android.system.Os.lstat(f.getPath());
            String r = "İzinler: " + FileOps.mode(s.st_mode) + " (" + Integer.toOctalString(s.st_mode & 07777) + ")\nSahip: " + s.st_uid + ":" + s.st_gid + "\n";
            return android.system.OsConstants.S_ISLNK(s.st_mode) ? r + "Bağlantı hedefi: " + android.system.Os.readlink(f.getPath()) + "\n" : r;
        } catch (Exception e) { return ""; }
    }

    private void setup() {
        new AlertDialog.Builder(this).setTitle("PC klasör düzeni").setMessage("Dahili depolamada PC klasörü ve içinde Belgeler, İş/Okul, Resimler, Yedekler gibi düzenli alt klasörler oluşturulacak. Mevcut dosyalarına dokunulmaz.")
            .setNegativeButton("Vazgeç", null).setPositiveButton("Kur", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface d, int i) {
                int bad = 0; for (String s : LAYOUT) { File f = new File(Places.pc(), s); if (!f.isDirectory() && !f.mkdirs()) bad++; }
                if (bad > 0) ui.toast(bad + " klasör oluşturulamadı."); go(Places.pc().getPath());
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
            int id = 0, k = e.getKeyCode(); boolean shift = e.isShiftPressed();
            if (e.isCtrlPressed()) switch (k) {
                case KeyEvent.KEYCODE_C: id = COPY; break; case KeyEvent.KEYCODE_X: id = CUT; break; case KeyEvent.KEYCODE_V: id = PASTE; break;
                case KeyEvent.KEYCODE_A: id = ALL; break; case KeyEvent.KEYCODE_F: id = SEARCH; break; case KeyEvent.KEYCODE_L: id = EDITPATH; break;
                case KeyEvent.KEYCODE_T: id = NEWTAB; break; case KeyEvent.KEYCODE_W: id = CLOSETAB; break; case KeyEvent.KEYCODE_N: if (shift) id = NEWDIR; break;
                case KeyEvent.KEYCODE_H: id = HIDDEN; break; case KeyEvent.KEYCODE_D: id = can(UNPIN) ? UNPIN : PIN; break; case KeyEvent.KEYCODE_Z: id = UNDO; break;
                case KeyEvent.KEYCODE_P: id = ALLCMDS; break; case KeyEvent.KEYCODE_COMMA: id = SETTINGS; break; case KeyEvent.KEYCODE_1: id = VIEW; break;
                case KeyEvent.KEYCODE_PLUS: case KeyEvent.KEYCODE_EQUALS: case KeyEvent.KEYCODE_NUMPAD_ADD: id = ZOOMIN; break;
                case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: id = ZOOMOUT; break;
            } else if (e.isAltPressed()) switch (k) {
                case KeyEvent.KEYCODE_DPAD_LEFT: id = BACK; break; case KeyEvent.KEYCODE_DPAD_RIGHT: id = FWD; break; case KeyEvent.KEYCODE_DPAD_UP: id = UP; break;
                case KeyEvent.KEYCODE_MOVE_HOME: id = GOPC; break; case KeyEvent.KEYCODE_ENTER: id = PROPS; break;
            } else switch (k) {
                case KeyEvent.KEYCODE_F2: id = RENAME; break; case KeyEvent.KEYCODE_F5: id = REFRESH; break;
                case KeyEvent.KEYCODE_FORWARD_DEL: id = shift || tab().loc().equals(TRASH) && tab().query == null ? PURGE : DEL; break;
                case KeyEvent.KEYCODE_DEL: id = UP; break;
            }
            if (id != 0) { if (can(id)) run(id, addrBox); return true; }
        }
        return super.dispatchKeyEvent(e);
    }
}
