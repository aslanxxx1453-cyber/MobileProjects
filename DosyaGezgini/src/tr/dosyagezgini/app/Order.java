package tr.dosyagezgini.app;

import java.util.*;

/** Kullanıcının sıraladığı ve gizlediği öğe listesi. Satır başına bir anahtar; "-" ile başlayan gizlidir. */
public final class Order {
    private Order() {}

    /** @param first ilk kullanımda görünenler; null ise hepsi. Kayıtta olmayan yeni öğeler, first null ise görünür olarak sona eklenir. */
    public static LinkedHashMap<String, Boolean> parse(String saved, Collection<String> all, Collection<String> first) {
        LinkedHashMap<String, Boolean> r = new LinkedHashMap<String, Boolean>();
        if (saved != null) {
            for (String s : saved.split("\n")) {
                boolean off = s.startsWith("-"); String k = off ? s.substring(1) : s;
                if (all.contains(k)) r.put(k, !off);
            }
        } else if (first != null) for (String k : first) if (all.contains(k)) r.put(k, true);
        for (String k : all) if (!r.containsKey(k)) r.put(k, first == null);
        return r;
    }

    public static List<String> shown(Map<String, Boolean> m) {
        List<String> r = new ArrayList<String>();
        for (Map.Entry<String, Boolean> e : m.entrySet()) if (e.getValue()) r.add(e.getKey());
        return r;
    }

    public static String format(Map<String, Boolean> m) {
        List<String> l = new ArrayList<String>();
        for (Map.Entry<String, Boolean> e : m.entrySet()) l.add((e.getValue() ? "" : "-") + e.getKey());
        return join(l);
    }

    /** Sonda satır sonu bırakmaz: Android ayar dosyası, satır sonuyla biten metnin arkasına boşluk ekliyor. */
    public static String join(List<String> l) {
        StringBuilder b = new StringBuilder(); for (String s : l) b.append(b.length() > 0 ? "\n" : "").append(s); return b.toString();
    }

    /** Satır satır kayıtlı mutlak yollar; bozuk satırları atlar. */
    public static List<String> paths(String s) {
        List<String> r = new ArrayList<String>(); for (String x : s.split("\n")) if (x.startsWith("/")) r.add(x); return r;
    }
}
