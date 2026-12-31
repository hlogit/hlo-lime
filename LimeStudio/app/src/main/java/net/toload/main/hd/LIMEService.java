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

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.app.Service;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.inputmethodservice.InputMethodService;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Message;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import androidx.annotation.NonNull;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.graphics.Matrix;
import android.view.Gravity;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.CursorAnchorInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;
import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.TypedValue;

import net.toload.main.hd.candidate.CandidateInInputViewContainer;
import net.toload.main.hd.candidate.CandidateView;
import net.toload.main.hd.candidate.CandidateViewContainer;
import net.toload.main.hd.data.ChineseSymbol;
import net.toload.main.hd.emoji.EmojiPanelView;
import net.toload.main.hd.data.Keyboard;
import net.toload.main.hd.data.Mapping;
import net.toload.main.hd.global.LIMEPreferenceManager;
import net.toload.main.hd.global.LIMEUtilities;
import net.toload.main.hd.keyboard.LIMEBaseKeyboard;
import net.toload.main.hd.keyboard.LIMEKeyboard;
import net.toload.main.hd.keyboard.LIMEKeyboardBaseView;
import net.toload.main.hd.keyboard.LIMEKeyboardView;
import net.toload.main.hd.keyboard.LIMEMetaKeyKeyListener;
import net.toload.main.hd.limesettings.LIMEPreferenceHC;
import net.toload.main.hd.skin.SkinKeyboardTweaker;
import net.toload.main.hd.skin.SkinManager;
import net.toload.main.hd.skin.SkinSettings;
import net.toload.main.hd.skin.SkinToolbarView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

import info.plateaukao.sweetlime.R;

public class LIMEService extends InputMethodService implements
        LIMEKeyboardBaseView.OnKeyboardActionListener {

    private static final boolean DEBUG = false;
    private static final String TAG = "LIMEService";
    private SpeechRecognizer mSpeechRecognizer;
    // Lu V25.9: recognizer beeps (ding) at every segment restart.
    // Mute notification/system/music streams for the whole long-listen
    // session and restore on stop; keyboard display is untouched.
    private boolean mVoiceStreamsMuted = false;
    private PopupWindow mVoicePopup;
    private TextView mVoiceText;
    // V25.4 long-listen voice session (like Muse): keep listening across
    // long pauses until the user taps to finish. One SpeechRecognizer run
    // ends after silence, so a session chains runs automatically.
    private boolean mVoiceSessionActive = false;
    private int mVoiceGeneration = 0;
    private int mVoiceConsecutiveErrors = 0;
    private final Handler mVoiceHandler =
            new Handler(android.os.Looper.getMainLooper());
    private Runnable mVoiceRestartRunnable;

    private final QueryDispatcher queryDispatcher = new QueryDispatcher();

    static final int KEYCODE_SWITCH_TO_SYMBOL_MODE = -2;
    static final int KEYCODE_SWITCH_TO_ENGLISH_MODE = -9;
    static final int KEYCODE_SWITCH_TO_IM_MODE = -10;
    static final int KEYCODE_SWITCH_SYMBOL_KEYBOARD = -15;

    // Jeremy '16,7,22 To control delayed hiding candidate view and avoid hide and
    // show candidate view in short time.
    private static final int DELAY_BEFORE_HIDE_CANDIDATE_VIEW = 200;

    private LIMEKeyboardView mInputView = null;
    private CandidateInInputViewContainer mCandidateInInputView = null;
    // Lu V25.11 extra-keys area
    private android.widget.Button mLuExtraToggle;
    private android.widget.Button mLuResendBtn;
    private android.widget.Button mLuUndoBtn; // Lu V25.11.3
    private android.view.View mLuExtraArea;
    private boolean mLuExtraOpen = false;
    private String mLuExtraSideBuilt = null;// Jeremy'12,5,3
    private boolean mFixedCandidateViewOn; // Jeremy'12,5,3
    private CandidateView mCandidateView = null;
    private CandidateView mCandidateViewInInputView = null;
    private CandidateView mCandidateViewStandAlone = null;
    private CandidateViewContainer mCandidateViewContainer = null;
    private CompletionInfo[] mCompletions;
    private TextView candidateHintView = null;

    // Emoji picker panel shown in place of the keyboard (fixed candidate view only)
    private FrameLayout mKeyboardFrame = null;
    private EmojiPanelView mEmojiPanel = null;

    // Floating mini candidate bar for physical keyboard mode
    private PopupWindow mMiniCandidatePopup;
    private android.widget.LinearLayout mMiniCandidateLayout;
    private static final int MINI_CANDIDATE_COUNT = 4;
    private int mCursorScreenX = 0, mCursorScreenTop = 0, mCursorScreenBottom = 0;
    private boolean mHasCursorAnchor = false;

    private StringBuilder mComposing = new StringBuilder();

    private boolean mPredictionOn;
    private boolean mCompletionOn;
    private boolean mCapsLock;
    private boolean mAutoCap;
    private boolean mHasShift;

    private boolean mEnglishOnly;
    private boolean mEnglishFlagShift;
    private boolean mPersistentLanguageMode; // Jeremy '12,5,1
    private int mShowArrowKeys; // Jeremy '12,5,22 force recreate keyboard if show arrow keys mode changes.
    private int mSplitKeyboard; // Jeremy '12,5,26 force recreate keyboard if split keyboard settings changes;
                                // 6/19 changed to int

    public boolean hasMappingList = false;

    private long mMetaState;
    private int mImeOptions;

    LIMEKeyboardSwitcher mKeyboardSwitcher;

    private int mOrientation;
    private int mHardkeyboardHidden;
    private boolean mPredicting;

    private Context mThemeContext;

    private Mapping selectedCandidate; // Jeremy '12,5,7 renamed from firstMacthed
    // private int selectedIndex; //Jeremy '12,5,7 the index in resultList of
    // selectedCandidate
    private Mapping committedCandidate; // Jeremy '12,5,7 renamed from tempMatched
    // Lu V19: user-defined related strings (關聯字). Settings key
    // lu_related_chains, one group per line as start=rest; typing the start
    // offers the whole rest as one candidate, tap commits it all.

    private StringBuffer tempEnglishWord;
    private List<Mapping> tempEnglishList;

    private boolean hasPhysicalKeyPressed;
    private View mHiddenInputFrameParent; // Track parent hidden by hideInputFrame() for restoration

    // private String mWordSeparators;
    // private String misMatched; //Removed by Jeremy '13,1,10

    private LinkedList<Mapping> mCandidateList; // Jeremy '12,5,7 renamed from templist

    private Vibrator mVibrator;
    private AudioManager mAudioManager;
    private SoundPool mSoundPool;
    private int mPianoSoundId;
    private float mPianoGain = 0.5f;

    private boolean hasNumberMapping = false;
    private boolean hasSymbolMapping = false;
    private boolean hasQuickSwitch = false;

    // Hard Keyboad Shift + Space Status
    private boolean hasShiftPress = false;
    private boolean onlyShiftPress = false; // Jeremy '15,5,30 shift only to switch between chi/eng

    private boolean hasCtrlPress = false; // Jeremy '11,5,13
    private boolean lastKeyCtrl = false; // Jeremy '15,5,30 for process physical keyboard ctrl-space with missing space
                                         // down event
    private boolean spaceKeyPress = false; // Jeremy '15,5,30 for process physical keyboard ctrl-space with missing
                                           // space down event
    private boolean hasWinPress = false; // Jeremy '12,4,29 windows start key on standard windows keyboard
    // private boolean hasCtrlProcessed = false; // Jeremy '11,6.18
    private boolean hasDistinctMultitouch;// Jeremy '11,8,3
    private boolean hasShiftCombineKeyPressed = false; // Jeremy ,11,8, 3
    private boolean hasMenuPress = false; // Jeremy '11,5,29
    private boolean hasMenuProcessed = false; // Jeremy '11,5,29
    // private boolean hasSearchPress = false; // Jeremy '11,5,29
    // private boolean hasSearchProcessed = false; // Jeremy '11,5,29

    private boolean hasEnterProcessed = false; // Jeremy '11,6.18
    private boolean hasSpaceProcessed = false;
    private boolean hasKeyProcessed = false; // Jeremy '11,8,15 for long pressed key
    private int mLongPressKeyTimeout; // Jeremy '11,8, 15 read long press timeout from config

    private boolean mIsHardwareAcceleratedDrawingEnabled = false;

    private boolean hasSymbolEntered = false; // Jeremy '11,5,24

    // private boolean hasSpacePress = false;

    // Hard Keyboad Shift + Space Status
    // private boolean hasAltPress = false;

    private String mIMActivatedState = ""; // Jeremy '12,5,3, renamed from keyboardSelectedState
    public String activeIM; // Jeremy '12,4,30 renamed from keyboardSelection
    private List<String> activatedIMNameList; // Jeremy '12,4,30 renamed from keyboardList
    private List<String> activatedIMShortNameList; // Jeremy '12,4,30 renamed from keyboardShortname
    private List<String> activatedIMList; // jerem '12,4,30 reanmed from keybaordCodeList
    private String currentSoftKeyboard = ""; // Jeremy '12,4,30 reanmed from keybaord_xml;

    // To keep key press time
    // private long keyPressTime = 0;

    // Keep keydown event
    KeyEvent mKeydownEvent = null;

    // private int previousKeyCode = 0;
    // private final float moveLength = 15;
    // private ISearchService SearchSrv = null;
    private SearchServer SearchSrv = null;

    // Auto Commmit Value
    private int auto_commit = 0;

    // Disable physical keyboard candidate words selection
    private boolean disable_physical_selection = false;

    // Replace Keycode.KEYCODE_CTRL_LEFT/RIGHT, ESC on android 3.x
    // for backward compatibility of 2.x
    static final int MY_KEYCODE_ESC = 111;
    static final int MY_KEYCODE_CTRL_LEFT = 113;
    static final int MY_KEYCODE_CTRL_RIGHT = 114;
    static final int MY_KEYCODE_ENTER = 10;
    static final int MY_KEYCODE_SPACE = 32;
    static final int MY_KEYCODE_SWITCH_CHARSET = 95;
    static final int MY_KEYCODE_WINDOWS_START = 117; // Jeremy '12,4,29 windows start key

    private String LDComposingBuffer = ""; // Jeremy '11,7,30 for learning continuous typing phrases

    private LIMEPreferenceManager mLIMEPref;

    private boolean hasChineseSymbolCandidatesShown = false;
    private boolean hasCandidatesShown = false;

    // Track key codes consumed in onKeyDown so we can also consume them in onKeyUp,
    // preventing the key-up events from being forwarded to the application.
    private final java.util.Set<Integer> mConsumedKeyCodes = new java.util.HashSet<>();

    public LIMEService() {
        mIsHardwareAcceleratedDrawingEnabled = true;// this.enableHardwareAcceleration();
    }

    /**
     * Main initialization of the input method component. Be sure to call to
     * super class.
     */
    @Override
    public void onCreate() {
        CrashLog.breadcrumb("LIMEService.onCreate start");
        if (DEBUG)
            Log.i(TAG, "OnCreate()");

        super.onCreate();

        SearchSrv = new SearchServer(this);
        mEnglishOnly = false;
        mEnglishFlagShift = false;

        // Construct Preference Access Tool
        mLIMEPref = new LIMEPreferenceManager(this);

        mFixedCandidateViewOn = mLIMEPref.getFixedCandidateViewDisplay();

        mVibrator = (Vibrator) getSystemService(Service.VIBRATOR_SERVICE);
        mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);

        mSoundPool = new SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build())
                .build();
        mPianoSoundId = mSoundPool.load(this, R.raw.piano_c4, 1);

        // Match the fixed attenuation the OS applies to its own keypress sounds
        // (internal config_soundEffectVolumeDb, -6 dB in AOSP), then take it
        // another 6 dB down: a tonal piano note carries further than a click.
        int volDbId = Resources.getSystem().getIdentifier("config_soundEffectVolumeDb", "integer", "android");
        int volDb = (volDbId != 0) ? Resources.getSystem().getInteger(volDbId) : -6;
        mPianoGain = (float) Math.pow(10, (volDb - 6) / 20.0);

        mLongPressKeyTimeout = getResources().getInteger(R.integer.config_long_press_key_timeout); // Jeremy '11,8,15
                                                                                                   // read longpress
                                                                                                   // timeout from
                                                                                                   // config resources.

        // initial keyboard list
        activatedIMNameList = new ArrayList<>();
        activatedIMList = new ArrayList<>();
        activatedIMShortNameList = new ArrayList<>();
        activeIM = mLIMEPref.getActiveIM();
        buildActivatedIMList();

    }

    /**
     * This is the point where you can do all of your UI initialization. It is
     * called after creation and any configuration change.
     */
    @Override
    public void onInitializeInterface() {

        if (DEBUG)
            Log.i(TAG, "onInitializeInterface()");

        initialViewAndSwitcher(false);
        initCandidateView(); // Force the oncreatedcandidate to be called
        mKeyboardSwitcher.resetKeyboards(true);
        super.onInitializeInterface();

    }

    /**
     * Called by the system when the device configuration changes while your
     * activity is running.
     */
    @Override
    public void onConfigurationChanged(Configuration conf) {

        if (DEBUG)
            Log.i(TAG, "LIMEService:OnConfigurationChanged()");

        // Jeremy '12,4,7 add hardkeyboard hidden configuration changed event and clear
        // composing to avoid fc.
        if (conf.orientation != mOrientation || conf.hardKeyboardHidden != mHardkeyboardHidden) {
            // Jeremy '12,4,21 force clear the composing buffer
            clearComposing(true);

            mOrientation = conf.orientation;
            mHardkeyboardHidden = conf.hardKeyboardHidden;
        }
        initialViewAndSwitcher(true);
        mKeyboardSwitcher.resetKeyboards(true);
        // Lu V25.11.10: rebuild candidate row/extra keys for new width and
        // cap keyboard height in landscape so bottom rows are not cut off.
        try {
            setupLuExtraKeys();
            if (mCandidateInInputView != null) mCandidateInInputView.post(() -> {
                try {
                    android.view.View kb = mCandidateInInputView.findViewById(R.id.keyboard);
                    int sh = getResources().getDisplayMetrics().heightPixels;
                    int sw = getResources().getDisplayMetrics().widthPixels;
                    if (kb != null && kb.getHeight() > 0) {
                        // Lu V25.11.14: scaleY alone left layout/window
                        // height unscaled: IME window covered app area
                        // above the visually compressed keyboard and
                        // insets mismatched, app scrolled on t swipe in
                        // landscape. Match layout height to scaled
                        // height so window = visual keyboard.
                        Object tagH = kb.getTag();
                        int naturalH = tagH instanceof Integer ? (Integer) tagH : kb.getHeight();
                        kb.setTag(naturalH);
                        float maxH = sh * 0.72f;
                        float scale = sw > sh ? Math.min(1f, maxH / naturalH) : 1f;
                        kb.setPivotY(0f); kb.setScaleY(scale);
                        android.view.ViewGroup.LayoutParams klp = kb.getLayoutParams();
                        if (klp != null) {
                            klp.height = sw > sh ? (int)(naturalH * scale)
                                    : android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
                            kb.setLayoutParams(klp);
                        }
                        CrashLog.write("LU landscape fit screen=" + sw + "x" + sh
                            + " kbH=" + kb.getHeight() + " naturalH=" + naturalH
                            + " scaleY=" + scale);
                        setupLuExtraKeys(); // reposition toggle for scale
                    }
                } catch (Throwable e) { CrashLog.write("LU landscape fit exception " + e); }
            });
        } catch (Throwable e) { CrashLog.write("LU config rebuild exception " + e); }
        super.onConfigurationChanged(conf);

    }

    /**
     * Called by the framework when your view for creating input needs to be
     * generated. This will be called the first time your input method is
     * displayed, and every time it needs to be re-created such as due to a
     * configuration change.
     */
    @Override
    public View onCreateInputView() {
        if (DEBUG)
            Log.i(TAG, "OnCreateInputView()");

        if (mInputView != null)
            mInputView = null;

        initialViewAndSwitcher(true); // Jeremy '12,4,29. will do buildactivekeyboardlist in init startInput

        if (mFixedCandidateViewOn) {
            if (DEBUG)
                Log.i(TAG, "Fixed candiateView in on, return nInputViewContainer ");
            return mCandidateInInputView;
        } else
            return mInputView;

    }

    /**
     * Create and return the view hierarchy used to show candidates.
     * This will be called once, when the candidates are first displayed.
     * You can return null to have no candidates view; the default implementation
     * returns null.
     */

    @Override
    public View onCreateCandidatesView() {
        if (DEBUG)
            Log.i(TAG, "onCreateCandidatesView()");

        @SuppressLint("InflateParams")
        CandidateViewContainer candidateViewContainer = (CandidateViewContainer) getLayoutInflater()
                .inflate(R.layout.candidates, null);
        candidateViewContainer.initViews();
        mCandidateViewContainer = candidateViewContainer;

        mCandidateViewStandAlone = (CandidateView) mCandidateViewContainer.findViewById(R.id.candidates);
        mCandidateViewStandAlone.setService(this);

        if (!mFixedCandidateViewOn)
            mCandidateView = mCandidateViewStandAlone;

        return mCandidateViewContainer;
    }

    /**
     * Override this to control when the input method should run in fullscreen mode.
     * Jeremy '11,5,31
     * Override fullscreen editing mode settings for larger screen (>1.4in)
     */

    @Override
    public boolean onEvaluateFullscreenMode() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float displayHeight = dm.heightPixels;
        // If the display is more than X inches high, don't go to fullscreen mode
        float max = getResources().getDimension(R.dimen.max_height_for_fullscreen);
        if (DEBUG)
            Log.i(TAG, "onEvaluateFullScreenMode() DisplayHeight:" + displayHeight + " limit:" + max
                    + "super.onEvaluateFullscreenMode():" + super.onEvaluateFullscreenMode());
        // Jeremy '12,4,30 Turn off evaluation only for tablet and xhdpi phones
        // (required horizontal >900pts)
        // Lu V25.11.15: never fullscreen/extract mode. In landscape it
        // resized/shifted the app on commit and t swipe.
        return false;
    }

    /**
     * Always return true so the IME window is available for the candidate bar,
     * even when a physical keyboard is connected. The soft keyboard view itself
     * is hidden by setting its visibility to GONE when physical keyboard is active.
     * This is the same approach used by fcitx5-android.
     */
    @SuppressLint("MissingSuperCall")
    @Override
    public boolean onEvaluateInputViewShown() {
        return true;
    }

    /**
     * Override to hide the soft keyboard when physical keyboard is active,
     * while keeping the IME window (and candidate bar) visible.
     */
    @Override
    public void updateInputViewShown() {
        if (mInputView == null) return;
        super.updateInputViewShown();
        if (hasPhysicalKeyPressed) {
            hideInputFrame();
        }
    }

    private void hideInputFrame() {
        if (mInputView != null) mInputView.setVisibility(View.GONE);
        if (mCandidateInInputView != null) mCandidateInInputView.setVisibility(View.GONE);
        // Walk up the parent chain to hide the framework's input frame container
        View v = mInputView;
        while (v != null && v.getParent() instanceof View) {
            View parent = (View) v.getParent();
            // The framework's mInputFrame is a FrameLayout wrapping our input view
            if (parent.getClass().getName().contains("InputMethodService")
                    || parent instanceof android.widget.FrameLayout) {
                parent.setVisibility(View.GONE);
                mHiddenInputFrameParent = parent;
                break;
            }
            v = parent;
        }
    }

    private void showInputFrame() {
        if (mInputView != null) mInputView.setVisibility(View.VISIBLE);
        if (mCandidateInInputView != null) mCandidateInInputView.setVisibility(View.VISIBLE);
        if (mHiddenInputFrameParent != null) {
            mHiddenInputFrameParent.setVisibility(View.VISIBLE);
            mHiddenInputFrameParent = null;
        }
    }

    /**
     * This is called when the user is done editing a field. We can use this to
     * reset our state.
     */

    // Lu V25: trace mic/voice switching (Threads: first mic tap hides
    // keyboard with no voice UI; tapping field again shows voice UI).
    private String editorInfoForLog(EditorInfo a) {
        if (a == null) return "editor=null";
        return "pkg=" + a.packageName + " inputType=0x" + Integer.toHexString(a.inputType)
                + " imeOptions=0x" + Integer.toHexString(a.imeOptions)
                + " fieldId=" + a.fieldId + " ic=" + (getCurrentInputConnection() != null);
    }

    @Override
    public void onBindInput() {
        CrashLog.write("IME onBindInput");
        super.onBindInput();
    }

    @Override
    public void onUnbindInput() {
        CrashLog.write("IME onUnbindInput");
        super.onUnbindInput();
    }

    @Override
    public void onWindowShown() {
        CrashLog.write("IME onWindowShown " + editorInfoForLog(getCurrentInputEditorInfo()));
        super.onWindowShown();
    }

    @Override
    public void onWindowHidden() {
        CrashLog.write("IME onWindowHidden " + editorInfoForLog(getCurrentInputEditorInfo()));
        super.onWindowHidden();
    }

    @Override
    public void onFinishInput() {
        CrashLog.write("IME onFinishInput " + editorInfoForLog(getCurrentInputEditorInfo()));
        if (DEBUG) {
            Log.i(TAG, "onFinishInput()");
        }
        super.onFinishInput();

        if (mInputView != null) {
            mInputView.closing();
        }
        try {
            if (LDComposingBuffer.length() > 0) { // Force interrupt the LD process
                LDComposingBuffer = "";
                SearchSrv.addLDPhrase(null, true);
            }
            // Jeremy '11,8,1 do postfinishinput in searchSrv (learn userdic and LDPhrase).
            SearchSrv.postFinishInput();
        } catch (RemoteException e) {
            e.printStackTrace();
        }
        // Clear current composing text and candidates.
        // Jeremy '12,5,21
        finishComposing();

        // -> 26.May.2011 by Art : Update keyboard list when user click the keyboard.
        try {
            mKeyboardSwitcher.setKeyboardList(SearchSrv.getKeyboardList());
            mKeyboardSwitcher.setImList(SearchSrv.getImList());
        } catch (RemoteException e) {
            e.printStackTrace();
        }

    }

    /**
     * add by Jeremy '12,4,21
     * Send ic.finishComposingText upon composing is about to end
     */
    private void finishComposing() {
        if (DEBUG)
            Log.i(TAG, "finishComposing()");
        // Jeremy '11,8,14
        if (mComposing != null && mComposing.length() > 0)
            mComposing.setLength(0);

        InputConnection ic = getCurrentInputConnection();
        if (ic != null)
            ic.finishComposingText();

        selectedCandidate = null;
        // selectedIndex = 0;

        if (mCandidateList != null)
            mCandidateList.clear();
        if (mCandidateView != null)
            mCandidateView.clear();
    }

    /**
     * add by Jeremy '12,4,21
     * clearComposing buffer upon composing is about to end
     * add forceClearComposing parameter to control forced clear the system
     * composing buffer
     */
    private void clearComposing(boolean forceClearComposing) {
        if (DEBUG)
            Log.i(TAG, "clearComposing()");

        // Log.i(TAG, "===========> clear composing");

        try {
            // Jeremy '11,8,14
            if (mComposing != null && mComposing.length() > 0)
                mComposing.setLength(0);
            if (mCandidateList != null)
                mCandidateList.clear();

            if (forceClearComposing) {
                InputConnection ic = getCurrentInputConnection();
                if (ic != null)
                    ic.commitText("", 0);
            }

            selectedCandidate = null;
            // selectedIndex = 0;

            clearSuggestions();
        } catch (Exception e) {
            e.printStackTrace();
            // ignore candidate clear error
        }
    }

    /**
     * Clear suggestions or candidates in candidate view.
     */
    private synchronized void clearSuggestions() {
        dismissMiniCandidatePopup();
        if (mCandidateView != null) {
            if (DEBUG)
                Log.i(TAG, "clearSuggestions(): "
                        + ", hasCandidatesShown:" + hasCandidatesShown);

            // With a skin toolbar active the idle bar shows the toolbar instead
            // of the auto Chinese-symbol list.
            if (mFixedCandidateViewOn && mSkinToolbar != null
                    && SkinManager.getInstance().getActiveSkin(this) != null) {
                mCandidateView.clear();
                // Same state resets as hideCandidateView(): without them
                // handleBackspace() keeps clearing the (already empty)
                // candidates instead of sending DEL to the editor.
                hasCandidatesShown = false;
                hasChineseSymbolCandidatesShown = false;
                showSkinToolbar();
            } else if (!mEnglishOnly && mLIMEPref.getAutoChineseSymbol() // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                    && (hasCandidatesShown || mFixedCandidateViewOn)) { // Change isCandiateShown() to hasCandiatesShown
                mCandidateView.clear();
                if (hasCandidatesShown)
                    updateChineseSymbol(); // Jeremy '12.5,23 do not show chinesesymbol when init for fixed candidate
                                           // view.
            } else {
                mCandidateView.clear();
                hideCandidateView();
            }

        }
    }

    /**
     * Jeremy '15,7,8 to avoid candidateView shift up and down when it's not fixed.
     */
    @Override
    public void onComputeInsets(InputMethodService.Insets outInsets) {
        super.onComputeInsets(outInsets);
        int sw2 = getResources().getDisplayMetrics().widthPixels;
        int sh2 = getResources().getDisplayMetrics().heightPixels;
        if (sw2 > sh2) CrashLog.write("LU ime insets landscape contentTop=" + outInsets.contentTopInsets
            + " visibleTop=" + outInsets.visibleTopInsets
            + " inputH=" + (mCandidateInInputView != null ? mCandidateInInputView.getHeight() : -1)
            + " extraOpen=" + mLuExtraOpen);
        if (mCandidateView == null || mCandidateView == mCandidateViewInInputView)
            return;

        outInsets.contentTopInsets = mCandidateViewContainer.getHeight() - mCandidateViewStandAlone.getHeight();
        outInsets.visibleTopInsets = mCandidateViewContainer.getHeight();

        if (mCandidateViewStandAlone.isShown()) {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_CONTENT;
        } else {
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE;
        }
    }

    /**
     * This is the main point where we do our initialization of the input method
     * to begin operating on an application. At this point we have been bound to
     * the client, and are now receiving all of the detailed information about
     * the target of our edits.
     */
    @Override
    public void onStartInput(EditorInfo attribute, boolean restarting) {
        CrashLog.write("IME onStartInput restarting=" + restarting + " " + editorInfoForLog(attribute));
        if (DEBUG)
            Log.i(TAG, "onStartInput()");
        super.onStartInputView(attribute, restarting);
        luHistSwitch(attribute);
        initOnStartInput(attribute);
        if (mCandidateInInputView != null && !luExtraSide().equals(mLuExtraSideBuilt))
            setupLuExtraKeys();
    }

    @Override
    public void onStartInputView(EditorInfo attribute, boolean restarting) {
        CrashLog.write("IME onStartInputView restarting=" + restarting + " " + editorInfoForLog(attribute));
        if (DEBUG)
            Log.i(TAG, "onStartInputView()");
        super.onStartInputView(attribute, restarting);
        luHistSwitch(attribute);
        initOnStartInput(attribute);
        if (mCandidateInInputView != null && !luExtraSide().equals(mLuExtraSideBuilt))
            setupLuExtraKeys();
    }


    // Lu V25.11.17: in landscape, do NOT send composing text into the app.
    // Log evidence V25.11.16: IME insets stable (contentTop=147 inputH=600)
    // while app shifted down on composing and up on commit -- the app
    // scrolls to keep the composing cursor visible in the small landscape
    // viewport, then scrolls back when composing (letters) is replaced by
    // one committed character. Composing stays visible in candidate bar.
    private boolean mLuComposingSentToApp = false;
    private void luSetComposingText(InputConnection ic, CharSequence text) {
        if (ic == null) return;
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        boolean landscape = dm.widthPixels > dm.heightPixels;
        if (landscape) {
            if (mLuComposingSentToApp) { ic.setComposingText("", 1); mLuComposingSentToApp = false; }
            CrashLog.write("LU composing landscape withheld len=" + text.length());
            return;
        }
        ic.setComposingText(text, 1);
        mLuComposingSentToApp = text.length() > 0;
    }

    public void commitText(String text) {
        // Lu V16: finish any composing text first, otherwise some editors
        // swallow/replace the direct commit (J/L parens never appeared
        // while an English composing word was active). Cursor position 1
        // puts the cursor after the inserted text (0 = before it).
        InputConnection ic = getCurrentInputConnection();
        CrashLog.write("DIRECT commit [" + text + "] ic=" + (ic != null)
                + " composing=[" + mComposing + "]");
        if (ic == null) return;
        ic.beginBatchEdit();
        if (mComposing.length() > 0) {
            ic.commitText(mComposing.toString(), 1);
            mComposing.setLength(0);
            resetTempEnglishWord();
            clearSuggestions();
        }
        ic.commitText(text, 1);
        ic.finishComposingText();
        ic.endBatchEdit();
        luRecordCommit(text);
    }


    // Lu V25.11: undo/redo/resend history. Only actions this IME itself
    // commits/deletes are recorded; edits made inside the app (finger
    // selection + app delete) are invisible and cannot be undone here.
    private static class LuHist { boolean delete; String text; long time;
        // Lu V25.11.6: count = original single-char steps merged into
        // this entry; single = entry consists only of single-char steps
        // (multi-char commits like date/voice/clipboard stay one step
        // and never absorb neighbouring single chars).
        int count=1; boolean single;
        LuHist(boolean d,String t){delete=d;text=t;time=System.currentTimeMillis();
            single = t.codePointCount(0,t.length())==1;} }
    private final java.util.List<LuHist> mLuHist = new java.util.ArrayList<>();
    private int mLuHistPos = 0; // entries [0,pos) are applied
    private String mLuLastCommit = "";
    private boolean mLuHistApplying = false;
    // Lu V25.11.2: history persisted so Undo/Redo survive IME process
    // restart (in-memory only history looked like "Redo does nothing"
    // after the process was recycled). Stored Base64 lines in prefs.
    private boolean mLuHistLoaded = false;
    // Lu V25.11.21: history is isolated per app+field. A global history
    // meant Undo in Google Keep would delete text typed in PureWriter
    // (and Redo would insert PureWriter text into Keep). Legacy global
    // lu_hist is intentionally NOT migrated into any app.
    private String mLuHistKey = "";
    private String luHistKeyFor(EditorInfo ei){
        if(ei==null) return "unknown";
        String pkg = ei.packageName==null?"unknown":ei.packageName;
        return pkg + ":" + ei.fieldId;
    }
    private String luHistPref(String base){
        return base + "_" + Integer.toHexString(mLuHistKey.hashCode());
    }
    public void luHistSwitch(EditorInfo ei){
        String key = luHistKeyFor(ei);
        if(key.equals(mLuHistKey) && mLuHistLoaded) return;
        if(mLuHistLoaded && !mLuHistKey.isEmpty()) luHistSave();
        mLuHistKey = key;
        mLuHist.clear(); mLuHistPos = 0; mLuLastCommit = "";
        mLuHistLoaded = false;
        luHistLoad();
        CrashLog.write("LU hist switch key=" + key + " size=" + mLuHist.size() + " pos=" + mLuHistPos);
    }
    private void luHistEnsureCurrent(){
        try{ luHistSwitch(getCurrentInputEditorInfo()); }catch(Throwable ignored){}
    }
    private void luHistLoad(){
        if(mLuHistLoaded) return; mLuHistLoaded = true;
        try{
            android.content.SharedPreferences sp =
                android.preference.PreferenceManager.getDefaultSharedPreferences(this);
            String raw = sp.getString(luHistPref("lu_hist"), "");
            mLuLastCommit = sp.getString(luHistPref("lu_last_commit"), "");
            if(raw != null && !raw.isEmpty()){
                for(String line : raw.split("\n")){
                    if(line.length() < 2) continue;
                    String rest = line.substring(1); int cnt = 1;
                    int colon = rest.indexOf(':');
                    if(colon > 0){ try{ cnt = Integer.parseInt(rest.substring(0,colon)); }catch(Exception ignored){}
                        rest = rest.substring(colon+1); }
                    String t = new String(android.util.Base64.decode(
                        rest, android.util.Base64.NO_WRAP), "UTF-8");
                    LuHist h = new LuHist(line.charAt(0)=='D', t);
                    h.count = Math.max(1,cnt); h.single = cnt>1 || h.single;
                    mLuHist.add(h);
                }
            }
            mLuHistPos = Math.min(sp.getInt(luHistPref("lu_hist_pos"), mLuHist.size()), mLuHist.size());
            luHistCoalesceLegacy();
            CrashLog.write("LU hist loaded size=" + mLuHist.size() + " pos=" + mLuHistPos);
        }catch(Throwable e){ CrashLog.write("LU hist load exception " + e); }
    }
    private void luHistSave(){
        try{
            StringBuilder sb = new StringBuilder();
            for(LuHist h : mLuHist){
                if(sb.length()>0) sb.append('\n');
                sb.append(h.delete?'D':'C').append(h.count).append(':')
                  .append(android.util.Base64.encodeToString(
                    h.text.getBytes("UTF-8"), android.util.Base64.NO_WRAP));
            }
            android.preference.PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putString(luHistPref("lu_hist"), sb.toString())
                .putInt(luHistPref("lu_hist_pos"), mLuHistPos)
                .putString(luHistPref("lu_last_commit"), mLuLastCommit).apply();
        }catch(Throwable ignored){}
    }
    // Lu V25.11.29: grouping fix (V25.11.6 grouping went too far).
    // Single-char commits from separate key presses are NEVER grouped,
    // however fast they are typed: each key press is one Undo step.
    // Whole-string commits (t-swipe date, voice, clipboard, related
    // string) are one step. Only consecutive single-char DELETES merge
    // into one step (no time limit, cap 50 chars).
    private void luHistCoalesceLegacy(){
        // Lu V25.11.29: persisted history from grouping versions may hold
        // grouped single-char commits; split them back to one step per
        // key press. Consecutive single-char deletes still merge
        // (never across the applied/redo boundary at mLuHistPos).
        try{
            java.util.List<LuHist> out = new java.util.ArrayList<>();
            int newPos = 0;
            for(int i=0;i<mLuHist.size();i++){
                LuHist h = mLuHist.get(i);
                if(!h.delete && h.single && h.count>1){
                    // grouped commit: expand per code point
                    int idx=0;
                    while(idx<h.text.length()){
                        int cp=h.text.codePointAt(idx);
                        String ch=new String(Character.toChars(cp));
                        out.add(new LuHist(false,ch));
                        idx+=Character.charCount(cp);
                    }
                } else {
                    LuHist last = out.isEmpty()?null:out.get(out.size()-1);
                    boolean boundary = (i==mLuHistPos);
                    if(h.delete && last!=null && !boundary && last.delete
                            && last.single && h.single
                            && last.text.length() < 200){
                        last.text = h.text+last.text;
                        last.count += h.count;
                    } else out.add(h);
                }
                if(i < mLuHistPos) newPos = out.size();
            }
            if(out.size()!=mLuHist.size())
                CrashLog.write("LU hist regrouped "+mLuHist.size()+" -> "+out.size()+" pos "+mLuHistPos+" -> "+newPos);
            mLuHist.clear(); mLuHist.addAll(out); mLuHistPos = newPos;
        }catch(Throwable e){ CrashLog.write("LU hist coalesce exception "+e); }
    }
    private void luHistRecord(boolean delete, String text){
        luHistLoad();
        while(mLuHist.size()>mLuHistPos) mLuHist.remove(mLuHist.size()-1);
        boolean single = text.codePointCount(0,text.length())==1;
        LuHist last = mLuHist.isEmpty()?null:mLuHist.get(mLuHist.size()-1);
        // Lu V25.11.29: only deletes group; commits never group.
        if(delete && single && last!=null && last.delete && last.single
                && last.text.length() < 50){
            // Deletes remove backwards, so prepend to keep original
            // order for Undo restore.
            last.text = text+last.text;
            last.count++; last.time = System.currentTimeMillis();
        } else {
            mLuHist.add(new LuHist(delete,text)); mLuHistPos++;
            if(mLuHist.size()>200){ mLuHist.remove(0); mLuHistPos--; }
        }
        luHistSave();
    }
    public void luRecordCommit(String text){
        if(mLuHistApplying || text==null || text.isEmpty()) return;
        luHistEnsureCurrent(); luHistLoad();
        mLuLastCommit = text;
        luHistRecord(false,text);
    }
    private void luRecordDelete(String text){
        if(mLuHistApplying || text==null || text.isEmpty()) return;
        luHistEnsureCurrent();
        luHistRecord(true,text);
    }
    public void luResend(){
        luHistEnsureCurrent(); luHistLoad();
        if(mLuLastCommit.isEmpty()){ Toast.makeText(this,"還沒有送出過的字",Toast.LENGTH_SHORT).show(); return; }
        CrashLog.write("LU resend len="+mLuLastCommit.length());
        commitText(mLuLastCommit);
    }
    public void luUndo(){ luUndoRedo(true); }
    public void luRedo(){ luUndoRedo(false); }
    private void luUndoRedo(boolean undo){
        luHistEnsureCurrent(); luHistLoad();
        InputConnection ic=getCurrentInputConnection();
        CrashLog.write("LU " + (undo?"undo":"redo") + " request hist=" + mLuHist.size()
            + " pos=" + mLuHistPos + " ic=" + (ic!=null));
        if(ic==null) return;
        if(undo && mLuHistPos<=0){ CrashLog.write("LU undo empty");
            Toast.makeText(this,"沒有可退回的步驟（先打字或刪字，Undo 才有東西退）",Toast.LENGTH_SHORT).show(); return; }
        if(!undo && mLuHistPos>=mLuHist.size()){ CrashLog.write("LU redo empty");
            Toast.makeText(this,"沒有可往前的步驟，先按候選列的 Undo 退一步",Toast.LENGTH_SHORT).show(); return; }
        LuHist h = undo ? mLuHist.get(mLuHistPos-1) : mLuHist.get(mLuHistPos);
        mLuHistApplying=true;
        try{
            boolean remove = undo ? !h.delete : h.delete;
            if(remove){
                CharSequence before=ic.getTextBeforeCursor(h.text.length(),0);
                if(before==null || !before.toString().equals(h.text)){
                    // Cursor is not right after the recorded text (other
                    // app/document/position): refuse, never delete
                    // arbitrary text of the same length.
                    CrashLog.write("LU "+(undo?"undo":"redo")+" refused mismatch len="+h.text.length()+" key="+mLuHistKey);
                    Toast.makeText(this,"游標不在上次打字的位置，不退回，避免刪錯字",Toast.LENGTH_SHORT).show();
                    return;
                }
                ic.deleteSurroundingText(h.text.length(),0);
            } else {
                ic.commitText(h.text,1);
            }
        } finally { mLuHistApplying=false; }
        mLuHistPos += undo?-1:1;
        luHistSave();
        StringBuilder pv=new StringBuilder();
        for(int i=Math.max(0,mLuHistPos-3);i<Math.min(mLuHist.size(),mLuHistPos+2);i++){
            LuHist e=mLuHist.get(i); if(pv.length()>0)pv.append(',');
            pv.append(i==mLuHistPos?"|":"").append(e.delete?"D":"C").append(e.text.length()).append('x').append(e.count); }
        CrashLog.write("LU "+(undo?"undo":"redo")+" applied type="+(h.delete?"delete":"commit")+" len="+h.text.length()+" group="+h.count+" pos="+mLuHistPos+"/"+mLuHist.size()+" steps=["+pv+"]");
    }
    /**
     * Initialization for IM and softkeybaords, and also choose wring lanaguage mode
     * according the input attrubute in editorInfo
     */
    private void initOnStartInput(EditorInfo attribute) {

        if (DEBUG)
            Log.i(TAG, "initOnStartInput(): attribute.inputType & EditorInfo.TYPE_MASK_CLASS: "
                    + (attribute.inputType & EditorInfo.TYPE_MASK_CLASS)
                    + "; attribute.inputType & EditorInfo.TYPE_MASK_VARIATION: "
                    + (attribute.inputType & EditorInfo.TYPE_MASK_VARIATION));

        // Ensure mInputView is created even if onCreateInputView() hasn't been called yet
        // (e.g., physical keyboard connected on Android 12+ where the framework may skip it)
        if (mInputView == null) {
            initialViewAndSwitcher(true);
        }

        if (mInputView == null) {
            return;
        }

        // Jeremy '12,5,29 override the fixCanddiateMode setting in Landscape mode (in
        // landscape mode the candidate bar is always not fixed).
        boolean fixedCandidateMode = mLIMEPref.getFixedCandidateViewDisplay();

        // Jeremy '12,5,6 recreate inputView if fixedCandidateView setting is altered
        // Jeremy '15,7,15 recreate inputView if keyboard theme changed
        if (mFixedCandidateViewOn != fixedCandidateMode
                || mKeyboardThemeIndex != mLIMEPref.getKeyboardTheme()) {
            requestHideSelf(0);
            mInputView.closing();
            mFixedCandidateViewOn = fixedCandidateMode;

            initialViewAndSwitcher(true);

            if (mFixedCandidateViewOn) {
                if (DEBUG)
                    Log.i(TAG, "Fixed candidateView in on, return nInputViewContainer ");
                setInputView(mCandidateInInputView);
            } else {
                setInputView(mInputView);
                if (DEBUG)
                    Log.i(TAG, "Fixed candidateView in off, return mInputView ");
            }

        }

        hasPhysicalKeyPressed = false; // Jeremy '11,9,6 reset phsycalkeyflag
        hasCandidatesShown = false;
        mHasCursorAnchor = false;
        dismissMiniCandidatePopup();

        // Restore soft keyboard visibility when switching back from physical keyboard
        showInputFrame();

        // Request cursor position updates for floating candidate bar
        InputConnection icForCursor = getCurrentInputConnection();
        if (icForCursor != null) {
            icForCursor.requestCursorUpdates(
                    InputConnection.CURSOR_UPDATE_IMMEDIATE | InputConnection.CURSOR_UPDATE_MONITOR);
        }

        // Reset the IM softkeyboard settings. Jeremy '11,6,19
        try {
            mKeyboardSwitcher.setImList(SearchSrv.getImList());
        } catch (RemoteException e) {
            e.printStackTrace();
        }

        mKeyboardSwitcher.resetKeyboards(
                mShowArrowKeys != mLIMEPref.getShowArrowKeys() // Jeremy '12,5,22 recreate keyboard if the setting
                                                               // altered.
                        || mSplitKeyboard != mLIMEPref.getSplitKeyboard()); // Jeremy '12,5,26 recreate keyboard if the
                                                                            // setting altered.

        loadSettings();
        mImeOptions = attribute.imeOptions;

        buildActivatedIMList(); // Jeremy '12,4,29 only this is required here, instead of fully initialKeybaord
        mPredictionOn = true;
        mCompletionOn = false;
        mCompletions = null;
        mCapsLock = false;
        mHasShift = false;

        tempEnglishWord = new StringBuffer();
        tempEnglishList = new LinkedList<>();

        switch (attribute.inputType & EditorInfo.TYPE_MASK_CLASS) {
            case EditorInfo.TYPE_CLASS_NUMBER: // 0x02
            case EditorInfo.TYPE_CLASS_DATETIME: // 0x04
                mEnglishOnly = true;
                mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, false, true,
                        false);
                break;
            case EditorInfo.TYPE_CLASS_PHONE: // 0x03
                mEnglishOnly = true;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_PHONE, mImeOptions, false, false, false);
                break;
            case EditorInfo.TYPE_CLASS_TEXT: // 0x01

                // Make sure that passwords are not displayed in candidate view
                int variation = attribute.inputType
                        & EditorInfo.TYPE_MASK_VARIATION;
                /*
                 * if (variation == EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                 * || variation == EditorInfo.TYPE_TEXT_VARIATION_PERSON_NAME) {
                 * //mAutoSpace = false;
                 * } else {
                 * //mAutoSpace = true;
                 * }
                 */
                if (variation == EditorInfo.TYPE_TEXT_VARIATION_FILTER) {
                    mPredictionOn = true;
                }
                // If NO_SUGGESTIONS is set, don't do prediction.
                if ((attribute.inputType & EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0) {
                    mPredictionOn = true;
                }
                if ((attribute.inputType & EditorInfo.TYPE_TEXT_FLAG_AUTO_COMPLETE) != 0) {
                    mPredictionOn = true;
                    mCompletionOn = isFullscreenMode();
                }

                // Switch keyboard here.
                if (variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD
                        || variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD
                        || variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) {
                    mPredictionOn = false;
                    // isModePassword = true;
                    mEnglishOnly = true;
                    // onIM = false;//Jeremy '12,4,29 use mEnglishOnly instead of onIM
                    mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_EMAIL,
                            mImeOptions, false, false, false);
                    break;
                } else if (variation == EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                        || variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS) {
                    mEnglishOnly = true;
                    mPredictionOn = true;
                    mKeyboardSwitcher.setKeyboardMode(activeIM,
                            LIMEKeyboardSwitcher.MODE_EMAIL, mImeOptions, false, false, false);
                    break;
                } else if (variation == EditorInfo.TYPE_TEXT_VARIATION_URI) {
                    mPredictionOn = true;
                    mEnglishOnly = true;
                    // onIM = false; //Jeremy '12,4,29 use mEnglishOnly instead of onIM
                    // isModeURL = true;
                    mKeyboardSwitcher.setKeyboardMode(activeIM,
                            LIMEKeyboardSwitcher.MODE_URL, mImeOptions, false, false, false);
                    break;
                } else if (variation == EditorInfo.TYPE_TEXT_VARIATION_SHORT_MESSAGE) {
                    mEnglishOnly = false;
                    mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_IM, mImeOptions, true, false,
                            false);
                    break;
                }
            default:
                if (mPersistentLanguageMode)
                    mEnglishOnly = mLIMEPref.getLanguageMode(); // Jeremy '12,4,30 restore lanaguage mode from
                                                                // preference.

                if (mPersistentLanguageMode && mEnglishOnly) {
                    mPredictionOn = true;
                    mEnglishOnly = true;
                    // onIM = false; //Jeremy '12,4,29 use mEnglishOnly instead of onIM
                    mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_TEXT,
                            mImeOptions, false, false, false);

                } else {
                    mEnglishOnly = false;
                    initialIMKeyboard(); // '12,4,29 intial chinese IM keybaord
                }
        }

        if (mEnglishOnly && !mPredictionOn) // Jeremy '12,5,20 Only hide candidateview when prediction mode is not on.
            // Jeremy '12,5,6 clear internal composing buffer in forceHideCandiateView
            forceHideCandidateView(); // Jeremy '12,5,6 zero the canidateView height to force hide it for eng/numeric
                                      // keyboard
        else {
            clearComposing(false);// Jeremy '12,5,24 clear the suggesions and also restore the height of fixed
                                  // candaiteview if it's hide before
            // clearSuggestions(); // do this in clearcomposing already.
        }

        mPredicting = false;
        updateShiftKeyState(getCurrentInputEditorInfo());

        // initCandidateView(); //Force the oncreatedcandidate to be called
        // clearComposing(false);

    }

    private void loadSettings() {

        mPersistentLanguageMode = mLIMEPref.getPersistentLanguageMode();
        activeIM = mLIMEPref.getActiveIM();
        hasQuickSwitch = mLIMEPref.getSwitchEnglishModeHotKey();
        mAutoCap = true;

        mPersistentLanguageMode = mLIMEPref.getPersistentLanguageMode();
        mShowArrowKeys = mLIMEPref.getShowArrowKeys();
        mSplitKeyboard = mLIMEPref.getSplitKeyboard();

        disable_physical_selection = mLIMEPref.getDisablePhysicalSelkey();

        auto_commit = mLIMEPref.getAutoCommitValue();
        currentSoftKeyboard = mKeyboardSwitcher.getImKeyboard(activeIM);
    }

    /**
     * Deal with the editor reporting movement of its cursor.
     */
    @Override
    public void onUpdateSelection(int oldSelStart, int oldSelEnd,
            int newSelStart, int newSelEnd, int candidatesStart,
            int candidatesEnd) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
                candidatesStart, candidatesEnd);

        if (DEBUG)
            Log.i(TAG, "onUpdateSelection():oldSelStart" + oldSelStart
                    + " oldSelEnd:" + oldSelEnd
                    + " newSelStart:" + newSelStart + " newSelEnd:" + newSelEnd
                    + " candidatesStart:" + candidatesStart + " candidatesEnd:" + candidatesEnd);

        InputConnection ic = getCurrentInputConnection();

        if (mComposing.length() > 0
                && !(candidatesEnd == candidatesStart) // Jeremy '12,7,2 bug fixed on composition being clear after
                                                       // second word in chrome
                && candidatesStart >= 0 && candidatesEnd > 0 // in composing
                // Verify the composing span matches current mComposing length.
                // When typing fast (especially on Bluetooth keyboards), stale
                // onUpdateSelection callbacks from earlier setComposingText calls
                // can arrive with outdated composing span values, making it look
                // like the cursor moved outside the composing area. Ignore stale callbacks
                // to prevent finishComposingText() from committing the composing
                // text (English letters) as regular text prematurely.
                && (candidatesEnd - candidatesStart) == mComposing.length()) {
            if (newSelStart < candidatesStart || newSelStart > candidatesEnd) { // cursor is moved before or after
                                                                                // composing area

                if (mCandidateList != null)
                    mCandidateList.clear();
                hideCandidateView();

                if (mComposing != null && mComposing.length() > 0) {

                    mComposing.setLength(0);

                    if (ic != null)
                        ic.finishComposingText();
                }
            }
            // Jeremy '13,8,25 setSelection cause inputbox in Chorme failed to input
            // Jeremy '12,5,23 Select the composing text and forbidded moving cursor within
            // the composing text.
            // if (ic != null) ic.setSelection(candidatesStart, candidatesEnd);

        }

    }

    @Override
    public void onUpdateCursorAnchorInfo(CursorAnchorInfo info) {
        if (info == null) return;
        float x = info.getInsertionMarkerHorizontal();
        float top = info.getInsertionMarkerTop();
        float bottom = info.getInsertionMarkerBottom();
        if (!Float.isNaN(x) && !Float.isNaN(bottom)) {
            Matrix matrix = info.getMatrix();
            float[] ptBottom = new float[]{x, bottom};
            matrix.mapPoints(ptBottom);
            mCursorScreenX = (int) ptBottom[0];
            mCursorScreenBottom = (int) ptBottom[1];
            if (!Float.isNaN(top)) {
                float[] ptTop = new float[]{x, top};
                matrix.mapPoints(ptTop);
                mCursorScreenTop = (int) ptTop[1];
            } else {
                mCursorScreenTop = mCursorScreenBottom - (int) (20 * getResources().getDisplayMetrics().density);
            }
            mHasCursorAnchor = true;
        }
    }

    /**
     * This tells us about completions that the editor has determined based on
     * the current text in it. We want to use this in fullscreen mode to show
     * the completions ourself, since the editor can not be seen in that
     * situation.
     */
    @Override
    public void onDisplayCompletions(CompletionInfo[] completions) {
        if (DEBUG)
            Log.i(TAG, "onDisplayCompletions()");
        if (mCompletionOn) {
            mCompletions = completions;
            if (!mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                if (mComposing.length() == 0)
                    updateRelatedPhrase(false);
            }
            if (mEnglishOnly && !mPredictionOn) {
                setSuggestions(buildCompletionList(), false, "");
            }

        }
    }

    /**
     * True if the event comes from a device that is a real (full/alphabetic)
     * keyboard. Built-in tablet buttons (volume, page-turn) and remote page
     * clickers report KEYBOARD_TYPE_NON_ALPHABETIC or no device at all;
     * external keyboards and synthesized virtual-keyboard events report
     * KEYBOARD_TYPE_ALPHABETIC.
     */
    private static boolean isFromAlphabeticKeyboard(KeyEvent event) {
        InputDevice device = event.getDevice();
        return device != null && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC;
    }

    /**
     * This translates incoming hard key events in to edit operations on an
     * InputConnection. It is only needed when using the PROCESS_HARD_KEYS
     * option.
     */
    private boolean translateKeyDown(int keyCode, KeyEvent event) {
        Log.i(TAG, "translateKeyDown(): keyCode=" + keyCode
                + ", mInputView=" + (mInputView != null)
                + ", mCandidateView=" + (mCandidateView != null)
                + ", mEnglishOnly=" + mEnglishOnly);

        // Only treat this key as physical-keyboard typing when it plausibly is:
        // it produces a character, or it is a standard keycode from a real
        // (alphabetic) keyboard device. Hardware buttons on tablets/e-readers -
        // volume rockers, page-turn buttons, BT page clickers - report vendor
        // keycodes from non-keyboard devices; before this guard any such key
        // fell into the onKeyDown() default branch and force-showed the IME
        // window via requestShowSelf() below.
        //
        // The keycode cap is needed because vendor system services inject
        // their own keycodes above the standard range through the virtual
        // keyboard device, which reports KEYBOARD_TYPE_ALPHABETIC and so
        // passes the device check (e.g. Supernote's GestureService injects
        // keycode 310 repeatedly while the side slide bar is long-pressed -
        // resting a palm on the bar while handwriting popped up the panel).
        boolean producesChar = event.getUnicodeChar() != 0;
        boolean standardKeyboardKey = isFromAlphabeticKeyboard(event)
                && keyCode <= KeyEvent.KEYCODE_PROFILE_SWITCH;
        if (!producesChar && !standardKeyboardKey)
            return false;

        boolean wasPhysicalKeyPressed = hasPhysicalKeyPressed;
        hasPhysicalKeyPressed = true;

        if (!wasPhysicalKeyPressed && mInputView != null) {
            // First physical key press: hide the soft keyboard but keep the IME window.
            mInputView.closing();
            mInputView.setVisibility(View.GONE);
            // Force the IME window to show so the candidate bar can be displayed.
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                requestShowSelf(InputMethodManager.SHOW_FORCED);
            }
            updateInputViewShown();
        }

        // If user use the physical keyboard then not fixed the candidate view also use
        // the tranparent background
        mFixedCandidateViewOn = false;
        if (mCandidateView != null) {
            mCandidateView.setTransparentCandidateView(false);
        }

        if (DEBUG)
            Log.i(TAG, "translateKeyDown() LIMEMetaKeyKeyListener.getMetaState(mMetaState) = "
                    + Integer.toHexString(LIMEMetaKeyKeyListener.getMetaState(mMetaState))
                    + ", event.getMetaState()" + Integer.toHexString(event.getMetaState()));

        int metaState;
        if (mLIMEPref.getPhysicalKeyboardType().equals("standard"))
            metaState = event.getMetaState();
        else
            metaState = LIMEMetaKeyKeyListener.getMetaState(mMetaState);

        int c = event.getUnicodeChar(metaState);

        InputConnection ic = getCurrentInputConnection();

        /// Jeremy '12,4,1 XPERIA Pro force translating special keys
        if (mLIMEPref.getPhysicalKeyboardType().equals("xperiapro")) {
            boolean isShift = LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                    LIMEMetaKeyKeyListener.META_SHIFT_ON) > 0;
            switch (keyCode) {
                case KeyEvent.KEYCODE_AT:
                    if (isShift)
                        c = '/';
                    else
                        c = '!';
                    break;
                case KeyEvent.KEYCODE_APOSTROPHE:
                    if (isShift)
                        c = '"';
                    else
                        c = '\'';
                    break;
                case KeyEvent.KEYCODE_GRAVE:
                    if (isShift)
                        c = '~';
                    else
                        c = '`';
                    break;
                case KeyEvent.KEYCODE_COMMA:
                    if (isShift)
                        c = '?';
                    else
                        c = '.';
                    break;
                case KeyEvent.KEYCODE_PERIOD:
                    if (isShift)
                        c = '>';
                    else
                        c = '@';
                    break;

            }
        }

        if (c == 0 || ic == null) {
            return false;
        }

        // Compact code by Jeremy '10, 3, 27
        if (keyCode == 59) { // Translate shift as -1
            c = -1;
        }
        if (c != -1 && (c & KeyCharacterMap.COMBINING_ACCENT) != 0) {
            c = c & KeyCharacterMap.COMBINING_ACCENT_MASK;
        }
        onKey(c, null);
        return true;
    }

    /**
     * Physical KeyBoard Event Handler Use this to monitor key events being
     * delivered to the application. We get first crack at them, and can either
     * resume them or let them continue to the app.
     */
    @Override
    public boolean onKeyDown(int keyCode, @NonNull KeyEvent event) {
        // Clean code by jeremy '11,8,22
        if (DEBUG)
            Log.i(TAG, "OnKeyDown():keyCode:" + keyCode
                    + ", mComposing = " + mComposing
                    + ", hasMenuPress = " + hasMenuPress
                    + ", hasCtrlPress = " + hasCtrlPress
                    + ", isCtrlPressed = " + event.isCtrlPressed()
                    + ", hasShiftPress = " + hasShiftPress
                    + ", onlyShiftPress = " + onlyShiftPress
                    + ", hasWinPress = " + hasWinPress
                    + ", event.getEventTime() -  event.getDownTime()" + (event.getEventTime() - event.getDownTime())
                    + ", event.getRepeatCount()" + event.getRepeatCount()
                    + ", event.getMetaState()" + Integer.toHexString(event.getMetaState()));

        mKeydownEvent = new KeyEvent(event);
        // Record key pressed time and set key processed flags(key down, for physical
        // keys)
        // Jeremy '11,8,22 using getRepeatCount from event to set processed flags
        if (event.getRepeatCount() == 0) {// !keydown) {
            // keyPressTime = System.currentTimeMillis();
            // keydown = true;
            hasKeyProcessed = false;
            hasMenuProcessed = false; // only do this on first keydown event
            hasEnterProcessed = false;
            hasSpaceProcessed = false;
            hasSymbolEntered = false;
            // Jeremy '15,5,30 for physical keyboard
            onlyShiftPress = false;
            lastKeyCtrl = false;
            spaceKeyPress = false;
        }

        switch (keyCode) {
            // Jeremy '11,5,29 Bypass search and menu combination keys.
            case KeyEvent.KEYCODE_MENU:

                hasMenuPress = true;
                break;
            // Add by Jeremy '10, 3, 29. DPAD selection on candidate view
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                // Log.i("ART","select:"+1);
                if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    mCandidateView.selectNext();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                // Log.i("ART","select:"+2);
                if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    mCandidateView.selectPrev();
                    return true;
                }
                break;
            // Jeremy '11,8,28 for expanded canddiateviewi
            case KeyEvent.KEYCODE_DPAD_UP:
                // Log.i("ART","select:"+2);
                if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    mCandidateView.selectPrevRow();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                // Log.i("ART","select:"+2);
                if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    mCandidateView.selectNextRow();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
                // Log.i("ART","select:"+3);
                if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    pickHighlightedCandidate();
                    return true;
                }
                break;
            // Add by Jeremy '10,3,26, process metakey with
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                hasShiftPress = true;
                onlyShiftPress = true;
                mMetaState = LIMEMetaKeyKeyListener.handleKeyDown(mMetaState, keyCode, event);
                break;
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
                mMetaState = LIMEMetaKeyKeyListener.handleKeyDown(mMetaState, keyCode, event);
                break;
            case MY_KEYCODE_CTRL_LEFT:
            case MY_KEYCODE_CTRL_RIGHT:
                hasCtrlPress = true;
                lastKeyCtrl = true;
                break;
            case MY_KEYCODE_WINDOWS_START:
                hasWinPress = true;
                break;
            case MY_KEYCODE_ESC:
            case KeyEvent.KEYCODE_BACK:
                // The InputMethodService already takes care of the back
                // key for us, to dismiss the input method if it is shown.
                // However, our keyboard could be showing a pop-up window
                // that back should dismiss, so we first allow it to do that.

                if (event.getRepeatCount() == 0) {
                    if (mInputView != null && mInputView.handleBack()) {
                        Log.i(TAG, "KEYCODE_BACK mInputView handled the backed key");
                        return true;
                    }
                    // Jeremy '12,4,8 rewrite the logic here
                    // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                    // TODO: need to recheck here.
                    else if (!mEnglishOnly
                            && hasCandidatesShown
                            && (mComposing.length() > 0
                                    || (selectedCandidate != null && !selectedCandidate.isComposingCodeRecord()
                                            && !hasChineseSymbolCandidatesShown))) {
                        if (DEBUG)
                            Log.i(TAG, "KEYCODE_BACK clearcomposing only.");
                        clearComposing(false);
                        return true;
                    } else if (!mEnglishOnly && hasCandidatesShown) { // Jeremy '12,6,13
                        hideCandidateView();
                        return true;
                    }

                }
                if (DEBUG)
                    Log.i(TAG, "KEYCODE_BACK return to super.");

                break;

            case KeyEvent.KEYCODE_DEL:
                // Special handling of the delete key: if we currently are
                // composing text for the user, we want to modify that instead
                // of let the application to the delete itself.
                hasPhysicalKeyPressed = true;
                onKey(LIMEBaseKeyboard.KEYCODE_DELETE, null);
                mConsumedKeyCodes.add(keyCode);
                return true;

            case KeyEvent.KEYCODE_ENTER:
                // Let the underlying text editor always handle these, if return
                // false from takeSelectedSuggestion().
                // Process enter for candidate view selection in OnKeyUp() to block
                // the real enter afterward.
                // return false;
                // Log.i("ART", "physical keyboard:"+ keyCode);
                mMetaState = LIMEMetaKeyKeyListener.adjustMetaAfterKeypress(mMetaState);
                setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState();
                if (!mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                    if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                        boolean hadComposing = mComposing.length() > 0;
                        if (pickHighlightedCandidate()) {
                            if (hadComposing) {
                                // Commit composing AND let the real Enter
                                // through to the editor (newline/action).
                                CrashLog.write("LU enter composing commit+newline physical");
                                hasEnterProcessed = false;
                                break;
                            }
                            hasEnterProcessed = true;
                            return true;
                        } else {
                            hideCandidateView();
                            break;
                        }
                    }
                } else if (// mLIMEPref.getEnglishPrediction() &&
                mPredictionOn && mLIMEPref.getEnglishPredictionOnPhysicalKeyboard()) {
                    resetTempEnglishWord();
                    this.updateEnglishPrediction();
                    break;
                } else // Jeremy '12',7,1 bug fixed on english mode enter not functioning in chrome
                    break;

                /*
                 * case MY_KEYCODE_ESC:
                 * //Jeremy '11,9,7 treat esc as back key
                 * //Jeremy '11,8,14
                 * clearComposing();
                 * InputConnection ic=getCurrentInputConnection();
                 * if(ic!=null) ic.commitText("", 0);
                 * return true;
                 */

            case KeyEvent.KEYCODE_SPACE:
                spaceKeyPress = true;
                hasQuickSwitch = mLIMEPref.getSwitchEnglishModeHotKey();
                // If user enable Quick Switch Mode control then check if has
                // Shift+Space combination
                // '11,5,13 Jeremy added Ctrl-space switch chi/eng
                // '11,6,18 Jeremy moved from on_KEY_UP
                // '12,4,29 Jeremy add hasWinPress + space to switch chi/eng (earth key on zippy
                // keyboard)
                // '12,5,8 Jeremy add send the space key to onKey with translatekeydown for
                // candidate processing if it's not switching chi/eng
                if ((hasQuickSwitch && hasShiftPress) || hasCtrlPress || hasMenuPress || hasWinPress
                        || event.isCtrlPressed()) {
                    if (!hasWinPress)
                        this.switchChiEng(); // Jeremy '12,5,20 move hasWinPress to winstartkey in onkeyUp()
                    if (hasMenuPress)
                        hasMenuProcessed = true;
                    hasSpaceProcessed = true;
                    return true;
                } else {
                    boolean handled = translateKeyDown(keyCode, event);
                    if (handled)
                        mConsumedKeyCodes.add(keyCode);
                    return handled;
                }

            case MY_KEYCODE_SWITCH_CHARSET: // experia pro earth key
            case 1000: // milestone chi/eng key
                switchChiEng();
                break;
            case KeyEvent.KEYCODE_SYM:
            case KeyEvent.KEYCODE_AT:
                // Jeremy '11,8,22 use begintime and eventtime in event to see if long-pressed
                // or not.
                if (!hasKeyProcessed
                        && event.getRepeatCount() > 0
                        && event.getEventTime() - event.getDownTime() > mLongPressKeyTimeout) {
                    // && System.currentTimeMillis() - keyPressTime > mLongPressKeyTimeout){
                    switchChiEng();
                    hasKeyProcessed = true;
                }
                return true;
            case KeyEvent.KEYCODE_TAB: // Jeremy '12.6,22 Force bypassing tab processing to super if not on milestone 2
                                       // with alt on (alt+tab = ~ on milestone2)
                if (!(LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                        LIMEMetaKeyKeyListener.META_ALT_ON) > 0
                        && mLIMEPref.getPhysicalKeyboardType().equals("milestone2")))
                    break;
            // System keys: pass to framework, don't treat as physical keyboard character input
            case KeyEvent.KEYCODE_VOLUME_UP:
            case KeyEvent.KEYCODE_VOLUME_DOWN:
            case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_POWER:
            case KeyEvent.KEYCODE_CAMERA:
            case KeyEvent.KEYCODE_FOCUS:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                break;
            default:
                if (!(hasCtrlPress || event.isCtrlPressed() || hasMenuPress)) {
                    if (translateKeyDown(keyCode, event)) {
                        if (DEBUG)
                            Log.i(TAG, "Onkeydown():tranlatekeydown:true");
                        mConsumedKeyCodes.add(keyCode);
                        return true;
                    }
                }

        }

        if ((hasCtrlPress || hasMenuPress) && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
            int primaryKey = event.getUnicodeChar(LIMEMetaKeyKeyListener.getMetaState(mMetaState));
            char t = (char) primaryKey;

            if (hasCtrlPress && // Only working with ctrl Jeremy '11,8,22
                    mCandidateList != null && mCandidateList.size() > 0
                    && mCandidateView != null && hasCandidatesShown) {
                switch (keyCode) {
                    case 8:
                        this.pickCandidateManually(0);
                        return true;
                    case 9:
                        this.pickCandidateManually(1);
                        return true;
                    case 10:
                        this.pickCandidateManually(2);
                        return true;
                    case 11:
                        this.pickCandidateManually(3);
                        return true;
                    case 12:
                        this.pickCandidateManually(4);
                        return true;
                    case 13:
                        this.pickCandidateManually(5);
                        return true;
                    case 14:
                        this.pickCandidateManually(6);
                        return true;
                    case 15:
                        this.pickCandidateManually(7);
                        return true;
                    case 16:
                        this.pickCandidateManually(8);
                        return true;
                    case 7:
                        this.pickCandidateManually(9);
                        return true;
                }
            }
            if ((mComposing == null || mComposing.length() == 0)) {
                // Jeremy '11,8,21. Ctrl-/ to fetch full-shaped chinese symbols1 in
                // candidateview.
                if (t == '/') {
                    if (hasMenuPress)
                        hasMenuProcessed = true;
                    updateChineseSymbol();
                    return true;
                }
                // 27.May.2011 Art : when user click Ctrl + Symbol or number then send Chinese
                // Symobl Characters
                String s = ChineseSymbol.getSymbol(t);
                if (s != null) {
                    clearSuggestions();
                    getCurrentInputConnection().commitText(s, 0);
                    luRecordCommit(s);
                    hasSymbolEntered = true;
                    if (hasMenuPress)
                        hasMenuProcessed = true;
                    return true;

                }
            }
        }

        return super.onKeyDown(keyCode, event);
    }

    private void resetTempEnglishWord() {
        tempEnglishWord.delete(0, tempEnglishWord.length());
        tempEnglishList.clear();
    }

    private void setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState() {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) {
            int clearStatesFlags = 0;
            if (LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                    LIMEMetaKeyKeyListener.META_ALT_ON) == 0)
                clearStatesFlags += KeyEvent.META_ALT_ON;
            if (LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                    LIMEMetaKeyKeyListener.META_SHIFT_ON) == 0)
                clearStatesFlags += KeyEvent.META_SHIFT_ON;
            if (LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                    LIMEMetaKeyKeyListener.META_SYM_ON) == 0)
                clearStatesFlags += KeyEvent.META_SYM_ON;
            ic.clearMetaKeyStates(clearStatesFlags);
        }
    }

    /**
     * Use this to monitor key events being delivered to the application. We get
     * first crack at them, and can either resume them or let them continue to
     * the app.
     */
    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent event) {
        if (DEBUG)
            Log.i(TAG, "OnKeyUp():keyCode:" + keyCode
                    + ", mComposing = " + mComposing
                    + ", hasCtrlPress:" + hasCtrlPress
                    + ", hasWinPress:" + hasWinPress
                    + ", hasShiftPress = " + hasShiftPress
                    + ", event.getEventTime() -  event.getDownTime()" + (event.getEventTime() - event.getDownTime())

            );

        switch (keyCode) {
            // Jeremy '11,5,29 Bypass search and menu keys.
            // case KeyEvent.KEYCODE_SEARCH:
            // hasSearchPress = false;
            // if(hasSearchProcessed) return true;
            // break;
            case KeyEvent.KEYCODE_CAPS_LOCK:
                // Modified by Art 20130607
                // to switch the cap lock mode
                toggleCapsLock();
            case KeyEvent.KEYCODE_MENU:
                hasMenuPress = false;
                if (hasMenuProcessed)
                    return true;
                break;
            // */------------------------------------------------------------------------
            // Modified by Jeremy '10, 3,12
            // keep track of alt state with mHasAlt.
            // Modified '10, 3, 24 for bug fix and alt-lock implementation
            case KeyEvent.KEYCODE_SHIFT_LEFT:
            case KeyEvent.KEYCODE_SHIFT_RIGHT:
                hasShiftPress = false;
                mMetaState = LIMEMetaKeyKeyListener.handleKeyUp(mMetaState, keyCode, event);
                // '11,8,28 Jeremy popup keyboard picker instead of nextIM when onIM
                // '11,5,14 Jeremy ctrl-shift switch to next available keyboard;
                // '11,5,24 blocking switching if full-shape symbol
                if (!hasSymbolEntered && !mEnglishOnly && (hasMenuPress || hasCtrlPress)) { // Jeremy '12,4,29 use
                                                                                            // mEnglishOnly instead of
                                                                                            // onIM
                    // nextActiveKeyboard(true);
                    showIMPicker(); // Jeremy '11,8,28
                    if (hasMenuPress) {
                        hasMenuProcessed = true;
                        hasMenuPress = false;
                    }
                    mMetaState = LIMEMetaKeyKeyListener.adjustMetaAfterKeypress(mMetaState);
                    setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState();
                    return true;
                } else if (mLIMEPref.getShiftSwitchEnglishMode() && onlyShiftPress) {
                    this.switchChiEng();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_ALT_LEFT:
            case KeyEvent.KEYCODE_ALT_RIGHT:
                mMetaState = LIMEMetaKeyKeyListener.handleKeyUp(mMetaState, keyCode, event);
                break;
            case MY_KEYCODE_CTRL_LEFT:
            case MY_KEYCODE_CTRL_RIGHT:
                hasCtrlPress = false;
                break;
            case MY_KEYCODE_WINDOWS_START:
                if (hasSpaceProcessed) // Jeremy '12,5,20 long press to show IM picker, switch chi/eng otherwise for
                                       // the win+space or earth key on zippy
                    if (event.getEventTime() - event.getDownTime() > mLongPressKeyTimeout)
                        showIMPicker();
                    else
                        switchChiEng();
                hasWinPress = false;
                break;
            case KeyEvent.KEYCODE_ENTER:
                // Add by Jeremy '10, 3 ,29. Pick selected selection if candidates
                // shown.
                // Does not block real enter after select the suggestion. !! need
                // fix here!!
                // Let the underlying text editor always handle these, if return
                // false from takeSelectedSuggestion().

                if (hasEnterProcessed) {
                    return true;
                }
                // Jeremy '10, 4, 12 bug fix on repeated enter.
                break;

            case KeyEvent.KEYCODE_SYM:
            case KeyEvent.KEYCODE_AT:
                if (hasKeyProcessed) { // (keyPressTime != 0
                    // && System.currentTimeMillis() - keyPressTime > 700) {
                    // switchChiEng(); // Jeremy '11,8,15 moved to onKeyDown()
                    return true;
                } else if (LIMEMetaKeyKeyListener.getMetaState(mMetaState,
                        LIMEMetaKeyKeyListener.META_SHIFT_ON) > 0 && !mEnglishOnly // Jeremy '12,4,29 use mEnglishOnly
                                                                                   // instead of onIM
                        && !mLIMEPref.getPhysicalKeyboardType().equals("xperiapro")) { // '12,4,1 Jeremy XPERIA Pro does
                                                                                       // not use this key as @
                    // alt-@ is conflict with symbol input thus altered to shift-@ Jeremy '11,8,15
                    // alt-@ switch to next active keyboard.
                    // nextActiveKeyboard(true);
                    showIMPicker(); // Jeremy '11,8,28
                    mMetaState = LIMEMetaKeyKeyListener.adjustMetaAfterKeypress(mMetaState);
                    setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState();
                    return true;
                    // Long press physical @ key to swtich chn/eng
                } else if ((!mEnglishOnly || mPredictionOn)
                        && translateKeyDown(keyCode, event)) {
                    return true;
                } else {
                    translateKeyDown(keyCode, event);
                    super.onKeyDown(keyCode, mKeydownEvent);
                }
                break;

            case KeyEvent.KEYCODE_SPACE:
                // Jeremy move the chi/eng switching to on_KEY_UP '11,6,18

                if (!spaceKeyPress && lastKeyCtrl) { // missing space down event when ctrl-space is pressed
                    this.switchChiEng();
                    return true;
                }

                if (hasSpaceProcessed)
                    return true;
                // fall through to default
            default:
                // Consume key-up events for keys that were consumed in onKeyDown
                // to prevent them from being forwarded to the application
                if (mConsumedKeyCodes.remove(keyCode)) {
                    return true;
                }
        }
        // Update metakeystate of IC maintained by MetaKeyKeyListerner
        // setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState(); moved to OnKey
        // by jeremy '12,6,13

        if (DEBUG)
            Log.i(TAG, "OnKeyUp():keyCode:" + keyCode
                    + ";hasCtrlPress:" + hasCtrlPress
                    + ";hasWinPress:" + hasWinPress
                    + ", event.getEventTime() -  event.getDownTime()" + (event.getEventTime() - event.getDownTime())
                    + " call super.onKeyUp()");

        return super.onKeyUp(keyCode, event);
    }

    /**
     * Helper function to commit any text being composed in to the editor.
     */
    private void commitTyped(InputConnection ic) {
        if (DEBUG)
            Log.i(TAG, "commitTyped()");
        if (selectedCandidate == null)
            return;
        try {
            if ((mComposing.length() > 0 // denotes composing just finished
                    || !selectedCandidate.isComposingCodeRecord()) // commit selected candidate if it is not the
                                                                   // composing text. '15,6,4 Jeremy (like related
                                                                   // phrase or English suggestions)
                    && !LIMEUtilities.isUnicodeSurrogate(selectedCandidate.getWord())) { // check if it's surrogate
                                                                                         // characters (emoji) '15,7,19
                                                                                         // Jeremy

                if (!mEnglishOnly
                        || !selectedCandidate.isComposingCodeRecord()
                        || !selectedCandidate.isEnglishSuggestionRecord()) { // Jeremy '12,4,29 use mEnglishOnly instead
                                                                             // of onIM
                    if (selectedCandidate != null && selectedCandidate.getWord() != null
                            && !selectedCandidate.getWord().equals("")) {

                        int firstMatchedLength = 1;

                        if (selectedCandidate.getCode() == null
                                || selectedCandidate.getCode().equals("")) {
                            firstMatchedLength = 1;
                        }

                        String wordToCommit = selectedCandidate.getWord();

                        if (selectedCandidate != null
                                && selectedCandidate.getCode() != null
                                && selectedCandidate.getWord() != null) {
                            if (selectedCandidate
                                    .getCode()
                                    .toLowerCase(Locale.US)
                                    .equals(selectedCandidate.getWord()
                                            .toLowerCase(Locale.US))) {
                                firstMatchedLength = 1;

                            }
                        }

                        if (DEBUG)
                            Log.i(TAG, "commitTyped() committed Length="
                                    + firstMatchedLength);

                        // Do hanConvert before commit
                        // '10, 4, 17 Jeremy
                        if (mLIMEPref.getHanCovertOption() == 0) {
                            if (ic != null)
                                ic.commitText(wordToCommit, firstMatchedLength);
                            luRecordCommit(wordToCommit);
                            if (mLIMEPref.shouldShowTypedWord()) {
                                candidateHintAddWord(wordToCommit);
                            }
                        } else {
                            if (mLIMEPref.getHanConvertNotify()) {

                                Calendar now = Calendar.getInstance();

                                long nowvalue = now.getTimeInMillis();
                                long storevalue = mLIMEPref.getParameterLong("han_notify_interval", 0);

                                // 1 minute idle time
                                if (nowvalue - storevalue > 60000) {
                                    if (mLIMEPref.getHanCovertOption() == 1) {
                                        Toast.makeText(this, R.string.han_convert_ts, Toast.LENGTH_SHORT).show();
                                    } else if (mLIMEPref.getHanCovertOption() == 2) {
                                        Toast.makeText(this, R.string.han_convert_st, Toast.LENGTH_SHORT).show();
                                    }
                                }

                                mLIMEPref.setParameter("han_notify_interval", now.getTimeInMillis());
                            }
                            if (ic != null) {
                                String converted = SearchSrv.hanConvert(wordToCommit);
                                ic.commitText(converted, firstMatchedLength);
                                luRecordCommit(converted);
                            }
                        }

                        // Art '30,Sep,2011 when show related then clear composing
                        if (currentSoftKeyboard.contains("wb") || selectedCandidate.isEmojiRecord()
                                || selectedCandidate.isChinesePunctuationSymbolRecord()) {
                            clearComposing(true);
                        }

                        // Jeremy '11,7,28 for continuous typing (LD)
                        // Jeremy '12,6,2 get real committed code length from searchserver
                        boolean composingNotFinish = false;
                        // Jeremy '15,6,2 retrieve real code length with selectedCandidate using exact
                        // code match stack in search server
                        int committedCodeLength = SearchSrv.getRealCodeLength(selectedCandidate, mComposing.toString());

                        if (DEBUG)
                            Log.i(TAG, "commitTyped(): committedCodeLength = " + committedCodeLength);

                        if (mComposing.length() > selectedCandidate.getCode().length()) {
                            composingNotFinish = true;
                        }

                        boolean shouldUpdateCandidates = false;
                        if (composingNotFinish) {
                            if (LDComposingBuffer.length() == 0) {
                                // starting LD process
                                LDComposingBuffer = mComposing.toString();
                                if (DEBUG)
                                    Log.i(TAG, "commitTyped():starting LD process, LDBuffer=" + LDComposingBuffer +
                                            ". just committed code= '" + selectedCandidate.getCode() + "'");
                                SearchSrv.addLDPhrase(selectedCandidate, false);
                            } else {
                                // Continuous LD process
                                if (DEBUG)
                                    Log.i(TAG, "commitTyped():Continuous LD process, LDBuffer='" + LDComposingBuffer +
                                            "'. just committed code=" + selectedCandidate.getCode());
                                SearchSrv.addLDPhrase(selectedCandidate, false);
                            }
                            mComposing = mComposing.delete(0, committedCodeLength);
                            if (DEBUG)
                                Log.i(TAG, "commitTyped(): trimmed mComposing = '" + mComposing + "', " +
                                        "+ mComposing.length = " + mComposing.length());

                            if (!mComposing.toString().equals(" ")) {
                                if (mComposing.toString().startsWith(" "))
                                    mComposing = mComposing.deleteCharAt(0);
                                if (DEBUG)
                                    Log.i(TAG, "commitTyped(): new mComposing:'" + mComposing + "'");
                                if (mComposing.length() > 0) { // Jeremy '12,7,11 only fetch remaining composing when
                                                               // length >0
                                    if (ic != null && mPredictionOn)
                                        luSetComposingText(ic, mComposing);
                                    shouldUpdateCandidates = true;
                                }
                            }
                        } else {

                            if (LDComposingBuffer.length() > 0) {// &&
                                                                 // LDComposingBuffer.contains(mComposing.toString())){
                                // Ending continuous LD process (last of LD process)
                                if (DEBUG)
                                    Log.i(TAG, "commitTyped():Ending LD process, LDBuffer=" + LDComposingBuffer +
                                            ". just committed code=" + selectedCandidate.getCode());
                                LDComposingBuffer = "";
                                SearchSrv.addLDPhrase(selectedCandidate, true);
                            } else if (LDComposingBuffer.length() > 0) {
                                // LD process interrupted.
                                if (DEBUG)
                                    Log.i(TAG, "commitTyped():LD process interrupted, LDBuffer=" + LDComposingBuffer +
                                            ". just committed code=" + selectedCandidate.getCode());
                                LDComposingBuffer = "";
                                SearchSrv.addLDPhrase(null, true);
                            }

                        }

                        // Jeremy '13,1,10 do update score and reverse lookup after updateRelatedPhrase
                        // to shorten the time user see related candidates after select a candidate.
                        if (shouldUpdateCandidates) {
                            updateCandidates();
                        } else {
                            committedCandidate = new Mapping(selectedCandidate);
                            selectedCandidate = null;
                            clearComposing(false);
                            updateRelatedPhrase(false);

                            if (committedCandidate != null && committedCandidate.getWord() != null) {
                                SearchSrv.learnRelatedPhraseAndUpdateScore(committedCandidate);

                                // do reverse lookup and display notification if required.
                                SearchSrv.getCodeListStringFromWord(committedCandidate.getWord());
                            }
                        }

                    } else {
                        if (ic != null) {
                            ic.commitText(mComposing, mComposing.length());
                            luRecordCommit(mComposing.toString());
                        }

                    }
                } else { // English mode or composing code or English run-time suggestion
                    if (ic != null) {
                        ic.commitText(mComposing, mComposing.length());
                        luRecordCommit(mComposing.toString());
                        if (!mEnglishOnly)
                            clearComposing(false);
                    }

                }

            } else if (LIMEUtilities.isUnicodeSurrogate(selectedCandidate.getWord())) { // Jeremy '15,7,16
                ic.commitText(selectedCandidate.getWord(), 1);
                luRecordCommit(selectedCandidate.getWord());
                clearComposing(false);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Candidate Hint Handlings -- Start
     */
    private static final int HINT_COUNT = 5;
    private static final int HIDE_HINT_INTERVAL = 1000 * 5;
    private Timer timer = null;
    private String hint = "";

    private void candidateHintAddWord(String word) {
        candidateHintView.setVisibility(View.VISIBLE);
        if (mCandidateView != null) {
            candidateHintView.setTextColor(mCandidateView.mColorNormalText);
        }

        String newHint = hint + word;
        if (newHint.length() > HINT_COUNT) {
            candidateHintView.setText(newHint.substring(newHint.length() - HINT_COUNT));
        } else {
            candidateHintView.setText(newHint);
        }
        hint = candidateHintView.getText().toString();

        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        timer = new Timer();
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                clearCandidateHint();
                timer = null;
            }

        }, HIDE_HINT_INTERVAL);
    }

    private void candidateHintAddComposing(String composingText) {
        if (mCandidateView != null) {
            candidateHintView.setTextColor(mCandidateView.mColorNormalText);
        }
        candidateHintView.post(() -> {
            candidateHintView.setVisibility(View.VISIBLE);
            candidateHintView.setText(hint + composingText);
            if (timer != null) {
                timer.cancel();
                timer = null;
            }
            timer = new Timer();
            timer.schedule(new TimerTask() {
                @Override
                public void run() {
                    clearCandidateHint();
                    timer = null;
                }

            }, HIDE_HINT_INTERVAL);
        });
    }

    private void clearCandidateHint() {
        candidateHintView.post(() -> {
            candidateHintView.setText("");
            hint = "";
        });
    }

    private void candidateHintDeleteWord() {
        String currentHint = candidateHintView.getText().toString();
        if (currentHint.length() > 0) {
            candidateHintView.setText(currentHint.substring(0, currentHint.length() - 1));
        }
    }

    /**
     * Candidate Hint Handlings -- End
     */

    /**
     * Helper to update the shift state of our keyboard based on the initial
     * editor state.
     */
    public void updateShiftKeyState(EditorInfo attr) {
        if (DEBUG)
            Log.i(TAG, "updateShiftKeyState() ");
        InputConnection ic = getCurrentInputConnection();
        if (attr != null && mInputView != null
                && mKeyboardSwitcher.isAlphabetMode() && ic != null) {
            int caps = 0;
            EditorInfo ei = getCurrentInputEditorInfo();
            if (mAutoCap && ei != null && ei.inputType != EditorInfo.TYPE_NULL) {
                caps = ic.getCursorCapsMode(attr.inputType);
            }
            mInputView.setShifted(mCapsLock || caps != 0);
        } else {
            if (!mCapsLock && mHasShift) {
                mKeyboardSwitcher.toggleShift();
                mHasShift = false;
            }
        }

    }

    private boolean isValidLetter(int code) {
        return Character.isLetter(code);
    }

    private boolean isValidDigit(int code) {
        return Character.isDigit(code);
    }

    private boolean isValidSymbol(int code) {
        String checkCode = String.valueOf((char) code);
        // code has to < 256, a ascii character
        return code < 256 && checkCode.matches(".*?[^A-Z]")
                && checkCode.matches(".*?[^a-z]")
                && checkCode.matches(".*?[^0-9]") && code != 32;
    }

    /**
     * Helper to send a key down / key up pair to the current editor.
     */
    private void keyDownUp(int keyEventCode, boolean sendToSelf) {
        InputConnection ic = getCurrentInputConnection();

        long eventTime = SystemClock.uptimeMillis();
        KeyEvent downEvent = new KeyEvent(eventTime, eventTime,
                KeyEvent.ACTION_DOWN, keyEventCode, 0, 0, 0, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
        KeyEvent upEvent = new KeyEvent(SystemClock.uptimeMillis(), eventTime,
                KeyEvent.ACTION_UP, keyEventCode, 0, 0, 0, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
        if (sendToSelf) { // Jeremy '12,5,23 send to this.onKeyDown and onKeyUp if sendToSelf is true.
            if (!this.onKeyDown(keyEventCode, downEvent) && ic != null)
                ic.sendKeyEvent(downEvent);
            if (!this.onKeyUp(keyEventCode, upEvent) && ic != null)
                ic.sendKeyEvent(upEvent);

        } else if (ic != null) {
            ic.sendKeyEvent(downEvent);
            ic.sendKeyEvent(upEvent);
        }

    }

    public void onKey(int primaryCode, int[] keyCodes) {
        onKey(primaryCode, keyCodes, 0, 0);
    }

    public void onKey(int primaryCode, int[] keyCodes, int x, int y) {
        if (DEBUG)
            Log.i(TAG, "OnKey(): primaryCode:" + primaryCode
                    + " hasShiftPress:" + hasShiftPress);

        // Modified by Art
        // This is to fixed the CapsLock issue on Physical keyboard
        if (mCapsLock) {
            if (primaryCode >= 97 && primaryCode <= 122) {
                primaryCode -= 32;
            }
        }
        // Adjust metakeystate on printed key pressed.
        if (hasPhysicalKeyPressed) { // Jeremy '12,6,11 moved from handleCharacter()
            mMetaState = LIMEMetaKeyKeyListener.adjustMetaAfterKeypress(mMetaState);
            setInputConnectionMetaStateAsCurrentMetaKeyKeyListenerState(); // Jeremy '12,6,13 moved from OnkeyUP by
                                                                           // Jeremy '12,6,13
            if (DEBUG)
                Log.i(TAG, "onKey(): adjustMetaAfterKeypress()");

        }

        if (mLIMEPref.getEnglishPrediction()
                && primaryCode != LIMEBaseKeyboard.KEYCODE_DELETE) {

            // Check if input character not valid English Character then reset
            // temp english string
            if (!Character.isLetter(primaryCode) && mEnglishOnly) {

                // Jeremy '11,6,10. Select english suggestion with shift+123457890
                if (hasPhysicalKeyPressed && (mCandidateView != null && hasCandidatesShown)) { // Replace
                                                                                               // isCandidateShown()
                                                                                               // with
                                                                                               // hasCandidatesShown by
                                                                                               // Jeremy '12,5,6
                    if (handleSelkey(primaryCode)) {
                        return;
                    }
                    resetTempEnglishWord();
                    if (!hasCtrlPress)
                        clearSuggestions(); // Jeremy '12,4,29 moved from resetcandidateBar
                }

            }
        }

        // Handle English/Lime Keyboard switch
        if (!mEnglishFlagShift
                && (primaryCode == LIMEBaseKeyboard.KEYCODE_SHIFT)) {
            mEnglishFlagShift = true;
        }
        if (primaryCode <= -210 && primaryCode >= -216) { // Lu V25.9: bottom-row z x c v b n m custom long-press string
            String[] bottomKeys = {"z", "x", "c", "v", "b", "n", "m"};
            String letter = bottomKeys[-210 - primaryCode];
            String custom = android.preference.PreferenceManager
                    .getDefaultSharedPreferences(this)
                    .getString("lu_bottom_" + letter, "");
            // Log key + length only: the string may be an e-mail address.
            CrashLog.write("BOTTOM long-press " + letter + " len="
                    + (custom == null ? 0 : custom.trim().length()));
            if (custom != null && !custom.trim().isEmpty()) commitText(custom.trim());
        } else if (primaryCode == -201 || primaryCode == -202 || primaryCode == '(' || primaryCode == ')') { // Lu V15: J/L long-press parens, custom codes like timestamp -200, direct commit
            String paren = (primaryCode == -201 || primaryCode == '(') ? "(" : ")";
            CrashLog.write("PAREN commit " + paren + " code=" + primaryCode);
            commitText(paren);
        } else if (primaryCode == -203 || primaryCode == -204 || primaryCode == -205) { // Lu V20: U/O/P long-press @ _ -, direct commit like parens/time
            commitText(primaryCode == -203 ? "@" : primaryCode == -204 ? "_" : "-");
        } else if (primaryCode == -200 || primaryCode == -220 || primaryCode == -221) {
            // Lu: t long-press/swipe timestamp is ONE commit = ONE
            // history step; Undo must retract the whole string.
            String fmt = primaryCode == -200 ? "yyyyMMddHHmm"
                    : primaryCode == -220 ? "yyyyMMdd" : "HHmm";
            String ts = new java.text.SimpleDateFormat(fmt, java.util.Locale.US).format(new java.util.Date());
            CrashLog.write("LU t-commit code=" + primaryCode + " len=" + ts.length() + " one-step");
            commitText(ts);
        } else if (primaryCode == -222 || primaryCode == -223 || primaryCode == -224) {
            // Lu V25.11.25: Shift swipe-up / long-press / swipe-down = caps lock
            luCapsLockOn(primaryCode == -222 ? "shift-swipe-up"
                    : primaryCode == -223 ? "shift-long-press" : "shift-swipe-down");
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_DELETE) {
            handleBackspace();
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_SHIFT) {
            if (DEBUG)
                Log.i(TAG, "OnKey():KEYCODE_SHIFT");
            if (!(!hasPhysicalKeyPressed && hasDistinctMultitouch))
                handleShift();
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_DONE) {// long press on options and shift
            handleClose();
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_UP) {
            keyDownUp(KeyEvent.KEYCODE_DPAD_UP, hasCandidatesShown);
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_DOWN) {
            keyDownUp(KeyEvent.KEYCODE_DPAD_DOWN, hasCandidatesShown);
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_RIGHT) {
            keyDownUp(KeyEvent.KEYCODE_DPAD_RIGHT, hasCandidatesShown);
        } else if (primaryCode == LIMEBaseKeyboard.KEYCODE_LEFT) {
            keyDownUp(KeyEvent.KEYCODE_DPAD_LEFT, hasCandidatesShown);
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_OPTIONS) {
            handleOptions();
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_SPACE_LONGPRESS) {
            handleOptions();
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_SYMBOL_KEYBOARD) {
            mEnglishOnly = true;
            mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_PHONE, mImeOptions, false, false,
                    false);
        } else if (primaryCode == KEYCODE_SWITCH_TO_SYMBOL_MODE && mInputView != null) { // ->symbol keyboard
            switchKeyboard(primaryCode);
            // here
        } else if (primaryCode == KEYCODE_SWITCH_SYMBOL_KEYBOARD && mInputView != null) { // ->switch symbols1 keyboards
            switchKeyboard(primaryCode);
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_NEXT_IM) {
            switchToNextActivatedIM(true);
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_PREV_IM) {
            switchToNextActivatedIM(false);
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_CURSOR_RIGHT) {
            if (mComposing.length() == 0)
                keyDownUp(KeyEvent.KEYCODE_DPAD_RIGHT, false);
        } else if (primaryCode == LIMEKeyboardView.KEYCODE_CURSOR_LEFT) {
            if (mComposing.length() == 0)
                keyDownUp(KeyEvent.KEYCODE_DPAD_LEFT, false);
        } else if (primaryCode == KEYCODE_SWITCH_TO_ENGLISH_MODE && mInputView != null) { // chi->eng
            switchKeyboard(primaryCode);
            // Jeremy '11,5,31 Rewrite softkeybaord enter/space and english separator
            // processing.
        } else if (primaryCode == KEYCODE_SWITCH_TO_IM_MODE && mInputView != null) { // eng -> chi
            switchKeyboard(primaryCode);
        } else if ( // Jeremy '12,7,1 bug fixed on enter not functioning in english mode
        ((primaryCode == MY_KEYCODE_SPACE && !mEnglishOnly && !activeIM.equals("phonetic"))
                // ||(primaryCode== MY_KEYCODE_SPACE && !mEnglishOnly &&
                // activeIM.equals("phonetic") //&&
                // !mLIMEPref.getParameterBoolean("doLDPhonetic", true)
                || (primaryCode == MY_KEYCODE_SPACE && !mEnglishOnly &&
                        activeIM.equals("phonetic")
                        && (mComposing.toString().endsWith(" ") || mComposing.length() == 0))
                || primaryCode == MY_KEYCODE_ENTER)) {

            // If composing text exists but candidates haven't loaded yet
            // (query thread still running), wait briefly for it to complete
            // so the user's space/enter can pick the correct candidate.
            if (mComposing.length() > 0
                    && queryDispatcher.isActive()) {
                queryDispatcher.awaitCompletion(300);
            }

            if (primaryCode == MY_KEYCODE_ENTER && mEnglishOnly) {
                // English letters commit immediately; candidates are only
                // predictions. Picking one here commits prediction + space
                // (cursor moves right, no newline) -- Lu's double-Enter.
                // Enter in English mode = newline/action directly.
                resetTempEnglishWord();
                clearSuggestions();
                CrashLog.write("LU enter english newline");
                sendKeyChar('\n');
            } else if (hasCandidatesShown) { // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
                boolean hadComposing = mComposing.length() > 0;
                if (!pickHighlightedCandidate()) {// Jeremy '12,5,11 fixed for not sedning related.
                    if (mComposing.length() == 0)
                        hideCandidateView();
                    // Clear mComposing before sendKeyChar to keep state consistent
                    // (sendKeyChar's commitText replaces composing text on IC)
                    mComposing.setLength(0);
                    sendKeyChar((char) primaryCode);

                } else if (primaryCode == MY_KEYCODE_ENTER && hadComposing) {
                    // Lu: l + Enter = commit l AND newline in one press.
                    // sendKeyChar('\n') sends KEYCODE_ENTER; the editor
                    // decides newline vs its IME action.
                    CrashLog.write("LU enter composing commit+newline");
                    sendKeyChar('\n');
                }

            } else {
                // Clear mComposing before sendKeyChar to keep state consistent
                mComposing.setLength(0);
                sendKeyChar((char) primaryCode);
            }

        } else {

            handleCharacter(primaryCode);

            // Art 11, 9, 26 Check if need to auto commit composing
            if (auto_commit > 0 && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                if (mComposing != null && mComposing.length() == auto_commit &&
                        currentSoftKeyboard != null && currentSoftKeyboard.contains("phone")) {
                    InputConnection ic = getCurrentInputConnection();
                    commitTyped(ic);

                }
            }
        }
    }

    private AlertDialog mOptionsDialog;
    // Contextual menu positions

    private static final int POS_SETTINGS = 0;
    private static final int POS_HANCONVERT = 1; // Jeremy '11,9,17
    private static final int POS_KEYBOARD = 2;
    private static final int POS_METHOD = 3;
    private static final int POS_SPLIT_KEYBOARD = 4;
    private static final int POS_ADD_WORD = 5;

    /**
     * Add by Jeremy '10, 3, 24 for options menu in soft keyboard
     */

    private void handleOptions() {
        if (DEBUG)
            Log.i(TAG, "handleOptions()");
        AlertDialog.Builder builder;

        builder = new AlertDialog.Builder(this);

        builder.setCancelable(true);
        builder.setIcon(R.drawable.sym_keyboard_done_dark);
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.setTitle(getResources().getString(R.string.ime_name));

        CharSequence itemSettings = getString(R.string.lime_setting_preference);
        CharSequence hanConvert = getString(R.string.han_convert_option_list);

        CharSequence itemSwitchIM = getString(R.string.keyboard_list);
        CharSequence itemSwitchSytemIM = getString(R.string.input_method);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int displayWidth = dm.widthPixels;
        int displayHeight = dm.heightPixels;
        final boolean isLandScape = displayWidth > displayHeight;

        CharSequence itemSplitKeyboard = getString(R.string.split_keyboard);
        if ((mSplitKeyboard == LIMEKeyboard.SPLIT_KEYBOARD_LANDSCAPD_ONLY && isLandScape)
                || mSplitKeyboard == LIMEKeyboard.SPLIT_KEYBOARD_ALWAYS)
            itemSplitKeyboard = getString(R.string.merge_keyboard);

        CharSequence[] options;
        CharSequence itemAddWord = "新增常用字";

        final boolean hasSplitOption;

        // Jeremy '12,5,27 do not show split/merge keyboard option if in landscape mode
        // and show arrow keys is on
        if (isLandScape && mShowArrowKeys > 0) {
            hasSplitOption = false;
            options = new CharSequence[] { itemSettings, hanConvert, itemSwitchIM, itemSwitchSytemIM, itemAddWord };
        } else {
            hasSplitOption = true;
            options = new CharSequence[] { itemSettings, hanConvert, itemSwitchIM, itemSwitchSytemIM, itemSplitKeyboard,
                    itemAddWord };

        }

        builder.setItems(options, new DialogInterface.OnClickListener() {

            public void onClick(DialogInterface di, int position) {
                di.dismiss();
                switch (position) {

                    case POS_SETTINGS:
                        launchSettings();
                        break;
                    case POS_HANCONVERT: // Jeremy '11,9,17
                        showHanConvertPicker();
                        break;
                    case POS_KEYBOARD:
                        showIMPicker();
                        break;
                    case POS_METHOD:
                        ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).showInputMethodPicker();
                        break;
                    case POS_SPLIT_KEYBOARD: // Jeremy '12,5,27 new option to split keyboard; '12,6,9 add orientation
                                             // consideration on split keyboard
                        if (hasSplitOption) {
                            if (mSplitKeyboard == LIMEKeyboard.SPLIT_KEYBOARD_NEVER) {
                                if (isLandScape)
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_LANDSCAPD_ONLY);
                                else
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_ALWAYS);
                            } else if (mSplitKeyboard == LIMEKeyboard.SPLIT_KEYBOARD_ALWAYS) {
                                if (isLandScape)
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_NEVER);
                                else
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_LANDSCAPD_ONLY);
                            } else {// LIMEKeyboard.SPLIT_KEYBOARD_LANDSCAPD_ONLY
                                if (isLandScape)
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_NEVER);
                                else
                                    mLIMEPref.setSplitKeyboard(LIMEKeyboard.SPLIT_KEYBOARD_ALWAYS);
                            }

                            handleClose();
                            mKeyboardSwitcher.resetKeyboards(true);
                            break;
                        }
                    case POS_ADD_WORD:
                        showIMEAddWordPage();
                        break;

                }
            }
        });

        mOptionsDialog = builder.create();
        Window window = mOptionsDialog.getWindow();
        assert window != null;
        WindowManager.LayoutParams lp = window.getAttributes();
        lp.token = mInputView.getWindowToken();
        lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
        window.setAttributes(lp);
        window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        mOptionsDialog.show();
    }

    private void showIMEAddWordPage() {
        LIMEUtilities.showIMEAddWordPage(this, activeIM);
    }

    private void launchSettings() {
        handleClose();
        Intent intent = new Intent();
        intent.setClass(LIMEService.this, LIMEPreferenceHC.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
    }

    private void switchToNextActivatedIM(boolean forward) { // forward: true, next IM; false prev. IM
        if (DEBUG)
            Log.i(TAG, "switchToNextActivatedIM()");
        buildActivatedIMList();
        int i;
        CharSequence activeIMName = "";
        for (i = 0; i < activatedIMList.size(); i++) {
            if (activeIM.equals(activatedIMList.get(i))) {
                if (i == activatedIMList.size() - 1 && forward) {
                    activeIM = activatedIMList.get(0);
                    activeIMName = activatedIMNameList.get(0);
                } else if (i == 0 && !forward) {
                    activeIM = activatedIMList.get(activatedIMList.size() - 1);
                    activeIMName = activatedIMNameList.get(activatedIMList.size() - 1);
                } else {
                    activeIM = activatedIMList.get(i + ((forward) ? 1 : -1));
                    activeIMName = activatedIMNameList.get(i + ((forward) ? 1 : -1));
                }
                break;
            }
        }
        mLIMEPref.setActiveIM(activeIM);
        // Jeremy '12,4,21 force clear when switch to next keybaord
        clearComposing(false);
        // cancel candidate view if it's shown
        mEnglishOnly = false;
        mLIMEPref.setLanguageMode(false);
        // initialKeyboard();
        initialIMKeyboard();
        Toast.makeText(this, activeIMName, Toast.LENGTH_SHORT).show();
        try {
            mKeyboardSwitcher.setKeyboardList(SearchSrv.getKeyboardList());
            mKeyboardSwitcher.setImList(SearchSrv.getImList());
            // mKeyboardSwitcher.clearKeyboards();
        } catch (RemoteException e) {
            e.printStackTrace();
        }

        // Update keyboard xml information
        currentSoftKeyboard = mKeyboardSwitcher.getImKeyboard(activeIM);
    }

    private void buildActivatedIMList() {

        CharSequence[] items = getResources().getStringArray(R.array.keyboard);
        CharSequence[] shortNames = getResources().getStringArray(R.array.keyboardShortname);
        CharSequence[] codes = getResources().getStringArray(
                R.array.keyboard_codes);

        String pIMActiveState = mLIMEPref.getIMActivatedState();

        if (pIMActiveState.trim().isEmpty()) {

            activatedIMNameList.clear();
            activatedIMList.clear();
            activatedIMShortNameList.clear();
            return;
        }

        if (!(mIMActivatedState.length() > 0 && mIMActivatedState.equals(pIMActiveState))) {

            mIMActivatedState = pIMActiveState;

            String[] s = pIMActiveState.split(";");

            activatedIMNameList.clear();
            activatedIMList.clear();
            activatedIMShortNameList.clear();

            for (String value : s) {
                if (value.isEmpty())
                    continue;
                int index = Integer.parseInt(value);

                if (index < items.length) {
                    activatedIMNameList.add(items[index].toString());
                    activatedIMShortNameList.add(shortNames[index].toString());
                    activatedIMList.add(codes[index].toString());
                    if (DEBUG)
                        Log.i(TAG, "buildActivatedIMList()(): buildActivatedIMList()[" + index + "] = "
                                + codes[index].toString() + " ;" + shortNames[index].toString());
                } else {
                    break;
                }
            }
        }
        if (DEBUG)
            Log.i(TAG, "current active IM:" + activeIM);
        // check if the selected keybaord is in active keybaord list.
        boolean matched = false;
        for (int i = 0; i < activatedIMList.size(); i++) {
            if (activeIM.equals(activatedIMList.get(i))) {
                if (DEBUG)
                    Log.i(TAG, "buildActivatedIMList(): activatedIM[" + i + "] matches current active IM: " + activeIM);
                matched = true;
                break;
            }
        }
        if (!matched && SearchSrv != null) {
            // if the selected keyboard is not in the active keyboard list.
            // set the keyboard to the first active keyboard
            // if(DEBUG) Log.i(TAG, "current keyboard is not in active list, reset to :" +
            // keyboardListCodes.get(0));

            try {
                activeIM = activatedIMList.get(0);
            } catch (IndexOutOfBoundsException e) {
                e.printStackTrace();
                // Toast.makeText(this, getResources().getString(R.string.error_set_active_im),
                // Toast.LENGTH_LONG).show();
            }
            // initializeIMKeyboard();

        }

    }

    /**
     * Add by Jeremy '11,9,17 for han convert (tranditional <-> simplifed) options
     */
    private void showHanConvertPicker() {
        AlertDialog.Builder builder;

        builder = new AlertDialog.Builder(this);

        builder.setCancelable(true);
        builder.setIcon(R.drawable.sym_keyboard_done_light);
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.setTitle(getResources().getString(R.string.han_convert_option_list));
        CharSequence[] items = getResources().getStringArray(R.array.han_convert_options);
        builder.setSingleChoiceItems(items, mLIMEPref.getHanCovertOption(),
                new DialogInterface.OnClickListener() {

                    public void onClick(DialogInterface di, int position) {
                        di.dismiss();
                        handleHanConvertSelection(position);
                    }
                });

        mOptionsDialog = builder.create();
        Window window = mOptionsDialog.getWindow();
        if (!(window == null)) {
            WindowManager.LayoutParams lp = window.getAttributes();
            lp.token = mCandidateViewStandAlone.getWindowToken(); // Jeremy 12,5,4 it's always there
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);

        }
        mOptionsDialog.show();
    }

    private void handleHanConvertSelection(int position) {
        mLIMEPref.setHanCovertOption(position);

    }

    /**
     * Add by Jeremy '10, 3, 24 for IM picker menu in options menu
     * renamed to showIMPicker from showKeybaordPicer to avoid confusion '12,3,40
     */
    private void showIMPicker() {
        if (DEBUG)
            Log.i(TAG, "showIMPicker()");
        buildActivatedIMList();

        AlertDialog.Builder builder;

        builder = new AlertDialog.Builder(this);

        builder.setCancelable(true);
        builder.setIcon(R.drawable.sym_keyboard_done_light);
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.setTitle(getResources().getString(R.string.keyboard_list));

        CharSequence[] items = new CharSequence[activatedIMNameList.size()];// =
        // getResources().getStringArray(R.array.keyboard);
        int curKB = 0;
        for (int i = 0; i < activatedIMNameList.size(); i++) {
            items[i] = activatedIMNameList.get(i);
            if (activeIM.equals(activatedIMList.get(i)))
                curKB = i;
        }

        builder.setSingleChoiceItems(items, curKB,
                new DialogInterface.OnClickListener() {

                    public void onClick(DialogInterface di, int position) {
                        di.dismiss();
                        handleIMSelection(position);
                    }
                });

        mOptionsDialog = builder.create();
        Window window = mOptionsDialog.getWindow();
        // Jeremy '10, 4, 12
        // The IM is not initialialized. do nothing here if window=null.
        if (!(window == null)) {
            WindowManager.LayoutParams lp = window.getAttributes();
            // Jeremy '11,8,28 Use candidate instead of mInputview because mInputView may
            // not present when using physical keyboard
            lp.token = mCandidateViewStandAlone.getWindowToken(); // always there Jeremy '12,5,4
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
            window.setAttributes(lp);
            window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);

        }
        mOptionsDialog.show();

    }

    private void handleIMSelection(int position) {
        if (DEBUG)
            Log.i(TAG, "handleIMSelection() position = " + position);

        activeIM = activatedIMList.get(position);

        mLIMEPref.setActiveIM(activeIM);
        // spe.putString("keyboard_list", keyboardSelection);
        // spe.commit();

        // Jeremy '12,4,21 foce clear when switch to selected keybaord
        if (!mEnglishOnly)
            clearComposing(true);

        mEnglishOnly = false;// Jeremy '12,5,24 force to switch to Chinese mode if it's choosing in english
                             // mode.
        initialIMKeyboard();

        try {
            mKeyboardSwitcher.setKeyboardList(SearchSrv.getKeyboardList());
            mKeyboardSwitcher.setImList(SearchSrv.getImList());
            // mKeyboardSwitcher.clearKeyboards();

            // Update soft keybaord information
            currentSoftKeyboard = mKeyboardSwitcher.getImKeyboard(activeIM);

        } catch (RemoteException e) {
            e.printStackTrace();
        }

    }

    public void onText(CharSequence text) {
        if (DEBUG)
            Log.i(TAG, "OnText()");
        InputConnection ic = getCurrentInputConnection();
        if (ic == null)
            return;
        ic.beginBatchEdit();

        if (mPredicting) {
            commitTyped(ic);
            // mJustRevertedSeparator = null;
        } else if (!mEnglishOnly && mComposing.length() > 0) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
            pickHighlightedCandidate();
            // commitTyped(ic);
        }
        ic.commitText(text, 1);
        luRecordCommit(text.toString());
        // ic.commitText(text, 0);

        ic.endBatchEdit();
        updateShiftKeyState(getCurrentInputEditorInfo());
    }

    private void updateCandidates() {
        this.updateCandidates(false);
    }

    private void updateChineseSymbol() {
        // ChineseSymbol chineseSym = new ChineseSymbol();
        hasChineseSymbolCandidatesShown = true;
        List<Mapping> list = ChineseSymbol.getChineseSymoblList();
        if (list.size() > 0) {

            // Setup sel key display if
            String selkey = "1234567890";
            if (disable_physical_selection && hasPhysicalKeyPressed) {
                selkey = "";
            }

            setSuggestions(list, hasPhysicalKeyPressed, selkey);

            if (DEBUG)
                Log.i(TAG, "updateChineseSymbol():"
                        + "mCandidateList.size:" + mCandidateList.size());
        }

    }

    /**
     * Update the list of available candidates from the current composing text.
     * This will need to be filled in by however you are determining candidates.
     */
    public void updateCandidates(final boolean getAllRecords) {

        if (DEBUG)
            Log.i(TAG, "updateCandidate():Update Candidate mComposing:" + mComposing);

        hasChineseSymbolCandidatesShown = false;

        if (mComposing.length() > 0) {

            final LinkedList<Mapping> list = new LinkedList<>();

            String keyString = mComposing.toString();

            // Art '30,Sep,2011 restrict the length of composing text for Stroke5
            if (currentSoftKeyboard.contains("wb")) {
                if (keyString.length() > 5) {
                    keyString = keyString.substring(0, 5);
                    mComposing = new StringBuilder();
                    mComposing.append(keyString);
                    InputConnection ic = getCurrentInputConnection();
                    if (ic != null && mPredictionOn)
                        luSetComposingText(ic, keyString);
                }
            }

            final String finalKeyString = keyString;
            final boolean finalHasPhysicalKeyPressed = hasPhysicalKeyPressed;
            queryDispatcher.cancel();
            // Invalidate stale candidates to prevent committing wrong character
            // when typing fast on physical keyboard (race between query thread and key
            // events).
            // Both must be cleared: pickCandidateManually reads from mCandidateList
            // to set selectedCandidate, so clearing only selectedCandidate is insufficient.
            selectedCandidate = null;
            mCandidateList = null;
            // perf: optional debounce (default 0/off) to collapse bursts of fast
            // typing into a single query on weak-CPU / e-ink devices.
            queryDispatcher.launchQuery(mLIMEPref.getCandidateQueryDebounce(), () -> {

                try {
                    list.addAll(SearchSrv.getMappingByCode(finalKeyString, !finalHasPhysicalKeyPressed, getAllRecords));
                } catch (RemoteException e) {
                    e.printStackTrace();
                }
                if (Thread.interrupted())
                    return;
                // Jeremy '11,6,19 EZ and ETEN use "`" as IM Keys, and also custom may use "`".
                if (!list.isEmpty()) {
                    // Setup sel key display if
                    String selkey = null;
                    if (disable_physical_selection && finalHasPhysicalKeyPressed) {
                        selkey = "";
                    } else {
                        try {
                            selkey = SearchSrv.getSelkey();
                        } catch (RemoteException e) {
                            e.printStackTrace();
                        }
                        String mixedModeSelkey = "`";
                        if (hasSymbolMapping && !activeIM.equals("dayi")
                                && !(activeIM.equals("phonetic")
                                        && mLIMEPref.getPhoneticKeyboardType().equals("standard"))) {
                            mixedModeSelkey = " ";
                        }

                        int selkeyOption = mLIMEPref.getSelkeyOption();
                        if (selkeyOption == 1)
                            selkey = mixedModeSelkey + selkey;
                        else if (selkeyOption == 2)
                            selkey = mixedModeSelkey + " " + selkey;
                    }

                    // Emoji Control
                    // Check the Emoji parameter setting and load icons into the suggestions list
                    if (mLIMEPref.getEmojiMode() && !finalHasPhysicalKeyPressed) {
                        HashMap<String, String> emojiCheck = new HashMap<>();
                        List<Mapping> emojiList = new LinkedList<>();

                        if (!list.isEmpty()) {

                            List<Mapping> item1 = null, item2, item3;

                            int insertPosition = mLIMEPref.getEmojiDisplayPosition();
                            if (list.size() <= insertPosition) {
                                insertPosition = list.size();
                            }

                            if (list.get(0).getWord().matches("[A-Za-z]+")) {

                                item1 = SearchSrv.emojiConvert(list.get(0).getWord(), Lime.EMOJI_EN);
                                if (!item1.isEmpty()) {
                                    for (Mapping m : item1) {
                                        if (emojiCheck.get(m.getWord()) == null) {
                                            emojiList.add(m);
                                            emojiCheck.put(m.getWord(), m.getWord());
                                        }
                                    }
                                }

                            }

                            if (item1 == null || item1.isEmpty()) {

                                // Log.i("EMOJI Check:", ""+list.get(1).getWord().getBytes().length);
                                if (list.size() > 1 && list.get(1) != null && list.get(1).getWord() != null &&
                                        list.get(1).getWord().getBytes().length > 1 &&
                                        list.get(1).getWord().length() < 4) {
                                    item2 = SearchSrv.emojiConvert(list.get(1).getWord(), Lime.EMOJI_TW);
                                    if (!item2.isEmpty()) {
                                        for (Mapping m : item2) {
                                            if (emojiCheck.get(m.getWord()) == null) {
                                                emojiList.add(m);
                                                emojiCheck.put(m.getWord(), m.getWord());
                                            }
                                        }
                                    }
                                    if (item2.isEmpty()) {
                                        item3 = SearchSrv.emojiConvert(list.get(1).getWord(), Lime.EMOJI_CN);
                                        if (!item3.isEmpty()) {
                                            for (Mapping m : item3) {
                                                if (emojiCheck.get(m.getWord()) == null) {
                                                    emojiList.add(m);
                                                    emojiCheck.put(m.getWord(), m.getWord());
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (!emojiList.isEmpty()) {
                                list.addAll(insertPosition, emojiList);
                            }
                        }
                    }

                    setSuggestions(list, finalHasPhysicalKeyPressed, selkey);

                    if (DEBUG)
                        Log.i(TAG, "updateCandidates(): display selkey:" + selkey
                                + ", list.size:" + list.size()
                                + ", mComposing = " + mComposing);
                } else {
                    // Jeremy '11,8,14
                    clearSuggestions();
                }

                // Show composing window if keyToKeyname got different string. Revised by Jeremy
                // '11,6,4
                if (SearchSrv.getTablename() != null) {
                    String keynameString = SearchSrv.keyToKeyname(finalKeyString); // .toLowerCase(Locale.US)); moved to
                                                                                   // LimeDB
                    if (mLIMEPref.shouldShowTypedWord()) {
                        candidateHintAddComposing(keynameString);
                    }
                    if (mCandidateView != null
                            && !keynameString.toUpperCase(Locale.US).equals(finalKeyString.toUpperCase(Locale.US))
                            && !keynameString.trim().isEmpty()) {
                        if (Thread.interrupted())
                            return;
                        mCandidateView.setComposingText(keynameString);
                    }
                }
            });
        } else
            // Jermy '11,8,14
            clearSuggestions();
    }

    /*
     * Update English suggestions view
     */
    private void updateEnglishPrediction() {

        hasChineseSymbolCandidatesShown = false;
        if (mPredictionOn && mLIMEPref.getEnglishPrediction()) {

            try {

                final LinkedList<Mapping> list = new LinkedList<>();

                if (tempEnglishWord == null || tempEnglishWord.length() == 0) {
                    // Jeremy '11,8,14
                    clearSuggestions();
                } else {
                    InputConnection ic = getCurrentInputConnection();
                    if (ic == null)
                        return;
                    boolean after = false;
                    try {
                        if (ic.getTextAfterCursor(1, 1).length() > 0) {
                            char c = ic.getTextAfterCursor(1, 1).charAt(0);
                            if (!Character.isLetterOrDigit(c)) {
                                after = true;
                            }
                        } else {
                            after = true;
                        }
                    } catch (StringIndexOutOfBoundsException e) {
                        e.printStackTrace();
                        after = true;
                    }

                    boolean matchedtemp = false;

                    if (tempEnglishWord.length() > 0) {
                        try {
                            if (tempEnglishWord.toString()
                                    .equalsIgnoreCase(
                                            ic.getTextBeforeCursor(
                                                    tempEnglishWord.toString()
                                                            .length(),
                                                    1)
                                                    .toString())) {
                                matchedtemp = true;
                            }
                        } catch (StringIndexOutOfBoundsException ignored) {
                            ignored.printStackTrace();
                        }
                    }

                    if (after || matchedtemp) {

                        tempEnglishList.clear();

                        final boolean finalHasPhysicalKeyPressed = hasPhysicalKeyPressed;
                        queryDispatcher.launchQuery(() -> {
                            final Mapping self = new Mapping();
                            self.setWord(tempEnglishWord.toString());
                            self.setComposingCodeRecord();

                            List<Mapping> suggestions = null;
                            try {
                                suggestions = SearchSrv.getEnglishSuggestions(tempEnglishWord.toString());
                            } catch (RemoteException e) {
                                e.printStackTrace();
                            }
                            if (Thread.interrupted())
                                return;

                            if ((suggestions != null ? suggestions.size() : 0) > 0) {
                                list.add(self);
                                assert suggestions != null;
                                list.addAll(suggestions);

                                // Setup sel key display if
                                String selkey = "1234567890";
                                if (disable_physical_selection && finalHasPhysicalKeyPressed) {
                                    selkey = "";
                                }
                                if (Thread.interrupted())
                                    return;

                                // Emoji Control
                                // Check the Emoji parameter setting and load icons into the suggestions list
                                if (mLIMEPref.getEmojiMode()) {
                                    HashMap<String, String> emojiCheck = new HashMap<>();
                                    List<Mapping> emojiList = new LinkedList<>();

                                    if (list.size() > 0) {

                                        List<Mapping> item1;
                                        int insertPosition = mLIMEPref.getEmojiDisplayPosition();
                                        if (list.size() <= insertPosition) {
                                            insertPosition = list.size();
                                        }

                                        item1 = SearchSrv.emojiConvert(list.get(0).getWord(), Lime.EMOJI_EN);
                                        if (item1.size() > 0) {
                                            for (Mapping m : item1) {
                                                if (emojiCheck.get(m.getWord()) == null) {
                                                    emojiList.add(m);
                                                    emojiCheck.put(m.getWord(), m.getWord());
                                                }
                                            }
                                        }

                                        if (emojiList.size() > 0) {
                                            list.addAll(insertPosition, emojiList);
                                        }
                                    }
                                }

                                // Log.i("EMOJIbefore:", tempEnglishList.size() + "");
                                tempEnglishList.addAll(list);
                                setSuggestions(list, finalHasPhysicalKeyPressed, selkey);

                                // Log.i("EMOJIafter:", tempEnglishList.size() + "");

                            } else {
                                // Jermy '11,8,14
                                clearSuggestions();
                            }
                        });
                    }

                }

            } catch (Exception e) {
                e.printStackTrace();
                Log.i("ART", "Error to update English predication");
            }
        }
    }

    /*
     * Update dictionary view
     */
    // Lu V19: whole-rest candidates for user-defined related strings.
    private List<Mapping> luChainCandidates() {
        List<Mapping> out = new LinkedList<>();
        if (committedCandidate == null || committedCandidate.getWord() == null
                || committedCandidate.getWord().isEmpty()
                || committedCandidate.isEmojiRecord()
                || committedCandidate.isChinesePunctuationSymbolRecord()) {
            return out;
        }
        String word = committedCandidate.getWord();
        String raw = android.preference.PreferenceManager
                .getDefaultSharedPreferences(this).getString("lu_related_chains", "");
        if (raw == null) return out;
        for (String line : raw.split("\n")) {
            line = line.trim();
            if (line.isEmpty()) continue;
            String start, rest;
            int eq = line.indexOf('=');
            if (eq > 0) {
                start = line.substring(0, eq).trim();
                rest = line.substring(eq + 1).trim();
            } else {
                // Legacy V2 format: whole chain, first character is start.
                String chain = line.replace(" ", "");
                if (chain.length() < 2) continue;
                start = chain.substring(0, 1);
                rest = chain.substring(1);
            }
            if (word.equals(start) && !rest.isEmpty()) {
                out.add(luChainMapping(rest));
            }
        }
        return out;
    }

    private Mapping luChainMapping(String word) {
        Mapping m = new Mapping();
        m.setCode("");
        m.setWord(word);
        m.setRelatedPhraseRecord();
        return m;
    }

    private void updateRelatedPhrase(final boolean getAllRecords) {
        if (DEBUG)
            Log.i(TAG, "updateRelatedPhrase()");
        hasChineseSymbolCandidatesShown = false;
        // Also use this to control whether need to display the english
        // suggestions words.

        // If there is no Temp Matched word exist then not to display dictionary
        // Modified by Jeremy '10, 4,1. getCode -> getWord
        // if( tempMatched != null && tempMatched.getCode() != null &&
        // !tempMatched.getCode().equals("")){
        if (committedCandidate != null && committedCandidate.getWord() != null
                && !committedCandidate.getWord().equals("")) {

            final boolean finalHasPhysicalKeyPressed = hasPhysicalKeyPressed;
            final List<Mapping> luChainCandidates = luChainCandidates();
            queryDispatcher.launchQuery(() -> {

                LinkedList<Mapping> list = new LinkedList<>();
                // Jeremy '11,8,9 Insert completion suggestions from application
                // in front of related dictionary list in full-screen mode
                if (mCompletionOn) {
                    list.addAll(buildCompletionList());
                }

                if (committedCandidate != null && hasMappingList) {
                    // Lu V25.11: first 3 normal candidates stay reachable,
                    // then related long strings, then the rest.
                    java.util.List<Mapping> normal = new LinkedList<>();
                    if (!committedCandidate.isEmojiRecord() && !committedCandidate.isChinesePunctuationSymbolRecord()) {
                        normal.addAll(SearchSrv.getRelatedPhrase(committedCandidate.getWord(), getAllRecords));
                    }
                    int head = Math.min(3, normal.size());
                    list.addAll(normal.subList(0, head));
                    list.addAll(luChainCandidates);
                    if (normal.size() > head) list.addAll(normal.subList(head, normal.size()));

                    if (list.size() > 0) {

                        // Setup sel key display if
                        String selkey = "1234567890";
                        if (disable_physical_selection && finalHasPhysicalKeyPressed) {
                            selkey = "";
                        }

                        setSuggestions(list, finalHasPhysicalKeyPressed && !isFullscreenMode(), selkey);
                    } else {
                        committedCandidate = null;
                        // Jermy '11,8,14
                        clearSuggestions();
                    }
                }
            });
        }

    }

    private List<Mapping> buildCompletionList() {
        LinkedList<Mapping> list = new LinkedList<>();
        for (int i = 0; i < (mCompletions != null ? mCompletions.length : 0); i++) {
            CompletionInfo ci = mCompletions[i];
            if (ci != null) {
                Mapping temp = new Mapping();
                temp.setWord(ci.getText().toString());
                temp.setCode("");
                temp.setCompletionSuggestionRecord();
                list.add(temp);
            }
        }
        return list;
    }

    private void initCandidateView() {
        if (DEBUG)
            Log.i(TAG, "initCandidateView()");

        mCandidateViewHandler.showCandidateView();
        mCandidateViewHandler.hideCandidateView();
    }

    private void showCandidateView() {
        if (DEBUG)
            Log.i(TAG, "showCandidateView()");
        mCandidateViewHandler.showCandidateView();
    }

    private void hideCandidateView() {
        if (DEBUG)
            Log.i(TAG, "hideCandidateView()");
        dismissMiniCandidatePopup();
        if (mCandidateView != null)
            mCandidateView.clear();
        hasCandidatesShown = false;
        hasChineseSymbolCandidatesShown = false;
        if (mCandidateViewStandAlone == null || (!mCandidateViewStandAlone.isShown()))
            return; // escape if mCandidateViewStandAlone is not created or it's not shown '12,5,6,
                    // Jeremy

        mCandidateViewHandler.hideCandidateViewDelayed(DELAY_BEFORE_HIDE_CANDIDATE_VIEW);
        clearCandidateHint();
    }

    private void ensureMiniCandidatePopup() {
        if (mMiniCandidatePopup != null) return;

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (12 * density);
        int padV = (int) (8 * density);

        mMiniCandidateLayout = new android.widget.LinearLayout(this);
        mMiniCandidateLayout.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setStroke((int) (1 * density), 0xFF333333);
        bg.setCornerRadius(4 * density);
        mMiniCandidateLayout.setBackground(bg);
        mMiniCandidateLayout.setPadding(padH / 2, padV / 2, padH / 2, padV / 2);

        for (int i = 0; i < MINI_CANDIDATE_COUNT; i++) {
            TextView tv = new TextView(this);
            tv.setTextColor(0xFF000000);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
            tv.setPadding(padH, padV, padH, padV);
            tv.setGravity(Gravity.CENTER);
            final int idx = i;
            tv.setOnClickListener(v -> {
                pickCandidateManually(idx);
                dismissMiniCandidatePopup();
            });
            mMiniCandidateLayout.addView(tv);
        }

        mMiniCandidatePopup = new PopupWindow(mMiniCandidateLayout,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT);
        mMiniCandidatePopup.setClippingEnabled(false);
        mMiniCandidatePopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        mMiniCandidatePopup.setTouchable(true);
    }

    private void showMiniCandidatePopup(List<Mapping> suggestions) {
        ensureMiniCandidatePopup();

        int count = Math.min(suggestions.size(), MINI_CANDIDATE_COUNT);
        for (int i = 0; i < MINI_CANDIDATE_COUNT; i++) {
            TextView tv = (TextView) mMiniCandidateLayout.getChildAt(i);
            if (i < count && suggestions.get(i).getWord() != null) {
                tv.setText(suggestions.get(i).getWord());
                tv.setVisibility(View.VISIBLE);
            } else {
                tv.setVisibility(View.GONE);
            }
        }

        View anchor = getWindow().getWindow().getDecorView();
        if (anchor == null || !anchor.isAttachedToWindow()) return;

        // showAtLocation coordinates are relative to the anchor's window.
        int[] anchorLocation = new int[2];
        anchor.getLocationOnScreen(anchorLocation);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenWidth = dm.widthPixels;
        int screenHeight = dm.heightPixels;

        mMiniCandidateLayout.measure(
                View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int popupW = mMiniCandidateLayout.getMeasuredWidth();
        int popupH = mMiniCandidateLayout.getMeasuredHeight();
        if (popupH <= 0) popupH = (int) (48 * dm.density);
        if (popupW <= 0) popupW = (int) (200 * dm.density);

        // Calculate screen-space position: default below cursor
        int screenX = mHasCursorAnchor ? mCursorScreenX : 0;
        int screenY = mHasCursorAnchor ? mCursorScreenBottom : screenHeight / 3;

        // If popup goes below screen bottom, show it above the cursor instead
        if (screenY + popupH > screenHeight) {
            screenY = (mHasCursorAnchor ? mCursorScreenTop : screenHeight / 3) - popupH;
        }

        // Clamp horizontal: don't overflow right edge
        if (screenX + popupW > screenWidth) {
            screenX = screenWidth - popupW;
        }
        // Don't go off-screen left or top
        if (screenX < 0) screenX = 0;
        if (screenY < 0) screenY = 0;

        // Convert to anchor-relative coordinates
        int x = screenX - anchorLocation[0];
        int y = screenY - anchorLocation[1];

        try {
            if (mMiniCandidatePopup.isShowing()) {
                mMiniCandidatePopup.update(x, y, -1, -1);
            } else {
                mMiniCandidatePopup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y);
            }
        } catch (Exception e) {
            Log.e(TAG, "showMiniCandidatePopup failed", e);
        }
    }

    private void dismissMiniCandidatePopup() {
        if (mMiniCandidatePopup != null) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                if (mMiniCandidatePopup.isShowing()) {
                    mMiniCandidatePopup.dismiss();
                }
            } else {
                mCandidateViewHandler.post(() -> {
                    if (mMiniCandidatePopup != null && mMiniCandidatePopup.isShowing()) {
                        mMiniCandidatePopup.dismiss();
                    }
                });
            }
        }
    }

    private void forceHideCandidateView() {
        if (DEBUG)
            Log.i(TAG, "forceHideCandidateView()");

        if (mComposing != null && mComposing.length() > 0)
            mComposing.setLength(0);

        selectedCandidate = null;

        if (mCandidateList != null)
            mCandidateList.clear();

        if (mFixedCandidateViewOn) {
            // mCandidateViewInInputView.forceHide();
        } else {
            // hideCandidateView();
        }
    }

    final CandidateViewHandler mCandidateViewHandler = new CandidateViewHandler(this);

    private static class CandidateViewHandler extends Handler {

        private final WeakReference<LIMEService> mLIMEService;
        private final int MSG_SHOW_CANDIDATE_VIEW = 1;
        private final int MSG_HIDE_CANDIDATE_VIEW = 2;

        CandidateViewHandler(LIMEService im) {
            mLIMEService = new WeakReference<>(im);
        }

        @Override
        public void handleMessage(Message msg) {
            if (DEBUG)
                Log.i(TAG, "CandidateViewHandler.handleMessage(): message:" + msg.what);
            LIMEService mLIMEInstance = mLIMEService.get();
            if (mLIMEInstance == null)
                return;
            switch (msg.what) {
                case MSG_SHOW_CANDIDATE_VIEW:
                    mLIMEInstance.setCandidatesViewShown(true);
                    break;
                case MSG_HIDE_CANDIDATE_VIEW:
                    mLIMEInstance.setCandidatesViewShown(false);
                    break;
            }
        }

        void showCandidateView() {
            removeMessages(MSG_HIDE_CANDIDATE_VIEW); // cancel previous hide messages if any
            sendMessage(obtainMessage(MSG_SHOW_CANDIDATE_VIEW));
        }

        void hideCandidateView() {
            sendMessage(obtainMessage(MSG_HIDE_CANDIDATE_VIEW));
        }

        void hideCandidateViewDelayed(int delay) {
            sendMessageDelayed(obtainMessage(MSG_HIDE_CANDIDATE_VIEW), delay);
        }
    }

    public synchronized void setSuggestions(List<Mapping> suggestions, boolean showNumber, String diplaySelkey) {
        if (suggestions != null && suggestions.size() > 0) {

            if (DEBUG)
                Log.i(TAG, "setSuggestion():suggestions.size=" + suggestions.size()
                        + ", mComposing = " + mComposing
                        + ", mFixedCandidateViewOn:" + mFixedCandidateViewOn
                        + ", hasPhysicalKeyPressed:" + hasPhysicalKeyPressed);

            // Physical keyboard: show only the floating mini candidate bar near cursor
            if (hasPhysicalKeyPressed) {
                mCandidateList = (LinkedList<Mapping>) suggestions;
                try {
                    if (suggestions.size() > 1 && suggestions.get(1).isExactMatchToCodeRecord()) {
                        selectedCandidate = suggestions.get(1);
                    } else if (suggestions.size() > 0) {
                        selectedCandidate = suggestions.get(0);
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                hasCandidatesShown = true;
                hasMappingList = true;
                // Hide the bottom candidate bar. Routed through the handler:
                // this path runs on the query (IO) thread and window state must
                // only be touched on the main thread.
                mCandidateViewHandler.hideCandidateView();
                // Show the floating mini bar near cursor (must be on main thread)
                final List<Mapping> popupSuggestions = suggestions;
                mCandidateViewHandler.post(() -> showMiniCandidatePopup(popupSuggestions));
                return;
            }

            // Candidates need the bar; swap the skin toolbar out.
            hideSkinToolbar();

            if ((!mFixedCandidateViewOn)
                    && mCandidateView != mCandidateViewStandAlone) {
                mCandidateViewInInputView.clear();

                mCandidateView = mCandidateViewStandAlone; // Jeremy '12,5,4 use standalone candidateView for physical
                                                           // keyboard (no soft keyboard shown)
                // forceHideCandidateView(); //Jeremy '16,7,19 caused the first composing
                // character missing typed with physical keyboard.
            } else if ((mFixedCandidateViewOn) &&
                    mCandidateView != mCandidateViewInInputView) {
                mCandidateViewStandAlone.clear();
                hideCandidateView();
                mCandidateView = mCandidateViewInInputView;
                if (mCandidateViewStandAlone != null)
                    mCandidateViewStandAlone.setEmbeddedComposingView(null);
            }
            if (!mFixedCandidateViewOn)
                showCandidateView();

            hasCandidatesShown = true; // Jeremy '15,6,1 move after hideCandidateView if candidateView is fixed.
            hasMappingList = true;

            if (mCandidateView != null) {
                mCandidateList = (LinkedList<Mapping>) suggestions;
                try {

                    if (suggestions.size() > 1 && suggestions.get(1).isExactMatchToCodeRecord()) {
                        selectedCandidate = suggestions.get(1);
                        // selectedIndex = 1;
                        // this is for no exact match condition with code. //do not set default
                        // suggestion for other record type like chinese punctuation symbols1 or related
                        // phrases. Jeremy '15,6,4
                    } else if (suggestions.size() > 0) {
                        selectedCandidate = suggestions.get(0);

                    }
                } catch (Exception e) {
                    e.printStackTrace();
                }
                mCandidateView.setSuggestions(suggestions, showNumber, diplaySelkey);

                if (DEBUG)
                    Log.i(TAG, "setSuggestion(): mCandidateList.size: " + mCandidateList.size()
                            + ", mComposing = " + mComposing);
            }
        } else {
            if (DEBUG)
                Log.i(TAG, "setSuggestion() with list=null");
            hasMappingList = false;
            // Jeremy '11,8,15
            clearSuggestions();
        }

    }

    private void handleBackspace() {
        if (DEBUG)
            Log.i(TAG, "handleBackspace()");
        final int length = mComposing.length();
        InputConnection ic = getCurrentInputConnection();
        if (length > 1) {
            mComposing.delete(length - 1, length);
            if (ic != null && mPredictionOn)
                luSetComposingText(ic, mComposing);
            updateCandidates();
        } else if (length == 1) {
            // Jeremy '12,4, 21 force clear the last characacter in composing
            clearComposing(true);
            // Jeremy '12,4,29 use mEnglishOnly instead of onIM
        } else if (!mEnglishOnly // composing length == 0 after here
                && (hasCandidatesShown)// repalce isCandaiteShwon() with hasCandidatesShwn by Jeremy '12,5,6
                // && mLIMEPref.getAutoChineseSymbol()
                && !hasChineseSymbolCandidatesShown) {
            clearComposing(false); // Jeremy '12,4,21 composing length 0, no need to force commit again.
        } else if (!mEnglishOnly
                // && mCandidateView !=null && isCandidateShown()
                && hasCandidatesShown // Replace isCandidateShown() with hasCandidatesShown by Jeremy '12,5,6
        // && !mFixedCandidateViewOn //Jeremy '12,5,23 clear the chinese symbol list for
        // arrow keys to do navigation inside document
        ) {
            hideCandidateView(); // Jeremy '11,9,8
        } else {
            try {
                if (mEnglishOnly && mLIMEPref.getEnglishPrediction() && mPredictionOn
                        && (!hasPhysicalKeyPressed || mLIMEPref.getEnglishPredictionOnPhysicalKeyboard())// mPredictionOnPhysicalKeyboard)
                ) {
                    if (tempEnglishWord != null && tempEnglishWord.length() > 0) {
                        tempEnglishWord.deleteCharAt(tempEnglishWord.length() - 1);
                        updateEnglishPrediction();
                    }

                }
                // Lu V25.11: read what will be deleted (selection first,
                // else char before cursor) so Undo can restore it.
                try {
                    CharSequence sel = ic != null ? ic.getSelectedText(0) : null;
                    if (sel != null && sel.length() > 0) luRecordDelete(sel.toString());
                    else if (ic != null) {
                        CharSequence before = ic.getTextBeforeCursor(2, 0);
                        if (before != null && before.length() > 0) {
                            int n = before.length();
                            int start = n - 1;
                            if (n >= 2 && Character.isSurrogatePair(before.charAt(n-2), before.charAt(n-1))) start = n - 2;
                            luRecordDelete(before.subSequence(start, n).toString());
                        }
                    }
                } catch (Throwable ignored) {}
                keyDownUp(KeyEvent.KEYCODE_DEL, false);
                candidateHintDeleteWord();

            } catch (Exception e) {
                e.printStackTrace();
                Log.i(TAG, "->" + e);
            }
        }

    }

    public void setCandidatesViewShown(boolean shown) {

        if (DEBUG)
            Log.i(TAG, "setCandidateViewShown():" + shown);
        // Lu V25.11.16: candidates live inside input view; showing the
        // separate framework candidates window added IME height in
        // landscape and scrolled the app on composing/candidate show.
        super.setCandidatesViewShown(mFixedCandidateViewOn ? false : shown);
        CrashLog.write("LU candidatesViewShown fixed=" + mFixedCandidateViewOn + " shown=" + shown);

        if (DEBUG && mCandidateViewStandAlone != null)
            Log.i(TAG, "isCandidateViewShown:" + mCandidateViewStandAlone.isShown());

    }

    private void handleShift() {
        if (DEBUG)
            Log.i(TAG, "handleShift()");
        if (mInputView == null) {
            return;
        }

        if (mCapsLock) { // Lu V25.11.22: tap Shift unlocks caps lock
            toggleCapsLock();
            mHasShift = false;
            if (mInputView != null) mInputView.setShifted(false);
            CrashLog.write("LU caps lock off tap-shift");
            return;
        }
        if (mKeyboardSwitcher.isAlphabetMode()) {
            // Alphabet keyboard
            checkToggleCapsLock();
            mInputView.setShifted(mCapsLock || !mInputView.isShifted());
            mHasShift = mCapsLock || !mInputView.isShifted();
            if (mHasShift) {
                mKeyboardSwitcher.toggleShift();
            }
        } else {
            if (mCapsLock) {
                toggleCapsLock();
                mHasShift = false;
            } else if (mHasShift) {
                toggleCapsLock();
                mHasShift = true;
            } else {
                mKeyboardSwitcher.toggleShift();
                mHasShift = mKeyboardSwitcher.isShifted();
            }
        }
    }

    /**
     * Integrated all soft keyboards switching in this function.
     */
    private void switchKeyboard(int primaryCode) {
        if (DEBUG)
            Log.i(TAG, "switchKeyboard() primaryCode = " + primaryCode);

        if (mCapsLock)
            toggleCapsLock();

        // Auto commit the text when user switch the keyboard from chi -> eng
        try {
            if (mComposing != null && mComposing.length() > 0) {
                getCurrentInputConnection().commitText(mComposing, 1);
                luRecordCommit(mComposing.toString());
                finishComposing();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

        clearComposing(false);
        hideCandidateView();

        if (primaryCode == KEYCODE_SWITCH_TO_SYMBOL_MODE) { // Symbol keyboard
            mEnglishOnly = true;
            mKeyboardSwitcher.toggleSymbols();
            if (mFixedCandidateViewOn) {
                forceHideCandidateView();
            }
        } else if (primaryCode == KEYCODE_SWITCH_SYMBOL_KEYBOARD) { // Symbol keyboard
            mEnglishOnly = true;
            mKeyboardSwitcher.switchSymbols();
            if (mFixedCandidateViewOn) {
                forceHideCandidateView();
            }
        } else if (primaryCode == KEYCODE_SWITCH_TO_ENGLISH_MODE) { // Chi --> Eng
            mEnglishOnly = true;
            mLIMEPref.setLanguageMode(true);
            mKeyboardSwitcher.toggleChinese();
            if (mFixedCandidateViewOn) {
                if (!mPredictionOn) {
                    // forceHideCandidateView();
                } else {
                    mCandidateViewInInputView.setSuggestions(null, false); // reset the candidate view if it's force
                                                                           // hided before
                }
            }
        } else if (primaryCode == KEYCODE_SWITCH_TO_IM_MODE) { // Eng --> Chi moved from SwitchKeyboardIM by Jeremy
                                                               // '12,4,29
            mEnglishOnly = false;
            mLIMEPref.setLanguageMode(false);
            initialIMKeyboard();
            if (mFixedCandidateViewOn) {
                mCandidateViewInInputView.setSuggestions(null, false); // reset the candiate view if it's force hided
                                                                       // before
            }
        }

        mHasShift = false;
        updateShiftKeyState(getCurrentInputEditorInfo());

        // Update keyboard xml information
        currentSoftKeyboard = mKeyboardSwitcher.getImKeyboard(activeIM);

    }

    /**
     * For physical keybaord to switch between chinese and english mode.
     */
    private void switchChiEng() {
        if (DEBUG)
            Log.i(TAG, "switchChiEng(): mEnglishOnly:" + mEnglishOnly);

        // Jeremy '12,4,21 force clear before switching chi/eng
        clearComposing(false);

        mKeyboardSwitcher.toggleChinese();
        mEnglishOnly = !mKeyboardSwitcher.isChinese();
        mLIMEPref.setLanguageMode(mEnglishOnly);

        if (DEBUG)
            Log.i(TAG, "switchChiEng(): mEnglishOnly updated as " + mEnglishOnly);

        if (mEnglishOnly) {
            Toast.makeText(this, R.string.typing_mode_english,
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.typing_mode_mixed,
                    Toast.LENGTH_SHORT).show();
        }
        clearSuggestions(); // Jeremy '11,9,5
    }

    @SuppressLint("InflateParams")

    private String luExtraSide() {
        return android.preference.PreferenceManager.getDefaultSharedPreferences(this)
                .getString("lu_extra_side", "right");
    }
    // Lu V25.11: 開/合 button beside mic + expandable extra keys in the
    // half of the screen the thumb can reach (right default, left mirror).
    // Lu V25.11.22: Google Form feedback URL, fill in after Lu creates form.
    static final String LU_FEEDBACK_FORM_URL = ""; // TODO Lu Google Form
    private void luCapsLockOn(String how) {
        if (!mCapsLock) toggleCapsLock();
        mHasShift = true;
        if (mInputView != null) { mInputView.setShifted(true); mInputView.invalidateAllKeys(); }
        CrashLog.write("LU caps lock on " + how);
    }
    private PopupWindow mLuAboutPopup;
    private void luShowAboutFeedback() {
        // Lu V25.11.29: extra-area button only DISPLAYS about content
        // inside the IME (PopupWindow on the IME window, same route as
        // the voice banner). It must not jump to the IME app home /
        // activity while the user is typing in another app; feedback
        // entry is the IME app home \u95dc\u65bc/\u56de\u994b button.
        try {
            float density = getResources().getDisplayMetrics().density;
            int pad = (int)(16*density);
            android.widget.LinearLayout box = new android.widget.LinearLayout(this);
            box.setOrientation(android.widget.LinearLayout.VERTICAL);
            box.setPadding(pad, pad, pad, pad);
            android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
            bg.setColor(0xF22D2D2D); bg.setCornerRadius(16*density);
            box.setBackground(bg);
            android.widget.TextView tv = new android.widget.TextView(this);
            tv.setTextColor(0xFFF0F0F0); tv.setTextSize(15);
            tv.setText("HLO\u7248\u840a\u59c6\u8f38\u5165\u6cd5 HLO V25.11.31\n"
                + "\u4f5c\u8005\uff1aHLO\n"
                + "\u4e0a\u6e38\uff1aSweet LIME (plateaukao/sweetlime)\n"
                + "\u6388\u6b0a\uff1aGPL\n"
                + "Threads\uff1a@neil.lo\n\n"
                + "\u8981\u56de\u994b\u6539\u9032\u5efa\u8b70\uff0c\u8acb\u6253\u958b\u8f38\u5165\u6cd5 App\uff0c"
                + "\u5728\u9996\u9801\u6309\u300c\u95dc\u65bc / \u56de\u994b\u300d\u9032\u5165\u56de\u994b\u6d41\u7a0b\u3002");
            box.addView(tv);
            android.widget.Button close = new android.widget.Button(this);
            close.setText("\u95dc\u9589"); close.setAllCaps(false);
            close.setTextColor(0xFFF0F0F0); close.setBackgroundColor(0xFF3A3A3A);
            close.setOnClickListener(v -> {
                if (mLuAboutPopup != null) mLuAboutPopup.dismiss();
            });
            android.widget.LinearLayout.LayoutParams clp =
                new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.gravity = android.view.Gravity.RIGHT;
            clp.topMargin = (int)(8*density);
            box.addView(close, clp);
            if (mLuAboutPopup != null && mLuAboutPopup.isShowing()) mLuAboutPopup.dismiss();
            int w = (int)(getResources().getDisplayMetrics().widthPixels * 0.88f);
            mLuAboutPopup = new PopupWindow(box, w,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, false);
            mLuAboutPopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            android.view.View anchor = getWindow() != null && getWindow().getWindow() != null
                    ? getWindow().getWindow().getDecorView() : mInputView;
            int kbH = mCandidateInInputView != null ? mCandidateInInputView.getHeight()
                    : (int)(320*density);
            if (kbH <= 0) kbH = (int)(320*density);
            mLuAboutPopup.showAtLocation(anchor,
                android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.BOTTOM,
                0, kbH + (int)(12*density));
            CrashLog.write("LU about display-only popup shown in IME");
        } catch (Throwable e) {
            CrashLog.write("LU about feedback exception " + e);
            android.widget.Toast.makeText(this,
                "\u95dc\u65bc\u986f\u793a\u5931\u6557",
                android.widget.Toast.LENGTH_SHORT).show();
        }
    }
    private void setupLuExtraKeys() {
        if (mCandidateInInputView == null) return;
        try {
            if (mLuExtraToggle != null && mLuExtraToggle.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) mLuExtraToggle.getParent()).removeView(mLuExtraToggle);
            if (mLuExtraArea != null && mLuExtraArea.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) mLuExtraArea.getParent()).removeView(mLuExtraArea);
            final boolean left = "left".equals(luExtraSide());
            mLuExtraSideBuilt = luExtraSide();
            float density = getResources().getDisplayMetrics().density;
            // Lu V25.11.11: candidate row proportions confirmed by Lu,
            // key width (screen/10) as unit basis. Toggle portrait 1.1
            // keyW, landscape 0.75 keyW; mic = toggle, Resend = 1.5x
            // toggle, Undo = 1.25x toggle. Clipboard bubble fixed width
            // showing 5 Chinese chars (measured below), rest blank.
            int screenW = getResources().getDisplayMetrics().widthPixels;
            int screenH = getResources().getDisplayMetrics().heightPixels;
            boolean landscape = screenW > screenH;
            int keyW = screenW / 10;
            int toggleW = (int)(keyW * (landscape ? 0.75f : 1.1f));
            int micW = toggleW;
            int resendW = (int)(toggleW * 1.5f), undoW = (int)(toggleW * 1.25f);
            CrashLog.write("LU candidate row screen=" + screenW + "x" + screenH
                + " landscape=" + landscape + " keyW=" + keyW
                + " toggle=" + toggleW + " mic=" + micW
                + " resend=" + resendW + " undo=" + undoW
                + " side=" + luExtraSide());
            android.view.View bar = mCandidateInInputView.findViewById(R.id.candidate_bar);
            mLuExtraToggle = new android.widget.Button(mThemeContext != null ? mThemeContext : this);
            mLuExtraToggle.setText(mLuExtraOpen ? "合" : "開");
            mLuExtraToggle.setTextColor(0xFFFFFFFF);
            mLuExtraToggle.setTextSize(16);
            android.graphics.drawable.GradientDrawable tbg = new android.graphics.drawable.GradientDrawable();
            tbg.setColor(0xFFB45A1E); tbg.setCornerRadius(10 * density);
            mLuExtraToggle.setBackground(tbg);
            mLuExtraToggle.setMinWidth(toggleW); mLuExtraToggle.setMinHeight(0);
            mLuExtraToggle.setPadding(0,0,0,0);
            // Lu V25.11.18: toggle click listener was lost when the
            // button was rebuilt/moved back beside mic (button created
            // with no OnClickListener, so taps did nothing and no log).
            // Reference mLuExtraArea at click time (built after toggle).
            mLuExtraToggle.setClickable(true);
            mLuExtraToggle.setFocusable(false);
            mLuExtraToggle.setOnClickListener(v -> {
                mLuExtraOpen = !mLuExtraOpen;
                if (mLuExtraArea != null)
                    mLuExtraArea.setVisibility(mLuExtraOpen ? View.VISIBLE : View.GONE);
                mLuExtraToggle.setText(mLuExtraOpen ? "\u5408" : "\u958b");
                CrashLog.write("LU toggle click extraOpen=" + mLuExtraOpen
                    + " side=" + luExtraSide());
                if (mCandidateInInputView != null) mCandidateInInputView.requestLayout();
            });
            // Lu V25.11.16: toggle back in candidate row beside mic
            // (beside A/L blocked half that key). Added to overlay frame below.
            // Lu V25.11.1: Resend fixed in candidate row between clipboard
            // bubble and mic (靠右: right edge fixed, bubble extends left;
            // 靠左: mirrored to left side). Width fixed so variable bubble
            // width never pushes it.
            if (mLuResendBtn != null && mLuResendBtn.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) mLuResendBtn.getParent()).removeView(mLuResendBtn);
            if (mLuUndoBtn != null && mLuUndoBtn.getParent() instanceof android.view.ViewGroup)
                ((android.view.ViewGroup) mLuUndoBtn.getParent()).removeView(mLuUndoBtn);
            mLuResendBtn = new android.widget.Button(mThemeContext != null ? mThemeContext : this);
            mLuResendBtn.setTag("lu_resend"); mLuResendBtn.setText("Resend"); mLuResendBtn.setAllCaps(false);
            mLuResendBtn.setTextColor(0xFFF0F0F0); mLuResendBtn.setTextSize(14);
            android.graphics.drawable.GradientDrawable rbg = new android.graphics.drawable.GradientDrawable();
            rbg.setColor(0xFF3A3230); rbg.setCornerRadius(999f); rbg.setStroke(1, 0xFF6B5D58);
            mLuResendBtn.setBackground(rbg);
            mLuResendBtn.setMinWidth(0); mLuResendBtn.setMinHeight(0); mLuResendBtn.setPadding(0,0,0,0);
            mLuResendBtn.setOnClickListener(v -> luResend());
            android.view.View pasteBtn = mCandidateInInputView.findViewById(R.id.candidate_paste);
            if (pasteBtn != null && pasteBtn.getParent() instanceof android.widget.FrameLayout) {
                android.widget.FrameLayout frame = (android.widget.FrameLayout) pasteBtn.getParent();
                android.widget.FrameLayout.LayoutParams rlp = new android.widget.FrameLayout.LayoutParams(
                        resendW, (int)(40*density));
                rlp.gravity = android.view.Gravity.CENTER_VERTICAL
                        | (left ? android.view.Gravity.LEFT : android.view.Gravity.RIGHT);
                // Lu V25.11.3: order clipboard | Resend | Undo | mic.
                // Undo visible first (Undo, then Redo in extra area).
                // Lu V25.11.12: mic mirrored too (靠左 order 開|mic|Resend|Undo|clipboard).
                if (left) rlp.leftMargin = toggleW + micW + (int)(12*density); else rlp.rightMargin = undoW + micW + toggleW + (int)(16*density);
                mLuResendBtn.setLayoutParams(rlp);
                frame.addView(mLuResendBtn);
                mLuUndoBtn = new android.widget.Button(mThemeContext != null ? mThemeContext : this);
                mLuUndoBtn.setTag("lu_undo"); mLuUndoBtn.setText("Undo"); mLuUndoBtn.setAllCaps(false);
                mLuUndoBtn.setTextColor(0xFFF0F0F0); mLuUndoBtn.setTextSize(14);
                android.graphics.drawable.GradientDrawable ubg = new android.graphics.drawable.GradientDrawable();
                ubg.setColor(0xFF3A3230); ubg.setCornerRadius(999f); ubg.setStroke(1, 0xFF6B5D58);
                mLuUndoBtn.setBackground(ubg);
                mLuUndoBtn.setMinWidth(0); mLuUndoBtn.setMinHeight(0); mLuUndoBtn.setPadding(0,0,0,0);
                mLuUndoBtn.setOnClickListener(v -> {
                    luHistLoad();
                    CrashLog.write("LU undo-button tap hist=" + mLuHist.size() + " pos=" + mLuHistPos);
                    luUndo();
                });
                android.widget.FrameLayout.LayoutParams ulp = new android.widget.FrameLayout.LayoutParams(
                        undoW, (int)(40*density));
                ulp.gravity = android.view.Gravity.CENTER_VERTICAL
                        | (left ? android.view.Gravity.LEFT : android.view.Gravity.RIGHT);
                if (left) ulp.leftMargin = toggleW + micW + resendW + (int)(16*density); else ulp.rightMargin = micW + toggleW + (int)(12*density);
                mLuUndoBtn.setLayoutParams(ulp);
                frame.addView(mLuUndoBtn);
                // Lu V25.11.11: clipboard bubble fixed width = 5 Chinese
                // chars of text + icon + drawable padding + oval-end
                // padding, ellipsized, fixed position; never squeezes
                // Resend/Undo/mic. Remaining row space stays blank.
                android.widget.FrameLayout.LayoutParams plp =
                        (android.widget.FrameLayout.LayoutParams) pasteBtn.getLayoutParams();
                int clipW = (int)(160*density);
                if (pasteBtn instanceof android.widget.TextView) {
                    android.widget.TextView ptv = (android.widget.TextView) pasteBtn;
                    float fiveChars = ptv.getPaint().measureText("\u570b\u570b\u570b\u570b\u570b");
                    int iconW = (int)(20*density);
                    android.graphics.drawable.Drawable[] cd = ptv.getCompoundDrawables();
                    if (cd != null && cd[0] != null && cd[0].getIntrinsicWidth() > 0)
                        iconW = cd[0].getIntrinsicWidth();
                    clipW = (int)Math.ceil(fiveChars) + iconW + ptv.getCompoundDrawablePadding()
                            + ptv.getPaddingLeft() + ptv.getPaddingRight();
                    ptv.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    ptv.setSingleLine(true);
                    ptv.setMinWidth(0);
                    ptv.setMaxWidth(clipW);
                }
                plp.width = clipW;
                CrashLog.write("LU clipboard fixedW=" + clipW + " keyW=" + keyW
                    + " ratio=" + String.format(java.util.Locale.US, "%.2f", clipW/(float)keyW));
                if (left) {
                    plp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.LEFT;
                    plp.leftMargin = toggleW + micW + resendW + undoW + (int)(20*density);
                    plp.rightMargin = 0;
                } else {
                    plp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.RIGHT;
                    plp.leftMargin = 0;
                    plp.rightMargin = resendW + undoW + micW + toggleW + (int)(20*density);
                }
                // Pin mic (candidate_right) to frame right edge: layer full
                // width + candidate view takes remaining space.
                android.view.View layer = mCandidateInInputView.findViewById(R.id.skinCandidateLayer);
                if (layer != null) {
                    android.view.ViewGroup.LayoutParams llp = layer.getLayoutParams();
                    llp.width = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
                    layer.setLayoutParams(llp);
                }
                android.view.View cand = mCandidateInInputView.findViewById(R.id.candidatesView);
                if (cand != null && cand.getLayoutParams() instanceof android.widget.LinearLayout.LayoutParams) {
                    android.widget.LinearLayout.LayoutParams clp =
                        (android.widget.LinearLayout.LayoutParams) cand.getLayoutParams();
                    clp.width = 0; clp.weight = 1f;
                    cand.setLayoutParams(clp);
                }
                // Lu V25.11.12: mic (candidate_right) was inside
                // skinCandidateLayer LinearLayout, so in landscape靠右 it
                // could be pushed/clipped out of sight and in靠左 it stayed
                // at far right (never mirrored). Move its parent into the
                // overlay FrameLayout with explicit gravity/margin like
                // Resend/Undo:靠右 pinned to frame right edge (just left of
                // toggle),靠左 pinned to frame left edge (just right of
                // toggle). Visibility still driven by container
                // requestLayout via mButtonRightExpand.
                android.view.View micBtn = mCandidateInInputView.findViewById(R.id.candidate_right);
                android.view.View micParent = mCandidateInInputView.findViewById(R.id.candidate_right_parent);
                if (micBtn != null) {
                    android.view.ViewGroup.LayoutParams mlp = micBtn.getLayoutParams();
                    mlp.width = micW; mlp.height = android.view.ViewGroup.LayoutParams.MATCH_PARENT;
                    micBtn.setLayoutParams(mlp);
                    micBtn.setPadding(0,0,0,0);
                    micBtn.setRotation(0f); micBtn.setScaleX(1f); micBtn.setScaleY(1f);
                    micBtn.setVisibility(View.VISIBLE);
                }
                if (micParent != null) {
                    if (micParent.getParent() instanceof android.view.ViewGroup)
                        ((android.view.ViewGroup) micParent.getParent()).removeView(micParent);
                    android.widget.FrameLayout.LayoutParams mplp = new android.widget.FrameLayout.LayoutParams(
                            micW, android.view.ViewGroup.LayoutParams.MATCH_PARENT);
                    mplp.gravity = android.view.Gravity.CENTER_VERTICAL
                            | (left ? android.view.Gravity.LEFT : android.view.Gravity.RIGHT);
                    if (left) mplp.leftMargin = toggleW + (int)(8*density); else mplp.rightMargin = toggleW + (int)(8*density);
                    micParent.setLayoutParams(mplp);
                    frame.addView(micParent);
                    final android.view.View mp = micParent;
                    mp.post(() -> CrashLog.write("LU mic pos side=" + luExtraSide()
                        + " landscape=" + landscape + " left=" + mp.getLeft()
                        + " right=" + mp.getRight() + " w=" + mp.getWidth()
                        + " vis=" + mp.getVisibility()
                        + " frameW=" + frame.getWidth()));
                }
                // Reserve candidate area beside toggle+mic/expand so
                // composing/candidates show directly both sides (靠左
                // first items were hidden under left overlay buttons).
                if (layer != null && layer.getLayoutParams() instanceof android.widget.FrameLayout.LayoutParams) {
                    android.widget.FrameLayout.LayoutParams llp2 =
                        (android.widget.FrameLayout.LayoutParams) layer.getLayoutParams();
                    int reserve = toggleW + micW + (int)(12*density);
                    llp2.leftMargin = left ? reserve : 0;
                    llp2.rightMargin = left ? 0 : reserve;
                    layer.setLayoutParams(llp2);
                    final android.view.View fl = layer;
                    fl.post(() -> CrashLog.write("LU candidate area side=" + luExtraSide()
                        + " left=" + fl.getLeft() + " right=" + fl.getRight()
                        + " w=" + fl.getWidth() + " reserve=" + reserve
                        + " frameW=" + frame.getWidth()));
                }
                android.widget.FrameLayout.LayoutParams tlp2 = new android.widget.FrameLayout.LayoutParams(
                        toggleW, (int)(40*density));
                tlp2.gravity = android.view.Gravity.CENTER_VERTICAL
                        | (left ? android.view.Gravity.LEFT : android.view.Gravity.RIGHT);
                if (left) tlp2.leftMargin = (int)(4*density); else tlp2.rightMargin = (int)(4*density);
                mLuExtraToggle.setLayoutParams(tlp2);
                frame.addView(mLuExtraToggle);
                mLuExtraToggle.bringToFront();
                CrashLog.write("LU toggle side=" + luExtraSide() + " beside mic w=" + toggleW);
                pasteBtn.setLayoutParams(plp);
            }
            mCandidateInInputView.luResendButton = mLuResendBtn;
            mCandidateInInputView.luUndoButton = mLuUndoBtn;
            // extra area: two rows, keys only in the reachable half
            android.widget.LinearLayout area = new android.widget.LinearLayout(this);
            area.setOrientation(android.widget.LinearLayout.VERTICAL);
            area.setBackgroundColor(0xFF151515);
            String[][] rows = left
                ? new String[][]{{"Page","\u2195","\u2191","Redo"},{"\u2190","\u2193","\u2192"}}
                : new String[][]{{"Redo","\u2191","Page\n\u2195"},{"\u2190","\u2193","\u2192"}};
            // build rows explicitly to keep labels exact
            java.util.List<java.util.List<String>> rowLabels = new java.util.ArrayList<>();
            if (left) {
                rowLabels.add(java.util.Arrays.asList("Page\n\u2195", "\u2191", "Redo\n\u2195"));
            } else {
                rowLabels.add(java.util.Arrays.asList("Redo\n\u2195", "\u2191", "Page\n\u2195"));
            }
            rowLabels.add(java.util.Arrays.asList("\u2190", "\u2193", "\u2192"));
            boolean firstRow = true;
            for (java.util.List<String> row : rowLabels) {
                android.widget.LinearLayout r = new android.widget.LinearLayout(this);
                r.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                // Lu V25.11.13: version in empty half (spacer height was 1px, text clipped invisible in V25.11.12) of extra area so Lu
                // can tell which build the keyboard is, without covering
                // any button (spacer side: left when靠右, right when靠左).
                android.view.View spacer;
                if (firstRow) {
                    // Lu V25.11.22: empty half holds version + emoji entry
                    // + about/feedback entry (users rarely open home).
                    // Lu V25.11.23: two rows so version+emoji+about all
                    // fit empty half (single row overflowed, about clipped).
                    android.widget.LinearLayout emptyHalf = new android.widget.LinearLayout(this);
                    emptyHalf.setOrientation(android.widget.LinearLayout.VERTICAL);
                    android.widget.TextView ver = new android.widget.TextView(this);
                    ver.setText("HLO V25.11.31");
                    ver.setTextColor(0xFFE8E8E8); ver.setTextSize(13); ver.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    ver.setSingleLine(true);
                    int vp = (int)(6*density);
                    ver.setPadding(vp, (int)(2*density), vp, 0);
                    emptyHalf.addView(ver, new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, (int)(18*density)));
                    android.widget.LinearLayout btnRow = new android.widget.LinearLayout(this);
                    btnRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                    android.widget.Button emojiBtn = new android.widget.Button(this);
                    emojiBtn.setText("\uD83D\uDE00"); emojiBtn.setAllCaps(false);
                    emojiBtn.setTextSize(16); emojiBtn.setMinWidth(0); emojiBtn.setMinHeight(0);
                    emojiBtn.setPadding(0,0,0,0);
                    emojiBtn.setBackgroundColor(0xFF2D2D2D);
                    emojiBtn.setOnClickListener(v -> {
                        CrashLog.write("LU emoji entry extra-area");
                        showEmojiPanel();
                    });
                    android.widget.LinearLayout.LayoutParams elp = new android.widget.LinearLayout.LayoutParams(
                        (int)(52*density), (int)(32*density));
                    elp.setMargins((int)(4*density),0,(int)(4*density),(int)(2*density));
                    btnRow.addView(emojiBtn, elp);
                    android.widget.Button aboutBtn = new android.widget.Button(this);
                    aboutBtn.setText("\u95dc\u65bc/\u56de\u994b"); aboutBtn.setAllCaps(false);
                    aboutBtn.setTextColor(0xFFF0F0F0); aboutBtn.setTextSize(13);
                    aboutBtn.setSingleLine(true);
                    aboutBtn.setMinWidth(0); aboutBtn.setMinHeight(0);
                    aboutBtn.setPadding(0,0,0,0);
                    aboutBtn.setBackgroundColor(0xFF2D2D2D);
                    aboutBtn.setOnClickListener(v -> luShowAboutFeedback());
                    android.widget.LinearLayout.LayoutParams alp = new android.widget.LinearLayout.LayoutParams(
                        0, (int)(32*density), 1f);
                    alp.setMargins(0,0,(int)(4*density),(int)(2*density));
                    btnRow.addView(aboutBtn, alp);
                    emptyHalf.addView(btnRow, new android.widget.LinearLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT, (int)(34*density)));
                    spacer = emptyHalf;
                } else {
                    spacer = new android.view.View(this);
                }
                if (firstRow) {
                    final android.view.View fv = spacer;
                    fv.post(() -> CrashLog.write("LU version view text=HLO V25.11.31"
                        + " left=" + fv.getLeft() + " top=" + fv.getTop()
                        + " w=" + fv.getWidth() + " h=" + fv.getHeight()
                        + " vis=" + fv.getVisibility() + " side=" + luExtraSide()));
                }
                firstRow = false;
                r.addView(spacer, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1f));
                java.util.List<String> ordered = left ? row : row;
                android.widget.LinearLayout keys = new android.widget.LinearLayout(this);
                keys.setOrientation(android.widget.LinearLayout.HORIZONTAL);
                for (String label : ordered) keys.addView(luExtraButton(label, density));
                if (left) { r.removeView(spacer); r.addView(keys); r.addView(spacer, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.MATCH_PARENT, 1f)); }
                else r.addView(keys);
                area.addView(r);
            }
            area.setVisibility(mLuExtraOpen ? View.VISIBLE : View.GONE);
            mLuExtraArea = area;
            mCandidateInInputView.addView(area, 1);
            CrashLog.write("LU extra keys built side=" + luExtraSide());
        } catch (Throwable e) {
            CrashLog.write("LU extra keys setup exception " + e);
        }
    }
    private android.widget.Button luExtraButton(final String label, float density) {
        android.widget.Button b = new android.widget.Button(this);
        b.setText(label); b.setAllCaps(false);
        b.setTextColor(0xFFF0F0F0); b.setTextSize(label.length()>3?15:20);
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xFF2D2D2D); bg.setCornerRadius(12*density);
        b.setBackground(bg); b.setMinWidth(0); b.setMinHeight(0); b.setPadding(0,0,0,0);
        int keyW = getResources().getDisplayMetrics().widthPixels / 10;
        int w = (int)(keyW * 1.55f); // 1.55 key widths
        CrashLog.write("LU extra button keyW=" + keyW + " w=" + w);
        boolean land = getResources().getDisplayMetrics().widthPixels
                > getResources().getDisplayMetrics().heightPixels;
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(w, (int)((land?38:52)*density));
        lp.setMargins((int)(3*density),(int)(3*density),(int)(3*density),(int)(3*density));
        b.setLayoutParams(lp);
        if (label.startsWith("Redo")) {
            final float[] downY = new float[1];
            b.setOnTouchListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) { downY[0]=ev.getY(); return true; }
                if (ev.getAction() == android.view.MotionEvent.ACTION_UP) {
                    float dy = ev.getY() - downY[0];
                    CrashLog.write("LU redo-key dy=" + (int)dy + " thresh=" + (int)(12*density));
                    if (dy > 12*density) luUndo(); else luRedo();
                    return true;
                }
                return true;
            });
        } else if (label.startsWith("Page")) {
            final float[] downY = new float[1];
            b.setOnTouchListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_DOWN) { downY[0]=ev.getY(); return true; }
                if (ev.getAction() == android.view.MotionEvent.ACTION_UP) {
                    float dy = ev.getY() - downY[0];
                    // Lu V25.11.2: tap = PageDown, swipe up = PageUp,
                    // swipe down = PageDown.
                    int code = dy < -12*density ? KeyEvent.KEYCODE_PAGE_UP
                             : KeyEvent.KEYCODE_PAGE_DOWN;
                    CrashLog.write("LU page dy=" + (int)dy + " code=" + code);
                    keyDownUp(code, false);
                    return true;
                }
                return true;
            });
        } else {
            b.setOnClickListener(v -> {
                if ("\u2191".equals(label)) keyDownUp(KeyEvent.KEYCODE_DPAD_UP, false);
                else if ("\u2193".equals(label)) keyDownUp(KeyEvent.KEYCODE_DPAD_DOWN, false);
                else if ("\u2190".equals(label)) keyDownUp(KeyEvent.KEYCODE_DPAD_LEFT, false);
                else if ("\u2192".equals(label)) keyDownUp(KeyEvent.KEYCODE_DPAD_RIGHT, false);
            });
        }
        return b;
    }

    private void initialViewAndSwitcher(boolean forceRecreate) {
        if (DEBUG)
            Log.i(TAG, "initialViewAndSwitcher() mKeyboardThemeIndex = " + mKeyboardThemeIndex
                    + ", mLIMEPref.getKeyboardTheme() = " + mLIMEPref.getKeyboardTheme());

        boolean mForceRecreate = forceRecreate;
        if (mKeyboardThemeIndex != mLIMEPref.getKeyboardTheme()) {
            mKeyboardThemeIndex = mLIMEPref.getKeyboardTheme();
            mForceRecreate = true;
            mThemeContext = null;
            if (mKeyboardSwitcher != null)
                mKeyboardSwitcher.resetKeyboards(true);
        }

        // Custom skin: rebuild views when day/night flips or a new skin was imported.
        if (skinStateChanged()) {
            mForceRecreate = true;
            mThemeContext = null;
            if (mKeyboardSwitcher != null)
                mKeyboardSwitcher.resetKeyboards(true);
        }
        mSkinNightMode = SkinManager.isNightMode(this);
        mSkinNavBarShown = SkinKeyboardTweaker.isNavigationBarShown(this);
        mSkinGeneration = SkinManager.getInstance().getGeneration();

        if (mThemeContext == null) {
            mThemeContext = new ContextThemeWrapper(this, getKeyboardTheme());
            if (mKeyboardSwitcher != null)
                mKeyboardSwitcher.setThemedContext(mThemeContext);

        }

        if (mFixedCandidateViewOn) { // Have candidateview in InputView
            // Create inputView if it's null
            if (mCandidateInInputView == null || mForceRecreate) {
                // Re-attach below when replacing a live tree: paths like
                // onConfigurationChanged() recreate without setInputView(),
                // leaving the window showing the old tree while all fields
                // point at the new one.
                boolean replacingExisting = mCandidateInInputView != null;

                mCandidateInInputView = (CandidateInInputViewContainer) LayoutInflater.from(mThemeContext).inflate(
                        R.layout.inputcandidate, null);
                mInputView = mCandidateInInputView.findViewById(R.id.keyboard);
                mInputView.setOnKeyboardActionListener(this);
                mInputView.setSkinKeySwipeListener(mSkinKeySwipeListener);
                mInputView.setSkinSpaceLabelProvider(mSkinSpaceLabelProvider);
                hasDistinctMultitouch = mInputView.hasDistinctMultitouch();
                mInputView.setHardwareAcceleratedDrawingEnabled(mIsHardwareAcceleratedDrawingEnabled);
                mCandidateInInputView.initViews();
                setupLuExtraKeys();
                mCandidateViewInInputView = mCandidateInInputView.findViewById(R.id.candidatesView);
                mCandidateViewInInputView.setService(this);

                candidateHintView = mCandidateInInputView.findViewById(R.id.candidate_hint);

                mSkinToolbar = mCandidateInInputView.findViewById(R.id.skinToolbar);
                mSkinCandidateLayer = mCandidateInInputView.findViewById(R.id.skinCandidateLayer);
                setupSkinToolbar();

                mKeyboardFrame = mCandidateInInputView.findViewById(R.id.keyboardFrame);
                mEmojiPanel = null; // belonged to the replaced view tree

                if (replacingExisting)
                    setInputView(mCandidateInInputView);
            }
            if (mCandidateView != mCandidateViewInInputView)
                mCandidateView = mCandidateViewInInputView;

        } else {
            if (mInputView == null || forceRecreate) {
                boolean replacingExisting = mInputView != null;
                mInputView = (LIMEKeyboardView) LayoutInflater.from(mThemeContext).inflate(R.layout.input, null);
                mInputView.setOnKeyboardActionListener(this);
                mInputView.setSkinKeySwipeListener(mSkinKeySwipeListener);
                mInputView.setSkinSpaceLabelProvider(mSkinSpaceLabelProvider);
                mInputView.setHardwareAcceleratedDrawingEnabled(mIsHardwareAcceleratedDrawingEnabled);

                if (replacingExisting)
                    setInputView(mInputView);

                mKeyboardFrame = null; // no frame to host the emoji panel in this layout
                mEmojiPanel = null;
            }
            mCandidateView = mCandidateViewStandAlone;

        }

        // Check if mKeyboardSwitcher == null
        if (mKeyboardSwitcher == null) {
            mKeyboardSwitcher = new LIMEKeyboardSwitcher(this, mThemeContext);
        }
        mKeyboardSwitcher.setInputView(mInputView);
        buildActivatedIMList();
        mKeyboardSwitcher.setActivatedIMList(activatedIMList, activatedIMNameList, activatedIMShortNameList);

        if (mKeyboardSwitcher.getKeyboardSize() == 0 && SearchSrv != null) {
            try {
                mKeyboardSwitcher.setKeyboardList(SearchSrv.getKeyboardList());
                mKeyboardSwitcher.setImList(SearchSrv.getImList());
            } catch (RemoteException e) {
                e.printStackTrace();
            }
        }

        adjustHintPosition();
    }

    private void adjustHintPosition() {
        if (mKeyboardSwitcher.getImKeyboard(activeIM).equals("lime")) {
            candidateHintView.setTranslationY(pxToDp(-20, this));
        }
    }

    private int pxToDp(int px, LIMEService limeService) {
        return (int) (limeService.getResources().getDisplayMetrics().density * px);
    }

    /**
     * For initializing Chinese IM and corresponding soft keyboards.
     */
    private void initialIMKeyboard() {
        if (DEBUG)
            Log.i(TAG, "initalizeIMKeyboard(): keyboardSelection:" + activeIM);
        // mEnglishOnly = false;
        // super.setCandidatesViewShown(false);

        switch (activeIM) {
            case "custom":
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);

                hasNumberMapping = mLIMEPref.getAllowNumberMapping();
                hasSymbolMapping = mLIMEPref.getAllowSymoblMapping();
                break;
            case "cj":
            case "scj":
            case "cj5":
            case "ecj":
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                hasNumberMapping = false;
                hasSymbolMapping = false;
                break;
            case "phonetic":
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                // Jeremy '11,6,18 ETEN 26 has no number mapping
                boolean standardPhonetic = !(mLIMEPref.getPhoneticKeyboardType().equals("eten26")
                        || mLIMEPref.getPhoneticKeyboardType().equals("hsu"));
                hasNumberMapping = standardPhonetic;
                hasSymbolMapping = standardPhonetic;
                break;
            case "ez":
            case "dayi":
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                hasNumberMapping = true;
                hasSymbolMapping = true;
                break;
            case "array10":
                hasNumberMapping = true;
                hasSymbolMapping = false;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
            case "array":
                hasNumberMapping = true; // Jeremy '12,4,28 array 30 actually use number combination keys to enter
                                         // symbols1

                hasSymbolMapping = true;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
            case "wb":
                hasNumberMapping = false;
                hasSymbolMapping = true;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
            case "hs":
                hasNumberMapping = true;
                hasSymbolMapping = true;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
            case "pinyin":
                hasNumberMapping = true;
                hasSymbolMapping = false;
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
            default:
                mKeyboardSwitcher.setKeyboardMode(activeIM,
                        LIMEKeyboardSwitcher.MODE_TEXT, mImeOptions, true, false, false);
                break;
        }
        // Jeremy '11,9,3 for phone numeric key direct input on chacha
        if (mLIMEPref.getPhysicalKeyboardType().equals("chacha"))
            hasNumberMapping = false;
        String tablename = activeIM;
        if (tablename.equals("custom") || tablename.equals("phone")) {
            tablename = "custom";
        }
        // Jeremy '11,6,10 pass hasnumbermapping and hassymbolmapping to searchservice
        // for selkey validation.
        if (DEBUG)
            Log.i(TAG, "switchKeyboard() current keyboard:" +
                    tablename + " hasnumbermapping:" + hasNumberMapping + " hasSymbolMapping:" + hasSymbolMapping);
        SearchSrv.setTablename(tablename, hasNumberMapping, hasSymbolMapping);
    }

    private boolean handleSelkey(int primaryCode) {
        if (DEBUG)
            Log.i(TAG, "handleSelKey()");
        // Jeremy '12,4,1 only do selkey on starndard keyboard

        // Check if disable physical key option is open
        if ((disable_physical_selection && hasPhysicalKeyPressed)
                || !mLIMEPref.getPhysicalKeyboardType().equals("normal_keyboard")) {
            return false;
        }

        if (DEBUG)
            Log.i(TAG, "handleSelkey():primarycode:" + primaryCode);

        int i = -1;
        if (mComposing.length() > 0 && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
            String selkey = "";

            // Jeremy '12,7,5 rewrite the selkey processing
            if (!(disable_physical_selection && hasPhysicalKeyPressed)) {
                try {
                    selkey = SearchSrv.getSelkey();
                } catch (RemoteException ignored) {
                    ignored.printStackTrace();
                }

                String mixedModeSelkey = "`";
                if (hasSymbolMapping && !activeIM.equals("dayi")
                        && !(activeIM.equals("phonetic")
                                && mLIMEPref.getPhoneticKeyboardType().equals("standard"))) {
                    mixedModeSelkey = " ";
                }

                int selkeyOption = mLIMEPref.getSelkeyOption();
                if (selkeyOption == 1)
                    selkey = mixedModeSelkey + selkey;
                else if (selkeyOption == 2)
                    selkey = mixedModeSelkey + " " + selkey;

                i = selkey.indexOf((char) primaryCode);

                // Jeremy '12,7,11 bypass space as first tone for phonetic
                if (i >= 0 && selkey.substring(i, i + 1).equals(" ")
                        && primaryCode == MY_KEYCODE_SPACE && activeIM.equals("phonetic")
                        // && mLIMEPref.getParameterBoolean("doLDPhonetic", true)
                        && !(mComposing.toString().endsWith(" ") || mComposing.length() == 0)) {
                    return false;
                }

            }

            // Jeremy '12,4,29 use mEnglishOnly instead of onIM
        } else if (mEnglishOnly || (mComposing.length() == 0)) {
            // related candidates view
            String relatedSelkey = "!@#$%^&*()";
            i = relatedSelkey.indexOf(primaryCode);
        }

        if (i < 0 || mCandidateList == null || i >= mCandidateList.size()) {
            return false;
        } else {
            pickCandidateManually(i);
            return true;
        }

    }

    /**
     * This method construct candidate view and add key code to composing object
     */
    private void handleCharacter(int primaryCode) {
        // Jeremy '11,6,9 Cleaned code!!
        if (DEBUG)
            Log.i(TAG, "handleCharacter():primaryCode:" + primaryCode
                    + ", metaState = " + mMetaState
                    + ", hasPhysicalKeyPressed = " + hasPhysicalKeyPressed
                    + ", currentSoftKeyboard=" + currentSoftKeyboard);

        // Jeremy '11,6,6 processing physical keyboard selkeys.
        // Move here '11,6,9 to have lower priority than hasnumbermapping
        if (hasPhysicalKeyPressed && (mCandidateView != null && hasCandidatesShown)) { // Replace isCandidateShown()
                                                                                       // with hasCandidatesShown by
                                                                                       // Jeremy '12,5,6
            if (handleSelkey(primaryCode)) {
                updateShiftKeyState(getCurrentInputEditorInfo());
                if (DEBUG)
                    Log.i(TAG, "handleCharacter() sel key found return now");
                return;
            }
        }

        if (!mEnglishOnly) {

            InputConnection ic = getCurrentInputConnection();

            if (DEBUG)
                Log.i(TAG, "HandleCharacter():"
                        + " ic != null:" + (ic != null)
                        + " isValidLetter:" + isValidLetter(primaryCode)
                        + " isValidDigit:" + isValidDigit(primaryCode)
                        + " isValidSymbol:" + isValidSymbol(primaryCode)
                        + " hasSymbolMapping:" + hasSymbolMapping
                        + " hasNumberMapping:" + hasNumberMapping
                        + " (primaryCode== MY_KEYCODE_SPACE && keyboardSelection.equals(phonetic):"
                        + (primaryCode == MY_KEYCODE_SPACE && activeIM.equals("phonetic"))
                        + " mEnglishOnly:" + mEnglishOnly);

            if ((!hasSymbolMapping) && (primaryCode == ',' || primaryCode == '.')) { // Chinese , and . processing
                                                                                     // //Jeremy '12,4,29 use
                                                                                     // mEnglishOnly instead of onIM
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();
            } else if (!hasSymbolMapping && !hasNumberMapping // Jeremy '11,10.19 fixed to bypass number key in et26 and
                                                              // hsu
                    && (isValidLetter(primaryCode)
                            || (primaryCode == MY_KEYCODE_SPACE && activeIM.equals("phonetic"))) // Jeremy '11,9,6 for
                                                                                                 // et26 and hsu
                    && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                // Log.i(TAG,"handlecharacter(), onIM and no number and no symbol mapping");
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();
            } else if (!hasSymbolMapping
                    && hasNumberMapping
                    && (isValidLetter(primaryCode) || isValidDigit(primaryCode))
                    && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();
            } else if (hasSymbolMapping
                    && !hasNumberMapping
                    && (isValidLetter(primaryCode) || isValidSymbol(primaryCode)
                            || (primaryCode == MY_KEYCODE_SPACE && activeIM.equals("phonetic"))) // Jeremy '11,9,6 for
                                                                                                 // chacha
                    && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();
            } else if (hasSymbolMapping && !hasNumberMapping && activeIM.equals("array")
                    && mComposing != null && mComposing.length() >= 1
                    && getCurrentInputConnection().getTextBeforeCursor(1, 1).charAt(0) == 'w'
                    && Character.isDigit((char) primaryCode)
                    && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                // 27.May.2011 Art : This is the method to check user input type
                // if first previous character is w and second char is number then enable im
                // mode.
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();
            } else if (hasSymbolMapping
                    && hasNumberMapping
                    && (isValidSymbol(primaryCode)
                            || (primaryCode == MY_KEYCODE_SPACE && activeIM.equals("phonetic"))
                            || isValidLetter(primaryCode) || isValidDigit(primaryCode))
                    && !mEnglishOnly) { // Jeremy '12,4,29 use mEnglishOnly instead of onIM
                mComposing.append((char) primaryCode);
                // InputConnection ic=getCurrentInputConnection();
                if (ic != null && mPredictionOn)
                    luSetComposingText(ic, mComposing);
                updateCandidates();
                // misMatched = mComposing.toString();

            } else {

                pickHighlightedCandidate(); // check here.

                if (ic != null) {
                    ic.commitText(String.valueOf((char) primaryCode), 1);
                    luRecordCommit(String.valueOf((char) primaryCode));
                }
                // Jeremy '12,4,21
                finishComposing();
            }

        } else {
            /*
             * Handle when user input English Characters
             */
            if (DEBUG)
                Log.i(TAG, "handleCharacter() english only mode without prediction, committext = "
                        + String.valueOf((char) primaryCode));
            if (isInputViewShown()) {
                if (mInputView.isShifted()) {
                    primaryCode = Character.toUpperCase(primaryCode);
                }
            }

            if (mLIMEPref.getEnglishPrediction() && mPredictionOn && !mKeyboardSwitcher.isSymbols()
                    && (!hasPhysicalKeyPressed || mLIMEPref.getEnglishPredictionOnPhysicalKeyboard())) {
                if (Character.isLetter((char) primaryCode)) {
                    this.tempEnglishWord.append((char) primaryCode);
                    this.updateEnglishPrediction();
                } else {
                    resetTempEnglishWord();
                    this.updateEnglishPrediction();
                }

            }

            getCurrentInputConnection().commitText(
                    String.valueOf((char) primaryCode), 1);
            luRecordCommit(String.valueOf((char) primaryCode));
        }

        if (!(!hasPhysicalKeyPressed && hasDistinctMultitouch))
            updateShiftKeyState(getCurrentInputEditorInfo());
    }

    private void handleClose() {
        if (DEBUG)
            Log.i(TAG, "handleClose()");
        // cancel candidate view if it's shown

        // Jeremy '12,4,23 need to check here.
        finishComposing();

        requestHideSelf(0);
        mInputView.closing();
    }

    private void checkToggleCapsLock() {

        if (mInputView.getKeyboard().isShifted()) {
            toggleCapsLock();
        }

    }

    private void toggleCapsLock() {
        mCapsLock = !mCapsLock;
        if (mKeyboardSwitcher.isAlphabetMode()) {
            ((LIMEKeyboard) mInputView.getKeyboard()).setShiftLocked(mCapsLock);
        } else {
            if (mCapsLock) {
                if (DEBUG) {
                    Log.i(TAG, "toggleCapsLock():mCapsLock:true");
                }
                if (!mKeyboardSwitcher.isShifted())
                    mKeyboardSwitcher.toggleShift();
                ((LIMEKeyboard) mInputView.getKeyboard()).setShiftLocked(true);
            } else {
                if (DEBUG) {
                    Log.i(TAG, "toggleCapsLock():mCapsLock:false");
                }
                ((LIMEKeyboard) mInputView.getKeyboard()).setShiftLocked(false);
                if (mKeyboardSwitcher.isShifted())
                    mKeyboardSwitcher.toggleShift();

            }
        }
    }

    /*
     * public boolean isWordSeparator(int code) {
     * //Jeremy '11,5,31
     * String separators = getResources().getString(R.string.word_separators);
     * return separators.contains(String.valueOf((char) code));
     * 
     * }
     */
    // Jeremy '12,5,11 add return value from mCandidate.takeselectedsuggestion()
    public boolean pickHighlightedCandidate() {
        // Physical keyboard mode: commit directly using selectedCandidate
        // since mCandidateView isn't updated with the mini floating bar's suggestions
        if (hasPhysicalKeyPressed && selectedCandidate != null
                && mCandidateList != null && !mCandidateList.isEmpty()) {
            InputConnection ic = getCurrentInputConnection();
            commitTyped(ic);
            dismissMiniCandidatePopup();
            return true;
        }
        return mCandidateView != null && mCandidateView.takeSelectedSuggestion();
    }

    public void requestFullRecords(boolean isRelatedPhrase) {
        if (DEBUG)
            Log.i(TAG, "requestFullRecords()");

        if (isRelatedPhrase)
            this.updateRelatedPhrase(true);
        else
            this.updateCandidates(true);

    }

    public void pickCandidateManually(int index) {
        if (DEBUG)
            Log.i(TAG, "pickCandidateManually():"
                    + "Pick up candidate at index : " + index);

        // This is to prevent if user select the index more than the list
        if (mCandidateList != null && index >= mCandidateList.size()) {
            return;
        }

        if (mCandidateList != null && mCandidateList.size() > 0) {
            selectedCandidate = mCandidateList.get(index);
            // selectedIndex = index;
        }

        InputConnection ic = getCurrentInputConnection();

        if (mCompletionOn && mCompletions != null && index >= 0
                && selectedCandidate.isPartialMatchToCodeRecord()
                && index < mCompletions.length) { // user picked the completion suggestion item.
            CompletionInfo ci = mCompletions[index];
            if (ic != null)
                ic.commitCompletion(ci);
            if (DEBUG)
                Log.i(TAG, "pickSuggestionManually():mCompletionOn:" + mCompletionOn);

        } else if ((mComposing.length() > 0
                || (selectedCandidate != null && !selectedCandidate.isComposingCodeRecord()))
                && !mEnglishOnly) { // user picked candidates from composing candidate or related phrase candidates
            // Jeremy '12,4,29 use mEnglishOnly instead of onIM
            commitTyped(ic);
        } else if (mLIMEPref.getEnglishPrediction() && tempEnglishList != null
                && tempEnglishList.size() > 0) { // user picked English prediction suggestions

            // Log.i("EMOJI-commit-index:", index + "");
            // Log.i("EMOJI-commit:", tempEnglishList.size() + "");

            if (this.tempEnglishList.get(index).isEmojiRecord()) {
                if (ic != null) {
                    String w = this.tempEnglishList.get(index).getWord() + " ";
                    ic.commitText(w, 1); luRecordCommit(w);
                }
            } else {
                if (ic != null) {
                    String w = this.tempEnglishList.get(index).getWord()
                            .substring(tempEnglishWord.length()) + " ";
                    ic.commitText(w, 1); luRecordCommit(w);
                }
            }

            resetTempEnglishWord();

            clearSuggestions();

        }

        if (currentSoftKeyboard.contains("wb")) {
            if (ic != null && mPredictionOn)
                ic.setComposingText("", 0);
        }

    }

    public void swipeRight() {
        pickHighlightedCandidate();
    }

    public void swipeLeft() {
        handleBackspace();
    }

    public void swipeDown() {
        SkinSettings skin = SkinManager.getInstance().getActiveSkin(this);
        if (skin != null && !skin.anySwipeDown()) return;
        handleClose();
    }

    public void swipeUp() {
        SkinSettings skin = SkinManager.getInstance().getActiveSkin(this);
        if (skin != null && !skin.anySwipeUp()) return;
        handleOptions();
    }

    /**
     * First method to call after key press
     */
    public void onPress(int primaryCode) {
        if (DEBUG)
            Log.i(TAG, "onPress(): code = " + primaryCode);

        hasPhysicalKeyPressed = false;

        if (hasDistinctMultitouch && primaryCode == LIMEBaseKeyboard.KEYCODE_SHIFT) {
            hasShiftPress = true;
            hasShiftCombineKeyPressed = false;
            handleShift();
        } else if (hasDistinctMultitouch && hasShiftPress) {
            hasShiftCombineKeyPressed = true;
        }
        doVibrateSound(primaryCode);
    }

    public void doVibrateSound(int primaryCode) {
        if (DEBUG)
            Log.i(TAG, "doVibrateSound()");
        // Lu V25.11.7: vibration switch on home HLO版自訂, default
        // OFF. Double vibration on t swipe: onPress at touch-down
        // vibrates, sliding into the key above fires onPress again.
        boolean luVibrate = android.preference.PreferenceManager
                .getDefaultSharedPreferences(this).getBoolean("lu_vibrate", false);
        if (luVibrate && mLIMEPref.getVibrateOnKeyPressed()) {
            long duration = mLIMEPref.getVibrateLevel();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mVibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                mVibrator.vibrate(duration);
            }
        }
        if (mLIMEPref.getSoundOnKeyPressed()) {
            if (mLIMEPref.getPianoSoundOnKeyPressed()) {
                playPianoNote(primaryCode);
                return;
            }
            int sound = AudioManager.FX_KEYPRESS_STANDARD;
            switch (primaryCode) {
                case LIMEBaseKeyboard.KEYCODE_DELETE:
                    sound = AudioManager.FX_KEYPRESS_DELETE;
                    break;
                case MY_KEYCODE_ENTER:
                    sound = AudioManager.FX_KEYPRESS_RETURN;
                    break;
                case MY_KEYCODE_SPACE:
                    sound = AudioManager.FX_KEYPRESS_SPACEBAR;
                    break;
            }
            float FX_VOLUME = 1.0f;
            mAudioManager.playSoundEffect(sound, FX_VOLUME);
        }
    }

    private void playPianoNote(int primaryCode) {
        // Semitone offsets from the bundled C4 sample; ordinary keys all play the same do,
        // only function keys get their own note.
        int semitones;
        switch (primaryCode) {
            case MY_KEYCODE_SPACE:
                semitones = 7;   // sol
                break;
            case MY_KEYCODE_ENTER:
                semitones = 12;  // high do
                break;
            case LIMEBaseKeyboard.KEYCODE_DELETE:
                semitones = -5;  // low sol
                break;
            case LIMEBaseKeyboard.KEYCODE_SHIFT:
                semitones = -3;  // low la
                break;
            default:
                semitones = 0;   // do
                break;
        }
        // SoundPool rate range is 0.5–2.0: exactly one octave down/up from the C4 sample
        float rate = (float) Math.pow(2, semitones / 12f);
        mSoundPool.play(mPianoSoundId, mPianoGain, mPianoGain, 1, 0, rate);
    }

    /**
     * Last method to execute when key release
     */
    public void onRelease(int primaryCode) {
        if (DEBUG)
            Log.i(TAG, "onRelease(): code = " + primaryCode);
        if (hasDistinctMultitouch && primaryCode == LIMEBaseKeyboard.KEYCODE_SHIFT) {
            hasShiftPress = false;
            if (hasShiftCombineKeyPressed) {
                hasShiftCombineKeyPressed = false;
                updateShiftKeyState(getCurrentInputEditorInfo());
            }
        } else if (hasDistinctMultitouch && !hasShiftPress) {
            updateShiftKeyState(getCurrentInputEditorInfo());

        }
    }

    @Override
    public void onDestroy() {
        if (DEBUG)
            Log.i(TAG, "onDestroy()");

        queryDispatcher.destroy();
        mSoundPool.release();
        // jeremy 12,4,21 need to check again---
        // clearComposing(true); see no need to do this '12,4,21
        super.onDestroy();

    }

    @Override
    public void onCancel() {
        if (DEBUG)
            Log.i(TAG, "onCancel()");
        // clearComposing(); Jeremy '12,4,10 avoid clearcomposing when user slide
        // outside the candidate area

    }

    // updateInputViewShown is now overridden near onEvaluateInputViewShown

    @Override
    public void onFinishInputView(boolean finishingInput) {
        if (mVoiceSessionActive) {
            CrashLog.write("MIC onFinishInputView, stop long-listen session");
            stopVoiceInput();
        }
        CrashLog.write("IME onFinishInputView finishingInput=" + finishingInput
                + " " + editorInfoForLog(getCurrentInputEditorInfo()));
        if (DEBUG)
            Log.i(TAG, "onFinishInputView()");
        super.onFinishInputView(finishingInput);
        hideEmojiPanel(); // Come back to the keyboard when the IME reopens.
        hideCandidateView(); // Jeremy '12,5,7 hideCandiate when inputview is closed but not yet leave the
                             // original field (onfinishinput() will not called).
    }

    /**
     * start voice input
     */
    public void startVoiceInput() {
        // V25.4: mic button toggles a long-listen session. Tap once to
        // start, tap mic again (or tap the popup) to finish. Pauses do
        // not end the session: each recognizer segment that ends on
        // silence / no-match is followed automatically by a new segment,
        // and each finished segment is committed right away.
        if (mVoiceSessionActive) {
            CrashLog.write("MIC toggle off, finish long-listen session");
            stopVoiceInput();
            return;
        }
        CrashLog.write("MIC LIMEService.startVoiceInput V25.4 long-listen "
                + editorInfoForLog(getCurrentInputEditorInfo()));
        try {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                CrashLog.write("MIC no RECORD_AUDIO, launching permission activity");
                Intent i = new Intent(this, VoicePermissionActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            }
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                CrashLog.write("MIC SpeechRecognizer not available, fallback switch");
                String voiceID = LIMEUtilities.isVoiceSearchServiceExist(getBaseContext());
                if (voiceID != null) switchInputMethod(voiceID);
                else Toast.makeText(this, R.string.voice_input_not_available, Toast.LENGTH_LONG).show();
                return;
            }
            stopVoiceInput();
            muteVoiceBeeps(true);
            mVoiceSessionActive = true;
            mVoiceConsecutiveErrors = 0;
            final int generation = ++mVoiceGeneration;
            float density = getResources().getDisplayMetrics().density;
            mVoiceText = new TextView(this);
            mVoiceText.setText("🎤 長聽中…停頓也不會結束，點這裡結束");
            mVoiceText.setTextColor(Color.WHITE);
            mVoiceText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            int pad = (int) (16 * density);
            mVoiceText.setPadding(pad, pad, pad, pad);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xE63A3230);
            bg.setCornerRadius(24 * density);
            bg.setStroke((int) density, 0xFF8A7F7A);
            mVoiceText.setBackground(bg);
            mVoiceText.setOnClickListener(v -> {
                CrashLog.write("MIC popup tapped, finish long-listen session");
                stopVoiceInput();
            });
            mVoicePopup = new PopupWindow(mVoiceText,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT, false);
            mVoicePopup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
            View anchor = getWindow() != null && getWindow().getWindow() != null
                    ? getWindow().getWindow().getDecorView() : mInputView;
            if (anchor != null) {
                // Lu V25.11: banner above the keyboard, not covering keys,
                // so he can keep typing while long-listening.
                int kbH = mCandidateInInputView != null ? mCandidateInInputView.getHeight()
                        : (mInputView != null ? mInputView.getHeight() : (int)(320*density));
                if (kbH <= 0) kbH = (int)(320*density);
                mVoicePopup.showAtLocation(anchor, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM,
                        0, kbH + (int) (12 * density));
            }
            startVoiceSegment(generation);
        } catch (Throwable e) {
            CrashLog.write("MIC startVoiceInput exception " + e);
            Toast.makeText(this, "語音輸入啟動失敗，再按一次試試", Toast.LENGTH_LONG).show();
            stopVoiceInput();
        }
    }

    private void startVoiceSegment(final int generation) {
        if (!mVoiceSessionActive || generation != mVoiceGeneration) return;
        try {
            if (mSpeechRecognizer != null) {
                try { mSpeechRecognizer.destroy(); } catch (Throwable ignored) {}
                mSpeechRecognizer = null;
            }
            mSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            mSpeechRecognizer.setRecognitionListener(new RecognitionListener() {
                public void onReadyForSpeech(Bundle b) {
                    CrashLog.write("MIC onReadyForSpeech gen=" + generation);
                }
                public void onBeginningOfSpeech() {
                    CrashLog.write("MIC onBeginningOfSpeech gen=" + generation);
                    mVoiceConsecutiveErrors = 0;
                    if (mVoiceText != null)
                        mVoiceText.setText("🎤 正在聽…（點這裡結束）");
                }
                public void onRmsChanged(float rms) {}
                public void onBufferReceived(byte[] buf) {}
                public void onEndOfSpeech() {
                    CrashLog.write("MIC onEndOfSpeech gen=" + generation);
                    if (mVoiceText != null) mVoiceText.setText("辨識中…");
                }
                public void onError(int error) {
                    CrashLog.write("MIC onError=" + error + " gen=" + generation
                            + " sessionActive=" + mVoiceSessionActive);
                    if (!mVoiceSessionActive || generation != mVoiceGeneration) return;
                    // Silence / no-match just means a long pause: keep the
                    // session alive and listen again, no toast, no stop.
                    if (error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                            || error == SpeechRecognizer.ERROR_NO_MATCH) {
                        if (mVoiceText != null)
                            mVoiceText.setText("🎤 長聽中…停頓也不會結束，點這裡結束");
                        scheduleVoiceRestart(generation, 350);
                        return;
                    }
                    mVoiceConsecutiveErrors++;
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                            || mVoiceConsecutiveErrors >= 5) {
                        Toast.makeText(LIMEService.this,
                                "語音辨識失敗（" + error + "），再按一次麥克風試試",
                                Toast.LENGTH_LONG).show();
                        stopVoiceInput();
                        return;
                    }
                    long delay = error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                            ? 800 : 1500;
                    scheduleVoiceRestart(generation, delay);
                }
                public void onResults(Bundle results) {
                    java.util.ArrayList<String> list =
                            results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String text = (list != null && !list.isEmpty()) ? list.get(0) : "";
                    CrashLog.write("MIC onResults len=" + text.length()
                            + " gen=" + generation
                            + " sessionActive=" + mVoiceSessionActive);
                    if (!mVoiceSessionActive || generation != mVoiceGeneration) return;
                    mVoiceConsecutiveErrors = 0;
                    if (!text.isEmpty()) {
                        InputConnection ic = getCurrentInputConnection();
                        if (ic != null) { ic.commitText(text, 1); luRecordCommit(text); }
                        else CrashLog.write("MIC onResults but no InputConnection");
                    }
                    // Segment done is not session done: keep listening
                    // until the user taps to finish.
                    if (mVoiceText != null)
                        mVoiceText.setText("🎤 長聽中…繼續說，點這裡結束");
                    scheduleVoiceRestart(generation, 350);
                }
                public void onPartialResults(Bundle partial) {
                    java.util.ArrayList<String> list =
                            partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty() && mVoiceText != null)
                        mVoiceText.setText("🎤 " + list.get(0));
                }
                public void onEvent(int type, Bundle b) {}
            });
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-TW");
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            // Ask the recognizer itself to tolerate long pauses within a
            // segment (some recognizers ignore these; the auto-restart
            // loop above is what guarantees the session survives).
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 15000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 15000L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L);
            CrashLog.write("MIC startListening zh-TW long-listen gen=" + generation);
            mSpeechRecognizer.startListening(intent);
        } catch (Throwable e) {
            CrashLog.write("MIC startVoiceSegment exception " + e);
            if (mVoiceSessionActive && generation == mVoiceGeneration
                    && ++mVoiceConsecutiveErrors < 5) {
                scheduleVoiceRestart(generation, 1500);
            } else {
                Toast.makeText(this, "語音輸入啟動失敗，再按一次試試", Toast.LENGTH_LONG).show();
                stopVoiceInput();
            }
        }
    }

    private void scheduleVoiceRestart(final int generation, long delayMs) {
        if (mVoiceRestartRunnable != null)
            mVoiceHandler.removeCallbacks(mVoiceRestartRunnable);
        mVoiceRestartRunnable = () -> {
            CrashLog.write("MIC auto-restart segment gen=" + generation);
            startVoiceSegment(generation);
        };
        mVoiceHandler.postDelayed(mVoiceRestartRunnable, delayMs);
    }

    private void muteVoiceBeeps(boolean mute) {
        try {
            if (mAudioManager == null)
                mAudioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (mAudioManager == null) return;
            int dir = mute ? AudioManager.ADJUST_MUTE : AudioManager.ADJUST_UNMUTE;
            int[] streams = {AudioManager.STREAM_NOTIFICATION,
                    AudioManager.STREAM_SYSTEM, AudioManager.STREAM_MUSIC};
            for (int stream : streams)
                mAudioManager.adjustStreamVolume(stream, dir, 0);
            mVoiceStreamsMuted = mute;
            CrashLog.write("MIC beep streams " + (mute ? "muted" : "restored"));
        } catch (Throwable e) {
            CrashLog.write("MIC beep mute exception " + e);
        }
    }

    private void stopVoiceInput() {
        if (mVoiceStreamsMuted) muteVoiceBeeps(false);
        mVoiceSessionActive = false;
        mVoiceGeneration++;
        if (mVoiceRestartRunnable != null) {
            mVoiceHandler.removeCallbacks(mVoiceRestartRunnable);
            mVoiceRestartRunnable = null;
        }
        try { if (mSpeechRecognizer != null) { mSpeechRecognizer.destroy(); mSpeechRecognizer = null; } }
        catch (Throwable ignored) {}
        try {
            if (mVoicePopup != null) {
                if (mVoicePopup.getContentView() != null) {
                    mVoicePopup.getContentView().setVisibility(View.GONE);
                    mVoicePopup.getContentView().setBackground(null);
                }
                mVoicePopup.dismiss(); mVoicePopup = null;
            }
        } catch (Throwable ignored) {}
        mVoiceText = null;
        // Lu V25.11.10: mic icon stayed tilted and a white strip remained
        // above keyboard after voice. Reset transform, repaint container.
        try {
            if (mCandidateInInputView != null) {
                android.view.View micBtn = mCandidateInInputView.findViewById(R.id.candidate_right);
                if (micBtn != null) {
                    micBtn.animate().cancel();
                    micBtn.setRotation(0f); micBtn.setRotationX(0f); micBtn.setRotationY(0f);
                    micBtn.setScaleX(1f); micBtn.setScaleY(1f);
                    micBtn.setTranslationX(0f); micBtn.setTranslationY(0f);
                    micBtn.invalidate();
                }
                mCandidateInInputView.setBackgroundColor(0xFF151515);
                mCandidateInInputView.invalidate();
                if (getWindow() != null && getWindow().getWindow() != null)
                    getWindow().getWindow().getDecorView().invalidate();
            }
        } catch (Throwable e) { CrashLog.write("MIC reset transform exception " + e); }
        // Lu V25.11 mic bug: after tapping the popup to finish, the
        // candidate row (mic + clipboard bubble) stayed gone. Force the
        // container to recompute button visibility.
        try {
            setCandidatesViewShown(true);
            if (mCandidateInInputView != null) {
                mCandidateInInputView.post(() -> {
                    mCandidateInInputView.refreshLuButtons();
                    mCandidateInInputView.requestLayout();
                    mCandidateInInputView.invalidate();
                    CrashLog.write("MIC candidate row restored after voice");
                });
            }
        } catch (Throwable e) { CrashLog.write("MIC restore exception " + e); }
    }

    private static class KeyboardTheme {
        final String mName;
        final int mThemeId;
        final int mStyleId;

        KeyboardTheme(String name, int themeId, int styleId) {
            mName = name;
            mThemeId = themeId;
            mStyleId = styleId;
        }
    }

    private static final KeyboardTheme[] KEYBOARD_THEMES = {
            new KeyboardTheme("Light", 0, R.style.LIMETheme_Light),
            new KeyboardTheme("Dark", 1, R.style.LIMETheme_Dark),
            new KeyboardTheme("Pink", 2, R.style.LIMETheme_Pink),
            new KeyboardTheme("TechBlue", 3, R.style.LIMETheme_TechBlue),
            new KeyboardTheme("FashionPurple", 4, R.style.LIMETheme_FashionPurple),
            new KeyboardTheme("RelaxGreen", 5, R.style.LIMETheme_RelaxGreen),
            new KeyboardTheme("CustomSkin", SkinManager.THEME_INDEX_CUSTOM, R.style.LIMETheme_Light),
    };

    private int mKeyboardThemeIndex = -1;

    private int getKeyboardTheme() {
        // Custom skin bases on Light/Dark so unskinned attrs match the mode;
        // skin colors override on top in the views.
        if (mKeyboardThemeIndex == SkinManager.THEME_INDEX_CUSTOM)
            return SkinManager.isNightMode(this)
                    ? R.style.LIMETheme_Dark : R.style.LIMETheme_Light;
        if (mKeyboardThemeIndex < 0 || mKeyboardThemeIndex >= KEYBOARD_THEMES.length)
            return R.style.LIMETheme_Light;
        return KEYBOARD_THEMES[mKeyboardThemeIndex].mStyleId;
    }

    // ------------------------------------------------------------------
    // Imported .cskin skin support
    // ------------------------------------------------------------------

    private SkinToolbarView mSkinToolbar;
    private View mSkinCandidateLayer;
    private boolean mSkinNightMode = false;
    private boolean mSkinNavBarShown = false;
    private int mSkinGeneration = -1;

    private boolean skinStateChanged() {
        return mKeyboardThemeIndex == SkinManager.THEME_INDEX_CUSTOM
                && (SkinManager.isNightMode(this) != mSkinNightMode
                || SkinKeyboardTweaker.isNavigationBarShown(this) != mSkinNavBarShown
                || mSkinGeneration != SkinManager.getInstance().getGeneration());
    }

    private void setupSkinToolbar() {
        if (mSkinToolbar == null) return;
        SkinSettings skin = SkinManager.getInstance().getActiveSkin(this);
        if (skin == null) {
            mSkinToolbar.setVisibility(View.GONE);
            if (mSkinCandidateLayer != null)
                mSkinCandidateLayer.setVisibility(View.VISIBLE);
            return;
        }
        mSkinToolbar.setup(skin, SkinManager.getInstance().getActiveStyle(this),
                SkinManager.isNightMode(this),
                new SkinToolbarView.OnActionListener() {
                    @Override
                    public void onSkinToolbarAction(int function) {
                        handleSkinToolbarAction(function);
                    }

                    @Override
                    public boolean onSkinToolbarLongAction(int function) {
                        if (function == SkinSettings.TB_CHI_ENG) {
                            // Same as long-press on the removed hide-IME key.
                            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                                    .showInputMethodPicker();
                            return true;
                        }
                        return false;
                    }
                });
        // The toolbar stays put underneath; the candidate layer overlays it
        // while candidates show. Only the layer's visibility ever changes
        // (INVISIBLE, not GONE), so typing causes no relayout flicker.
        mSkinToolbar.setVisibility(View.VISIBLE);
        showSkinToolbar();
    }

    /** Uncovers the toolbar (nothing composing): candidate layer turns invisible. */
    private void showSkinToolbar() {
        if (mSkinToolbar == null || mSkinCandidateLayer == null
                || SkinManager.getInstance().getActiveSkin(this) == null) return;
        mCandidateViewHandler.post(new Runnable() {
            @Override
            public void run() {
                if (mSkinCandidateLayer.getVisibility() != View.INVISIBLE)
                    mSkinCandidateLayer.setVisibility(View.INVISIBLE);
            }
        });
    }

    /** Candidates need the row: the candidate layer covers the toolbar. */
    private void hideSkinToolbar() {
        if (mSkinCandidateLayer == null) return;
        mCandidateViewHandler.post(new Runnable() {
            @Override
            public void run() {
                if (mSkinCandidateLayer.getVisibility() != View.VISIBLE)
                    mSkinCandidateLayer.setVisibility(View.VISIBLE);
            }
        });
    }

    private boolean isEmojiPanelShown() {
        return mEmojiPanel != null && mEmojiPanel.getVisibility() == View.VISIBLE;
    }

    /**
     * Shows the emoji picker in place of the keyboard, sized to the keyboard so
     * the IME window keeps its height. The keyboard view goes INVISIBLE (not
     * GONE) so returning from the panel causes no relayout.
     */
    private void showEmojiPanel() {
        if (mKeyboardFrame == null || mInputView == null || SearchSrv == null)
            return;

        // Commit pending composing text like other keyboard mode switches do.
        try {
            if (mComposing != null && mComposing.length() > 0) {
                getCurrentInputConnection().commitText(mComposing, 1);
                luRecordCommit(mComposing.toString());
                finishComposing();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        clearComposing(false);
        hideCandidateView();

        int panelHeight = mInputView.getHeight();
        if (panelHeight <= 0 && mInputView.getKeyboard() != null)
            panelHeight = mInputView.getKeyboard().getHeight();
        if (panelHeight <= 0)
            return;

        if (mEmojiPanel == null) {
            Context panelContext = mThemeContext == null ? this : mThemeContext;
            mEmojiPanel = new EmojiPanelView(panelContext, SearchSrv.getAllEmoji(), mLIMEPref,
                    SkinManager.getInstance().getActiveStyle(this), SkinManager.isNightMode(this),
                    new EmojiPanelView.Listener() {
                        @Override
                        public void onEmojiPicked(String emoji) {
                            onText(emoji);
                        }

                        @Override
                        public void onEmojiBack() {
                            hideEmojiPanel();
                        }

                        @Override
                        public void onEmojiSpace() {
                            sendKeyChar(' ');
                        }

                        @Override
                        public void onEmojiDelete() {
                            keyDownUp(KeyEvent.KEYCODE_DEL, false);
                        }

                        @Override
                        public void onEmojiEnter() {
                            sendKeyChar('\n');
                        }
                    });
            mKeyboardFrame.addView(mEmojiPanel, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, panelHeight));
        } else {
            ViewGroup.LayoutParams lp = mEmojiPanel.getLayoutParams();
            if (lp != null && lp.height != panelHeight) {
                lp.height = panelHeight;
                mEmojiPanel.setLayoutParams(lp);
            }
        }
        mEmojiPanel.showDefaultCategory();
        mEmojiPanel.setVisibility(View.VISIBLE);
        mInputView.setVisibility(View.INVISIBLE);
    }

    private void hideEmojiPanel() {
        if (mEmojiPanel == null)
            return;
        mEmojiPanel.saveRecents();
        if (mEmojiPanel.getVisibility() != View.GONE)
            mEmojiPanel.setVisibility(View.GONE);
        if (mInputView != null && mInputView.getVisibility() != View.VISIBLE)
            mInputView.setVisibility(View.VISIBLE);
    }

    private void handleSkinToolbarAction(int function) {
        InputConnection ic = getCurrentInputConnection();
        switch (function) {
            case SkinSettings.TB_SETTINGS:
                launchSettings();
                break;
            case SkinSettings.TB_COLLAPSE:
                handleClose();
                break;
            case SkinSettings.TB_CHI_ENG:
                // Same path as the bottom-row EN/中 soft keys, which the
                // tweaker removes when this toolbar button is configured.
                hideEmojiPanel();
                if (mInputView != null)
                    switchKeyboard(mEnglishOnly
                            ? KEYCODE_SWITCH_TO_IM_MODE : KEYCODE_SWITCH_TO_ENGLISH_MODE);
                break;
            case SkinSettings.TB_SIMP_TRAD:
                showHanConvertPicker();
                break;
            case SkinSettings.TB_SYMBOL:
                // Like the bottom-row 123 key: toggle the symbol keyboard.
                hideEmojiPanel();
                if (mInputView != null)
                    switchKeyboard(KEYCODE_SWITCH_TO_SYMBOL_MODE);
                break;
            case SkinSettings.TB_EMOJI:
                // Emoji picker replaces the keyboard; the toolbar stays to leave it.
                if (isEmojiPanelShown())
                    hideEmojiPanel();
                else
                    showEmojiPanel();
                break;
            case SkinSettings.TB_NUMBER:
                // Numeric keypad; the toolbar stays available to leave it.
                hideEmojiPanel();
                if (mKeyboardSwitcher != null) {
                    mEnglishOnly = true;
                    mKeyboardSwitcher.setKeyboardMode(activeIM, LIMEKeyboardSwitcher.MODE_PHONE,
                            mImeOptions, false, false, false);
                }
                break;
            case SkinSettings.TB_SELECT_ALL:
                if (ic != null) ic.performContextMenuAction(android.R.id.selectAll);
                break;
            case SkinSettings.TB_COPY:
                if (ic != null) ic.performContextMenuAction(android.R.id.copy);
                break;
            case SkinSettings.TB_CUT:
                if (ic != null) ic.performContextMenuAction(android.R.id.cut);
                break;
            case SkinSettings.TB_PASTE:
                if (ic != null) ic.performContextMenuAction(android.R.id.paste);
                break;
            case SkinSettings.TB_UNDO:
                sendCtrlKeyCombo(KeyEvent.KEYCODE_Z, false);
                break;
            case SkinSettings.TB_REDO:
                sendCtrlKeyCombo(KeyEvent.KEYCODE_Z, true);
                break;
            case SkinSettings.TB_CURSOR_LEFT:
                keyDownUp(KeyEvent.KEYCODE_DPAD_LEFT, false);
                break;
            case SkinSettings.TB_CURSOR_RIGHT:
                keyDownUp(KeyEvent.KEYCODE_DPAD_RIGHT, false);
                break;
            default:
                break;
        }
    }

    /** Current input-mode name for the skin's space-bar label. */
    private final LIMEKeyboardBaseView.SkinSpaceLabelProvider mSkinSpaceLabelProvider =
            new LIMEKeyboardBaseView.SkinSpaceLabelProvider() {
                @Override
                public String getSkinSpaceLabel() {
                    // Lu V25.9: space bar shows the CURRENT state in grey:
                    // 英文 in English mode, the IM name in Chinese mode.
                    // Lu's 嘸蝦米 table lives in the custom slot.
                    if (mEnglishOnly) return "英文";
                    if ("custom".equals(activeIM)) return "嘸蝦米";
                    if (activatedIMList != null && activatedIMNameList != null) {
                        int i = activatedIMList.indexOf(activeIM);
                        if (i >= 0 && i < activatedIMNameList.size())
                            return activatedIMNameList.get(i).replace("輸入法", "");
                    }
                    return "中";
                }
            };

    /** Executes a skin-defined per-key swipe action from the keyboard view. */
    private final LIMEKeyboardBaseView.SkinKeySwipeListener mSkinKeySwipeListener =
            new LIMEKeyboardBaseView.SkinKeySwipeListener() {
                @Override
                public boolean onSkinKeySwipe(SkinSettings.KeySwipe action) {
                    return handleSkinKeySwipe(action);
                }
            };

    private boolean handleSkinKeySwipe(SkinSettings.KeySwipe action) {
        if (action == null || action.value == null || action.value.length() == 0)
            return false;
        switch (action.type) {
            case SkinSettings.KeySwipe.TYPE_CHARACTER: {
                char c = action.value.charAt(0);
                if (action.value.length() == 1 && c < 0x80) {
                    // Route through the IM like a real keypress (may compose).
                    onKey(c, new int[]{c}, 0, 0);
                } else {
                    onText(action.value);
                }
                return true;
            }
            case SkinSettings.KeySwipe.TYPE_TEXT:
                onText(action.value);
                return true;
            case SkinSettings.KeySwipe.TYPE_SHORTCUT: {
                String v = action.value;
                InputConnection ic = getCurrentInputConnection();
                if ("cut".equals(v)) {
                    if (ic != null) ic.performContextMenuAction(android.R.id.cut);
                } else if ("copy".equals(v)) {
                    if (ic != null) ic.performContextMenuAction(android.R.id.copy);
                } else if ("paste".equals(v)) {
                    if (ic != null) ic.performContextMenuAction(android.R.id.paste);
                } else if ("selectText".equals(v)) {
                    if (ic != null) ic.performContextMenuAction(android.R.id.selectAll);
                } else if ("行首".equals(v)) {
                    keyDownUp(KeyEvent.KEYCODE_MOVE_HOME, false);
                } else if ("行尾".equals(v)) {
                    keyDownUp(KeyEvent.KEYCODE_MOVE_END, false);
                } else if ("tab".equals(v)) {
                    keyDownUp(KeyEvent.KEYCODE_TAB, false);
                } else {
                    return false; // unknown shortcut: fall back to normal key
                }
                return true;
            }
            default:
                return false;
        }
    }

    /** Best-effort undo/redo: Ctrl(+Shift)+key sent to the editor. */
    private void sendCtrlKeyCombo(int keyCode, boolean shift) {
        InputConnection ic = getCurrentInputConnection();
        if (ic == null) return;
        long now = SystemClock.uptimeMillis();
        int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
        if (shift) meta |= KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta));
        ic.sendKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta));
    }

}
