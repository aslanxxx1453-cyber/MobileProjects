package tr.dosyagezgini.app;

import android.app.Application;
import java.io.*;

/** Beklenmedik hatayı kaydeder; uygulama yeniden açılınca kullanıcıya gösterilir. */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    StringWriter w = new StringWriter();
                    e.printStackTrace(new PrintWriter(w));
                    FileOps.writeText(new File(getFilesDir(), "crash.txt"),
                            "Android " + android.os.Build.VERSION.RELEASE + " / " + android.os.Build.MODEL + "\n" + w);
                } catch (Throwable ignored) { }
                if (old != null) old.uncaughtException(t, e);
            }
        });
    }
}
