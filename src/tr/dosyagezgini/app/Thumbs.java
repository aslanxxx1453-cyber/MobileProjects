package tr.dosyagezgini.app;

import android.graphics.*;
import android.media.*;
import android.os.*;
import android.provider.MediaStore;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.File;
import java.util.concurrent.*;

/** Resim ve video küçük görselleri. */
final class Thumbs {
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 8)) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private static final ExecutorService pool = Executors.newFixedThreadPool(2);
    private static final Handler ui = new Handler(Looper.getMainLooper());

    static void load(final ImageView v, final File f, long mod, final int type, final int px) {
        final String key = f.getPath() + "|" + mod + "|" + px;
        v.setTag(key);
        Bitmap b = cache.get(key);
        if (b != null) { v.setImageBitmap(b); return; }
        pool.execute(new Runnable() { @Override public void run() {
            if (!key.equals(v.getTag())) return; // satır kaydırılıp gitti
            Bitmap r = null;
            try { r = type == Types.IMAGE ? image(f, px) : ThumbnailUtils.createVideoThumbnail(f.getPath(), MediaStore.Images.Thumbnails.MINI_KIND); }
            catch (Throwable ignored) { }
            if (r == null) return;
            final Bitmap s = ThumbnailUtils.extractThumbnail(r, px, px);
            if (s == null) return;
            ui.post(new Runnable() { @Override public void run() {
                cache.put(key, s);
                if (key.equals(v.getTag())) v.setImageBitmap(s);
            } });
        } });
    }

    private static Bitmap image(File f, int px) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = 1;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        int deg = 0;
        try {
            int r = new ExifInterface(f.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1);
            deg = r == 6 ? 90 : r == 3 ? 180 : r == 8 ? 270 : 0;
        } catch (Exception ignored) { }
        if (b == null || deg == 0) return b;
        Matrix m = new Matrix(); m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }
}
