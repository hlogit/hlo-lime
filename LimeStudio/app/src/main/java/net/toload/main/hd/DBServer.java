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

package net.toload.main.hd;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.RemoteException;
import androidx.core.content.ContextCompat;
import androidx.documentfile.provider.DocumentFile;

import android.util.Log;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import net.toload.main.hd.data.KeyboardObj;
import net.toload.main.hd.data.Word;
import net.toload.main.hd.global.LIME;
import net.toload.main.hd.global.LIMEPreferenceManager;
import net.toload.main.hd.global.LIMEProgressListener;
import net.toload.main.hd.global.LIMEUtilities;
import net.toload.main.hd.limedb.LimeDB;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.OutputStream;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import info.plateaukao.sweetlime.R;

//Jeremy '12,5,1 renamed from DBServer and change from service to ordinary class.
public class  DBServer {
	private static final boolean DEBUG = false;
	private static final String TAG = "LIME.DBServer";
	//private NotificationManager notificationMgr;

	protected static LimeDB datasource = null;  //static LIMEDB for shared LIMEDB between DBServer instances
	protected static LIMEPreferenceManager mLIMEPref = null;

	private static boolean remoteFileDownloading = false;

	private static String loadingTablename = "";  //Jeremy '12,6,2 change all variable to static for all instances to share these variables
	private static boolean abortDownload = false;


	protected static Context ctx = null;

	public DBServer(Context context) {
		DBServer.ctx = context;
		mLIMEPref = new LIMEPreferenceManager(ctx);
		//loadLimeDB();
		if (datasource == null)
			datasource = new LimeDB(ctx);
	}

	public void loadMapping(String filename, String tablename, LIMEProgressListener progressListener) throws RemoteException {

		File sourcefile = new File(filename);
		loadMapping(sourcefile, tablename, progressListener);
	}

	public void loadMapping(File sourcefile, String tablename, LIMEProgressListener progressListener) throws RemoteException {
		if (DEBUG)
			Log.i(TAG, "loadMapping() on " + loadingTablename);


		loadingTablename = tablename;


		datasource.setFinish(false);
		datasource.setFilename(sourcefile);

		//showNotificationMessage(ctx.getText(R.string.lime_setting_notification_loading) + "");
		datasource.loadFileV2(tablename, progressListener);
		//datasource.close();

		// Reset for SearchSrv
		//mLIMEPref.setResetCacheFlag(true);
		resetCache();
	}

	public void resetMapping(final String tablename) throws RemoteException {

		if (DEBUG)
			Log.i(TAG, "resetMapping() on " + loadingTablename);

		datasource.deleteAll(tablename);

		// Reset cache in SearchSrv
		//mLIMEPref.setResetCacheFlag(true);
		resetCache();
	}
	public static void resetCache(){
		SearchServer.resetCache(true);
	}

	public boolean importBackupRelatedDb(File sourcedb){
		return datasource.importBackupRelatedDb(sourcedb);
	}

	public boolean importBackupDb(File sourcedb, String imtype) {
		return datasource.importBackupDb(sourcedb, imtype);
	}

	public int importMapping(File compressedSourceDB, String imtype) {

		List<Word> results = null;

		//String sourcedbfile = LIME.LIME_SDCARD_FOLDER + imtype;
		List<String> unzipFilePaths = new ArrayList<>();
		try {
			unzipFilePaths = LIMEUtilities.unzip(compressedSourceDB.getAbsolutePath(), ctx.getCacheDir().getAbsolutePath()+"limehd",true);
		} catch (Exception e) {
			e.printStackTrace();
		}
		//decompressFile(compressedSourceDB, LIME.LIME_SDCARD_FOLDER, imtype, true);
		if(unzipFilePaths.size()!=1){
			//TODO: Process exception here.
			return -1;
		}
		else {
			int count = datasource.importDb(unzipFilePaths.get(0), imtype);
			resetCache();
			return count;
		}
	}

	// Lu V24: slim backup - only Boshiamy (custom, incl. learned scores),
	// im/keyboard registration, frequently-used learned related rows
	// (score>=10) and shared prefs (incl. lu_related_chains custom chains).
	// Other IM tables and the big related dictionary are bundled with the
	// app / not used, so they are not carried in the backup file.
	private static File makeSlimDb(File srcDb) throws IOException {
		File slim = new File(LIME.getLimeDataRootFolder(ctx), "lime_slim.db");
		if (slim.exists()) slim.delete();
		InputStream in = new FileInputStream(srcDb);
		OutputStream out = new FileOutputStream(slim);
		copyFile(in, out); in.close(); out.close();
		SQLiteDatabase db = SQLiteDatabase.openDatabase(slim.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
		try {
			java.util.Set<String> keep = new java.util.HashSet<>(java.util.Arrays.asList(
				"custom", "im", "keyboard", "related", "android_metadata", "sqlite_sequence"));
			Cursor c = db.rawQuery("select name from sqlite_master where type='table'", null);
			java.util.List<String> drop = new java.util.ArrayList<>();
			while (c.moveToNext()) { String t = c.getString(0); if (!keep.contains(t)) drop.add(t); }
			c.close();
			for (String t : drop) db.execSQL("DROP TABLE IF EXISTS \"" + t + "\"");
			try { db.execSQL("DELETE FROM related WHERE score < 10"); } catch (Exception e) {}
			db.execSQL("CREATE TABLE IF NOT EXISTS lu_backup_info (version integer)");
			db.execSQL("DELETE FROM lu_backup_info");
			db.execSQL("INSERT INTO lu_backup_info VALUES (24)");
			db.execSQL("VACUUM");
		} finally { db.close(); }
		return slim;
	}

	public static void backupDatabase(Uri uri) throws RemoteException {
		File limedir = ContextCompat.getExternalFilesDirs(ctx, null)[0];
		if (!limedir.exists()) limedir.mkdirs();
		File fileSharedPrefsBackup = new File(LIME.getLimeDataRootFolder(ctx), LIME.SHARED_PREFS_BACKUP_NAME);
		if (fileSharedPrefsBackup.exists()) fileSharedPrefsBackup.delete();
		backupDefaultSharedPreference(fileSharedPrefsBackup);
		datasource.holdDBConnection();
		closeDatabse();
		File slim = null;
		try {
			File srcDb = new File(LIME.getLimeDataRootFolder(ctx) + LIME.DATABASE_RELATIVE_FOLDER, LIME.DATABASE_NAME);
			slim = makeSlimDb(srcDb);
			File zipFile = new File(limedir, LIME.DATABASE_BACKUP_NAME);
			ZipOutputStream zos = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(zipFile)));
			zos.putNextEntry(new ZipEntry("databases/" + LIME.DATABASE_NAME));
			InputStream in = new FileInputStream(slim); copyFile(in, zos); in.close(); zos.closeEntry();
			if (fileSharedPrefsBackup.exists()) {
				zos.putNextEntry(new ZipEntry(LIME.SHARED_PREFS_BACKUP_NAME));
				in = new FileInputStream(fileSharedPrefsBackup); copyFile(in, zos); in.close(); zos.closeEntry();
			}
			zos.close();
			DocumentFile pickedDir = DocumentFile.fromTreeUri(ctx, uri);
			// Lu V25.10: every local backup is a new timestamped file,
			// HLO_LIME_YYMMDDHHMM_backup.zip (two-digit year, e.g.
			// HLO_LIME_2612301726_backup.zip), so it is not confused
			// with the original Sweet LIME backup.zip and old backups
			// are kept (each is only ~0.7MB). Restore picks any file
			// and reads the zip contents, so the old
			// HLO_LIME_YYYYMMDDHHMM_backup.zip names still restore.
			String backupName = "HLO_LIME_"
					+ new java.text.SimpleDateFormat("yyMMddHHmm",
							java.util.Locale.US).format(new java.util.Date())
					+ "_backup.zip";
			DocumentFile backupFile = pickedDir.createFile("application/zip", backupName);
			try {
				ctx.getSharedPreferences("lu_backup", Context.MODE_PRIVATE).edit()
						.putString("last_backup_file_name",
								backupFile.getName() != null ? backupFile.getName() : backupName)
						.commit();
			} catch (Exception ignored) {
			}
			FileInputStream fis = new FileInputStream(zipFile);
			OutputStream fos = ctx.getContentResolver().openOutputStream(backupFile.getUri(), "wt");
			CrashLog.write("BACKUP uri=" + backupFile.getUri()
					+ " name=" + backupFile.getName());
			copyFile(fis, fos); fis.close(); if (fos != null) fos.close();
			zipFile.delete();
		} catch (Exception e) {
			e.printStackTrace();
			showNotificationMessage(ctx.getText(R.string.l3_initial_backup_error) + "");
		} finally {
			showNotificationMessage(ctx.getText(R.string.l3_initial_backup_end) + "");
			if (slim != null && slim.exists()) slim.delete();
		}
		datasource.unHoldDBConnection();
		datasource.openDBConnection(true);
		if (fileSharedPrefsBackup.exists()) fileSharedPrefsBackup.delete();
	}

	private static void copyFile(InputStream in, OutputStream out) throws IOException {
		byte[] buf = new byte[1024];
		int len;
		while ((len = in.read(buf)) > 0) {
			out.write(buf, 0, len);
		}
	}


	public static void restoreDatabase(String srcFilePath) throws RemoteException {
		File check = new File(srcFilePath);
		if (!check.exists()) {
			showNotificationMessage(ctx.getText(R.string.error_restore_not_found) + "");
			return;
		}
		// Unzip to a temp folder first so a slim V24 backup can be merged
		// into the existing (bundled) database instead of replacing it and
		// wiping the built-in related dictionary. Old full backups keep
		// the original replace behaviour.
		File tmpDir = new File(ctx.getCacheDir(), "lu_restore");
		deleteRec(tmpDir); tmpDir.mkdirs();
		boolean slim = false;
		try {
			LIMEUtilities.unzip(srcFilePath, tmpDir.getAbsolutePath(), true);
			File slimDb = new File(tmpDir, "databases/" + LIME.DATABASE_NAME);
			if (slimDb.exists()) {
				SQLiteDatabase probe = SQLiteDatabase.openDatabase(slimDb.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
				Cursor c = probe.rawQuery("select name from sqlite_master where type='table' and name='lu_backup_info'", null);
				slim = c.moveToFirst(); c.close(); probe.close();
			}
		} catch (Exception e) { e.printStackTrace(); }
		if (slim) {
			try {
				datasource.openDBConnection(true);
				File curDb = new File(LIME.getLimeDataRootFolder(ctx) + LIME.DATABASE_RELATIVE_FOLDER, LIME.DATABASE_NAME);
				SQLiteDatabase db = SQLiteDatabase.openDatabase(curDb.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
				try {
					db.execSQL("ATTACH DATABASE '" + new File(tmpDir, "databases/" + LIME.DATABASE_NAME).getAbsolutePath().replace("'", "''") + "' AS bak");
					db.beginTransaction();
					for (String t : new String[]{"custom", "im", "keyboard"}) {
						try {
							db.execSQL("DELETE FROM \"" + t + "\"");
							db.execSQL("INSERT INTO \"" + t + "\" SELECT * FROM bak.\"" + t + "\"");
						} catch (Exception e) { e.printStackTrace(); }
					}
					// learned related: insert new, raise score of existing
					try {
						db.execSQL("INSERT INTO related (pword,cword,score,basescore) SELECT pword,cword,score,basescore FROM bak.related WHERE NOT EXISTS (SELECT 1 FROM related r WHERE r.pword=bak.related.pword AND r.cword=bak.related.cword)");
						db.execSQL("UPDATE related SET score=MAX(score,(SELECT score FROM bak.related b WHERE b.pword=related.pword AND b.cword=related.cword)) WHERE EXISTS (SELECT 1 FROM bak.related b WHERE b.pword=related.pword AND b.cword=related.cword)");
					} catch (Exception e) { e.printStackTrace(); }
					db.setTransactionSuccessful();
					db.endTransaction();
					db.execSQL("DETACH DATABASE bak");
				} finally { db.close(); }
				File prefBak = new File(tmpDir, LIME.SHARED_PREFS_BACKUP_NAME);
				if (prefBak.exists()) restoreDefaultSharedPreference(prefBak);
				showNotificationMessage(ctx.getText(R.string.l3_initial_restore_end) + "");
			} catch (Exception e) {
				e.printStackTrace();
				showNotificationMessage(ctx.getText(R.string.l3_initial_restore_error) + "");
			}
			deleteRec(tmpDir);
			resetCache();
			datasource.checkAndUpdateRelatedTable();
			return;
		}
		deleteRec(tmpDir);
		datasource.holdDBConnection();
		closeDatabse();
		File dbFolder = new File(LIME.getLimeDataRootFolder(ctx) + LIME.DATABASE_RELATIVE_FOLDER);
		new File(dbFolder, LIME.DATABASE_NAME + "-wal").delete();
		new File(dbFolder, LIME.DATABASE_NAME + "-shm").delete();
		try {
			LIMEUtilities.unzip(srcFilePath, LIME.getLimeDataRootFolder(ctx), true);
		} catch (Exception e) {
			e.printStackTrace();
			showNotificationMessage(ctx.getText(R.string.l3_initial_restore_error) + "");
		} finally {
			showNotificationMessage(ctx.getText(R.string.l3_initial_restore_end) + "");
		}
		datasource.unHoldDBConnection();
		datasource.openDBConnection(true);
		File checkpref = new File(LIME.getLimeDataRootFolder(ctx), LIME.SHARED_PREFS_BACKUP_NAME);
		if (checkpref.exists()) restoreDefaultSharedPreference(checkpref);
		resetCache();
		datasource.checkAndUpdateRelatedTable();
	}

	private static void deleteRec(File f) {
		if (f == null || !f.exists()) return;
		if (f.isDirectory()) { File[] kids = f.listFiles(); if (kids != null) for (File k : kids) deleteRec(k); }
		f.delete();
	}

	public static void backupDefaultSharedPreference(File sharePrefs) {

		if(sharePrefs.exists()) sharePrefs.delete();

		ObjectOutputStream output = null;
		try {
			output = new ObjectOutputStream(new FileOutputStream(sharePrefs));
			SharedPreferences pref = ctx.getSharedPreferences(ctx.getPackageName() + "_preferences", Context.MODE_PRIVATE);
			output.writeObject(pref.getAll());

		} catch (FileNotFoundException e) {
			e.printStackTrace();
		} catch (IOException e) {
			e.printStackTrace();
		} finally {
			try {
				if (output != null) {
					output.flush();
					output.close();
				}
			} catch (IOException ex) {
				ex.printStackTrace();
			}
		}
	}


	public static void restoreDefaultSharedPreference(File sharePrefs )
	{
		ObjectInputStream inputStream = null;

		try {
			inputStream = new ObjectInputStream(new FileInputStream(sharePrefs));
			SharedPreferences.Editor prefEdit = ctx.getSharedPreferences(ctx.getPackageName() + "_preferences", Context.MODE_PRIVATE).edit();
			prefEdit.clear();
			Map<String, ?> entries = (Map<String, ?>) inputStream.readObject();
			for (Map.Entry<String, ?> entry : entries.entrySet()) {
				Object v = entry.getValue();
				String key = entry.getKey();

				if (v instanceof Boolean)
					prefEdit.putBoolean(key, (Boolean) v);
				else if (v instanceof Float)
					prefEdit.putFloat(key, (Float) v);
				else if (v instanceof Integer)
					prefEdit.putInt(key, (Integer) v);
				else if (v instanceof Long)
					prefEdit.putLong(key, (Long) v);
				else if (v instanceof String) {
					if(!v.equals("PAYMENT_FLAG"))
						prefEdit.putString(key, ((String) v));
				}
			}
			prefEdit.commit();

		} catch (FileNotFoundException e) {
			e.printStackTrace();
		} catch (IOException e) {
			e.printStackTrace();
		} catch (ClassNotFoundException e) {
			e.printStackTrace();
		}finally {
			try {
				if (inputStream != null) {
					inputStream.close();
				}
			} catch (IOException ex) {
				ex.printStackTrace();
			}
		}
	}

	public String getImInfo(String im, String field) throws RemoteException {
		//if (datasource == null) {loadLimeDB();}
		return datasource.getImInfo(im, field);
	}


	public String getKeyboardInfo(String keyboardCode, String field) throws RemoteException {
		//if (datasource == null) {loadLimeDB();}
		return datasource.getKeyboardInfo(keyboardCode, field);
	}


	public void removeImInfo(String im, String field)
			throws RemoteException {
		//if (datasource == null) {loadLimeDB();}
		datasource.removeImInfo(im, field);

	}


	public void resetImInfo(String im) throws RemoteException {
		//if (datasource == null) {loadLimeDB();}
		datasource.resetImInfo(im);

	}


	public void setImInfo(String im, String field, String value)
			throws RemoteException {
		//if (datasource == null) {loadLimeDB();}
		datasource.setImInfo(im, field, value);

	}




	public static void closeDatabse() throws RemoteException {
		Log.i(TAG,"closeDatabase()");
		if (datasource != null) {
			datasource.close();
		}
	}


	public void setIMKeyboard(String im, String value,
							  String keyboard) throws RemoteException {

		datasource.setIMKeyboard(im, value, keyboard);
	}


	//Jeremy '12,4,23 rewriting using alert notification builder in LIME utilities to replace the deprecated method
	public static void showNotificationMessage(String message) {

		Intent i = null;
		i = new Intent(ctx, MainActivity.class);

		LIMEUtilities.showNotification(
				ctx, true, ctx.getText(R.string.ime_setting), message, i);

	}

	/**
	 * Jeremy '12,7,6 get keyboard object from table name
	 * @param table
	 * @return
	 */
	public KeyboardObj getKeyboardObj(String table){
		KeyboardObj kobj = null;
		if(datasource != null)
			kobj = datasource.getKeyboardObj(table);
		return kobj;
	}

	public boolean isDatabseOnHold() {
		return datasource.isDatabseOnHold();
	}


}
