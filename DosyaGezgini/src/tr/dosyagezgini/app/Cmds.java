package tr.dosyagezgini.app;

import java.util.*;

/** Bütün komutların adı, simgesi ve kısayolu. Komut çubuğu, menüler, komut arama ve ayarlar buradan beslenir. */
final class Cmds {
    static final class Cmd {
        final int id, icon; final String key, label, name, hint;
        Cmd(int id, String key, int icon, String label, String name, String hint) { this.id = id; this.key = key; this.icon = icon; this.label = label; this.name = name; this.hint = hint; }
    }
    private static Cmd c(int id, String key, int icon, String label, String name, String hint) { return new Cmd(id, key, icon, label, name, hint); }

    /** label çubukta, name menülerde görünür. Anahtarlar ayarlarda saklanır, değiştirme. */
    static final Cmd[] ALL = {
        c(MainActivity.OPEN, "ac", R.drawable.ic_open, "Aç", "Aç", "Enter"),
        c(MainActivity.OPENTAB, "sekmedeac", R.drawable.ic_tab, "Sekmede", "Yeni sekmede aç", ""),
        c(MainActivity.OPENWITH, "birlikte", R.drawable.ic_open, "Birlikte", "Birlikte aç…", ""),
        c(MainActivity.NOTEPAD, "notdefteri", R.drawable.ic_doc, "Not defteri", "Not defterinde aç", ""),
        c(MainActivity.UNZIP, "ayikla", R.drawable.ic_zip, "Ayıkla", "Buraya ayıkla", ""),
        c(MainActivity.COPY, "kopyala", R.drawable.ic_copy, "Kopyala", "Kopyala", "Ctrl+C"),
        c(MainActivity.CUT, "kes", R.drawable.ic_cut, "Taşı", "Kes (taşı)", "Ctrl+X"),
        c(MainActivity.PASTE, "yapistir", R.drawable.ic_paste, "Yapıştır", "Yapıştır", "Ctrl+V"),
        c(MainActivity.RENAME, "adlandir", R.drawable.ic_rename, "Adlandır", "Yeniden adlandır", "F2"),
        c(MainActivity.DEL, "sil", R.drawable.ic_delete, "Sil", "Sil", "Delete"),
        c(MainActivity.PURGE, "kalicisil", R.drawable.ic_close, "Kalıcı sil", "Kalıcı olarak sil", "Shift+Delete"),
        c(MainActivity.SHARE, "paylas", R.drawable.ic_share, "Paylaş", "Paylaş", ""),
        c(MainActivity.TOCLOUD, "driveyukle", R.drawable.ic_cloud, "Drive", "Drive'a yükle", ""),
        c(MainActivity.FROMCLOUD, "driveal", R.drawable.ic_cloud, "Drive'dan al", "Drive'dan veya buluttan dosya al", ""),
        c(MainActivity.DOWNLOAD, "driveindir", R.drawable.ic_download, "İndir", "Telefona indir", ""),
        c(MainActivity.UNLINK, "drivekes", R.drawable.ic_cloud, "Drive'ı kes", "Drive bağlantısını kes", ""),
        c(MainActivity.ZIP, "zip", R.drawable.ic_zip, "ZIP", "ZIP olarak sıkıştır", ""),
        c(MainActivity.PIN, "sabitle", R.drawable.ic_pin, "Sabitle", "Kenar çubuğuna sabitle", "Ctrl+D"),
        c(MainActivity.UNPIN, "sabitleme", R.drawable.ic_pin, "Kaldır", "Kenar çubuğundan kaldır", ""),
        c(MainActivity.TOHOME, "anaekran", R.drawable.ic_home, "Ana ekran", "Telefonun ana ekranına ekle", ""),
        c(MainActivity.COLOR, "klasorrengi", R.drawable.ic_color, "Renk", "Klasör rengi", ""),
        c(MainActivity.PATH, "yol", R.drawable.ic_copy, "Yol", "Yolu kopyala", ""),
        c(MainActivity.PROPS, "ozellikler", R.drawable.ic_info, "Özellikler", "Özellikler", "Alt+Enter"),
        c(MainActivity.RESTORE, "geriyukle", R.drawable.ic_restore, "Geri yükle", "Geri yükle", ""),
        c(MainActivity.EMPTY, "bosalt", R.drawable.ic_delete, "Boşalt", "Geri dönüşüm kutusunu boşalt", ""),
        c(MainActivity.UNDO, "gerial", R.drawable.ic_undo, "Geri al", "Son işlemi geri al", "Ctrl+Z"),
        c(MainActivity.NEW, "yeni", R.drawable.ic_plus, "Yeni", "Yeni oluştur…", ""),
        c(MainActivity.NEWDIR, "yeniklasor", R.drawable.ic_newdir, "Klasör", "Yeni klasör", "Ctrl+Shift+N"),
        c(MainActivity.NEWTXT, "yenimetin", R.drawable.ic_doc, "Metin", "Yeni metin belgesi", ""),
        c(MainActivity.ALL, "tumu", R.drawable.ic_all, "Tümü", "Tümünü seç", "Ctrl+A"),
        c(MainActivity.INVERT, "ters", R.drawable.ic_all, "Ters seç", "Seçimi ters çevir", ""),
        c(MainActivity.SEARCH, "ara", R.drawable.ic_search, "Ara", "Dosya ara", "Ctrl+F"),
        c(MainActivity.EDITPATH, "adres", R.drawable.ic_cmd, "Adres", "Klasör yolu yaz", "Ctrl+L"),
        c(MainActivity.SORT, "sirala", R.drawable.ic_sort, "Sırala", "Sırala…", ""),
        c(MainActivity.VIEW, "gorunum", R.drawable.ic_grid, "Görünüm", "Liste / simge görünümü", "Ctrl+1"),
        c(MainActivity.HIDDEN, "gizli", R.drawable.ic_eye, "Gizliler", "Gizli dosyaları göster / sakla", "Ctrl+H"),
        c(MainActivity.ZOOMIN, "buyut", R.drawable.ic_plus, "Büyüt", "Yazı ve simgeleri büyüt", "Ctrl++"),
        c(MainActivity.ZOOMOUT, "kucult", R.drawable.ic_minus, "Küçült", "Yazı ve simgeleri küçült", "Ctrl+-"),
        c(MainActivity.REFRESH, "yenile", R.drawable.ic_refresh, "Yenile", "Yenile", "F5"),
        c(MainActivity.BACK, "geri", R.drawable.ic_back, "Geri", "Geri", "Alt+←"),
        c(MainActivity.FWD, "ileri", R.drawable.ic_forward, "İleri", "İleri", "Alt+→"),
        c(MainActivity.UP, "ust", R.drawable.ic_up, "Üst klasör", "Üst klasöre çık", "Alt+↑"),
        c(MainActivity.NEWTAB, "yenisekme", R.drawable.ic_tab, "Sekme", "Yeni sekme", "Ctrl+T"),
        c(MainActivity.CLOSETAB, "sekmekapat", R.drawable.ic_close, "Kapat", "Sekmeyi kapat", "Ctrl+W"),
        c(MainActivity.GOPC, "bilgisayar", R.drawable.ic_pc, "Bilgisayar", "Bu Bilgisayar'a git", "Alt+Home"),
        c(MainActivity.GORECENT, "son", R.drawable.ic_clock, "Son", "Son kullanılanlara git", ""),
        c(MainActivity.GOTRASH, "kutu", R.drawable.ic_delete, "Kutu", "Geri dönüşüm kutusuna git", ""),
        c(MainActivity.CLEARREC, "gecmissil", R.drawable.ic_clock, "Temizle", "Son kullanılanları temizle", ""),
        c(MainActivity.SETUP, "pckur", R.drawable.ic_outline, "PC düzeni", "PC klasör düzenini kur", ""),
        c(MainActivity.THEME, "tema", R.drawable.ic_moon, "Tema", "Tema…", ""),
        c(MainActivity.SETTINGS, "ayarlar", R.drawable.ic_settings, "Ayarlar", "Ayarlar ve kişiselleştirme", "Ctrl+,"),
        c(MainActivity.ALLCMDS, "komutlar", R.drawable.ic_cmd, "Komutlar", "Tüm komutlar…", "Ctrl+P"),
    };
    static final List<String> BAR = Arrays.asList("yeni", "kopyala", "kes", "yapistir", "sil", "driveindir", "adlandir", "paylas", "sirala", "gorunum");

    static Cmd of(int id) { for (Cmd c : ALL) if (c.id == id) return c; return null; }
    static Cmd of(String key) { for (Cmd c : ALL) if (c.key.equals(key)) return c; return null; }
    static LinkedHashMap<String, Boolean> bar(String saved) {
        List<String> k = new ArrayList<String>(); for (Cmd c : ALL) if (c.id != MainActivity.ALLCMDS) k.add(c.key);
        return Order.parse(saved, k, BAR);
    }
}
