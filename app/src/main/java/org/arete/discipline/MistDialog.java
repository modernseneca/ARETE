package org.arete.discipline;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.ScrollView;
import android.widget.TextView;

/** Common palette and keyboard-safe frame for the review and legacy planner dialogs. */
final class MistDialog {
    private static final MistDialog LIGHT = new MistDialog(false), DARK = new MistDialog(true);
    final int surface, ink, muted, accent, soft, edge, onAccent, ripple;

    static MistDialog of(boolean dark) { return dark ? DARK : LIGHT; }

    private MistDialog(boolean dark) {
        surface = dark ? 0xff1d1e27 : 0xffffffff;
        ink = dark ? 0xfff7f7fc : 0xff191922;
        muted = dark ? 0xffb3b5c6 : 0xff686876;
        accent = dark ? 0xffb9afff : 0xff5542bc;
        soft = dark ? 0xff2a2b39 : 0xfff2f1fa;
        edge = dark ? 0xff3b3c4d : 0xffe7e7f0;
        onAccent = dark ? 0xff191922 : Color.WHITE;
        ripple = dark ? 0x38b9afff : 0x245542bc;
    }

    static GradientDrawable rounded(Context context, int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(Visuals.dp(context, radius));
        return shape;
    }

    void style(TextView view, boolean primary) {
        Context context = view.getContext();
        view.setTextColor(primary ? onAccent : ink);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(ripple),
            rounded(context, primary ? accent : soft, 16), null));
        view.setAlpha(view.isEnabled() ? 1f : .55f);
    }

    static void show(Dialog dialog, View body, int maxWidth, boolean motion) {
        Context context = body.getContext();
        ScrollView frame = new ScrollView(context) {
            @Override protected void onMeasure(int width, int height) {
                int cap = Visuals.dp(context, Math.round(getResources().getConfiguration().screenHeightDp * .86f));
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED)
                    cap = Math.min(cap, MeasureSpec.getSize(height));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
            }
        };
        frame.setClipToOutline(true);
        frame.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), Visuals.dp(context, 26));
            }
        });
        frame.setVerticalScrollBarEnabled(false);
        frame.addView(body, new ScrollView.LayoutParams(-1, -2));
        dialog.setContentView(frame);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setWindowAnimations(0);
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.CENTER);
            window.setDimAmount(.36f);
            int width = Math.min(maxWidth, context.getResources().getConfiguration().screenWidthDp - 32);
            window.setLayout(Visuals.dp(context, width), WindowManager.LayoutParams.WRAP_CONTENT);
            window.setSoftInputMode((window.getAttributes().softInputMode & WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE)
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.show();
        if (motion && ValueAnimator.areAnimatorsEnabled()) {
            frame.setAlpha(.5f);
            frame.setScaleX(.965f);
            frame.setScaleY(.965f);
            frame.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(185).setInterpolator(new DecelerateInterpolator()).start();
        }
    }
}
