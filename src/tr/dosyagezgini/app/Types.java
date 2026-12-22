package tr.dosyagezgini.app;

import java.util.*;

/** Uzantıya göre tür adı ve rengi. */
final class Types {
    static final int IMAGE = 1, VIDEO = 2, AUDIO = 3, DOC = 4, SHEET = 5, SLIDE = 6, PDF = 7, ZIP = 8, APK = 9, TEXT = 10, OTHER = 0;
    private static final Map<String, Integer> M = new HashMap<String, Integer>();
    private static void put(int t, String s) { for (String x : s.split(" ")) M.put(x, t); }
    static {
        put(IMAGE, "jpg jpeg png gif webp bmp heic heif svg avif"); put(VIDEO, "mp4 mkv avi mov webm 3gp m4v ts");
        put(AUDIO, "mp3 m4a wav ogg flac aac opus amr wma"); put(DOC, "doc docx odt rtf epub"); put(SHEET, "xls xlsx ods csv");
        put(SLIDE, "ppt pptx odp"); put(PDF, "pdf"); put(ZIP, "zip rar 7z tar gz"); put(APK, "apk xapk apks");
        put(TEXT, "txt md log json xml ini cfg conf html htm css js py java kt c cpp h sh bat yml yaml srt vtt sql properties");
    }
    static int of(String ext) { Integer t = M.get(ext); return t == null ? OTHER : t; }
    static String name(boolean dir, String ext) {
        if (dir) return "Dosya klasörü";
        String[] n = {"dosyası", "resmi", "videosu", "ses dosyası", "belgesi", "tablosu", "sunusu", "belgesi", "arşivi", "uygulaması", "metin dosyası"};
        return ext.length() == 0 ? "Dosya" : ext.toUpperCase(Locale.ROOT) + " " + n[of(ext)];
    }
    static int color(String ext) {
        return new int[]{0xFF6B7785, 0xFF00897B, 0xFF8E44AD, 0xFFD81B60, 0xFF1E62C9, 0xFF1B7F43, 0xFFD2561B, 0xFFC62828, 0xFF9A7400, 0xFF4E8F2F, 0xFF546E7A}[of(ext)];
    }
    static boolean editable(String ext) { return of(ext) == TEXT || ext.equals("csv"); }
}
