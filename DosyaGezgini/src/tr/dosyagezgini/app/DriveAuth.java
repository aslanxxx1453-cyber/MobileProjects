package tr.dosyagezgini.app;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.net.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Google girişi ve iznin saklanması. Giriş tarayıcıda yapılır, uygulama şifreyi görmez; Google yanıtı yalnız bu telefondaki 127.0.0.1 adresine döner (PKCE ile).
 * Kalıcı izin ve gizli anahtar, telefonun anahtar deposundaki bir anahtarla şifrelenip uygulamanın özel alanında durur.
 */
final class DriveAuth {
    private static Drive.Auth auth; private static ServerSocket waiting;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("drive", 0); }

    static synchronized Drive.Auth get(Context c) {
        if (auth == null) { Drive.Auth a = new Drive.Auth(); a.id = prefs(c).getString("kimlik", ""); a.secret = open(prefs(c).getString("gizli", null)); if (a.secret == null) a.secret = ""; a.refresh = open(prefs(c).getString("izin", null)); auth = a; }
        return auth;
    }
    static boolean on(Context c) { return get(c).refresh != null; }

    private static synchronized void save(Context c, Drive.Auth a) throws GeneralSecurityException, IOException {
        prefs(c).edit().putString("kimlik", a.id).putString("gizli", seal(a.secret)).putString("izin", seal(a.refresh)).apply(); auth = a;
    }
    /** İzin geçersizleşti: istemci bilgileri kalır, yeniden bağlanmak kolay olsun. */
    static synchronized void lost(Context c) { prefs(c).edit().remove("izin").apply(); auth = null; }

    static void disconnect(final Context c) {
        final Drive d = new Drive(get(c)); lost(c);
        new Thread() { @Override public void run() { try { d.revoke(); } catch (IOException ignored) { } } }.start();
    }

    // ---------- şifreleme ----------
    private static SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore s = KeyStore.getInstance("AndroidKeyStore"); s.load(null);
        SecretKey k = (SecretKey) s.getKey("drive", null); if (k != null) return k;
        KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder("drive", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build());
        return g.generateKey();
    }
    private static String seal(String s) throws GeneralSecurityException, IOException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
        return Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + "." + Base64.encodeToString(c.doFinal(s.getBytes("UTF-8")), Base64.NO_WRAP);
    }
    private static String open(String s) {
        if (s == null) return null;
        try {
            int i = s.indexOf('.'); Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(s.substring(0, i), 0)));
            return new String(c.doFinal(Base64.decode(s.substring(i + 1), 0)), "UTF-8");
        } catch (Exception e) { return null; } // anahtar silinmişse yeniden bağlanılır
    }

    // ---------- giriş ----------
    private static String random() { byte[] b = new byte[32]; new SecureRandom().nextBytes(b); return b64(b); }
    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP); }

    /** Tarayıcıda Google girişini açar; sonuç MainActivity.pending ya da notice üzerinden döner. */
    static void start(final Activity act, String id, String secret) {
        final Context app = act.getApplicationContext(); final Drive.Auth a = new Drive.Auth(); a.id = id.trim(); a.secret = secret.trim();
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread() { @Override public void run() {
            String err = null; ServerSocket s = null;
            try {
                synchronized (DriveAuth.class) { if (waiting != null) waiting.close(); waiting = s = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")); }
                s.setSoTimeout(10 * 60 * 1000);
                String verifier = random(), state = random(), back = "http://127.0.0.1:" + s.getLocalPort();
                final String url = Drive.authUrl(a.id, back, b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII"))), state);
                h.post(new Runnable() { @Override public void run() { browse(act, url); } });
                String code = await(s, state);
                Drive.exchange(a, code, back, verifier);
                save(app, a);
            } catch (SocketTimeoutException e) { err = "Giriş zaman aşımına uğradı. Yeniden dene."; }
            catch (SocketException e) { return; } // yeni bir giriş başlatıldı
            catch (Exception e) { err = e.getMessage() == null ? e.toString() : e.getMessage(); }
            finally { if (s != null) try { s.close(); } catch (IOException ignored) { } }
            final String x = err;
            h.post(new Runnable() { @Override public void run() {
                if (x == null) MainActivity.pending = MainActivity.DRV; else MainActivity.notice = x;
                try { app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { } // olmazsa kullanıcı kendisi döner
            } });
        } }.start();
    }

    private static void browse(Activity a, String url) {
        Bundle b = new Bundle(); b.putBinder("android.support.customtabs.extra.SESSION", null); // destekleyen tarayıcı uygulamanın içinde sekme açar
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).putExtras(b)); }
        catch (Exception e) { synchronized (DriveAuth.class) { try { if (waiting != null) waiting.close(); } catch (IOException ignored) { } } new Ui(a).toast("Tarayıcı açılamadı."); }
    }

    /** Doğru state değerini taşıyan yanıtı bekler; başka istekleri (favicon, başka uygulamalar) yok sayar. */
    private static String await(ServerSocket s, String state) throws IOException {
        while (true) {
            Socket c = s.accept();
            try {
                c.setSoTimeout(5000);
                String line = new BufferedReader(new InputStreamReader(c.getInputStream(), "ISO-8859-1")).readLine();
                boolean ok = line != null && state.equals(Drive.param(line, "state")); String code = ok ? Drive.param(line, "code") : null, err = ok ? Drive.param(line, "error") : null;
                String html = "<!doctype html><html lang=tr><meta charset=utf-8><meta name=viewport content='width=device-width'><title>Dosya Gezgini</title><body style='font:18px sans-serif;padding:32px'>"
                    + (code != null ? "<h2>Drive bağlanıyor</h2><p>Dosya Gezgini'ne dönebilirsin." : "<h2>Bağlanmadı</h2><p>Dosya Gezgini'ne dönüp yeniden dene.");
                byte[] b = html.getBytes("UTF-8"); OutputStream o = c.getOutputStream();
                o.write(((ok ? "HTTP/1.1 200 OK" : "HTTP/1.1 404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII")); o.write(b); o.flush();
                if (code != null) return code;
                if (err != null) throw new Drive.Refused(err.equals("access_denied") ? "Google izni verilmedi." : "Google girişi reddetti (" + err + ").");
            } catch (Drive.Refused e) { throw e; } catch (IOException ignored) { } finally { c.close(); }
        }
    }
}
