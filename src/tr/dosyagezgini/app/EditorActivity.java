package tr.dosyagezgini.app;

import android.app.*;
import android.content.DialogInterface;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;

/** Basit not defteri. Dosyanın kodlamasını ve satır sonu biçimini korur. */
public class EditorActivity extends Activity {
    static final int MAX = 512 * 1024;
    /** Kaydedilmemiş metin var mı; ana ekran kısayolu not defterini kapatmasın diye bakılır. */
    static boolean unsaved;
    private Ui ui; private File file; private EditText edit; private TextView title; private ImageButton save;
    private boolean dirty, crlf; private String cs = "UTF-8"; private byte[] bom = new byte[0];

    @Override protected void onCreate(Bundle b) {
        setTheme(Ui.isDark(this) ? R.style.Dark : R.style.Light);
        super.onCreate(b);
        ui = new Ui(this); ui.bars();
        String path = getIntent().getStringExtra("path");
        if (path == null) { finish(); return; }
        file = new File(path);
        LinearLayout root = ui.col(), top = ui.row();
        root.setBackgroundColor(ui.bg);
        top.addView(ui.button(R.drawable.ic_back, "Geri", new View.OnClickListener() { @Override public void onClick(View v) { onBackPressed(); } }), Ui.lp(ui.dp(48), ui.dp(48)));
        title = ui.label("", 16, ui.text);
        top.addView(title, Ui.lp(0, -2, 1));
        save = ui.button(R.drawable.ic_save, "Kaydet", new View.OnClickListener() { @Override public void onClick(View v) { save(); } });
        top.addView(save, Ui.lp(ui.dp(48), ui.dp(48)));
        root.addView(top);
        edit = new EditText(this);
        edit.setSaveEnabled(false); // büyük metin durum paketine sığmaz
        edit.setGravity(Gravity.TOP | Gravity.START);
        edit.setTextSize(15); edit.setTextColor(ui.text);
        edit.setTypeface(android.graphics.Typeface.MONOSPACE);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        edit.setBackgroundColor(ui.panel);
        int p = ui.dp(12); edit.setPadding(p, p, p, p);
        root.addView(edit, Ui.lp(-1, 0, 1));
        setContentView(root);
        try { edit.setText(load()); }
        catch (Exception e) { ui.toast("Dosya açılamadı: " + e.getMessage()); finish(); return; }
        edit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int a, int c, int d) { }
            @Override public void afterTextChanged(Editable s) { if (!dirty) { dirty = true; head(); } }
        });
        head();
    }

    private void head() { unsaved = dirty; title.setText((dirty ? "● " : "") + file.getName()); Ui.enable(save, dirty); }

    private String load() throws IOException {
        if (file.length() > MAX) throw new IOException("dosya çok büyük");
        byte[] b = new byte[(int) file.length()];
        DataInputStream in = new DataInputStream(new FileInputStream(file));
        try { in.readFully(b); } finally { in.close(); }
        int off = 0;
        if (b.length >= 3 && b[0] == (byte) 0xEF && b[1] == (byte) 0xBB && b[2] == (byte) 0xBF) { off = 3; }
        else if (b.length >= 2 && b[0] == (byte) 0xFF && b[1] == (byte) 0xFE) { off = 2; cs = "UTF-16LE"; }
        else if (b.length >= 2 && b[0] == (byte) 0xFE && b[1] == (byte) 0xFF) { off = 2; cs = "UTF-16BE"; }
        bom = java.util.Arrays.copyOf(b, off);
        String s;
        try { s = strict(cs, b, off); }
        catch (CharacterCodingException e) {
            if (off > 0) throw e;
            cs = "windows-1254"; s = new String(b, cs);
        }
        crlf = s.contains("\r\n");
        return crlf ? s.replace("\r\n", "\n") : s;
    }
    private static String strict(String cs, byte[] b, int off) throws CharacterCodingException {
        return Charset.forName(cs).newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b, off, b.length - off)).toString();
    }

    private boolean save() {
        String s = edit.getText().toString();
        if (crlf) s = s.replace("\n", "\r\n");
        // Eski kodlama yeni karakterleri (ör. emoji) taşıyamıyorsa UTF-8'e geç.
        if (!Charset.forName(cs).newEncoder().canEncode(s)) { cs = "UTF-8"; bom = new byte[0]; }
        File tmp = new File(file.getParentFile(), "." + System.nanoTime() + FileOps.PART);
        try {
            FileOutputStream o = new FileOutputStream(tmp);
            try { o.write(bom); o.write(s.getBytes(cs)); o.getFD().sync(); } finally { o.close(); }
            FileOps.swap(tmp, file);
            dirty = false; head();
            Toast.makeText(this, "Kaydedildi", Toast.LENGTH_SHORT).show();
            return true;
        } catch (IOException e) { tmp.delete(); ui.toast("Kaydedilemedi: " + e.getMessage()); return false; }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.isCtrlPressed() && e.getKeyCode() == KeyEvent.KEYCODE_S) { if (dirty) save(); return true; }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onDestroy() { if (dirty) unsaved = false; super.onDestroy(); }

    @Override public void onBackPressed() {
        if (!dirty) { finish(); return; }
        new AlertDialog.Builder(this).setMessage("Değişiklikler kaydedilsin mi?")
                .setPositiveButton("Kaydet", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { if (save()) finish(); } })
                .setNegativeButton("Kaydetme", new DialogInterface.OnClickListener() { @Override public void onClick(DialogInterface x, int w) { finish(); } })
                .setNeutralButton("Vazgeç", null).show();
    }
}
