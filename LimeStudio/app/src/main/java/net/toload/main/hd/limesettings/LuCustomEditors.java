package net.toload.main.hd.limesettings;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Lu V25.9: editors for Lu's two custom-string features, shared by the
 * app home screen (outer layer, first screen) and the gear settings
 * (first category) so neither is buried inside a sub-category.
 *
 * Bottom row: keys z x c v b n m each get one input box; long-pressing
 * the key commits the saved string directly (e.g. an e-mail address on
 * m). Stored in default SharedPreferences as lu_bottom_<letter>, so the
 * slim backup (shared_prefs.bak) carries them to a new phone. A key
 * with a saved string shows a small dot on the keyboard.
 *
 * Related strings: same storage/format as before (lu_related_chains,
 * one "start=rest" group per line); only the entry point moved out.
 */
public final class LuCustomEditors {

    public static final String[] BOTTOM_KEYS = {"z", "x", "c", "v", "b", "n", "m"};

    private LuCustomEditors() {}

    public static String bottomPrefKey(String letter) {
        return "lu_bottom_" + letter;
    }

    public static String bottomValue(Context ctx, String letter) {
        String v = PreferenceManager.getDefaultSharedPreferences(ctx)
                .getString(bottomPrefKey(letter), "");
        return v == null ? "" : v;
    }

    /** Bottom-row long-press custom strings: one box per key z..m. */
    public static void showBottomRowEditor(final Activity activity) { showBottomRowEditor(activity, null); }
    public static void showBottomRowEditor(final Activity activity, final Runnable onSaved) {
        final Context ctx = activity.getApplicationContext();
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(ctx);
        help.setText("底排 z x c v b n m 每鍵一框：框裡填的整串，長按該鍵就直接輸出"
                + "（例如 m 填信箱，長按 m 就上信箱）。有填的鍵，鍵盤上會顯示小點；"
                + "框清空就取消該鍵長按。");
        outer.addView(help);
        final EditText[] boxes = new EditText[BOTTOM_KEYS.length];
        for (int i = 0; i < BOTTOM_KEYS.length; i++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView label = new TextView(ctx);
            label.setText("長按 " + BOTTOM_KEYS[i] + "：");
            label.setTextSize(18);
            row.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            EditText box = new EditText(ctx);
            box.setHint("長按 " + BOTTOM_KEYS[i] + " 輸出的整串");
            box.setText(bottomValue(ctx, BOTTOM_KEYS[i]));
            box.setSingleLine(true);
            boxes[i] = box;
            row.addView(box, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            outer.addView(row);
        }
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(outer);
        new AlertDialog.Builder(activity)
                .setTitle("底排長按自訂")
                .setView(scroll)
                .setPositiveButton("儲存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        SharedPreferences.Editor ed = PreferenceManager
                                .getDefaultSharedPreferences(ctx).edit();
                        for (int i = 0; i < BOTTOM_KEYS.length; i++) {
                            ed.putString(bottomPrefKey(BOTTOM_KEYS[i]),
                                    boxes[i].getText().toString().trim());
                        }
                        ed.apply();
                        Toast.makeText(ctx, "底排長按已儲存", Toast.LENGTH_SHORT).show();
                        if (onSaved != null) onSaved.run();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private static void addRelatedRow(final Context ctx, final LinearLayout rows,
                                      String start, String rest) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        EditText etStart = new EditText(ctx);
        etStart.setHint("開始字");
        etStart.setText(start);
        etStart.setSingleLine(true);
        row.addView(etStart, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        EditText etRest = new EditText(ctx);
        etRest.setHint("後面整串");
        etRest.setText(rest);
        etRest.setSingleLine(true);
        row.addView(etRest, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f));
        Button del = new Button(ctx);
        del.setText("刪");
        final LinearLayout rowRef = row;
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { rows.removeView(rowRef); }
        });
        row.addView(del, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        rows.addView(row);
    }

    /** Related strings: start/rest two-box rows, multiple groups. */
    public static void showRelatedEditor(final Activity activity) { showRelatedEditor(activity, null); }
    public static void showRelatedEditor(final Activity activity, final Runnable onSaved) {
        final Context ctx = activity.getApplicationContext();
        final LinearLayout rows = new LinearLayout(ctx);
        rows.setOrientation(LinearLayout.VERTICAL);
        String raw = PreferenceManager.getDefaultSharedPreferences(ctx)
                .getString("lu_related_chains", "");
        if (raw != null) {
            for (String line : raw.split("\n")) {
                line = line.trim();
                if (line.isEmpty()) continue;
                int eq = line.indexOf('=');
                if (eq > 0) {
                    addRelatedRow(ctx, rows, line.substring(0, eq).trim(),
                            line.substring(eq + 1).trim());
                } else {
                    String chain = line.replace(" ", "");
                    if (chain.length() >= 2)
                        addRelatedRow(ctx, rows, chain.substring(0, 1), chain.substring(1));
                }
            }
        }
        if (rows.getChildCount() == 0) addRelatedRow(ctx, rows, "", "");
        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        TextView help = new TextView(ctx);
        help.setText("左框開始字，右框後面整串。例：海｜峽兩岸，打「海」後候選列顯示「峽兩岸」，點一下整串上屏。");
        outer.addView(help);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(rows);
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        Button add = new Button(ctx);
        add.setText("＋ 新增一組");
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { addRelatedRow(ctx, rows, "", ""); }
        });
        outer.addView(add);
        new AlertDialog.Builder(activity)
                .setTitle("關聯字")
                .setView(outer)
                .setPositiveButton("儲存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        StringBuilder sb = new StringBuilder();
                        for (int i = 0; i < rows.getChildCount(); i++) {
                            LinearLayout row = (LinearLayout) rows.getChildAt(i);
                            String start = ((EditText) row.getChildAt(0)).getText().toString().trim();
                            String rest = ((EditText) row.getChildAt(1)).getText().toString().trim();
                            if (start.isEmpty() || rest.isEmpty()) continue;
                            if (sb.length() > 0) sb.append("\n");
                            sb.append(start).append("=").append(rest);
                        }
                        PreferenceManager.getDefaultSharedPreferences(ctx).edit()
                                .putString("lu_related_chains", sb.toString()).apply();
                        Toast.makeText(ctx, "關聯字已儲存", Toast.LENGTH_SHORT).show();
                        if (onSaved != null) onSaved.run();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }
}
