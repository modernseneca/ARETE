package org.arete.discipline;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Read-only plan information until Google Play Billing is available. */
public final class MembershipActivity extends Activity {
    private static final int MATCH = -1, WRAP = -2;

    private record Feature(String icon, String title, String detail) {}

    private static final Feature[] FREE_FEATURES = {
        new Feature("calendar", "Calendar, tasks and events", null),
        new Feature("bell", "Habits and reminders", null),
        new Feature("health", "Calendar and health connections", null)
    };
    private static final Feature[] FREE_AURA = {
        new Feature("sparkle", "AI planning", null),
        new Feature("wave", "Spoken daily reviews", null)
    };
    private static final Feature[] PLUS_FEATURES = {
        new Feature("sparkle", "More AI planning", "Draft more tasks, events and plans with Aura."),
        new Feature("calendar", "Multi-day planning", "Spread a larger project across several days."),
        new Feature("timer", "Schedule suggestions", "Find a time for each task on your list."),
        new Feature("book", "Planning templates", "Reuse a weekly plan that works for you.")
    };
    private static final Feature[] PLUS_PERSONAL = {
        new Feature("mic", "Extended voice planning", "Talk through a longer plan with Aura."),
        new Feature("moon", "Personalized spoken reviews", "Choose what goes into your daily recap."),
        new Feature("chart", "Weekly insights", "Spot patterns in your plans and habits."),
        new Feature("widgets", "More home-screen widgets", "Choose additional ways to see your day.")
    };

    private MistDetailPage page;
    private MistDialog palette;
    private boolean plus, motion;
    private int freeScroll;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        page = new MistDetailPage(this, "Membership", this::onBackPressed);
        palette = page.colors;
        org.json.JSONObject prefs = new Store(this).data;
        motion = android.animation.ValueAnimator.areAnimatorsEnabled()
            && !prefs.optBoolean("reducedMotion") && !prefs.optBoolean("batterySaver");
        freeScroll = saved == null ? 0 : saved.getInt("freeScroll");
        showPlan(saved != null && saved.getBoolean("plus"), saved == null ? 0 : saved.getInt("scroll"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("plus", plus);
        state.putInt("scroll", page.scroll.getScrollY());
        state.putInt("freeScroll", freeScroll);
    }

    @Override public void onBackPressed() {
        if (plus) showPlan(false, freeScroll);
        else super.onBackPressed();
    }

    private void showPlan(boolean showPlus, int scrollPosition) {
        plus = showPlus;
        LinearLayout body = page.body;
        boolean changing = body.getChildCount() > 0;
        body.removeAllViews();
        page.back.setContentDescription(plus ? "Back to Free plan" : "Back");
        if (Build.VERSION.SDK_INT >= 28) body.setAccessibilityPaneTitle(plus ? "Aretē+" : "Free plan");
        add(body, planHero(), 0);
        if (plus) {
            add(body, text("Planned for Aretē+", 14, palette.muted, 550), 16);
            group(body, "Premium features", PLUS_FEATURES);
            group(body, "Personalization", PLUS_PERSONAL);
            add(body, action("Get Aretē+", this::billingNotice), 19);
        } else {
            group(body, "Included in Free", FREE_FEATURES);
            group(body, "With Aura", FREE_AURA);
            add(body, action("Explore Aretē+", () -> {
                freeScroll = page.scroll.getScrollY();
                showPlan(true, 0);
            }), 19);
        }
        body.requestFocus();
        page.scroll.post(() -> {
            if (plus == showPlus) page.scroll.scrollTo(0, scrollPosition);
        });
        if (motion && changing) {
            body.animate().cancel();
            int direction = body.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1 : 1;
            body.setTranslationX(direction * dp(plus ? 18 : -18));
            body.setAlpha(.44f);
            body.animate().alpha(1f).translationX(0).setDuration(235)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private FrameLayout planHero() {
        FrameLayout hero = new FrameLayout(this);
        boolean dark = plus || page.night;
        int paper = plus ? 0xff27254f : dark ? 0xff1f2d4a : 0xffe8ecfc;
        hero.setBackground(MistDialog.rounded(this, paper, 26));
        hero.setClipToOutline(true);
        DayLandscape sky = new DayLandscape(this,
            plus ? DailyReviewData.Period.EVENING : DailyReviewData.Period.AFTERNOON, dark, motion, paper);
        hero.addView(sky, new FrameLayout.LayoutParams(MATCH, MATCH));

        LinearLayout labels = column();
        labels.setMinimumHeight(dp(146));
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setPaddingRelative(dp(22), dp(18), dp(22), dp(18));
        boolean rtl = getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int shade = dark ? 0xff242243 : 0xffeff1ff;
        labels.setBackground(new GradientDrawable(rtl ? GradientDrawable.Orientation.RIGHT_LEFT
            : GradientDrawable.Orientation.LEFT_RIGHT, new int[]{shade, shade & 0xe6ffffff, shade & 0x00ffffff}));
        int contrast = dark ? 0xfffbf9ff : 0xff1d1b39;
        TextView name = text(plus ? "Aretē+" : "Aretē", plus ? 39 : 21, contrast, 750);
        TextView status = text(plus ? "Coming soon" : "Free", plus ? 15 : 39, contrast, plus ? 600 : 750);
        if (Build.VERSION.SDK_INT >= 28) (plus ? name : status).setAccessibilityHeading(true);
        add(labels, name, 0);
        add(labels, status, plus ? 4 : 0);
        hero.addView(labels, new FrameLayout.LayoutParams(MATCH, WRAP));
        return hero;
    }

    private void group(LinearLayout body, String title, Feature[] values) {
        TextView heading = text(title, 14, palette.muted, 700);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        heading.setPaddingRelative(dp(11), 0, dp(10), 0);
        add(body, heading, 19);
        LinearLayout card = column();
        card.setBackground(MistDialog.rounded(this, palette.surface, 22));
        for (int index = 0; index < values.length; index++) {
            if (index != 0) {
                View rule = new View(this);
                rule.setBackgroundColor(palette.edge);
                rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(MATCH, 1);
                line.setMarginStart(dp(49));
                line.setMarginEnd(dp(16));
                card.addView(rule, line);
            }
            add(card, featureRow(values[index]), 0);
        }
        add(body, card, 7);
    }

    private LinearLayout featureRow(Feature feature) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinimumHeight(dp(52));
        item.setPaddingRelative(dp(15), dp(11), dp(15), dp(11));
        int tint = switch (feature.icon()) {
            case "bell", "timer" -> page.night ? 0xffffc28b : 0xffa45627;
            case "health", "chart" -> page.night ? 0xff66ced1 : 0xff167873;
            default -> palette.accent;
        };
        ImageView symbol = new ImageView(this);
        symbol.setScaleType(ImageView.ScaleType.CENTER);
        symbol.setImageDrawable(new Visuals.Icon(this, feature.icon(), tint, 19));
        symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.addView(symbol, new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout words = column();
        add(words, text(feature.title(), 15, palette.ink, 600), 0);
        if (feature.detail() != null) add(words, text(feature.detail(), 13, palette.muted, 500), 3);
        LinearLayout.LayoutParams remaining = new LinearLayout.LayoutParams(0, WRAP, 1);
        remaining.setMarginStart(dp(12));
        item.addView(words, remaining);
        return item;
    }

    private Button action(String label, Runnable open) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(WelcomeArt.font(this, 650));
        button.setText(label);
        button.setTextSize(16);
        button.setTextColor(palette.surface);
        button.setMinHeight(dp(54));
        button.setPaddingRelative(dp(15), dp(12), dp(15), dp(12));
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(page.night ? 0x33211e49 : 0x36ffffff),
            MistDialog.rounded(this, palette.ink, 28), null));
        button.setStateListAnimator(null);
        button.setOnClickListener(view -> open.run());
        return button;
    }

    private void billingNotice() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout panel = column();
        panel.setBackground(MistDialog.rounded(this, palette.surface, 26));
        panel.setPadding(dp(21), dp(22), dp(21), dp(18));
        add(panel, text("Aretē+ is coming", 21, palette.ink, 700), 0);
        add(panel, text("Aretē+ isn’t available to buy yet. You can keep using Aura and daily reviews on Free.",
            15, palette.muted, 500), 9);
        add(panel, action("OK", dialog::dismiss), 18);
        MistDialog.show(dialog, panel, 390, motion);
    }

    private int dp(int value) {
        return Visuals.dp(this, value);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private void add(LinearLayout parent, View child, int marginTop) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, WRAP);
        size.topMargin = dp(marginTop);
        parent.addView(child, size);
    }

    private TextView text(String words, int size, int color, int weight) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(WelcomeArt.font(this, weight));
        view.setLetterSpacing(size >= 20 ? -.045f : -.012f);
        return view;
    }
}
