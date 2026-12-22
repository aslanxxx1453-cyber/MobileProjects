package tr.dosyagezgini.app;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Build;

/** Telefonun ana ekranına klasör kısayolu ekler. Android 8'in sınıfları derlemede olmadığı için yansıma kullanır. */
final class Shortcuts {
    /** İstek gönderildiyse null, yoksa kullanıcıya gösterilecek hata. */
    static String add(Context c, String path, String name) {
        Intent i = new Intent(Intent.ACTION_VIEW).setClass(c, FolderActivity.class).putExtra("path", path);
        try {
            if (Build.VERSION.SDK_INT < 26) {
                c.sendBroadcast(new Intent("com.android.launcher.action.INSTALL_SHORTCUT").putExtra(Intent.EXTRA_SHORTCUT_INTENT, i)
                    .putExtra(Intent.EXTRA_SHORTCUT_NAME, name).putExtra(Intent.EXTRA_SHORTCUT_ICON, icon(c, path, 48, 48, 0)));
                return null;
            }
            Object m = c.getSystemService("shortcut");
            Class<?> mc = Class.forName("android.content.pm.ShortcutManager"), info = Class.forName("android.content.pm.ShortcutInfo"),
                bc = Class.forName("android.content.pm.ShortcutInfo$Builder");
            if (m == null || !(Boolean) mc.getMethod("isRequestPinShortcutSupported").invoke(m)) return "Ana ekran uygulaman kısayol eklemeyi desteklemiyor.";
            // Uyarlanabilir simge: 108 dp tuval, içerik ortadaki güvenli alanda.
            Icon ic = (Icon) Icon.class.getMethod("createWithAdaptiveBitmap", Bitmap.class).invoke(null, icon(c, path, 108, 54, 0xFFEEF2F7));
            Object b = bc.getConstructor(Context.class, String.class).newInstance(c, path + "|" + name);
            bc.getMethod("setShortLabel", CharSequence.class).invoke(b, name);
            bc.getMethod("setLongLabel", CharSequence.class).invoke(b, name);
            bc.getMethod("setIcon", Icon.class).invoke(b, ic);
            bc.getMethod("setIntent", Intent.class).invoke(b, i);
            boolean ok = (Boolean) mc.getMethod("requestPinShortcut", info, IntentSender.class).invoke(m, bc.getMethod("build").invoke(b), null);
            return ok ? null : "Ana ekran uygulaman kısayolu kabul etmedi.";
        } catch (Exception e) {
            Throwable t = e.getCause() == null ? e : e.getCause();
            return "Kısayol eklenemedi: " + (t.getMessage() == null ? t.toString() : t.getMessage());
        }
    }

    private static Bitmap icon(Context c, String path, int size, int folder, int back) {
        float d = c.getResources().getDisplayMetrics().density;
        int s = Math.round(size * d), f = Math.round(folder * d), o = (s - f) / 2;
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888); Canvas k = new Canvas(b);
        k.drawColor(back);
        Drawable x = new Ui.FolderIcon(Cfg.folder(c, path)); x.setBounds(o, o, o + f, o + f); x.draw(k);
        return b;
    }
}
