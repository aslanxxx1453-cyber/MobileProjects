package tr.dosyagezgini.app;

import java.io.*;
import java.text.Collator;
import java.util.*;
import java.util.zip.*;

/** Android'e bağımlı olmayan dosya işlemleri (masaüstü Java ile test edilebilir). */
public final class FileOps {
    private FileOps() {}

    public static final int REPLACE = 1, SKIP = 2, KEEP_BOTH = 3;
    public static final String TRASH_DIR = ".GeriDonusum";
    static final String PART = ".dgpart";

    public static class Cancelled extends IOException { Cancelled() { super("İptal edildi"); } }

    public static class Progress {
        public volatile boolean cancelled;
        public volatile long done, total;
        public volatile String current = "";
        public volatile int failed;
        public volatile String firstError;
        void check() throws Cancelled { if (cancelled) throw new Cancelled(); }
        void fail(String msg) { failed++; if (firstError == null) firstError = msg; }
    }

    public interface Conflict { int ask(File source, File target); }

    // ---------- adlar ----------
    public static String badName(String n) {
        if (n == null || n.trim().isEmpty()) return "Ad boş olamaz.";
        if (n.equals(".") || n.equals("..")) return "Bu ad kullanılamaz.";
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c < 32 || "\\/:*?\"<>|".indexOf(c) >= 0) return "Şu karakterler kullanılamaz: \\ / : * ? \" < > |";
        }
        try { if (n.getBytes("UTF-8").length > 240) return "Ad çok uzun."; } catch (UnsupportedEncodingException e) { }
        return null;
    }

    public static String ext(String n) {
        int i = n.lastIndexOf('.');
        return i <= 0 || i == n.length() - 1 ? "" : n.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    public static File unique(File f, boolean dir) {
        if (!f.exists()) return f;
        String n = f.getName(), e = "";
        int i = n.lastIndexOf('.');
        if (!dir && i > 0) { e = n.substring(i); n = n.substring(0, i); }
        for (int k = 2; ; k++) {
            File g = new File(f.getParentFile(), n + " (" + k + ")" + e);
            if (!g.exists()) return g;
        }
    }

    /** Aramada büyük/küçük harf ve Türkçe karakter farkını yok sayar. */
    public static String fold(String s) {
        StringBuilder b = new StringBuilder(s.length());
        s = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'İ': case 'I': case 'ı': c = 'i'; break;
                case 'Ş': case 'ş': c = 's'; break;
                case 'Ğ': case 'ğ': c = 'g'; break;
                case 'Ç': case 'ç': c = 'c'; break;
                case 'Ö': case 'ö': c = 'o'; break;
                case 'Ü': case 'ü': c = 'u'; break;
                default: c = Character.toLowerCase(c);
            }
            b.append(c);
        }
        return b.toString();
    }

    private static boolean dig(char c) { return c >= '0' && c <= '9'; }

    /** "Dosya 2" < "Dosya 10" olacak biçimde, Türkçe alfabeye göre karşılaştırır. */
    public static int natural(Collator co, String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            boolean da = dig(a.charAt(i)), db = dig(b.charAt(j));
            if (da != db) return da ? -1 : 1;
            int i0 = i, j0 = j;
            while (i < a.length() && dig(a.charAt(i)) == da) i++;
            while (j < b.length() && dig(b.charAt(j)) == db) j++;
            int c;
            if (da) {
                while (i0 < i - 1 && a.charAt(i0) == '0') i0++;
                while (j0 < j - 1 && b.charAt(j0) == '0') j0++;
                c = (i - i0) - (j - j0);
                if (c == 0) c = a.substring(i0, i).compareTo(b.substring(j0, j));
            } else c = co.compare(a.substring(i0, i), b.substring(j0, j));
            if (c != 0) return c;
        }
        return (a.length() - i) - (b.length() - j);
    }

    public static String size(long b) {
        if (b < 1024) return b + " B";
        String[] u = {"KB", "MB", "GB", "TB"};
        double d = b; int i = -1;
        while (d >= 1024 && i < 3) { d /= 1024; i++; }
        return String.format(new Locale("tr"), d < 10 ? "%.2f %s" : d < 100 ? "%.1f %s" : "%.0f %s", d, u[i]);
    }

    // ---------- yardımcılar ----------
    static boolean isLink(File f) {
        try {
            File p = f.getParentFile();
            File c = p == null ? f : new File(p.getCanonicalFile(), f.getName());
            return !c.getCanonicalPath().equalsIgnoreCase(c.getAbsolutePath());
        } catch (IOException e) { return true; }
    }

    public static boolean inside(File child, File parent) {
        try {
            String c = child.getCanonicalPath().toLowerCase(Locale.ROOT), p = parent.getCanonicalPath().toLowerCase(Locale.ROOT);
            return c.equals(p) || c.startsWith(p.endsWith(File.separator) ? p : p + File.separator);
        } catch (IOException e) { return true; }
    }

    /** {bayt, dosya sayısı, klasör sayısı} */
    public static long[] measure(File f, Progress p) throws Cancelled {
        long[] r = new long[3]; measure(f, p, r); return r;
    }
    private static void measure(File f, Progress p, long[] r) throws Cancelled {
        p.check();
        if (f.isDirectory()) {
            if (isLink(f)) return;
            r[2]++;
            File[] l = f.listFiles();
            if (l != null) for (File x : l) measure(x, p, r);
        } else { r[0] += f.length(); r[1]++; }
    }

    // ---------- kopyala / taşı ----------
    public static void transfer(List<File> src, File dest, boolean move, Conflict cf, Progress p) throws IOException {
        List<File> todo = new ArrayList<File>();
        for (File s : src) {
            p.check();
            p.current = s.getName();
            if (!s.exists()) { p.fail(s.getName() + ": bulunamadı"); continue; }
            boolean same = dest.equals(s.getParentFile());
            if (move && same) continue;
            if (s.isDirectory() && inside(dest, s)) { p.fail(s.getName() + ": klasör kendi içine " + (move ? "taşınamaz" : "kopyalanamaz")); continue; }
            File t = new File(dest, s.getName());
            // Aynı birimde ve çakışma yoksa taşıma yalnızca yeniden adlandırmadır.
            if (move && !t.exists() && s.renameTo(t)) continue;
            todo.add(s);
        }
        long total = 0;
        for (File s : todo) total += measure(s, p)[0];
        p.total = total;
        if (!todo.isEmpty() && !move && total > dest.getUsableSpace())
            throw new IOException("Hedefte yeterli yer yok. Gereken: " + size(total) + ", boş: " + size(dest.getUsableSpace()));
        for (File s : todo) {
            File t = new File(dest, s.getName());
            if (!move && dest.equals(s.getParentFile())) t = unique(t, s.isDirectory());
            one(s, t, move, cf, p);
        }
    }

    /** @return kaynak tümüyle hedefe geçtiyse true */
    private static boolean one(File s, File t, boolean move, Conflict cf, Progress p) throws IOException {
        p.check();
        p.current = s.getName();
        boolean dir = s.isDirectory();
        if (dir && isLink(s)) { p.fail(s.getName() + ": bağlantı atlandı"); return false; }
        if (t.exists() && !(dir && t.isDirectory())) {
            int a = cf.ask(s, t);
            p.check();
            if (a == SKIP) return false;
            if (a == KEEP_BOTH || t.isDirectory() || dir) t = unique(t, dir);
        }
        if (dir) {
            File[] l = s.listFiles();
            if (l == null) { p.fail(s.getName() + ": klasör okunamadı"); return false; }
            if (!t.isDirectory() && !t.mkdirs()) { p.fail(t.getName() + ": klasör oluşturulamadı"); return false; }
            boolean all = true;
            for (File x : l) all &= one(x, new File(t, x.getName()), move, cf, p);
            if (move && all && !s.delete()) { p.fail(s.getName() + ": kaynak silinemedi"); return false; }
            return all;
        }
        try {
            if (move && !t.exists() && s.renameTo(t)) { p.done += t.length(); return true; }
            copyFile(s, t, move, p);
            if (move && !s.delete()) { p.fail(s.getName() + ": kopyalandı ama kaynak silinemedi"); return false; }
            return true;
        } catch (Cancelled c) { throw c; }
        catch (IOException e) { p.fail(s.getName() + ": " + e.getMessage()); return false; }
    }

    /** Önce geçici dosyaya yazar; yarım kalan kopya asla hedefin yerine geçmez. */
    static void copyFile(File s, File t, boolean move, Progress p) throws IOException {
        long len = s.length();
        File tmp = unique(new File(t.getParentFile(), "." + Long.toHexString(System.nanoTime()) + PART), false);
        boolean ok = false;
        try {
            InputStream in = new FileInputStream(s);
            try {
                FileOutputStream out = new FileOutputStream(tmp);
                try { pump(in, out, p); if (move || len > 8 << 20) out.getFD().sync(); } finally { out.close(); }
            } finally { in.close(); }
            if (tmp.length() != len) throw new IOException("kopya boyutu eşleşmiyor");
            tmp.setLastModified(s.lastModified());
            swap(tmp, t);
            ok = true;
        } finally { if (!ok) tmp.delete(); }
    }

    /** Dışarıdan gelen adı bu telefonda kullanılabilir hale getirir. */
    static String clean(String name) {
        String n = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", "_").trim();
        return badName(n) == null ? n : "Dosya";
    }

    /** Başka uygulamadan (ör. Drive) gelen akışı klasöre yazar. Var olan dosyanın üstüne yazmaz, adı gerekirse düzeltir. */
    public static File receive(InputStream in, File dir, String name, Progress p) throws IOException {
        String n = clean(name);
        p.current = n;
        File tmp = unique(new File(dir, "." + Long.toHexString(System.nanoTime()) + PART), false); boolean ok = false;
        try {
            FileOutputStream out = new FileOutputStream(tmp);
            try { pump(in, out, p); out.getFD().sync(); } finally { out.close(); }
            File t = unique(new File(dir, n), false);
            if (!tmp.renameTo(t)) throw new IOException("hedefe yazılamadı");
            ok = true; return t;
        } finally { if (!ok) tmp.delete(); }
    }

    static void swap(File tmp, File t) throws IOException {
        if (tmp.renameTo(t)) return;
        // Bazı SD kartlarda var olan dosyanın üstüne adlandırma yapılamaz: eskisini kenara al.
        File old = unique(new File(t.getParentFile(), "." + Long.toHexString(System.nanoTime()) + "old" + PART), false);
        if (!t.exists() || !t.renameTo(old)) throw new IOException("hedefe yazılamadı");
        if (tmp.renameTo(t)) { old.delete(); return; }
        old.renameTo(t);
        throw new IOException("hedefe yazılamadı");
    }

    static void pump(InputStream in, OutputStream out, Progress p) throws IOException {
        byte[] b = new byte[256 * 1024]; int n;
        while ((n = in.read(b)) > 0) { p.check(); out.write(b, 0, n); p.done += n; }
    }

    // ---------- sil ----------
    public static boolean deleteTree(File f, Progress p) throws Cancelled {
        p.check();
        if (f.isDirectory() && !isLink(f)) {
            File[] l = f.listFiles();
            if (l != null) for (File x : l) deleteTree(x, p);
        }
        p.current = f.getName();
        boolean ok = f.delete();
        if (!ok) p.fail(f.getName() + ": silinemedi");
        return ok;
    }

    public static boolean rename(File f, File t) {
        if (f.getPath().equals(t.getPath())) return true;
        if (f.getName().equalsIgnoreCase(t.getName())) { // yalnız harf büyüklüğü değişiyor
            File m = unique(new File(f.getParentFile(), "." + Long.toHexString(System.nanoTime()) + PART), true);
            if (!f.renameTo(m)) return false;
            if (!t.exists() && m.renameTo(t)) return true;
            m.renameTo(f);
            return false;
        }
        return !t.exists() && f.renameTo(t);
    }

    // ---------- geri dönüşüm kutusu ----------
    public static class Trashed {
        public File box, file; public String original; public long when;
    }

    public static void trash(List<File> src, File volumeRoot, Progress p) throws IOException {
        File bin = new File(volumeRoot, TRASH_DIR);
        if (!bin.isDirectory() && !bin.mkdirs()) throw new IOException("Geri dönüşüm kutusu oluşturulamadı.");
        new File(bin, ".nomedia").createNewFile();
        for (File s : src) {
            p.check();
            p.current = s.getName();
            if (!s.exists()) { p.fail(s.getName() + ": bulunamadı"); continue; }
            if (inside(bin, s)) { p.fail(s.getName() + ": bu klasör silinemez"); continue; }
            long now = System.currentTimeMillis();
            File box = unique(new File(bin, String.valueOf(now)), true);
            File data = new File(box, "data");
            if (!data.mkdirs()) { p.fail(s.getName() + ": kutuya taşınamadı"); continue; }
            writeText(new File(box, "info"), now + "\n" + s.getAbsolutePath());
            if (!s.renameTo(new File(data, s.getName()))) {
                new File(box, "info").delete(); data.delete(); box.delete();
                p.fail(s.getName() + ": kutuya taşınamadı");
            }
        }
    }

    public static List<Trashed> listTrash(File volumeRoot) {
        List<Trashed> r = new ArrayList<Trashed>();
        File[] l = new File(volumeRoot, TRASH_DIR).listFiles();
        if (l != null) for (File box : l) {
            File[] d = new File(box, "data").listFiles();
            if (d == null || d.length == 0) continue;
            Trashed t = new Trashed();
            t.box = box; t.file = d[0];
            try {
                String s = readText(new File(box, "info"));
                int i = s.indexOf('\n');
                t.when = Long.parseLong(s.substring(0, i)); t.original = s.substring(i + 1);
            } catch (Exception e) { t.when = box.lastModified(); t.original = new File(volumeRoot, d[0].getName()).getPath(); }
            r.add(t);
        }
        return r;
    }

    public static void restore(Trashed t, Progress p) {
        File o = new File(t.original), dir = o.getParentFile();
        p.current = o.getName();
        if (!dir.isDirectory() && !dir.mkdirs()) { p.fail(o.getName() + ": eski klasör oluşturulamadı"); return; }
        if (!t.file.renameTo(unique(o, t.file.isDirectory()))) { p.fail(o.getName() + ": geri yüklenemedi"); return; }
        new File(t.box, "info").delete(); new File(t.box, "data").delete(); t.box.delete();
    }

    static void writeText(File f, String s) throws IOException {
        FileOutputStream o = new FileOutputStream(f);
        try { o.write(s.getBytes("UTF-8")); } finally { o.close(); }
    }
    static String readText(File f) throws IOException {
        DataInputStream in = new DataInputStream(new FileInputStream(f));
        try { byte[] b = new byte[(int) f.length()]; in.readFully(b); return new String(b, "UTF-8"); } finally { in.close(); }
    }

    // ---------- zip ----------
    public static void zip(List<File> src, File out, Progress p) throws IOException {
        long total = 0;
        for (File s : src) total += measure(s, p)[0];
        p.total = total;
        File tmp = unique(new File(out.getParentFile(), "." + Long.toHexString(System.nanoTime()) + PART), false);
        boolean ok = false;
        try {
            ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(tmp), 256 * 1024));
            try { for (File s : src) zipOne(s, s.getName(), z, p); } finally { z.close(); }
            swap(tmp, out);
            ok = true;
        } finally { if (!ok) tmp.delete(); }
    }

    private static void zipOne(File f, String name, ZipOutputStream z, Progress p) throws IOException {
        p.check();
        p.current = f.getName();
        ZipEntry e = new ZipEntry(f.isDirectory() ? name + "/" : name);
        e.setTime(f.lastModified());
        if (f.isDirectory()) {
            if (isLink(f)) return;
            File[] l = f.listFiles();
            if (l == null) { p.fail(f.getName() + ": klasör okunamadı"); return; }
            z.putNextEntry(e); z.closeEntry();
            for (File x : l) zipOne(x, name + "/" + x.getName(), z, p);
        } else {
            InputStream in;
            try { in = new FileInputStream(f); } catch (IOException x) { p.fail(f.getName() + ": okunamadı"); return; }
            try { z.putNextEntry(e); pump(in, z, p); z.closeEntry(); } finally { in.close(); }
        }
    }

    public static void unzip(File zip, File dest, Progress p) throws IOException {
        ZipFile z = new ZipFile(zip);
        try {
            long total = 0;
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) total += Math.max(0, e.nextElement().getSize());
            p.total = total;
            if (total > dest.getParentFile().getUsableSpace()) throw new IOException("Yeterli yer yok. Gereken: " + size(total));
            if (!dest.isDirectory() && !dest.mkdirs()) throw new IOException("Klasör oluşturulamadı.");
            String root = dest.getCanonicalPath() + File.separator;
            for (Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                p.check();
                ZipEntry n = e.nextElement();
                File t = new File(dest, n.getName().replace('\\', '/'));
                p.current = t.getName();
                // Arşivdeki ".." yolları hedef klasörün dışına yazamaz.
                if (!(t.getCanonicalPath() + File.separator).startsWith(root)) { p.fail(n.getName() + ": güvensiz yol atlandı"); continue; }
                if (n.isDirectory()) { t.mkdirs(); continue; }
                File d = t.getParentFile();
                if (!d.isDirectory() && !d.mkdirs()) { p.fail(n.getName() + ": klasör oluşturulamadı"); continue; }
                boolean ok = false;
                try {
                    InputStream in = z.getInputStream(n);
                    try {
                        OutputStream o = new FileOutputStream(t);
                        try { pump(in, o, p); } finally { o.close(); }
                    } finally { in.close(); }
                    ok = true;
                } catch (Cancelled c) { throw c; }
                catch (IOException x) { p.fail(n.getName() + ": " + x.getMessage()); }
                finally { if (!ok) t.delete(); }
                if (ok && n.getTime() > 0) t.setLastModified(n.getTime());
            }
        } finally { z.close(); }
    }

    // ---------- adres ----------
    /** Linux kabuğundaki gibi yol çözer: "~" ev klasörü, ".." üst klasör, "/" ile başlamayan yol açık klasöre göre. */
    public static String resolve(String in, String cwd, String home) {
        String s = in.trim();
        if (s.equals("~") || s.startsWith("~/")) s = home + s.substring(1); else if (!s.startsWith("/")) s = cwd + "/" + s;
        ArrayList<String> r = new ArrayList<String>();
        for (String x : s.split("/")) {
            if (x.isEmpty() || x.equals(".")) continue;
            if (!x.equals("..")) r.add(x); else if (!r.isEmpty()) r.remove(r.size() - 1);
        }
        StringBuilder b = new StringBuilder(); for (String x : r) b.append('/').append(x);
        return b.length() == 0 ? "/" : b.toString();
    }

    /** Ev klasörünün altındaki yolu "~" ile kısaltır. */
    public static String tilde(String path, String home) {
        return path.equals(home) ? "~" : path.startsWith(home + "/") ? "~" + path.substring(home.length()) : path;
    }

    /** Yazılmakta olan yolu tamamlayan klasörler; yazılan baş kısım olduğu gibi korunur. */
    public static List<String> complete(String in, String cwd, String home, boolean hidden, int max) {
        List<String> r = new ArrayList<String>();
        if (in.equals("~")) { r.add("~/"); return r; }
        int i = in.lastIndexOf('/') + 1; String head = in.substring(0, i), tail = fold(in.substring(i));
        File[] l = new File(resolve(head.isEmpty() ? "." : head, cwd, home)).listFiles();
        if (l == null) return r;
        for (File f : l) {
            String n = f.getName();
            if (!fold(n).startsWith(tail) || n.startsWith(".") && !hidden && !tail.startsWith(".") || !f.isDirectory()) continue;
            r.add(head + n + "/");
        }
        final Collator co = Collator.getInstance(new Locale("tr"));
        Collections.sort(r, new Comparator<String>() { @Override public int compare(String a, String b) { return natural(co, a, b); } });
        return r.size() > max ? new ArrayList<String>(r.subList(0, max)) : r;
    }

    /** ls -l biçiminde izinler, ör. "drwxr-x---". */
    public static String mode(int m) {
        int t = m & 0170000; StringBuilder b = new StringBuilder().append(t == 0040000 ? 'd' : t == 0120000 ? 'l' : '-');
        for (int i = 8; i >= 0; i--) b.append((m >> i & 1) == 0 ? '-' : "xwr".charAt(i % 3));
        return b.toString();
    }

    // ---------- arama ----------
    /** Sorguda * ya da ? varsa adın tamamı kalıba uymalı, yoksa ad sorguyu içermeli. */
    static boolean matches(String n, String q) {
        if (q.indexOf('*') < 0 && q.indexOf('?') < 0) return n.contains(q);
        int i = 0, j = 0, star = -1, from = 0;
        while (i < n.length()) {
            if (j < q.length() && q.charAt(j) == '*') { star = j++; from = i; }
            else if (j < q.length() && (q.charAt(j) == '?' || q.charAt(j) == n.charAt(i))) { i++; j++; }
            else if (star >= 0) { j = star + 1; i = ++from; }
            else return false;
        }
        while (j < q.length() && q.charAt(j) == '*') j++;
        return j == q.length();
    }
    public static void search(File dir, String q, boolean hidden, List<File> out, int max, Progress p) throws Cancelled {
        p.check();
        File[] l = dir.listFiles();
        if (l == null) return;
        for (File f : l) {
            String n = f.getName();
            if (n.equals(TRASH_DIR) || (!hidden && n.startsWith("."))) continue;
            if (matches(fold(n), q)) synchronized (out) { if (out.size() >= max) return; out.add(f); }
            if (f.isDirectory() && !isLink(f)) search(f, q, hidden, out, max, p);
        }
    }
}
