package net.toload.main.hd;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Lu V25.11.26: about/feedback as a real Activity (dialog theme).
 *  AlertDialog from the IME service has no activity window token and
 *  never appears; this activity is launched from the extra-area button
 *  and the home button, and the feedback textarea can be typed in. */
public class AboutFeedbackActivity extends Activity {
    // TODO Lu Google Form URL; empty = placeholder toast on send.
    static final String LU_FEEDBACK_FORM_URL = "";

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float d = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * d);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        TextView title = new TextView(this);
        title.setText("\u95dc\u65bc / \u63d0\u610f\u898b\u4ea4\u6d41");
        title.setTextSize(20);
        box.addView(title);
        TextView about = new TextView(this);
        about.setText("HLO\u7248\u840a\u59c6\u8f38\u5165\u6cd5 HLO V25.11.32\n"
            + "\u4f5c\u8005\uff1aHLO\n"
            + "\u4e0a\u6e38\uff1aSweet LIME (plateaukao/sweetlime)\n"
            + "\u6388\u6b0a\uff1aGPL\n"
            + "Threads\uff1a@neil.lo");
        about.setPadding(0, pad / 2, 0, pad / 2);
        box.addView(about);
        final EditText input = new EditText(this);
        input.setHint("\u6539\u9032\u5efa\u8b70");
        input.setMinLines(5);
        input.setGravity(android.view.Gravity.TOP);
        box.addView(input);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button cancel = new Button(this);
        cancel.setText("\u53d6\u6d88");
        cancel.setOnClickListener(v -> finish());
        Button send = new Button(this);
        send.setText("\u9001\u51fa\u610f\u898b");
        // Lu V25.11.27: after send, copy feedback to clipboard and remind
        // Threads account neil.lo so user can paste it there later.
        // Never auto-jump to Threads (would leave the app being typed in).
        final TextView reminder = new TextView(this);
        reminder.setVisibility(android.view.View.GONE);
        reminder.setPadding(0, pad / 2, 0, 0);
        box.addView(reminder);
        send.setOnClickListener(v -> {
            String text = input.getText().toString();
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(
                android.content.ClipData.newPlainText("HLO feedback", text));
            CrashLog.write("LU feedback copied to clipboard len=" + text.length());
            String note = "\u5df2\u8907\u88fd\u5230\u526a\u8cbc\u7c3f\u3002"
                + "\u60f3\u5728 Threads \u4ea4\u6d41\uff0c\u53ef\u4ee5\u627e @neil.lo\uff0c"
                + "\u628a\u525b\u525b\u8907\u88fd\u7684\u6587\u5b57\u8cbc\u4e0a\u53bb\u3002";
            if (LU_FEEDBACK_FORM_URL.isEmpty()) {
                CrashLog.write("LU feedback form URL unset len=" + text.length());
                note += "\n(\u610f\u898b\u8868\u55ae\u5c1a\u672a\u8a2d\u5b9a)";
            } else {
                CrashLog.write("LU feedback send len=" + text.length());
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(LU_FEEDBACK_FORM_URL)));
                } catch (Throwable e) {
                    CrashLog.write("LU feedback open exception " + e);
                }
            }
            reminder.setText(note);
            reminder.setVisibility(android.view.View.VISIBLE);
            // Lu V25.11.29: reminder stays in dialog until user closes; no toast-only.
            cancel.setText("\u95dc\u9589");
            CrashLog.write("LU feedback threads reminder shown neil.lo");
            CrashLog.write("LU feedback reminder persistent in dialog");
        });
        row.addView(cancel, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(send, new LinearLayout.LayoutParams(0,
            LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);
        setContentView(box);
        CrashLog.write("LU about feedback activity shown");
    }
}
