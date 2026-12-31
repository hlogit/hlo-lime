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
    public static final String VERSION = "HLO V25.11.31";
    private static final String LOG_NAME = "lime-log.txt";
    private static final String PREFS_URI_KEY = "log_uri_lime_log_txt";
    // V25.11.5 log rotation (Lu: Linux logrotate style): when
    // lime-log.txt exceeds 2MB, shift lime-log-9.txt -> lime-log-10.txt
    // (old -10 deleted) ... lime-log-1.txt -> lime-log-2.txt,
    // lime-log.txt -> lime-log-1.txt, then start a fresh lime-log.txt.
    // At most 10 rotated files are kept.
    private static final long MAX_LOG_BYTES = 2L * 1024 * 1024;
    private static final int KEEP_ROTATED = 10;
    // Throttle the size check: first write of the process, then only
    // after another 64KB has been written through this process.
    private static long bytesSinceSizeCheck = Long.MAX_VALUE / 2;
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
            // Same 2MB rotation for the backup copies, so they cannot
            // grow without bound either.
            if (file.exists() && file.length() >= MAX_LOG_BYTES && parent != null) {
                new File(parent, rotatedName(KEEP_ROTATED)).delete();
                for (int n = KEEP_ROTATED - 1; n >= 1; n--) {
                    File src = new File(parent, rotatedName(n));
                    if (src.exists()) {
                        new File(parent, rotatedName(n + 1)).delete();
                        src.renameTo(new File(parent, rotatedName(n + 1)));
                    }
                }
                new File(parent, rotatedName(1)).delete();
                if (!file.renameTo(new File(parent, rotatedName(1)))) {
                    new FileOutputStream(file, false).close();
                }
            }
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


    private static boolean isTrashed(ContentResolver resolver, Uri uri) {
        if (Build.VERSION.SDK_INT < 30) return false;
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri,
                    new String[]{MediaStore.Downloads.IS_TRASHED},
                    null, null, null);
            if (cursor != null && cursor.moveToFirst()) return cursor.getInt(0) != 0;
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return true; // unreadable cached Uri: do not trust it
    }

    private static boolean writeToDownloads(byte[] bytes) {
        if (appContext == null || Build.VERSION.SDK_INT < 29) return false;
        try {
            ContentResolver resolver = appContext.getContentResolver();
            android.content.SharedPreferences prefs =
                    appContext.getSharedPreferences("lu_log", 0);
            if (prefs.contains("log_uri_v251")) {
                prefs.edit().remove("log_uri_v251").commit();
            }
            Uri uri = resolveLogUri(resolver, prefs);
            if (uri == null) return false;
            uri = maybeRotate(resolver, prefs, uri);
            if (uri == null) return false;
            if (appendToUri(resolver, uri, bytes)) {
                bytesSinceSizeCheck += bytes.length;
                return true;
            }
            // Append failed (Uri died): forget it and resolve afresh once.
            cachedUri = null;
            prefs.edit().remove(PREFS_URI_KEY).commit();
            uri = resolveLogUri(resolver, prefs);
            if (uri == null) return false;
            boolean ok = appendToUri(resolver, uri, bytes);
            if (ok) bytesSinceSizeCheck += bytes.length;
            return ok;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Resolve the lime-log.txt Uri: verified cached Uri, else look up
     *  by name (un-trashing a deleted entry so the fixed name comes
     *  back instead of a "(1)" copy), else insert a new file. */
    private static Uri resolveLogUri(ContentResolver resolver,
                                     android.content.SharedPreferences prefs) {
        if (cachedUri == null) {
            String cached = prefs.getString(PREFS_URI_KEY, null);
            if (cached != null) {
                try { cachedUri = Uri.parse(cached); }
                catch (Throwable ignored) { cachedUri = null; }
            }
        }
        // Only reuse a cached Uri if it really is lime-log.txt;
        // verify EVERY write (Lu deleted the file while the IME
        // process stayed alive in V25.11.1 and no new file appeared).
        if (cachedUri != null) {
            cachedUriChecked = true;
            // Lu V25.11.13: a trashed entry keeps DISPLAY_NAME, so name
            // check passed and appends went into the trash, invisible
            // in Download ("log not saved again"). Reject trashed.
            if (!LOG_NAME.equals(displayName(resolver, cachedUri))
                    || isTrashed(resolver, cachedUri)) {
                cachedUri = null;
                prefs.edit().remove(PREFS_URI_KEY).commit();
            }
        }
        if (cachedUri != null) return cachedUri;
        Uri uri = findDownloadsEntry(resolver, LOG_NAME, true);
        if (uri == null) uri = insertDownloadsEntry(resolver, LOG_NAME);
        if (uri == null) return null;
        prefs.edit().putString(PREFS_URI_KEY, uri.toString()).commit();
        cachedUri = uri;
        cachedUriChecked = true;
        return uri;
    }

    /** Find a non-trashed Download entry by display name. If only a
     *  trashed entry exists and untrash is set, un-trash it (fixed
     *  name comes back, no "(1)" duplicate); otherwise return null. */
    private static Uri findDownloadsEntry(ContentResolver resolver,
                                          String name, boolean untrash) {
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        Uri trashedUri = null;
        Cursor cursor = null;
        try {
            cursor = resolver.query(collection,
                    new String[]{MediaStore.Downloads._ID,
                            Build.VERSION.SDK_INT >= 30 ? MediaStore.Downloads.IS_TRASHED : MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=? AND "
                            + MediaStore.Downloads.RELATIVE_PATH + " LIKE ?",
                    new String[]{name, Environment.DIRECTORY_DOWNLOADS + "%"},
                    MediaStore.Downloads.DATE_MODIFIED + " DESC");
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    Uri u = Uri.withAppendedPath(collection,
                            String.valueOf(cursor.getLong(0)));
                    boolean trashed = Build.VERSION.SDK_INT >= 30 && cursor.getInt(1) != 0;
                    if (!trashed) return u;
                    if (trashedUri == null) trashedUri = u;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        if (untrash && trashedUri != null && Build.VERSION.SDK_INT >= 30) {
            try {
                ContentValues un = new ContentValues();
                un.put(MediaStore.Downloads.IS_TRASHED, 0);
                if (resolver.update(trashedUri, un, null, null) > 0) return trashedUri;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static Uri insertDownloadsEntry(ContentResolver resolver, String name) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
            values.put(MediaStore.Downloads.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS);
            return resolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Delete every Download entry with this name, trashed included,
     *  so a later rename/insert takes the exact name (no "(1)"). */
    private static void deleteDownloadsEntries(ContentResolver resolver, String name) {
        Uri collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        Cursor cursor = null;
        try {
            cursor = resolver.query(collection,
                    new String[]{MediaStore.Downloads._ID},
                    MediaStore.Downloads.DISPLAY_NAME + "=? AND "
                            + MediaStore.Downloads.RELATIVE_PATH + " LIKE ?",
                    new String[]{name, Environment.DIRECTORY_DOWNLOADS + "%"},
                    null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    try {
                        resolver.delete(Uri.withAppendedPath(collection,
                                String.valueOf(cursor.getLong(0))), null, null);
                    } catch (Throwable ignored) {}
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
    }

    private static long uriSize(ContentResolver resolver, Uri uri) {
        Cursor cursor = null;
        try {
            cursor = resolver.query(uri,
                    new String[]{MediaStore.Downloads.SIZE}, null, null, null);
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getLong(0);
            }
        } catch (Throwable ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return -1;
    }

    private static String rotatedName(int n) {
        return "lime-log-" + n + ".txt";
    }

    /** If lime-log.txt is over 2MB, rotate logrotate-style and return
     *  the Uri of the fresh lime-log.txt; otherwise return uri as-is.
     *  Size is checked throttled (first write, then every 64KB). */
    private static Uri maybeRotate(ContentResolver resolver,
                                   android.content.SharedPreferences prefs,
                                   Uri uri) {
        if (bytesSinceSizeCheck < 64 * 1024) return uri;
        bytesSinceSizeCheck = 0;
        long size = uriSize(resolver, uri);
        if (size < MAX_LOG_BYTES) return uri;
        // Shift down: delete -10, rename -9->-10 ... -1->-2, main->-1.
        // Free each target name first (trashed included) so MediaStore
        // renames take the exact name instead of "lime-log-1 (1).txt".
        deleteDownloadsEntries(resolver, rotatedName(KEEP_ROTATED));
        for (int n = KEEP_ROTATED - 1; n >= 1; n--) {
            Uri src = findDownloadsEntry(resolver, rotatedName(n), false);
            if (src == null) continue;
            deleteDownloadsEntries(resolver, rotatedName(n + 1));
            renameEntry(resolver, src, rotatedName(n + 1));
        }
        deleteDownloadsEntries(resolver, rotatedName(1));
        boolean renamed = renameEntry(resolver, uri, rotatedName(1));
        Uri fresh;
        if (renamed) {
            deleteDownloadsEntries(resolver, LOG_NAME);
            fresh = insertDownloadsEntry(resolver, LOG_NAME);
        } else {
            // Rename failed (e.g. file not owned by us): truncate in
            // place so the log still cannot grow without bound.
            try {
                OutputStream out = resolver.openOutputStream(uri, "wt");
                if (out != null) out.close();
            } catch (Throwable ignored) {}
            fresh = uri;
        }
        if (fresh == null) fresh = uri;
        cachedUri = fresh;
        cachedUriChecked = true;
        prefs.edit().putString(PREFS_URI_KEY, fresh.toString()).commit();
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
                .format(new Date());
        appendToUri(resolver, fresh, ("[" + stamp + "] [" + VERSION
                + "] LOG rotated: previous lime-log.txt was " + size
                + " bytes (>=2MB), shifted to lime-log-1.txt, keep -1..-"
                + KEEP_ROTATED + "\n").getBytes(StandardCharsets.UTF_8));
        return fresh;
    }

    private static boolean renameEntry(ContentResolver resolver, Uri uri,
                                       String newName) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, newName);
            if (resolver.update(uri, values, null, null) <= 0) return false;
            return newName.equals(displayName(resolver, uri));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
