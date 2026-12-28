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

package net.toload.main.hd.limesettings;

import android.app.Activity;
import android.app.backup.BackupManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.os.Bundle;
import android.os.RemoteException;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.EditTextPreference;
import android.text.InputType;
import android.widget.EditText;
import android.util.Log;
import android.widget.Toast;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;

import net.toload.main.hd.DBServer;
import info.plateaukao.sweetlime.R;
import net.toload.main.hd.SearchServer;
import net.toload.main.hd.data.KeyboardObj;
import net.toload.main.hd.global.LIMEPreferenceManager;
import net.toload.main.hd.skin.SkinManager;
import net.toload.main.hd.skin.SkinSettings;


public class LIMEPreferenceHC extends Activity {

	private SearchServer SearchSrv = null;

	@Override
	protected void onPause() {
		super.onPause();

		this.SearchSrv.initialCache();
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		this.SearchSrv = new SearchServer(this);

		// Display the fragment as the main content.
		getFragmentManager().beginTransaction().replace(android.R.id.content,
				new PrefsFragment()).commit();

	}

	public static class PrefsFragment extends PreferenceFragment implements OnSharedPreferenceChangeListener{ 
		private final boolean DEBUG = false;
		private final String TAG = "LIMEPreferenceHC";
		private Context ctx = null;
		private DBServer DBSrv = null;
		private LIMEPreferenceManager mLIMEPref = null;
		private static final int REQUEST_IMPORT_CSKIN = 4301;

		@Override
		public void onCreate(Bundle savedInstanceState) {
			super.onCreate(savedInstanceState);

			// Load the preferences from an XML resource
			addPreferencesFromResource(R.xml.preference);

			if (ctx == null) {
				ctx = getActivity().getApplicationContext();
			}
			mLIMEPref = new LIMEPreferenceManager(ctx);
			DBSrv = new DBServer(ctx);

			// Lu V19: related strings edited as start/rest two-box rows.
			Preference luChains = findPreference("lu_related_chains");
			if (luChains != null) {
				luChains.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						showLuRelatedEditor();
						return true;
					}
				});
			}

			Preference importCskin = findPreference("import_cskin");
			if (importCskin != null) {
				importCskin.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
					@Override
					public boolean onPreferenceClick(Preference preference) {
						Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
						intent.setType("*/*");
						intent.addCategory(Intent.CATEGORY_OPENABLE);
						try {
							startActivityForResult(Intent.createChooser(intent,
									getString(R.string.import_cskin_title)), REQUEST_IMPORT_CSKIN);
						} catch (android.content.ActivityNotFoundException e) {
							Log.w(TAG, "No file picker available", e);
						}
						return true;
					}
				});
			}
		}

		// Lu V19: two-box editor (開始字 + 後面整串), multiple groups.
		private void addLuRelatedRow(final LinearLayout rows, String start, String rest) {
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

		private void showLuRelatedEditor() {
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
						addLuRelatedRow(rows, line.substring(0, eq).trim(),
								line.substring(eq + 1).trim());
					} else {
						String chain = line.replace(" ", "");
						if (chain.length() >= 2)
							addLuRelatedRow(rows, chain.substring(0, 1), chain.substring(1));
					}
				}
			}
			if (rows.getChildCount() == 0) addLuRelatedRow(rows, "", "");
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
				@Override public void onClick(View v) { addLuRelatedRow(rows, "", ""); }
			});
			outer.addView(add);
			new AlertDialog.Builder(getActivity())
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
						}
					})
					.setNegativeButton("取消", null)
					.show();
		}

		@Override
		public void onActivityResult(int requestCode, int resultCode, Intent data) {
			if (requestCode == REQUEST_IMPORT_CSKIN) {
				if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
					SkinSettings skin = null;
					try {
						InputStream in = ctx.getContentResolver().openInputStream(data.getData());
						if (in != null) {
							try {
								skin = SkinManager.getInstance().importSkin(ctx, in);
							} finally {
								in.close();
							}
						}
					} catch (Exception e) {
						Log.w(TAG, "cskin import failed", e);
					}
					if (skin != null) {
						// Activate the custom skin theme right away.
						getPreferenceScreen().getSharedPreferences().edit()
								.putString("keyboard_theme",
										Integer.toString(SkinManager.THEME_INDEX_CUSTOM))
								.commit();
						Toast.makeText(ctx, R.string.import_cskin_success, Toast.LENGTH_LONG).show();
					} else {
						Toast.makeText(ctx, R.string.import_cskin_failed, Toast.LENGTH_LONG).show();
					}
				}
				return;
			}
			super.onActivityResult(requestCode, resultCode, data);
		}

		@Override
		public void onResume() {
			super.onResume();

			// Set up a listener whenever a key changes            
			getPreferenceScreen().getSharedPreferences().registerOnSharedPreferenceChangeListener(this);
		}

		@Override
		public void onPause() {
			super.onPause();

			// Unregister the listener whenever a key changes            
			getPreferenceScreen().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(this);
		}

	

		@Override
		public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
			if(DEBUG) 
				Log.i(TAG,"onSharedPreferenceChanged(), key:" + key);

			if(key.equals("phonetic_keyboard_type")){
				String selectedPhoneticKeyboardType = mLIMEPref.getPhoneticKeyboardType();
				try {

					KeyboardObj kobj = DBSrv.getKeyboardObj("phonetic");
					
					if(selectedPhoneticKeyboardType.equals("standard")){
						kobj = 	DBSrv.getKeyboardObj("phonetic");
					}else if(selectedPhoneticKeyboardType.equals("eten")){
						kobj = 	DBSrv.getKeyboardObj("phoneticet41");
					}else if(selectedPhoneticKeyboardType.equals("eten26")){		
						if(mLIMEPref.getParameterBoolean("number_row_in_english", false)){ 
							kobj = 	DBSrv.getKeyboardObj("limenum");
						}else{
							kobj = 	DBSrv.getKeyboardObj("lime");
						}
					}else if(selectedPhoneticKeyboardType.equals("eten26_symbol")){
						kobj = 	DBSrv.getKeyboardObj("et26");
					}else if(selectedPhoneticKeyboardType.equals("hsu")){ //Jeremy '12,7,6 Add HSU english keyboard support
						if(mLIMEPref.getParameterBoolean("number_row_in_english", false)){ 
							kobj = 	DBSrv.getKeyboardObj("limenum");
						}else{
							kobj = 	DBSrv.getKeyboardObj("lime");
						}
					}else if(selectedPhoneticKeyboardType.equals("hsu_symbol")){
						kobj = 	DBSrv.getKeyboardObj("hsu");
					}
					DBSrv.setIMKeyboard("phonetic", kobj.getDescription(), kobj.getCode());
					if(DEBUG) Log.i(TAG, "onSharedPreferenceChanged() PhoneticIMInfo.kyeboard:" +
							DBSrv.getImInfo("phonetic", "keyboard"));	
				} catch (RemoteException e) {
					Log.i(TAG, "onSharedPreferenceChanged(), WriteIMinfo for selected phonetic keyboard failed!!");
					e.printStackTrace();
				}

			}
			BackupManager backupManager = new BackupManager(ctx);
			backupManager.dataChanged();  //Jeremy '12,4,29 call backup manager to backup the changes.


		}
	}
}