package dngsoftware.spoolid;

import android.app.Application;
import android.content.Context;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/**
 * Saves the error of any crash to a file, so the app can show it (with a Copy
 * button) the next time it opens. Makes crashes easy to report without a PC.
 */
public class SpoolIDApp extends Application {
    static final String CRASH_FILE = "last_crash.txt";

    @Override
    public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                pw.println("SpoolID crash report");
                pw.println("Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + "), "
                        + Build.MANUFACTURER + " " + Build.MODEL);
                pw.println("Thread: " + thread.getName());
                error.printStackTrace(pw);
                pw.flush();
                try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), CRASH_FILE))) {
                    out.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
            if (previous != null) previous.uncaughtException(thread, error);
        });
    }

    /** Returns the saved crash report and deletes it, or null if there is none. */
    static String takeCrashReport(Context context) {
        File f = new File(context.getFilesDir(), CRASH_FILE);
        if (!f.exists()) return null;
        try {
            byte[] data = java.nio.file.Files.readAllBytes(f.toPath());
            return new String(data, StandardCharsets.UTF_8);
        } catch (Throwable e) {
            return null;
        } finally {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
