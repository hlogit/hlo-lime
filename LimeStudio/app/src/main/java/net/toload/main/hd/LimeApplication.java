package net.toload.main.hd;

import android.app.Application;
import android.content.Context;
import android.os.Build;

public class LimeApplication extends Application {
    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        CrashLog.install(base);
        CrashLog.breadcrumb("START-attach " + CrashLog.VERSION + " android=" + Build.VERSION.RELEASE + " sdk=" + Build.VERSION.SDK_INT + " device=" + Build.MANUFACTURER + " " + Build.MODEL);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
        CrashLog.markReady();
        CrashLog.breadcrumb("START-onCreate " + CrashLog.VERSION + " android=" + Build.VERSION.RELEASE
                + " sdk=" + Build.VERSION.SDK_INT
                + " device=" + Build.MANUFACTURER + " " + Build.MODEL);
    }
}
