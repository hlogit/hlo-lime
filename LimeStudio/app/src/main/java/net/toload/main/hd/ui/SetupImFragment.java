/*
 *
 *  *
 *  **    Copyright 2015, The LimeIME Open Source Project
 *  **
 *  **    Project Url: http://github.com/lime-ime/limeime/
 *  **                 http://android.toload.net/
 *  **
 *  **    This program is free software: you can redistribute it and/or modify
 *  **    it under the terms of the GNU General Public License as published by
 *  **    the Free Software Foundation, either version 3 of the License, or
 *  **    (at your option) any later version.
 *  *
 *  **    This program is distributed in the hope that it will be useful,
 *  **    but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  **    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  **    GNU General Public License for more details.
 *  *
 *  **    You should have received a copy of the GNU General Public License
 *  **    along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *  *
 *
 */

package net.toload.main.hd.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.provider.DocumentsContract;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.RemoteException;

import androidx.core.app.ActivityCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.core.content.ContextCompat;

import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import net.toload.main.hd.DBServer;
import net.toload.main.hd.Lime;
import info.plateaukao.sweetlime.R;
import net.toload.main.hd.data.Im;
import net.toload.main.hd.global.LIMEPreferenceManager;
import net.toload.main.hd.global.LIMEUtilities;
import net.toload.main.hd.limedb.LimeDB;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;

import static android.app.Activity.RESULT_OK;
import static android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION;

/**
 * Fragment used for managing interactions for and presentation of a navigation drawer.
 * See the <a href="https://developer.android.com/design/patterns/navigation-drawer.html#Interaction">
 * design guidelines</a> for a complete explanation of the behaviors implemented here.
 */

/**
 * A placeholder fragment containing a simple rootView.
 */
public class SetupImFragment extends Fragment {

    // IM Log Tag
    private final String TAG = "SetupImFragment";

    // Debug Flag
    private final boolean DEBUG = false;

    // Basic
    private SetupImHandler handler;
    private Thread backupthread;
    private Thread restorethread;

    private ProgressDialog progress;

    //Activate LIME IM
    Button btnSetupImSystemSettings;
    Button btnSetupImSystemIMPicker;

    // Custom Import
    Button btnSetupImImportStandard;

    // Default IME
    Button btnSetupImPhonetic;

    // Backup Restore
    Button btnSetupImBackupLocal;
    Button btnSetupImRestoreLocal;

    private View rootView;
    private LimeDB datasource;
    private DBServer DBSrv = null;
    private Activity activity;
    private LIMEPreferenceManager mLIMEPref;

    List<Im> imlist;

    TextView txtVersion;
    TextView txtBackupPath;

    // Vpon
    //private RelativeLayout adBannerLayout;
    // private VpadnBanner vpadnBanner = null;


    @Override
    public void onPause() {
        super.onPause();

        // Update IM pick up list items
        if (imlist != null && imlist.size() > 0) {
            mLIMEPref.syncIMActivatedState(imlist);
        }

    }

    /**
     * The fragment argument representing the section number for this
     * fragment.
     */
    private static final String ARG_SECTION_NUMBER = "section_number";

    /**
     * Returns a new instance of this fragment for the given section
     * number.
     */
    public static SetupImFragment newInstance(int sectionNumber) {
        SetupImFragment frg = new SetupImFragment();
        Bundle args = new Bundle();
        args.putInt(ARG_SECTION_NUMBER, sectionNumber);
        frg.setArguments(args);
        return frg;
    }

    @Override
    public void onResume() {
        super.onResume();
        initialbutton();
        updateBackupPathText();
        refreshLuHome();
    }

    public void showProgress(boolean spinnerStyle, String message) {


        if (progress.isShowing()) progress.dismiss();

        progress = new ProgressDialog(activity);
        progress.setCancelable(false);
        progress.setProgressStyle(spinnerStyle ? ProgressDialog.STYLE_SPINNER : ProgressDialog.STYLE_HORIZONTAL);
        if (message != null) progress.setMessage(message);
        if (!spinnerStyle) progress.setProgress(0);

        progress.show();

    }

    public void cancelProgress() {
        if (progress.isShowing()) {
            progress.dismiss();
            handler.initialImButtons();
        }
    }

    public void setProgressIndeterminate(boolean flag) {
        progress.setIndeterminate(flag);
    }

    public void updateProgress(int value) {
        progress.setProgress(value);
    }

    public void updateProgress(String value) {
        if (progress != null) {
            progress.setMessage(value);
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container,
                             Bundle savedInstanceState) {

        datasource = new LimeDB(this.getActivity());

        handler = new SetupImHandler(this);

        activity = getActivity();

        progress = new ProgressDialog(activity);
        progress.setMax(100);
        progress.setCancelable(false);

        DBSrv = new DBServer(activity);
        mLIMEPref = new LIMEPreferenceManager(activity);

        rootView = inflater.inflate(R.layout.fragment_setup_im, container, false);

        // Lu V25.9: outer-layer custom-string editors.
        Button btnLuBottomRow = (Button) rootView.findViewById(R.id.btnLuBottomRow);
        if (btnLuBottomRow != null) {
            btnLuBottomRow.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    net.toload.main.hd.limesettings.LuCustomEditors
                            .showBottomRowEditor(getActivity(), () -> refreshLuHome());
                }
            });
        }
        Button btnLuRelated = (Button) rootView.findViewById(R.id.btnLuRelated);
        if (btnLuRelated != null) {
            btnLuRelated.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    net.toload.main.hd.limesettings.LuCustomEditors
                            .showRelatedEditor(getActivity(), () -> refreshLuHome());
                }
            });
        }

        Button btnLuExtraSide = (Button) rootView.findViewById(R.id.btnLuExtraSide);
        if (btnLuExtraSide != null) {
            btnLuExtraSide.setOnClickListener(v -> {
                android.content.SharedPreferences sp = android.preference.PreferenceManager
                        .getDefaultSharedPreferences(getActivity());
                String cur = sp.getString("lu_extra_side", "right");
                sp.edit().putString("lu_extra_side", "left".equals(cur) ? "right" : "left").apply();
                refreshLuHome();
            });
        }
        Button btnLuVibrate = (Button) rootView.findViewById(R.id.btnLuVibrate);
        if (btnLuVibrate != null) {
            btnLuVibrate.setOnClickListener(v -> {
                android.content.SharedPreferences sp = android.preference.PreferenceManager
                        .getDefaultSharedPreferences(getActivity());
                sp.edit().putBoolean("lu_vibrate", !sp.getBoolean("lu_vibrate", false)).apply();
                refreshLuHome();
            });
        }
        // Lu V25.11.24: home 關於/回饋, same dialog as extra area.
        Button btnLuAboutFeedback = (Button) rootView.findViewById(R.id.btnLuAboutFeedback);
        if (btnLuAboutFeedback != null)
            btnLuAboutFeedback.setOnClickListener(v -> showLuAboutFeedbackHome());
        refreshLuHome();

        btnSetupImSystemSettings = (Button) rootView.findViewById(R.id.btnSetupImSystemSetting);
        btnSetupImSystemIMPicker = (Button) rootView.findViewById(R.id.btnSetupImSystemIMPicker);
        btnSetupImImportStandard = (Button) rootView.findViewById(R.id.btnSetupImImportStandard);
        btnSetupImPhonetic = (Button) rootView.findViewById(R.id.btnSetupImPhonetic);

        // Backup and Restore Setting
        btnSetupImBackupLocal = (Button) rootView.findViewById(R.id.btnSetupImBackupLocal);
        btnSetupImRestoreLocal = (Button) rootView.findViewById(R.id.btnSetupImRestoreLocal);

        btnSetupImBackupLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAlertDialog(Lime.BACKUP, Lime.LOCAL, getResources().getString(R.string.l3_initial_backup_confirm));
            }
        });

        btnSetupImRestoreLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAlertDialog(Lime.RESTORE, Lime.LOCAL, getResources().getString(R.string.l3_initial_restore_confirm));
            }
        });

        // Lu V25.7: the path line (incl. file name, wraps if long)
        // is display only; below it two buttons -- change the
        // backup folder, and copy the latest backup file name.
        txtBackupPath = (TextView) rootView.findViewById(R.id.txtBackupPath);
        Button btnChangeBackupPath =
                (Button) rootView.findViewById(R.id.btnChangeBackupPath);
        if (btnChangeBackupPath != null) {
            btnChangeBackupPath.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    launchBackupFilePicker();
                }
            });
        }
        Button btnCopyBackupFileName =
                (Button) rootView.findViewById(R.id.btnCopyBackupFileName);
        if (btnCopyBackupFileName != null) {
            btnCopyBackupFileName.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    copyBackupFileName();
                }
            });
        }
        updateBackupPathText();

        PackageInfo pInfo;
        try {
            pInfo = getActivity().getPackageManager().getPackageInfo(getActivity().getPackageName(), 0);
            String versionstr = pInfo.versionName + "-" + pInfo.versionCode; // Lu V25.8: HLO_LIME V25.8-258, no leading v
            txtVersion = (TextView) rootView.findViewById(R.id.txtVersion);
            txtVersion.setText(versionstr);
        } catch (PackageManager.NameNotFoundException e) {
            e.printStackTrace();
        }

        return rootView;
    }


    // Lu V25.11.24: about top, large feedback textarea, Google Form placeholder.
    static final String LU_FEEDBACK_FORM_URL_HOME = ""; // TODO Lu Google Form
    private void showLuAboutFeedbackHome() {
        android.widget.LinearLayout box = new android.widget.LinearLayout(getActivity());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int)(16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        TextView about = new TextView(getActivity());
        about.setText("HLO\u7248\u840a\u59c6\u8f38\u5165\u6cd5 HLO V25.11.32\n"
            + "\u4f5c\u8005\uff1aHLO\n"
            + "\u4e0a\u6e38\uff1aSweet LIME (plateaukao/sweetlime)\n"
            + "\u6388\u6b0a\uff1aGPL\n"
            + "Threads\uff1a@neil.lo");
        box.addView(about);
        final android.widget.EditText input = new android.widget.EditText(getActivity());
        input.setHint("\u6539\u9032\u5efa\u8b70");
        input.setMinLines(5);
        box.addView(input);
        // Lu V25.11.28: persistent in-dialog reminder, not toast-only.
        final TextView reminder = new TextView(getActivity());
        reminder.setVisibility(android.view.View.GONE);
        reminder.setPadding(0, pad / 2, 0, 0);
        box.addView(reminder);
        final AlertDialog dialog = new AlertDialog.Builder(getActivity())
            .setTitle("\u95dc\u65bc / \u63d0\u610f\u898b\u4ea4\u6d41")
            .setView(box)
            .setPositiveButton("\u9001\u51fa\u610f\u898b", null)
            .setNegativeButton("\u53d6\u6d88", null)
            .create();
        dialog.setOnShowListener(dlg -> dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener(v -> {
                // Lu V25.11.27: copy feedback + Threads reminder, no auto-jump.
                String text = input.getText().toString();
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    getActivity().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("HLO feedback", text));
                net.toload.main.hd.CrashLog.write(
                    "LU feedback copied to clipboard len=" + text.length());
                String note = "\u5df2\u9001\u51fa\u7d66\u4f5c\u8005\uff08Google\u8868\u55ae\uff09\uff0c\u5df2\u8907\u88fd\u5230\u526a\u8cbc\u7c3f\u3002"
                    + "\u60f3\u5728 Threads \u4ea4\u6d41\uff0c\u53ef\u4ee5\u627e @neil.lo\uff0c"
                    + "\u628a\u525b\u525b\u8907\u88fd\u7684\u6587\u5b57\u8cbc\u4e0a\u53bb\u3002";
                if (LU_FEEDBACK_FORM_URL_HOME.isEmpty()) {
                    note += "\n(\u610f\u898b\u8868\u55ae\u5c1a\u672a\u8a2d\u5b9a)";
                } else {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(LU_FEEDBACK_FORM_URL_HOME)));
                }
                reminder.setText(note);
                reminder.setVisibility(android.view.View.VISIBLE);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setText("\u95dc\u9589");
                net.toload.main.hd.CrashLog.write("LU feedback threads reminder shown neil.lo");
                net.toload.main.hd.CrashLog.write("LU feedback reminder persistent in dialog");
            }));
        dialog.show();
        net.toload.main.hd.CrashLog.write("LU about feedback home dialog shown");
    }
    // Lu V25.11: side toggle label + long-press table with live values.
    public void refreshLuHome() {
        if (rootView == null || getActivity() == null) return;
        android.content.SharedPreferences sp = android.preference.PreferenceManager
                .getDefaultSharedPreferences(getActivity());
        Button side = (Button) rootView.findViewById(R.id.btnLuExtraSide);
        if (side != null)
            side.setText("left".equals(sp.getString("lu_extra_side","right"))
                    ? "目前：附加按鍵靠左（點按切換靠右）"
                    : "目前：附加按鍵靠右（點按切換靠左）");
        Button vib = (Button) rootView.findViewById(R.id.btnLuVibrate);
        if (vib != null)
            vib.setText(sp.getBoolean("lu_vibrate", false)
                    ? "震動：開（點按切換開／關）" : "震動：關（點按切換開／關）");
        android.widget.LinearLayout table = (android.widget.LinearLayout) rootView.findViewById(R.id.luLongPressTable);
        if (table == null) return;
        table.removeAllViews();
        String[][] fixed = {{"t","現在時間 YYYYMMDDHHMM（上滑 YYYYMMDD／下滑 HHMM）"},
                {"u","@"},{"j","()，游標在中間"},{"l",")"},{"p","-"},{"o","_"}};
        for (String[] row : fixed) addLuTableRow(table, row[0], row[1]);
        for (String letter : new String[]{"z","x","c","v","b","n","m"}) {
            String v = sp.getString("lu_bottom_" + letter, "");
            addLuTableRow(table, letter, (v == null || v.trim().isEmpty()) ? "可自定義" : v.trim());
        }
        TextView note = new TextView(getActivity());
        note.setText("z x c v b n m 在上方「底排長按自訂」設定，有填的鍵會顯示小點。候選列剪貼簿旁依序 Resend、Undo；附加區 Redo（下滑也可 Undo）。");
        note.setPadding(0, 12, 0, 0);
        table.addView(note);
    }
    private void addLuTableRow(android.widget.LinearLayout table, String key, String value) {
        android.widget.LinearLayout row = new android.widget.LinearLayout(getActivity());
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        TextView k = new TextView(getActivity()); k.setText(key); k.setTextSize(16);
        k.setLayoutParams(new android.widget.LinearLayout.LayoutParams(90, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView v = new TextView(getActivity()); v.setText(value); v.setTextSize(16);
        row.addView(k); row.addView(v);
        table.addView(row);
    }

    public void initialbutton() {

        HashMap<String, String> check = new HashMap<>();

        // Load Menu Item
        //if(!mLIMEPref.getDatabaseOnHold()){
        if (!DBSrv.isDatabseOnHold()) {
            try {
                //datasource.open();
                imlist = datasource.getIm(null, Lime.IM_TYPE_NAME);
                for (int i = 0; i < imlist.size(); i++) {
                    check.put(imlist.get(i).getCode(), imlist.get(i).getDesc());
                }

                // Update IM pick up list items
                mLIMEPref.syncIMActivatedState(imlist);

                Context ctx = getActivity().getApplicationContext();
                if (LIMEUtilities.isLIMEEnabled(getActivity().getApplicationContext())) {  //LIME is activated in system
                    btnSetupImSystemSettings.setVisibility(View.GONE);
                    rootView.findViewById(R.id.setup_im_system_settings_description).setVisibility(View.GONE);
                    rootView.findViewById(R.id.SetupImList).setVisibility(View.VISIBLE);
                    if (LIMEUtilities.isLIMEActive(getActivity().getApplicationContext())) {  //LIME is activated, also the active Keyboard, and write storage permission is grated
                        btnSetupImSystemIMPicker.setVisibility(View.GONE);
                        rootView.findViewById(R.id.Setup_Wizard).setVisibility(View.GONE);
                        btnSetupImBackupLocal.setEnabled(true);
                        btnSetupImRestoreLocal.setEnabled(true);
                        btnSetupImImportStandard.setEnabled(true);
                    } else  //LIME is activated, but not active keyboard
                    {
                        if (LIMEUtilities.isLIMEActive(getActivity().getApplicationContext())) {
                            btnSetupImSystemIMPicker.setVisibility(View.GONE);
                            rootView.findViewById(R.id.setup_im_system_impicker_description).setVisibility(View.GONE);
                        } else {
                            btnSetupImSystemIMPicker.setVisibility(View.VISIBLE);
                            rootView.findViewById(R.id.setup_im_system_impicker_description).setVisibility(View.VISIBLE);
                        }

                        btnSetupImBackupLocal.setEnabled(true);
                        btnSetupImRestoreLocal.setEnabled(true);
                        btnSetupImImportStandard.setEnabled(true);
                    }
                } else {
                    btnSetupImSystemSettings.setVisibility(View.VISIBLE);
                    rootView.findViewById(R.id.setup_im_system_settings_description).setVisibility(View.VISIBLE);
                    btnSetupImSystemIMPicker.setVisibility(View.GONE);
                    rootView.findViewById(R.id.setup_im_system_impicker_description).setVisibility(View.GONE);
                    rootView.findViewById(R.id.SetupImList).setVisibility(View.GONE);
                }

                btnSetupImSystemSettings.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        LIMEUtilities.showInputMethodSettingsPage(getActivity().getApplicationContext());
                    }
                });

                btnSetupImSystemIMPicker.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        LIMEUtilities.showInputMethodPicker(getActivity().getApplicationContext());
                        rootView.invalidate();
                    }
                });

                if (check.get(Lime.DB_TABLE_CUSTOM) != null) {
                    btnSetupImImportStandard.setAlpha(Lime.HALF_ALPHA_VALUE);
                    btnSetupImImportStandard.setText(check.get(Lime.DB_TABLE_CUSTOM));
                    btnSetupImImportStandard.setTypeface(null, Typeface.ITALIC);
                } else {
                    btnSetupImImportStandard.setAlpha(Lime.NORMAL_ALPHA_VALUE);
                    btnSetupImImportStandard.setTypeface(null, Typeface.BOLD);
                }


                btnSetupImImportStandard.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        FragmentTransaction ft = getFragmentManager().beginTransaction();
                        SetupImLoadDialog dialog = SetupImLoadDialog.newInstance(Lime.DB_TABLE_CUSTOM, handler);
                        dialog.show(ft, "loadimdialog");
                    }
                });

                if (check.get(Lime.DB_TABLE_PHONETIC) != null) {
                    btnSetupImPhonetic.setAlpha(Lime.HALF_ALPHA_VALUE);
                    btnSetupImPhonetic.setTypeface(null, Typeface.ITALIC);
                } else {
                    btnSetupImPhonetic.setAlpha(Lime.NORMAL_ALPHA_VALUE);
                    btnSetupImPhonetic.setTypeface(null, Typeface.BOLD);
                }

                btnSetupImPhonetic.setOnClickListener(v -> luEnableBundledPhonetic());


            } catch (Exception e) {
                e.printStackTrace();
            }
        }

    }


    // Lu V25.11.31: bundled zhuyin (Unicode Unihan kMandarin), one-tap enable,
    // no dead-download/cloud download. Extra keys/candidate row unchanged:
    // phonetic keyboard layout lime_phonetic already in keyboard table.
    private void luEnableBundledPhonetic() {
        new Thread(() -> {
            int n = 0;
            try {
                if (datasource.countMapping(Lime.DB_TABLE_PHONETIC) == 0) {
                    java.io.BufferedReader br = new java.io.BufferedReader(
                        new java.io.InputStreamReader(getResources()
                            .openRawResource(R.raw.phonetic_uni), "UTF-8"));
                    String line; StringBuilder sql = new StringBuilder();
                    datasource.execSQL("BEGIN TRANSACTION");
                    while ((line = br.readLine()) != null) {
                        if (line.startsWith("#") || line.trim().isEmpty()) continue;
                        String[] f = line.split("\t");
                        if (f.length < 3) continue;
                        String code = f[0], word = f[1].replace("'", "''");
                        String noTone = code.replaceAll("[ 3467]", "");
                        sql.append("INSERT INTO phonetic(code,code3r,word,score,basescore) VALUES('")
                           .append(code).append("','").append(noTone).append("','")
                           .append(word).append("',").append(f[2]).append(",").append(f[2]).append(");");
                        if (++n % 500 == 0) { datasource.execSQL(sql.toString()); sql.setLength(0); }
                    }
                    if (sql.length() > 0) datasource.execSQL(sql.toString());
                    datasource.execSQL("COMMIT");
                    br.close();
                }
                datasource.setIMKeyboard(Lime.DB_TABLE_PHONETIC, "注音輸入法鍵盤", "phonetic");
                net.toload.main.hd.CrashLog.write("LU phonetic bundled enabled rows=" + n
                    + " total=" + datasource.countMapping(Lime.DB_TABLE_PHONETIC));
                if (getActivity() != null) getActivity().runOnUiThread(() -> {
                    android.widget.Toast.makeText(getActivity(),
                        "注音已啟用（內建字根表）", android.widget.Toast.LENGTH_LONG).show();
                    initialbutton();
                });
            } catch (Exception e) {
                try { datasource.execSQL("ROLLBACK"); } catch (Exception ignored) {}
                net.toload.main.hd.CrashLog.write("LU phonetic bundled exception " + e);
            }
        }).start();
    }

    public void showAlertDialog(final String action, final String type, String message) {

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setMessage(message);
        builder.setCancelable(false);
        builder.setPositiveButton(getResources().getString(R.string.dialog_confirm),
                new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int id) {
                        if (action != null) {
                            if (action.equalsIgnoreCase(Lime.BACKUP)) {
                                if (type.equalsIgnoreCase(Lime.LOCAL)) {
                                    backupLocalDrive();
                                }
                            } else if (action.equalsIgnoreCase(Lime.RESTORE)) {
                                if (type.equalsIgnoreCase(Lime.LOCAL)) {
                                    restoreLocalDrive();
                                }
                            }
                        }
                    }
                });
        builder.setNegativeButton(getResources().getString(R.string.dialog_cancel),
                new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int id) {
                    }
                });

        AlertDialog alert = builder.create();
        alert.show();
    }

    @Override
    public void onAttach(Context context) {
        super.onAttach(context);
    }


    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (resultCode != RESULT_OK) {
            return;
        }

        if (requestCode == RESTORE_FILE_REQUEST_CODE) {
            Uri uri = data.getData();
            Log.i(TAG, "Uri: " + uri.toString());
            restorethread = new Thread(new SetupImRestoreRunnable(this, handler, getFilePathFromUri(uri)));
            restorethread.start();
        } else if (requestCode == BACKUP_FILE_REQUEST_CODE) {
            Uri treeUri = data.getData();
            if (data != null && treeUri != null) {
                rememberBackupFolder(treeUri, data.getFlags());
                backupthread = new Thread(new SetupImBackupRunnable(this, handler, treeUri));
                backupthread.start();
            }
        }

    }

    public String getFilePathFromUri(Uri uri) {
        String fileName = Lime.DATABASE_BACKUP_NAME;
        File file = new File(getContext().getDir("filesdir", Context.MODE_PRIVATE).toString() + "/" + fileName);
        try (OutputStream outputStream = new FileOutputStream(file);
             InputStream inputStream = getContext().getContentResolver().openInputStream(uri)) {
            file.createNewFile();
            copyFile(inputStream, outputStream); //Simply reads input to output stream
            outputStream.flush();
        } catch (Exception exception) {
            // TODO
        }

        return file.getAbsolutePath();
    }

    private static void copyFile(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[1024];
        int len;
        while ((len = in.read(buf)) > 0) {
            out.write(buf, 0, len);
        }
    }

    private String getFilePath(Uri uri) {
        String filePath;
        if (uri != null && "content".equals(uri.getScheme())) {
            Cursor cursor = this.getContext().getContentResolver().query(uri, new String[]{android.provider.MediaStore.Images.ImageColumns.DATA}, null, null, null);
            cursor.moveToFirst();
            filePath = cursor.getString(0);
            cursor.close();
        } else {
            filePath = uri.getPath();
        }
        return filePath;
    }


    // ---- Lu V25.5: remembered local-backup folder ----
    // Stored in a separate prefs file ("lu_backup") so it is NOT
    // carried inside the backup zip to a new phone (path would be wrong
    // there). The folder permission is persisted, so later backups
    // do not need to ask again.
    private SharedPreferences backupPrefs() {
        return getActivity().getSharedPreferences("lu_backup", Context.MODE_PRIVATE);
    }

    private Uri savedBackupFolderUri() {
        try {
            String v = backupPrefs().getString("backup_tree_uri", null);
            return v == null ? null : Uri.parse(v);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean hasPersistedWritePermission(Uri uri) {
        try {
            for (UriPermission p : getActivity().getContentResolver()
                    .getPersistedUriPermissions()) {
                if (p.getUri().equals(uri) && p.isWritePermission()) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private void rememberBackupFolder(Uri treeUri, int intentFlags) {
        try {
            int take = intentFlags & (Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if (take != 0) {
                getActivity().getContentResolver()
                        .takePersistableUriPermission(treeUri, take);
            }
        } catch (Exception ignored) {
        }
        backupPrefs().edit()
                .putString("backup_tree_uri", treeUri.toString())
                .putString("backup_display_path", displayPathFromTreeUri(treeUri))
                .commit();
        updateBackupPathText();
    }

    // Turn a SAF tree Uri into a human path, e.g.
    // primary:Download -> /storage/emulated/0/Download
    static String displayPathFromTreeUri(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            if (docId != null) {
                String[] split = docId.split(":", 2);
                String volume = split[0];
                String rel = split.length > 1 ? split[1] : "";
                String root = "primary".equals(volume)
                        ? "/storage/emulated/0" : "/storage/" + volume;
                return rel == null || rel.isEmpty() ? root : root + "/" + rel;
            }
        } catch (Exception ignored) {
        }
        return Uri.decode(treeUri.toString());
    }

    // Lu V25.7: copy the most recent backup file name (name only,
    // not the whole path -- the path line above already shows it).
    private void copyBackupFileName() {
        String name = backupPrefs().getString("last_backup_file_name", null);
        if (name == null || name.isEmpty()) {
            Toast.makeText(getActivity(),
                    "還沒有備份檔，先按「本地備份」備份一次",
                    Toast.LENGTH_LONG).show();
            return;
        }
        try {
            ClipboardManager cm = (ClipboardManager) getActivity()
                    .getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("HLO_LIME backup file name", name));
            Toast.makeText(getActivity(), "已複製檔名：" + name,
                    Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(getActivity(), name, Toast.LENGTH_LONG).show();
        }
    }

    public void refreshBackupPathTextOnUi() {
        try {
            if (getActivity() != null) {
                getActivity().runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        updateBackupPathText();
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }

    public void updateBackupPathText() {
        if (txtBackupPath == null || getActivity() == null) return;
        String path = backupPrefs().getString("backup_display_path", null);
        if (path == null || path.isEmpty()) {
            txtBackupPath.setText("本地備份位置：尚未選擇"
                    + "（第一次按「本地備份」時選資料夾，之後就固定備份到那裡）");
        } else {
            String name = backupPrefs().getString("last_backup_file_name", null);
            if (name == null || name.isEmpty()) {
                txtBackupPath.setText("本地備份位置：" + path
                        + "/HLO_LIME_YYMMDDHHMM_backup.zip"
                        + "（每次備份產生一個新檔、不覆蓋舊的）");
            } else {
                // Full path incl. file name; wraps to the next line
                // by itself when too long.
                txtBackupPath.setText("本地備份位置：" + path + "/" + name
                        + "（最近一次備份）");
            }
        }
    }

    public void backupLocalDrive() {
        initialThreadTask(Lime.BACKUP, Lime.LOCAL);
    }

    public void restoreLocalDrive() {
        initialThreadTask(Lime.RESTORE, Lime.LOCAL);
    }

    public void initialThreadTask(String action, String type) {
        // Default Setting
        mLIMEPref.setParameter("dbtarget", Lime.DEVICE);

        if (action.equals(Lime.BACKUP)) {
            if (backupthread != null && backupthread.isAlive()) {
                handler.removeCallbacks(backupthread);
            }
            // Lu V25.5: first backup asks for a folder and remembers
            // it; later backups go straight to that same folder
            // (shown in txtBackupPath; 修改備份路徑 button changes it).
            Uri saved = savedBackupFolderUri();
            if (saved != null && hasPersistedWritePermission(saved)) {
                backupthread = new Thread(new SetupImBackupRunnable(this, handler, saved));
                backupthread.start();
            } else {
                launchBackupFilePicker();
            }
        } else if (action.equals(Lime.RESTORE)) {
            if (restorethread != null && restorethread.isAlive()) {
                handler.removeCallbacks(restorethread);
            }
            launchRestoreFilePicker();
        }
    }

    final static int BACKUP_FILE_REQUEST_CODE = 10421;

    private void launchBackupFilePicker() {
        // ACTION_OPEN_DOCUMENT_TREE is a folder picker: it accepts no MIME type
        // and no CATEGORY_OPENABLE; adding either makes resolution fail.
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent, BACKUP_FILE_REQUEST_CODE);
    }

    final static private int RESTORE_FILE_REQUEST_CODE = 421;
    private static final int REQUEST_CODE_STORAGE_PERMISSION = 1;
    private static final int REQUEST_CODE_CLIPBOARD_PERMISSION = 2;

    private void askForStoragePermission() {

        if (ContextCompat.checkSelfPermission(getContext(), ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                != PackageManager.PERMISSION_GRANTED) {
            // Permission is not granted, request it
            ActivityCompat.requestPermissions((Activity) getContext(),
                    new String[]{ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION},
                    REQUEST_CODE_STORAGE_PERMISSION);
        } else {
        }
    }

    private void launchRestoreFilePicker() {
        askForStoragePermission();
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");

        startActivityForResult(intent, RESTORE_FILE_REQUEST_CODE);
    }

    public void showToastMessage(String msg, int length) {
        Toast toast = Toast.makeText(activity, msg, length);
        toast.show();
    }

    public void updateCustomButton() {
        btnSetupImImportStandard.setText(getResources().getString(R.string.setup_im_load_standard));
    }

    public void resetImTable(String imtable, boolean backuplearning) {
        try {
            if (backuplearning) {
                datasource.backupUserRecords(imtable);
            }
            DBSrv.resetMapping(imtable);
        } catch (RemoteException e) {
            e.printStackTrace();
        }
    }

    public void finishProgress(final String imtype) {
        cancelProgress();
    }
}