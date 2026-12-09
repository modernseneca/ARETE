package org.arete.discipline;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** Read-only plan information until Google Play Billing is available. */
public final class MembershipActivity extends Activity {
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Typeface DISPLAY = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL);

    private record Feature(String icon, String title, String detail) {}

    private static final Feature[] FREE_FEATURES = {
        new Feature("practice", "Calendar, tasks and events", null),
        new Feature("bell", "Habits and reminders", null),
        new Feature("widgets", "Calendar and health connections", null),
        new Feature("sparkle", "AI planning", null),
        new Feature("mic", "Spoken daily reviews", null)
    };

    private static final Feature[] PLUS_FEATURES = {
        new Feature("sparkle", "More AI planning", "More room to draft tasks, events and plans."),
        new Feature("practice", "Multi-day planning", "Break bigger projects down across your calendar."),
        new Feature("timer", "Schedule suggestions", "Find a time for the tasks you want to finish."),
        new Feature("mic", "Extended voice planning", "Turn a longer thought into a structured plan."),
        new Feature("moon", "Personalized spoken reviews", "Choose what goes into your daily recap."),
        new Feature("chart", "Weekly insights", "See patterns across your plans and habits."),
        new Feature("book", "Planning templates", "Reuse layouts for the weeks you plan often."),
        new Feature("widgets", "More home-screen widgets", "Choose additional ways to see your day.")
    };

    private ScrollView scroll;
    private LinearLayout body;
    private boolean night, plus;
    private int freeScroll, ink, muted, accent, panel, soft, border;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int appearance = getSharedPreferences("arete_appearance", MODE_PRIVATE).getInt("mode", 0);
        night = appearance == 2 || appearance == 0 && DayTheme.current().dark;
        ink = night ? 0xfff5f1ff : 0xff211b3c;
        muted = night ? 0xffc0bdd8 : 0xff545171;
        accent = night ? 0xffd1c1ff : 0xff523b91;
        panel = night ? 0xee1d233e : 0xf8fcfbff;
        soft = night ? 0xff332d52 : 0xffede8fc;
        border = night ? 0xff444a70 : 0xffd7d0ea;
        freeScroll = saved == null ? 0 : saved.getInt("freeScroll");

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(night ? 0xff11162c : 0xfff8f8ff);
        root.addView(new LifeArtwork.Background(this, night), new FrameLayout.LayoutParams(MATCH, MATCH));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        root.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));

        FrameLayout page = new FrameLayout(this);
        scroll.addView(page, new ScrollView.LayoutParams(MATCH, WRAP));
        body = column();
        body.setPadding(dp(19), dp(10), dp(19), dp(26));
        body.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        body.setFocusableInTouchMode(true);
        FrameLayout.LayoutParams bodyWidth = new FrameLayout.LayoutParams(
            Math.min(getResources().getDisplayMetrics().widthPixels, dp(540)), WRAP,
            Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        page.addView(body, bodyWidth);

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(true);
        }
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            androidx.core.graphics.Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
            scroll.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            int width = Math.min(getResources().getDisplayMetrics().widthPixels - safe.left - safe.right, dp(540));
            if (width > 0 && bodyWidth.width != width) {
                bodyWidth.width = width;
                body.setLayoutParams(bodyWidth);
            }
            return insets;
        });
        setContentView(root);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(!night);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightNavigationBars(!night);
        ViewCompat.requestApplyInsets(scroll);
        showPlan(saved != null && saved.getBoolean("plus"), saved == null ? 0 : saved.getInt("scroll"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("plus", plus);
        state.putInt("scroll", scroll.getScrollY());
        state.putInt("freeScroll", freeScroll);
    }

    @Override public void onBackPressed() {
        if (plus) showPlan(false, freeScroll);
        else super.onBackPressed();
    }

    private void showPlan(boolean showPlus, int scrollPosition) {
        plus = showPlus;
        body.removeAllViews();
        if (Build.VERSION.SDK_INT >= 28) body.setAccessibilityPaneTitle(plus ? "ARETĒ+" : "Free plan");
        add(body, toolbar(), 0);
        add(body, planHero(), 12);
        add(body, heading(plus ? "Premium features" : "Included in Free", 19), 19);
        if (plus) add(body, text("Planned for ARETĒ+", 13, muted, NORMAL), 4);
        add(body, features(plus ? PLUS_FEATURES : FREE_FEATURES), 9);
        if (plus) {
            add(body, action("Get ARETĒ+", this::billingNotice), 14);
        } else {
            add(body, action("Explore ARETĒ+", () -> {
                freeScroll = scroll.getScrollY();
                showPlan(true, 0);
            }), 14);
        }
        body.requestFocus();
        scroll.post(() -> {
            if (plus == showPlus) scroll.scrollTo(0, scrollPosition);
        });
    }

    private LinearLayout toolbar() {
        LinearLayout bar = row();
        ImageView back = icon("back", 21);
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) {
            back.setScaleX(-1f);
        }
        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setFocusable(true);
        back.setContentDescription(plus ? "Back to Free plan" : "Back");
        back.setBackground(ripple(soft, border, 17, night ? 0x33ffffff : 0x25523b91));
        back.setOnClickListener(view -> onBackPressed());
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout.LayoutParams titleWidth = new LinearLayout.LayoutParams(0, WRAP, 1);
        titleWidth.setMarginStart(dp(12));
        bar.addView(text("Membership", 19, ink, MEDIUM), titleWidth);
        return bar;
    }

    private FrameLayout planHero() {
        FrameLayout hero = new PlanCard(plus || night);
        int[] palette = plus ? (night ? new int[]{0xff272044, 0xff48427f} : new int[]{0xff302351, 0xff59519d})
            : night ? new int[]{0xff2c284d, 0xff304264} : new int[]{0xfff1ebff, 0xffe4edff};
        GradientDrawable backdrop = new GradientDrawable(GradientDrawable.Orientation.TL_BR, palette);
        backdrop.setCornerRadius(dp(27));
        backdrop.setStroke(dp(1), border);
        hero.setBackground(backdrop);
        hero.setClipToOutline(true);

        LinearLayout labels = column();
        labels.setGravity(Gravity.CENTER_VERTICAL);
        labels.setMinimumHeight(dp(124));
        labels.setPaddingRelative(dp(19), dp(14), dp(19), dp(14));
        TextView name = text(plus ? "ARETĒ+" : "ARETĒ", plus ? 36 : 21,
            plus ? 0xfffaf6ff : accent, DISPLAY);
        name.setLetterSpacing(plus ? .047f : .12f);
        add(labels, name, 0);
        TextView status = text(plus ? "Coming soon" : "Free", plus ? 15 : 39,
            plus ? 0xffeee5ff : ink, plus ? MEDIUM : DISPLAY);
        add(labels, status, plus ? 7 : 1);
        if (Build.VERSION.SDK_INT >= 28) (plus ? name : status).setAccessibilityHeading(true);
        hero.addView(labels, new FrameLayout.LayoutParams(MATCH, WRAP));
        return hero;
    }

    private LinearLayout features(Feature[] values) {
        LinearLayout card = column();
        card.setBackground(shape(panel, border, 22));
        for (int index = 0; index < values.length; index++) {
            if (index != 0) {
                View rule = new View(this);
                rule.setBackgroundColor(border);
                rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(MATCH, dp(1));
                line.setMarginStart(dp(59));
                line.setMarginEnd(dp(13));
                card.addView(rule, line);
            }
            add(card, featureRow(values[index]), 0);
        }
        return card;
    }

    private LinearLayout featureRow(Feature feature) {
        LinearLayout item = row();
        item.setMinimumHeight(dp(49));
        item.setPaddingRelative(dp(11), dp(8), dp(13), dp(8));
        ImageView symbol = icon(feature.icon(), 18);
        symbol.setBackground(shape(soft, Color.TRANSPARENT, 11));
        item.addView(symbol, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout words = column();
        add(words, text(feature.title(), 15, ink, MEDIUM), 0);
        if (feature.detail() != null) add(words, text(feature.detail(), 13, muted, NORMAL), 3);
        LinearLayout.LayoutParams remaining = new LinearLayout.LayoutParams(0, WRAP, 1);
        remaining.setMarginStart(dp(10));
        item.addView(words, remaining);
        return item;
    }

    private Button action(String label, Runnable open) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(MEDIUM);
        button.setText(label);
        button.setTextSize(16);
        button.setTextColor(night ? 0xff251d40 : Color.WHITE);
        button.setMinHeight(dp(53));
        button.setPaddingRelative(dp(15), dp(12), dp(15), dp(12));
        button.setBackgroundTintList(null);
        button.setBackground(ripple(night ? 0xffd9caff : 0xff4c367f, Color.TRANSPARENT, 22, 0x32ffffff));
        button.setStateListAnimator(null);
        button.setOnClickListener(view -> open.run());
        return button;
    }

    private void billingNotice() {
        int theme = night ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert;
        new AlertDialog.Builder(this, theme)
            .setTitle("ARETĒ+ is coming")
            .setMessage("ARETĒ+ will be available when Google Play Billing launches.")
            .setPositiveButton("OK", null)
            .show();
    }

    private int dp(float value) {
        return Visuals.dp(this, value);
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private LinearLayout row() {
        LinearLayout view = new LinearLayout(this);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private void add(LinearLayout parent, View child, int marginTop) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH, WRAP);
        size.topMargin = dp(marginTop);
        parent.addView(child, size);
    }

    private TextView heading(String words, int size) {
        TextView heading = text(words, size, ink, DISPLAY);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private TextView text(String words, int size, int color, Typeface font) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(font);
        return view;
    }

    private ImageView icon(String name, int size) {
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImageDrawable(new Visuals.Icon(this, name, accent, size));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private RippleDrawable ripple(int fill, int stroke, int radius, int color) {
        return new RippleDrawable(ColorStateList.valueOf(color), shape(fill, stroke, radius), null);
    }

    private final class PlanCard extends FrameLayout {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean light;

        PlanCard(boolean light) {
            super(MembershipActivity.this);
            this.light = light;
            setWillNotDraw(false);
        }

        @Override protected void onDraw(Canvas canvas) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            float radius = Math.min(getWidth() * .34f, dp(116));
            canvas.save();
            canvas.translate(getWidth() * (rtl ? .17f : .83f), getHeight() * .54f);
            canvas.rotate(rtl ? 27 : -27);
            paint.setColor(light ? 0x61ded1ff : 0x534d418d);
            paint.setStrokeWidth(dp(1));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawOval(-radius, -radius * .40f, radius, radius * .40f, paint);
            paint.setColor(light ? 0x38ded1ff : 0x2e4d418d);
            canvas.drawOval(-radius * .9f, -radius * .29f, radius * .9f, radius * .29f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(light ? 0xffcabaff : 0xff8672c4);
            canvas.drawCircle(radius * .66f, -radius * .30f, dp(3.5f), paint);
            canvas.restore();
        }
    }
}
