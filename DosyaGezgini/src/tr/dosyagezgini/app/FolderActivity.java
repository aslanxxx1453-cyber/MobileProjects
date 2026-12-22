package tr.dosyagezgini.app;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.widget.Toast;

/** Ana ekrandaki klasör kısayolunun açtığı görünmez ara etkinlik. Yalnızca klasör gösterir, dosya işlemi yapmaz. */
public class FolderActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        String p = getIntent().getStringExtra("path");
        if (p != null && p.startsWith("/")) MainActivity.pending = p;
        // MainActivity singleTask: başlatmak üstündeki not defterini kapatır. Kaydedilmemiş metin varsa önce ona dön;
        // klasör, not defteri kapanınca açılır.
        if (!(EditorActivity.unsaved && front()))
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    private boolean front() {
        for (ActivityManager.AppTask t : ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getAppTasks()) {
            ComponentName c = t.getTaskInfo().baseIntent.getComponent();
            if (c == null || !c.getClassName().equals(MainActivity.class.getName())) continue;
            t.moveToFront();
            Toast.makeText(getApplicationContext(), "Önce not defterindeki değişiklikleri kaydet. Klasör ardından açılacak.", Toast.LENGTH_LONG).show();
            return true;
        }
        return false;
    }
}
