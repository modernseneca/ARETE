package org.arete.discipline;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** Shared, inset-aware surface for the pages reached from Settings. */
final class MistDetailPage {
    private static final int MATCH = -1, WRAP = -2;

    final boolean night;
    final MistDialog colors;
    final ImageView back;
    final LinearLayout body;
    final ScrollView scroll;

    MistDetailPage(Activity activity, String title, Runnable goBack) {
        int mode = activity.getSharedPreferences("arete_appearance", Activity.MODE_PRIVATE).getInt("mode", 0);
        night = mode == 2 || mode == 0 && DayTheme.current().dark;
        colors = MistDialog.of(night);
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(night ? 0xff15151e : 0xfff5f5fa);
        root.addView(new MistHeader(activity, night, false), new FrameLayout.LayoutParams(MATCH, dp(activity, 235)));

        // Constrain the reading column to its actual window, including split-screen and landscape.
        LinearLayout page = new LinearLayout(activity) {
            @Override protected void onMeasure(int width, int height) {
                int limit = Math.min(MeasureSpec.getSize(width), dp(activity, 560));
                super.onMeasure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.EXACTLY), height);
            }
        };
        page.setOrientation(LinearLayout.VERTICAL);
        FrameLayout content = new FrameLayout(activity);
        root.addView(content, new FrameLayout.LayoutParams(MATCH, MATCH));
        content.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER_HORIZONTAL));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(activity, 17), dp(activity, 9), dp(activity, 17), dp(activity, 12));
        back = new ImageView(activity);
        back.setImageDrawable(new Visuals.Icon(activity, "back", colors.ink, 20));
        back.setScaleType(ImageView.ScaleType.CENTER);
        if (activity.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL)
            back.setScaleX(-1f);
        back.setContentDescription("Back");
        back.setFocusable(true);
        back.setBackground(new RippleDrawable(
            ColorStateList.valueOf(colors.ripple),
            MistDialog.rounded(activity, night ? 0x99212130 : 0xbfffffff, 24), null));
        back.setOnClickListener(v -> goBack.run());
        header.addView(back, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextColor(colors.ink);
        heading.setTextSize(25);
        heading.setTypeface(WelcomeArt.font(activity, 750));
        heading.setLetterSpacing(-.045f);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        LinearLayout.LayoutParams titleWidth = new LinearLayout.LayoutParams(0, WRAP, 1);
        titleWidth.setMarginStart(dp(activity, 13));
        header.addView(heading, titleWidth);
        page.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(activity, 17), dp(activity, 6), dp(activity, 17), dp(activity, 28));
        body.setFocusableInTouchMode(true);
        scroll.addView(body, new ScrollView.LayoutParams(MATCH, WRAP));

        Window window = activity.getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            androidx.core.graphics.Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            content.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        activity.setContentView(root);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(!night);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightNavigationBars(!night);
        ViewCompat.requestApplyInsets(root);
    }

    private static int dp(Activity context, int value) {
        return Visuals.dp(context, value);
    }
}
