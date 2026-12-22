package tr.dosyagezgini.app;

import android.content.Context;
import android.os.*;
import java.io.File;
import java.util.*;

/** Dahili depolama, SD kart ve USB birimlerini bulur. */
final class Volumes {
    static final class Vol {
        final File root; final String name; final boolean removable;
        Vol(File r, String n, boolean x) { root = r; name = n; removable = x; }
    }

    static List<Vol> list(Context c) {
        LinkedHashMap<String, Vol> m = new LinkedHashMap<String, Vol>();
        File main = Environment.getExternalStorageDirectory();
        m.put(main.getAbsolutePath(), new Vol(main, "Dahili depolama", false));
        if (Build.VERSION.SDK_INT >= 30) try {
            Object sm = c.getSystemService(Context.STORAGE_SERVICE);
            for (Object v : (List<?>) sm.getClass().getMethod("getStorageVolumes").invoke(sm)) {
                File d = (File) v.getClass().getMethod("getDirectory").invoke(v);
                if (d == null || m.containsKey(d.getAbsolutePath())) continue;
                String n = (String) v.getClass().getMethod("getDescription", Context.class).invoke(v, c);
                m.put(d.getAbsolutePath(), new Vol(d, n == null ? d.getName() : n, true));
            }
        } catch (Exception ignored) { }
        try {
            File[] l = c.getExternalFilesDirs(null);
            if (l != null) for (File f : l) {
                if (f == null) continue;
                String p = f.getAbsolutePath();
                int i = p.indexOf("/Android/");
                if (i <= 0) continue;
                p = p.substring(0, i);
                if (!m.containsKey(p)) m.put(p, new Vol(new File(p), "SD kart / USB (" + new File(p).getName() + ")", true));
            }
        } catch (Exception ignored) { }
        return new ArrayList<Vol>(m.values());
    }

    static Vol of(List<Vol> l, String path) {
        for (Vol v : l) {
            String r = v.root.getAbsolutePath();
            if (path.equals(r) || path.startsWith(r + "/")) return v;
        }
        return null;
    }
}
