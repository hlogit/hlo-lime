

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

package net.toload.main.hd.candidate;

import android.content.Context;

import androidx.core.content.ContextCompat;

import android.util.AttributeSet;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import info.plateaukao.sweetlime.R;
import net.toload.main.hd.CrashLog;

public class CandidateInInputViewContainer extends LinearLayout implements View.OnClickListener {

    private static final boolean DEBUG = false;
    private static final String TAG = "CandiInputViewContainer";
    private ImageButton mRightButton;
    private android.widget.Button mPasteButton;
    private View mButtonRightExpand;
    private CandidateView mCandidateView;

    Context ctx;

    public CandidateInInputViewContainer(Context context, AttributeSet attrs) {
        super(context, attrs);
        if (DEBUG)
            Log.i(TAG, "CandidateInInputViewContainer() constructor");

        ctx = context;

    }

    public void initViews() {
        if (DEBUG)
            Log.i(TAG, "initViews()");
        if (mCandidateView == null) {
            mButtonRightExpand = findViewById(R.id.candidate_right_parent);

            mCandidateView = findViewById(R.id.candidatesView);
            mCandidateView.setBackgroundColor(mCandidateView.mColorBackground);
            // Lu V23: bar backgrounds were hardcoded white in layout, leaving a
            // white block at the right of the dark candidate bar. Paint every
            // layer of the bar with the theme candidate background.
            View bar = findViewById(R.id.candidate_bar);
            if (bar != null) bar.setBackgroundColor(mCandidateView.mColorBackground);
            View layer = findViewById(R.id.skinCandidateLayer);
            if (layer != null) layer.setBackgroundColor(mCandidateView.mColorBackground);
            if (mButtonRightExpand != null) mButtonRightExpand.setBackgroundColor(mCandidateView.mColorBackground);

            mRightButton = findViewById(R.id.candidate_right);
            mRightButton.setOnClickListener(this);
            mRightButton.setOnLongClickListener(v -> {
                paste();
                return true;
            });
            mRightButton.setBackgroundColor(mCandidateView.mColorBackground);

            mPasteButton = findViewById(R.id.candidate_paste);
            if (mPasteButton != null) {
                mPasteButton.setOnClickListener(v -> paste());
                mPasteButton.setOnLongClickListener(v -> {
                    java.util.List<String> h=mCandidateView.getClipboardHistory();
                    if(h.isEmpty()) return true;
                    // Lu V14: AlertDialog in IME has no activity token -> BadTokenException.
                    // Use PopupWindow anchored to paste button (inherits IME window token).
                    android.widget.LinearLayout box=new android.widget.LinearLayout(getContext());
                    box.setOrientation(android.widget.LinearLayout.VERTICAL);
                    android.graphics.drawable.GradientDrawable boxBg=new android.graphics.drawable.GradientDrawable();
                    boxBg.setColor(0xFF2A2422); boxBg.setCornerRadius(24f);
                    box.setBackground(boxBg);
                    int pad=(int)(12*getResources().getDisplayMetrics().density);
                    box.setPadding(pad,pad,pad,pad);
                    android.widget.TextView title=new android.widget.TextView(getContext());
                    title.setText("剪貼簿（最近4個）"); title.setTextColor(0xFFFFFFFF); title.setTextSize(16);
                    box.addView(title);
                    final android.widget.PopupWindow pop=new android.widget.PopupWindow(box,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT,true);
                    for(int i=0;i<h.size();i++){
                        final String t=h.get(i);
                        android.widget.Button b=new android.widget.Button(getContext());
                        b.setText(t.length()>30?t.substring(0,30)+"…":t);
                        b.setAllCaps(false);
                        // Lu V18: dark bubble style, not default white buttons
                        b.setTextColor(0xFFFFFFFF);
                        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
                        bg.setColor(0xFF3A3230); bg.setCornerRadius(999f);
                        bg.setStroke(1,0xFF6B5D58);
                        b.setBackground(bg);
                        android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
                        lp.topMargin=(int)(6*getResources().getDisplayMetrics().density);
                        b.setLayoutParams(lp);
                        b.setOnClickListener(x->{pop.dismiss(); mCandidateView.pasteText(t);});
                        box.addView(b);
                    }
                    pop.setElevation(8f);
                    box.measure(android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED),android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));
                    pop.showAsDropDown(mPasteButton,0,-box.getMeasuredHeight()-mPasteButton.getHeight());
                    return true;
                });
            }

            this.setBackgroundColor(mCandidateView.mColorBackground);
        }
    }

    // paste content from clipboard
    public void paste() {
        mCandidateView.paste();
    }

    public View luResendButton; // Lu V25.11.1: Resend in candidate row
    public View luUndoButton; // Lu V25.11.3: Undo beside Resend
    private Boolean luLastEmpty;
    // Lu V25.11: recompute mic/paste visibility on demand (voice end).
    public void refreshLuButtons() { requestLayout(); }

    @Override
    public void requestLayout() {
        if (DEBUG)
            Log.i(TAG, "requestLayout()");

        if (mCandidateView != null) {
            int availableWidth = mCandidateView.getWidth();
            int neededWidth = mCandidateView.computeHorizontalScrollRange();

            if (DEBUG)
                Log.i(TAG, "requestLayout() availableWidth:" + availableWidth + " neededWidth:" + neededWidth);


            boolean showExpandButton = availableWidth < neededWidth;
            boolean showVoiceInputButton = mCandidateView.isEmpty();
            if (mCandidateView.isCandidateExpanded())
                showExpandButton = true;

            boolean showPasteButton = showVoiceInputButton && !mCandidateView.isClipboardEmpty();

            if (mRightButton != null) {
                mRightButton.setImageDrawable(showVoiceInputButton ? mCandidateView.mDrawableVoiceInput : mCandidateView.mDrawableExpandButton);
            }

            if (mPasteButton != null) {
                mPasteButton.setVisibility(showPasteButton ? VISIBLE : GONE);
                if (showPasteButton) { mCandidateView.recordClipboard(); mPasteButton.setText(mCandidateView.getClipboardPreview()); }
            }

            if (luLastEmpty == null || luLastEmpty != showVoiceInputButton) {
                luLastEmpty = showVoiceInputButton;
                CrashLog.write("LU candidate visibility empty=" + showVoiceInputButton
                    + " expand=" + showExpandButton + " candW=" + availableWidth
                    + " neededW=" + neededWidth + " h=" + getHeight());
            }
            if (luResendButton != null) luResendButton.setVisibility(showVoiceInputButton ? VISIBLE : GONE);
            if (luUndoButton != null) luUndoButton.setVisibility(showVoiceInputButton ? VISIBLE : GONE);
            if (mButtonRightExpand != null) {
                // Lu V25.11.31: mic GONE while candidates show, not covered.
                mButtonRightExpand.setVisibility(showVoiceInputButton ? VISIBLE : GONE);
            }
        }
        super.requestLayout();
    }

    @Override
    public void onClick(View v) {
        // Lu V25: trace Threads mic: first tap hides keyboard, no voice UI.
        CrashLog.write("MIC click candidateEmpty=" + mCandidateView.isEmpty());
        if (mCandidateView.isEmpty())
            mCandidateView.startVoiceInput();
        else
            mCandidateView.showCandidatePopup();


    }
}
