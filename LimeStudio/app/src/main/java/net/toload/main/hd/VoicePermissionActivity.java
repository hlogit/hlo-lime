package net.toload.main.hd;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

/** V25.2: IME service cannot request runtime permissions itself. */
public class VoicePermissionActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        CrashLog.write("MIC permission activity onCreate");
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED) { finish(); return; }
        requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 252);
    }
    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        // V25.11.31: device may return null/empty arrays (request interrupted).
        boolean empty = res == null || res.length == 0 || perms == null || perms.length == 0;
        boolean ok = !empty && res[0] == PackageManager.PERMISSION_GRANTED;
        CrashLog.write("MIC permission result granted=" + ok + " empty=" + empty);
        Toast.makeText(this, ok ? "麥克風已允許，再按一次麥克風開始說話"
                : "沒有麥克風權限，無法語音輸入", Toast.LENGTH_LONG).show();
        finish();
    }
}
