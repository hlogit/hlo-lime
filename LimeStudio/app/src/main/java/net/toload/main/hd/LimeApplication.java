package net.toload.main.hd;

import android.app.Application;
import android.content.Context;
import android.os.Build;

public class LimeApplication extends Application {
    // V25.11.30: early init must never crash the app; guard every CrashLog call.
    private static void safeCrashLog(Runnable r) {
        try { r.run(); } catch (Throwable ignored) {}
    }
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        safeCrashLog(() -> CrashLog.install(base));
        safeCrashLog(() -> CrashLog.breadcrumb("START-attach " + CrashLog.VERSION + " android=" + Build.VERSION.RELEASE + " sdk=" + Build.VERSION.SDK_INT + " device=" + Build.MANUFACTURER + " " + Build.MODEL));
    }
    @Override
    public void onCreate() {
        super.onCreate();
        safeCrashLog(() -> CrashLog.install(this));
        safeCrashLog(CrashLog::markReady);
        safeCrashLog(() -> CrashLog.breadcrumb("START-onCreate " + CrashLog.VERSION + " android=" + Build.VERSION.RELEASE
                + " sdk=" + Build.VERSION.SDK_INT
                + " device=" + Build.MANUFACTURER + " " + Build.MODEL));
    }
}
