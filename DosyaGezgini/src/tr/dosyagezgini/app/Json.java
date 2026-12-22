package tr.dosyagezgini.app;

import java.io.IOException;
import java.util.*;

/** Küçük JSON okuyucu ve yazıcı: nesne Map, dizi List, sayı Double. Android'e bağımlı değil. */
public final class Json {
    private final String s; private int i, depth;
    private Json(String s) { this.s = s; }

    public static Object parse(String s) throws IOException {
        Json j = new Json(s); Object v = j.value(); j.space();
        if (j.i != s.length()) throw j.bad();
        return v;
    }
    @SuppressWarnings("unchecked") public static Map<String, Object> map(Object o) { return o instanceof Map ? (Map<String, Object>) o : Collections.<String, Object>emptyMap(); }
    @SuppressWarnings("unchecked") public static List<Object> list(Object o) { return o instanceof List ? (List<Object>) o : Collections.emptyList(); }
    public static String str(Object map, String key) { Object v = map(map).get(key); return v instanceof String ? (String) v : null; }

    private IOException bad() { return new IOException("Yanıt anlaşılamadı."); }
    private void space() { while (i < s.length() && s.charAt(i) <= ' ') i++; }
    private boolean eat(char c) { space(); if (i < s.length() && s.charAt(i) == c) { i++; return true; } return false; }
    private Object word(String w, Object v) throws IOException { if (!s.startsWith(w, i)) throw bad(); i += w.length(); return v; }

    private Object value() throws IOException {
        space(); if (i >= s.length() || depth > 100) throw bad();
        char c = s.charAt(i);
        if (c == '"') return string();
        if (c == 't') return word("true", true);
        if (c == 'f') return word("false", false);
        if (c == 'n') return word("null", null);
        if (c == '{') {
            i++; depth++; Map<String, Object> m = new LinkedHashMap<String, Object>();
            if (!eat('}')) do { space(); String k = string(); if (!eat(':')) throw bad(); m.put(k, value()); } while (eat(',')); else { depth--; return m; }
            if (!eat('}')) throw bad();
            depth--; return m;
        }
        if (c == '[') {
            i++; depth++; List<Object> l = new ArrayList<Object>();
            if (!eat(']')) do l.add(value()); while (eat(',')); else { depth--; return l; }
            if (!eat(']')) throw bad();
            depth--; return l;
        }
        int a = i; while (i < s.length() && "+-.eE0123456789".indexOf(s.charAt(i)) >= 0) i++;
        try { return Double.valueOf(s.substring(a, i)); } catch (NumberFormatException e) { throw bad(); }
    }
    private String string() throws IOException {
        if (i >= s.length() || s.charAt(i++) != '"') throw bad();
        StringBuilder b = new StringBuilder();
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') return b.toString();
            if (c != '\\') { b.append(c); continue; }
            if (i >= s.length()) break;
            c = s.charAt(i++);
            int k = "bfnrt".indexOf(c);
            if (k >= 0) b.append("\b\f\n\r\t".charAt(k));
            else if (c == 'u') { try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; } catch (RuntimeException e) { throw bad(); } }
            else b.append(c);
        }
        throw bad();
    }

    public static String quote(String v) {
        StringBuilder b = new StringBuilder("\"");
        for (int k = 0; k < v.length(); k++) {
            char c = v.charAt(k);
            if (c == '"' || c == '\\') b.append('\\').append(c); else if (c < 32) b.append(String.format("\\u%04x", (int) c)); else b.append(c);
        }
        return b.append('"').toString();
    }
}
