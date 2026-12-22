package tr.dosyagezgini.app;

import java.io.*;
import java.net.*;
import java.text.*;
import java.util.*;

/** Google Drive v3 istemcisi. Android'e bağımlı değil; ağ çağrıları ana iş parçacığında yapılmaz. */
public final class Drive {
    // Testler sahte sunucuya yönlendirir.
    static String API = "https://www.googleapis.com/drive/v3", UPLOAD = "https://www.googleapis.com/upload/drive/v3", OAUTH = "https://oauth2.googleapis.com";
    static final String FOLDER = "application/vnd.google-apps.folder", LINK = "application/vnd.google-apps.shortcut", SCOPE = "https://www.googleapis.com/auth/drive";
    private static final String FIELDS = "id,name,mimeType,size,modifiedTime,parents,shortcutDetails(targetId,targetMimeType)";
    private static final String OFFICE = "application/vnd.openxmlformats-officedocument.";

    /** Bağlantı bilgileri. refresh boşsa bağlı değildir. */
    public static final class Auth { public String id, secret, refresh; String access; long until; }
    /** Google izni geçersiz: yeniden bağlanmak gerekir. */
    public static final class Lost extends IOException { Lost() { super("Google Drive bağlantısının süresi dolmuş ya da izni kaldırılmış. Yeniden bağlan."); } }

    static final class Refused extends IOException { Refused(String s) { super(s); } }

    public static final class Item {
        public final String id, name, mime, parent; public final long size, mod; public final boolean dir, link;
        Item(Object o) {
            Map<String, Object> m = Json.map(o); Object t = m.get("shortcutDetails");
            link = LINK.equals(m.get("mimeType")) && Json.str(t, "targetId") != null;
            own = Json.str(o, "id"); id = link ? Json.str(t, "targetId") : own;
            String x = link ? Json.str(t, "targetMimeType") : Json.str(o, "mimeType"); mime = x == null ? "" : x;
            String n = Json.str(o, "name"); name = n == null ? "Adsız" : n; dir = FOLDER.equals(mime);
            List<Object> p = Json.list(m.get("parents")); parent = p.isEmpty() ? null : String.valueOf(p.get(0));
            long s = -1; try { s = Long.parseLong(Json.str(o, "size")); } catch (NumberFormatException e) { } size = s;
            long d = 0; String when = Json.str(o, "modifiedTime");
            if (when != null && when.length() >= 19) try { SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US); f.setTimeZone(TimeZone.getTimeZone("UTC")); d = f.parse(when.substring(0, 19)).getTime(); } catch (ParseException e) { }
            mod = d;
        }
        /** Silme, adlandırma ve taşıma kısayolun hedefine değil kendisine uygulanır. */
        public final String own;
        /** Google belgesinin indirileceği biçimin uzantısı; sıradan dosyada null, indirilemeyen türde "". */
        public String exportExt() {
            if (dir || !mime.startsWith("application/vnd.google-apps.")) return null;
            String t = mime.substring(28);
            return t.equals("document") ? "docx" : t.equals("spreadsheet") ? "xlsx" : t.equals("presentation") ? "pptx" : t.equals("drawing") ? "pdf" : "";
        }
        public String saveName() { String e = exportExt(); return e == null || e.isEmpty() || FileOps.ext(name).equals(e) ? name : name + "." + e; }
        private String exportMime() {
            String e = exportExt();
            return e.equals("docx") ? OFFICE + "wordprocessingml.document" : e.equals("xlsx") ? OFFICE + "spreadsheetml.sheet" : e.equals("pptx") ? OFFICE + "presentationml.presentation" : "application/pdf";
        }
    }

    private final Auth a;
    public Drive(Auth a) { this.a = a; }

    // ---------- bağlantı ----------
    static String enc(String s) { try { return URLEncoder.encode(s, "UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); } }
    private static byte[] utf(String s) { try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); } }

    /** Google'dan indirilen istemci dosyasını okur: {kimlik, gizli anahtar} */
    public static String[] client(String json) throws IOException {
        Map<String, Object> m = Json.map(Json.parse(json)); Object o = m.get("installed");
        if (o == null) throw new IOException(m.containsKey("web") ? "Bu dosya \"Web uygulaması\" türünde. İstemciyi \"Masaüstü uygulaması\" türünde oluştur." : "Bu, Google'dan indirilen istemci dosyası değil.");
        String id = Json.str(o, "client_id"), s = Json.str(o, "client_secret");
        if (id == null) throw new IOException("Dosyada istemci kimliği yok.");
        return new String[]{id, s == null ? "" : s};
    }

    /** "GET /?code=..&state=.. HTTP/1.1" satırından parametre okur. */
    static String param(String line, String key) {
        int q = line.indexOf('?'); if (q < 0) return null;
        int e = line.indexOf(' ', q); String s = line.substring(q + 1, e < 0 ? line.length() : e);
        for (String x : s.split("&")) if (x.startsWith(key + "=")) try { return URLDecoder.decode(x.substring(key.length() + 1), "UTF-8"); } catch (Exception z) { return null; }
        return null;
    }

    static String authUrl(String id, String redirect, String challenge, String state) {
        return "https://accounts.google.com/o/oauth2/v2/auth?response_type=code&access_type=offline&prompt=consent&code_challenge_method=S256&client_id=" + enc(id)
            + "&redirect_uri=" + enc(redirect) + "&scope=" + enc(SCOPE) + "&code_challenge=" + enc(challenge) + "&state=" + enc(state);
    }

    /** Tek kullanımlık kodu kalıcı izne çevirir. */
    static void exchange(Auth a, String code, String redirect, String verifier) throws IOException {
        Object o = token("grant_type=authorization_code&code=" + enc(code) + "&redirect_uri=" + enc(redirect) + "&code_verifier=" + enc(verifier) + "&client_id=" + enc(a.id) + "&client_secret=" + enc(a.secret));
        String r = Json.str(o, "refresh_token"); if (r == null) throw new IOException("Google kalıcı izin vermedi. Yeniden dene.");
        a.refresh = r; take(a, o);
    }
    private static void take(Auth a, Object o) throws IOException {
        a.access = Json.str(o, "access_token"); if (a.access == null) throw new IOException("Google yanıtı eksik.");
        Object n = Json.map(o).get("expires_in"); a.until = System.currentTimeMillis() + (n instanceof Double ? ((Double) n).longValue() - 60 : 0) * 1000;
    }
    private static Object token(String form) throws IOException {
        HttpURLConnection c = open("POST", OAUTH + "/token"); c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        send(c, utf(form)); int k = code(c); String s = text(c, k);
        if (k == 200) return Json.parse(s);
        String e = null; try { e = Json.str(Json.parse(s), "error"); } catch (IOException x) { }
        if ("invalid_grant".equals(e)) throw new Lost();
        if ("invalid_client".equals(e) || "unauthorized_client".equals(e)) throw new IOException("Google bu istemci kimliğini ya da gizli anahtarını tanımadı.");
        throw new IOException("Google girişi tamamlanamadı (" + (e == null ? k : e) + ").");
    }
    /** İzni Google tarafında da kaldırır. */
    void revoke() throws IOException {
        HttpURLConnection c = open("POST", OAUTH + "/revoke"); c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded"); send(c, utf("token=" + enc(a.refresh))); code(c); c.disconnect();
    }
    private String access(boolean fresh) throws IOException {
        synchronized (a) {
            if (a.refresh == null) throw new Lost();
            if (fresh || a.access == null || System.currentTimeMillis() > a.until) take(a, token("grant_type=refresh_token&refresh_token=" + enc(a.refresh) + "&client_id=" + enc(a.id) + "&client_secret=" + enc(a.secret)));
            return a.access;
        }
    }

    // ---------- istek ----------
    private static HttpURLConnection open(String method, String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(60000); c.setUseCaches(false);
        if (method.equals("PATCH")) { c.setRequestMethod("POST"); c.setRequestProperty("X-HTTP-Method-Override", "PATCH"); } else c.setRequestMethod(method);
        return c;
    }
    private static void send(HttpURLConnection c, byte[] b) throws IOException {
        c.setDoOutput(true); // akışlı gönderimde 401 yanıtı okunamaz, küçük istekler akışsız gider
        try { OutputStream o = c.getOutputStream(); try { o.write(b); } finally { o.close(); } } catch (UnknownHostException e) { throw offline(); } catch (ConnectException e) { throw offline(); } catch (SocketTimeoutException e) { throw offline(); }
    }
    private static int code(HttpURLConnection c) throws IOException {
        try { return c.getResponseCode(); } catch (HttpRetryException e) { return e.responseCode(); } catch (UnknownHostException e) { throw offline(); } catch (ConnectException e) { throw offline(); } catch (SocketTimeoutException e) { throw offline(); }
    }
    private static IOException offline() { return new IOException("Google Drive'a ulaşılamadı. İnternet bağlantını kontrol et."); }
    /** Aktarım sırasında kopan bağlantının iletisi İngilizce gelir. */
    private static String why(IOException e) { return (e instanceof SocketException || e instanceof UnknownHostException || e instanceof SocketTimeoutException || e instanceof ProtocolException || e instanceof javax.net.ssl.SSLException ? offline() : e).getMessage(); }
    private static String text(HttpURLConnection c, int k) throws IOException {
        InputStream in = k < 400 ? c.getInputStream() : c.getErrorStream(); if (in == null) return "";
        try { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[16384]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); return o.toString("UTF-8"); } finally { in.close(); }
    }

    /** Yanıtı başarılı bir bağlantı döndürür. İzin tazeleme ve geçici hatada yeniden deneme burada. */
    private HttpURLConnection call(String method, String url, String json, String... head) throws IOException {
        for (int n = 0; ; n++) {
            HttpURLConnection c = open(method, url); c.setRequestProperty("Authorization", "Bearer " + access(false));
            for (int i = 0; i < head.length; i += 2) c.setRequestProperty(head[i], head[i + 1]);
            if (json != null) { c.setRequestProperty("Content-Type", "application/json; charset=UTF-8"); send(c, utf(json)); }
            int k = code(c);
            if (k < 300) return c;
            String s = text(c, k);
            if (k == 401 && n == 0) { access(true); continue; }
            boolean limit = k == 429 || k == 403 && s.contains("ateLimitExceeded");
            // Yeni öğe oluşturan istek yanıtsız kalmışsa yinelemek çift kayıt yapabilir; yalnız okuma ve hız sınırı yinelenir.
            if (n < 3 && (limit || k >= 500 && method.equals("GET"))) { try { Thread.sleep(500L << n); } catch (InterruptedException e) { throw new InterruptedIOException(); } continue; }
            throw error(k, s);
        }
    }
    private static IOException error(int k, String s) {
        if (k == 401) return new Lost();
        if (s.contains("accessNotConfigured") || s.contains("SERVICE_DISABLED")) return new IOException("Google Cloud projende Google Drive API açık değil. Açıp birkaç dakika bekle.");
        if (s.contains("storageQuotaExceeded")) return new IOException("Google Drive'da yer kalmadı.");
        if (s.contains("exportSizeLimitExceeded")) return new IOException("Bu Google belgesi indirmek için çok büyük.");
        if (k == 404) return new IOException("Drive'da bulunamadı.");
        if (k == 403) return new IOException("Drive bu işleme izin vermiyor.");
        return new IOException("Drive hata verdi (" + k + ").");
    }
    private Object json(String method, String url, String body) throws IOException { HttpURLConnection c = call(method, url, body); return Json.parse(text(c, 200)); }
    private static String file(String id) { return API + "/files/" + enc(id); }

    // ---------- işlemler ----------
    private static String lit(String s) { return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'"; }

    public List<Item> list(String folder) throws IOException { return query(lit(folder) + " in parents and trashed = false", Integer.MAX_VALUE); }
    public List<Item> search(String q, int max) throws IOException { return query("name contains " + lit(q) + " and trashed = false", max); }

    private List<Item> query(String q, int max) throws IOException {
        List<Item> r = new ArrayList<Item>(); String page = null;
        do {
            Object o = json("GET", API + "/files?pageSize=1000&supportsAllDrives=true&includeItemsFromAllDrives=true&fields=" + enc("nextPageToken,files(" + FIELDS + ")") + "&q=" + enc(q) + (page == null ? "" : "&pageToken=" + enc(page)), null);
            for (Object x : Json.list(Json.map(o).get("files"))) { Item i = new Item(x); if (i.id != null && r.size() < max) r.add(i); }
            page = Json.str(o, "nextPageToken");
        } while (page != null && r.size() < max);
        return r;
    }

    public String mkdir(String name, String parent) throws IOException {
        String id = Json.str(json("POST", API + "/files?supportsAllDrives=true&fields=id", "{\"name\":" + Json.quote(name) + ",\"mimeType\":\"" + FOLDER + "\",\"parents\":[" + Json.quote(parent) + "]}"), "id");
        if (id == null) throw new IOException("Drive klasörü oluşturulamadı.");
        return id;
    }
    public void rename(String id, String name) throws IOException { json("PATCH", file(id) + "?supportsAllDrives=true&fields=id", "{\"name\":" + Json.quote(name) + "}"); }
    /** Drive'ın kendi çöp kutusuna taşır ya da oradan geri alır. */
    public void trash(String id, boolean on) throws IOException { json("PATCH", file(id) + "?supportsAllDrives=true&fields=id", "{\"trashed\":" + on + "}"); }
    public void move(Item i, String to) throws IOException {
        if (to.equals(i.parent)) return;
        json("PATCH", file(i.own) + "?supportsAllDrives=true&fields=id&addParents=" + enc(to) + (i.parent == null ? "" : "&removeParents=" + enc(i.parent)), "{}");
    }
    public void copy(Item i, String to, Set<String> taken) throws IOException {
        if (i.dir) throw new IOException("Drive klasörleri Drive içinde kopyalanamıyor, taşıyabilirsin");
        json("POST", file(i.id) + "/copy?supportsAllDrives=true&fields=id", "{\"name\":" + Json.quote(free(i.name, false, taken)) + ",\"parents\":[" + Json.quote(to) + "]}");
    }

    public Set<String> names(String folder) throws IOException { Set<String> r = new HashSet<String>(); for (Item i : list(folder)) r.add(i.name); return r; }
    /** Drive aynı ada izin verir; karışmasın diye "(2)" ekler. */
    static String free(String n, boolean dir, Set<String> taken) {
        String base = n, e = ""; int i = n.lastIndexOf('.'); if (!dir && i > 0) { base = n.substring(0, i); e = n.substring(i); }
        for (int k = 2; !taken.add(n); k++) n = base + " (" + k + ")" + e;
        return n;
    }

    /** Dosyayı ya da klasörü yerel klasöre indirir. @return oluşan öğe; atlandıysa null */
    public File download(Item i, File dir, FileOps.Progress p) throws IOException {
        p.check(); p.current = i.name;
        try {
            if (i.dir) {
                List<Item> l = list(i.id);
                File t = FileOps.unique(new File(dir, FileOps.clean(i.name)), true);
                if (!t.mkdirs()) throw new IOException("klasör oluşturulamadı");
                for (Item x : l) if (x.dir && x.link) p.fail(x.name + ": klasör kısayolu atlandı"); else download(x, t, p); // kısayollar döngü kurabilir
                return t;
            }
            String e = i.exportExt();
            if ("".equals(e)) throw new IOException("bu Google dosya türü indirilemiyor");
            HttpURLConnection c = call("GET", e == null ? file(i.id) + "?alt=media&supportsAllDrives=true" : file(i.id) + "/export?mimeType=" + enc(i.exportMime()), null);
            File f; InputStream in = c.getInputStream();
            try { f = FileOps.receive(in, dir, i.saveName(), p); } finally { c.disconnect(); }
            if (e == null && i.size >= 0 && f.length() != i.size) { f.delete(); throw new IOException("indirme yarım kaldı"); }
            if (i.mod > 0) f.setLastModified(i.mod);
            return f;
        } catch (FileOps.Cancelled c) { throw c; } catch (Lost l) { throw l; }
        catch (IOException e) { p.fail(i.name + ": " + why(e)); return null; }
    }

    /** Dosyayı ya da klasörü Drive'a yükler. */
    public void upload(File f, String parent, Set<String> taken, FileOps.Progress p) throws IOException {
        p.check(); p.current = f.getName();
        try {
            if (f.isDirectory()) {
                if (FileOps.isLink(f)) throw new IOException("bağlantı atlandı");
                File[] l = f.listFiles(); if (l == null) throw new IOException("klasör okunamadı");
                String id = mkdir(free(f.getName(), true, taken), parent); Set<String> in = new HashSet<String>();
                for (File x : l) upload(x, id, in, p);
                return;
            }
            InputStream in = new FileInputStream(f);
            try {
                long len = f.length();
                HttpURLConnection c = call("POST", UPLOAD + "/files?uploadType=resumable&supportsAllDrives=true&fields=id", "{\"name\":" + Json.quote(free(f.getName(), false, taken)) + ",\"parents\":[" + Json.quote(parent) + "]}",
                    "X-Upload-Content-Type", "application/octet-stream", "X-Upload-Content-Length", String.valueOf(len));
                String to = c.getHeaderField("Location"); text(c, 200); if (to == null) throw new IOException("Drive yükleme adresi vermedi");
                c = open("PUT", to); c.setDoOutput(true); c.setFixedLengthStreamingMode(len);
                try {
                    OutputStream o = c.getOutputStream();
                    FileOps.pump(in, o, p); o.close();
                    int k = code(c); String s = text(c, k); if (k >= 300) throw error(k, s);
                } finally { c.disconnect(); }
            } finally { in.close(); }
        } catch (FileOps.Cancelled c) { throw c; } catch (Lost l) { throw l; }
        catch (IOException e) { p.fail(f.getName() + ": " + why(e)); }
    }
}
