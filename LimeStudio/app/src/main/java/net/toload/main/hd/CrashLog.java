package net.toload.main.hd;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Writes crash / breadcrumb log to Download/lime-log.txt.
 *
 *  V25.3 (Lu: do not rename the log file): back to the original
 *  Download/lime-log.txt name. V25.2 had renamed it to
 *  lime-log-v252.txt but kept reusing the cached MediaStore Uri stored
 *  under "log_uri_v251", so writes kept appending to the old
 *  lime-log-v251.txt and lime-log-v252.txt was never created -- that is
 *  why Lu could not find a new log. Fix: a new prefs key for
 *  lime-log.txt, old keys removed, and a cached Uri is only reused
 *  after verifying its DISPLAY_NAME is still lime-log.txt.
 *
 *  V25.1 fix (Lu: log only had one START-attach line, MIC lines never
 *  appeared in the file he sent): the old code wrote the first line from
 *  attachBaseContext using the base context, cached the MediaStore Uri in
 *  SharedPreferences with apply(), and later writes (Application context,
 *  IME service) read a stale cached Uri pointing at an older
 *  "lime-log (n).txt" file. So START-attach landed in a fresh
 *  lime-log.txt while START-onCreate / IME / MIC lines were appended to
 *  a different old file. Earlier single-line logs (V14, V16) show the
 *  same split.
 *
 *  Fix: (1) nothing is written before Application.onCreate -- early
 *  breadcrumbs are queued and flushed then, so only one context ever
 *  touches SharedPreferences/MediaStore; (2) a brand-new file name with
 *  no pre-existing collisions; (3) the Uri is kept in a static field for
 *  the process and persisted with commit(), not apply(); (4) every line
 *  is also appended to the app-specific external files dir as a backup;
 *  (5) failures are retried once with a fresh Uri lookup instead of
 *  being silently swallowed. Never throws. */
public final class CrashLog {
    public static final String VERSION = "HLO V25.10";
    private static final String LOG_NAME = "lime-log.txt";
    private static final String PREFS_URI_KEY = "log_uri_lime_log_txt";
    private static Context appContext;
    private static boolean installed;
    private static boolean ready;
    private static Uri cachedUri;
    private static boolean cachedUriChecked;
    private static final List<String> pending = new ArrayList<>();

    private CrashLog() {}

    public static synchronized void install(Context context) {
        if (context != null) appContext = context.getApplicationContext();
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler previous =
                Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable throwable) {
                try {
                    StringWriter sw = new StringWriter();
                    throwable.printStackTrace(new PrintWriter(sw));
                    writeNow("CRASH thread=" + thread.getName() + "\n" + sw);
                } catch (Throwable ignored) {
                }
                if (previous != null) {
                    previous.uncaughtException(thread, throwable);
                } else {
                    android.os.Process.killProcess(android.os.Process.myPid());
                    System.exit(10);
                }
            }
        });
    }

    /** Called from Application.onCreate: from now on writes go straight
     *  to the log file; anything queued before is flushed first. */
    public static synchronized void markReady() {
        ready = true;
        List<String> flush = new ArrayList<>(pending);
        pending.clear();
        for (String message : flush) writeNow(message);
    }

    public static void breadcrumb(String message) {
        write(message);
    }

    public static synchronized void write(String message) {
        if (!ready) {
            pending.add(message);
            return;
        }
        writeNow(message);
    }

    private static synchronized void writeNow(String message) {
        try {
            String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
                    .format(new Date());
            byte[] bytes = ("[" + stamp + "] [" + VERSION + "] " + message + "\n")
                    .getBytes(StandardCharsets.UTF_8);
            boolean ok = writeToDownloads(bytes);
            // Backup copy in app-specific storage, always appended, so a
            // MediaStore problem can never eat the whole log again.
            if (appContext != null) {
                File ext = appContext.getExternalFilesDir(null);
                if (ext != null) writeToFile(new File(ext, LOG_NAME), bytes);
            }
            if (!ok && appContext != null) {
                writeToFile(new File(appContext.getFilesDir(), LOG_NAME), bytes);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean writeToFile(File file, byte[] bytes) {
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            FileOutputStream out = new FileOutputStream(file, true);
            out.write(bytes);
            out.flush();
            out.getFD().sync();
            out.close();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean appendToUri(ContentResolver resolver, Uri uri, byte[] bytes) {
        try {
            OutputStream out = resolver.openOutputStream(uri, "wa");
            if (out == null) return false;
            out.write(bytes);
            out.flush();
            out.close();
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String displayName(ContentResolver resolver, Uri uri) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri,
                    new String[]{MediaStore.Downloads.DISPLAY_NAME},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return null;
    }

    private static boolean writeToDownloads(byte[] bytes) {
        if (appContext == null || Build.VERSION.SDK_INT < 29) return false;
        try {
            ContentResolver resolver = appContext.getContentResolver();
            android.content.SharedPreferences prefs =
                    appContext.getSharedPreferences("lu_log", 0);
            // Drop stale keys from renamed-log builds (V25.1/V25.2):
            // their Uri points at lime-log-v251.txt, not lime-log.txt.
            if (prefs.contains("log_uri_v251")) {
                prefs.edit().remove("log_uri_v251").commit();
            }
            if (cachedUri == null) {
                String cached = prefs.getString(PREFS_URI_KEY, null);
                if (cached != null) {
                    try { cachedUri = Uri.parse(cached); }
                    catch (Throwable ignored) { cachedUri = null; }
                }
            }
            // Only reuse a cached Uri if it really is lime-log.txt;
            // otherwise writes silently land in a differently-named file.
            if (cachedUri != null && !cachedUriChecked) {
                cachedUriChecked = true;
                if (!LOG_NAME.equals(displayName(resolver, cachedUri))) {
                    cachedUri = null;
                    prefs.edit().remove(PREFS_URI_KEY).commit();
                }
            }
            if (cachedUri != null && appendToUri(resolver, cachedUri, bytes)) {
                return true;
            }
            // Cached Uri missing or dead: forget it and resolve afresh.
            cachedUri = null;
            Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
            Uri uri = null;
            Cursor cursor = resolver.query(collection,
                    new String[]{MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=?",
                    new String[]{LOG_NAME},
                    MediaStore.Downloads.DATE_MODIFIED + " DESC");
            if (cursor != null) {
                if (cursor.moveToFirst()) {
                    uri = Uri.withAppendedPath(collection,
                            String.valueOf(cursor.getLong(0)));
                }
                cursor.close();
            }
            if (uri == null) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, LOG_NAME);
                values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                values.put(MediaStore.Downloads.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS);
                uri = resolver.insert(collection, values);
            }
            if (uri == null) return false;
            // commit(), not apply(): the Uri must survive the process
            // being killed right after this write (IME switches do that).
            prefs.edit().putString(PREFS_URI_KEY, uri.toString()).commit();
            cachedUri = uri;
            cachedUriChecked = true;
            return appendToUri(resolver, uri, bytes);
        } catch (Throwable ignored) {
            return false;
        }
    }
}
