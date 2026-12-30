package org.arete.discipline;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A short, centered menu for the original Create control. */
final class QuickActionsSheet {
    private static final int MATCH = -1, WRAP = -2;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private final Context owner;
    private final Dialog dialog;
    private final MistDialog mist;
    private final LinearLayout menu;

    static void show(Context owner, DayTheme theme, boolean motion, Runnable habit, Runnable task,
                     Runnable goal, Runnable reflection, Runnable importEpub) {
        QuickActionsSheet actions = new QuickActionsSheet(owner, theme.dark);
        actions.add("Private reflection", "journal", reflection);
        actions.add("New habit", "practice", habit);
        actions.add("New task", "check", task);
        actions.add("New goal", "target", goal);
        actions.add("Import EPUB", "book", importEpub);
        MistDialog.show(actions.dialog, actions.menu, 400, motion);
    }

    private QuickActionsSheet(Context owner, boolean dark) {
        this.owner = owner;
        dialog = new Dialog(owner);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle("Quick actions");
        dialog.setCanceledOnTouchOutside(true);
        mist = MistDialog.of(dark);
        menu = new LinearLayout(owner);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(18), dp(18), dp(18), dp(18));
        menu.setBackground(MistDialog.rounded(owner, mist.surface, 26));

        LinearLayout header = new LinearLayout(owner);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("Quick actions", 23);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));
        ImageView close = icon("close", mist.ink, 19);
        close.setContentDescription("Close quick actions");
        close.setBackground(new RippleDrawable(ColorStateList.valueOf(mist.ripple),
            MistDialog.rounded(owner, mist.soft, 24), null));
        close.setOnClickListener(view -> dialog.dismiss());
        asButton(close);
        header.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        menu.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private void add(String name, String symbol, Runnable action) {
        LinearLayout item = new LinearLayout(owner);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinimumHeight(dp(60));
        item.setPadding(dp(4), dp(6), dp(4), dp(6));
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(mist.ripple),
            null, MistDialog.rounded(owner, mist.surface, 16)));
        item.setContentDescription(name);
        asButton(item);
        item.setOnClickListener(view -> {
            if (!dialog.isShowing()) return;
            dialog.dismiss();
            action.run();
        });

        ImageView glyph = icon(symbol, mist.accent, 20);
        glyph.setBackground(MistDialog.rounded(owner, mist.soft, 14));
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(glyph, new LinearLayout.LayoutParams(dp(40), dp(40)));
        TextView nameLabel = label(name, 16);
        nameLabel.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams copy = new LinearLayout.LayoutParams(0, WRAP, 1);
        copy.setMarginStart(dp(12));
        item.addView(nameLabel, copy);
        ImageView chevron = icon("arrow", mist.muted, 16);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));
        menu.addView(item, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    private TextView label(String name, int size) {
        TextView text = new TextView(owner);
        text.setText(name);
        text.setTextSize(size);
        text.setTextColor(mist.ink);
        text.setTypeface(MEDIUM);
        return text;
    }

    private ImageView icon(String name, int color, int size) {
        ImageView icon = new ImageView(owner);
        icon.setImageDrawable(new Visuals.Icon(owner, name, color, size));
        icon.setScaleType(ImageView.ScaleType.CENTER);
        return icon;
    }

    private void asButton(View view) {
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    private int dp(int value) {return Visuals.dp(owner, value);}
}
