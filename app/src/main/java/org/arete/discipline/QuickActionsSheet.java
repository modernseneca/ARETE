package org.arete.discipline;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** A modal command panel that enters from the dock's Create control. */
final class QuickActionsSheet extends Dialog {
    private static final int MATCH = FrameLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = FrameLayout.LayoutParams.WRAP_CONTENT;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final PathInterpolator ARRIVE = new PathInterpolator(.18f, 1.23f, .32f, 1f);
    private static final PathInterpolator SETTLE = new PathInterpolator(.18f, .72f, .28f, 1f);
    private static final PathInterpolator EXIT = new PathInterpolator(.36f, 0, .66f, 1f);

    private final Context owner;
    private final View anchor;
    private final boolean dark;
    private final boolean motion;
    private final int ink, muted, mint, iris;
    private final FrameLayout scene;
    private final View scrim;
    private final ScrollView panel;
    private final List<View> steps = new ArrayList<>(3);
    private boolean closing;

    static void show(Context context, View anchor, DayTheme theme, boolean motion,
                     Runnable habit, Runnable task, Runnable goal, Runnable reflection,
                     Runnable importEpub) {
        new QuickActionsSheet(context, anchor, theme.dark,
            motion && ValueAnimator.areAnimatorsEnabled(), habit, task, goal, reflection,
            importEpub).open();
    }

    private QuickActionsSheet(Context context, View anchor, boolean dark, boolean motion,
                              Runnable habit, Runnable task, Runnable goal, Runnable reflection,
                              Runnable importEpub) {
        super(context, dark ? R.style.AppThemeNight : R.style.AppTheme);
        owner = context;
        this.anchor = anchor;
        this.dark = dark;
        this.motion = motion;
        ink = dark ? 0xfff5f3fa : 0xff1c2933;
        muted = dark ? 0xffc1c7d4 : 0xff475868;
        mint = dark ? 0xffade9d4 : 0xff285b5d;
        iris = dark ? 0xffc1baee : 0xff574877;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setTitle("Quick actions");

        scene = new FrameLayout(context);
        scrim = new View(context);
        scrim.setBackgroundColor(dark ? 0x9906090e : 0x660d1824);
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        scrim.setOnClickListener(view -> close(null));
        scene.addView(scrim, new FrameLayout.LayoutParams(MATCH, MATCH));

        panel = new ScrollView(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = Math.min(MeasureSpec.getSize(widthSpec), dp(428));
                super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
            }
        };
        panel.setBackground(new GlassArt(false));
        panel.setElevation(dp(14));
        panel.setVerticalScrollBarEnabled(false);
        if (Build.VERSION.SDK_INT >= 28) panel.setAccessibilityPaneTitle("Quick actions");
        FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(WRAP, WRAP,
            Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bounds.setMargins(dp(12), dp(14), dp(12), dp(88));
        scene.addView(panel, bounds);

        LinearLayout content = column();
        content.setPadding(dp(14), dp(12), dp(14), dp(14));
        panel.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        content.addView(header(), new LinearLayout.LayoutParams(MATCH, WRAP));

        View featured = tile("Private reflection", "Write a journal entry", "journal", mint,
            reflection, true);
        addStep(content, featured, 13);
        addStep(content, pair(
            tile("New habit", "", "practice", mint, habit, false),
            tile("New task", "", "check", iris, task, false)), 8);
        addStep(content, pair(
            tile("New goal", "", "target", iris, goal, false),
            tile("Import EPUB", "", "book", mint, importEpub, false)), 8);
        setContentView(scene);
        setCanceledOnTouchOutside(false);
    }

    private View header() {
        LinearLayout row = new LinearLayout(owner);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Quick actions", 24, ink, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        row.addView(title, new LinearLayout.LayoutParams(0, WRAP, 1));

        ImageView close = icon("close", muted, 20);
        close.setBackground(ripple(21, pill(21, dark ? 0xff222a36 : 0xffe6edf2, 0)));
        close.setScaleType(ImageView.ScaleType.CENTER);
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        close.setContentDescription("Close quick actions");
        close.setOnClickListener(view -> close(null));
        asButton(close);
        row.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48)));
        return row;
    }

    private View tile(String title, String detail, String symbol, int accent, Runnable action,
                      boolean featured) {
        LinearLayout tile = featured ? new LinearLayout(owner) : column();
        tile.setGravity(featured ? Gravity.CENTER_VERTICAL : Gravity.TOP);
        tile.setPadding(dp(10), dp(featured ? 12 : 9), dp(10), dp(featured ? 12 : 10));
        tile.setMinimumHeight(dp(featured ? 76 : 78));
        int rim = dark ? 0xff43465e : 0xffb8c2d3;
        tile.setBackground(ripple(18, featured ? new GlassArt(true)
            : pill(18, dark ? 0xff222431 : 0xfff6f8fb, rim)));
        tile.setContentDescription(detail.isEmpty() ? title : title + ". " + detail);
        asButton(tile);
        tile.setOnClickListener(view -> close(action));

        ImageView emblem = icon(symbol, accent, featured ? 22 : 19);
        emblem.setScaleType(ImageView.ScaleType.CENTER);
        int badgeFill = accent == mint
            ? (dark ? 0xff273b41 : 0xffdeeeee)
            : (dark ? 0xff343049 : 0xffeae6f6);
        emblem.setBackground(pill(featured ? 13 : 10, badgeFill, 0));
        ImageView arrow = icon("arrow", accent, 15);
        arrow.setScaleType(ImageView.ScaleType.CENTER);
        arrow.setRotation(-35f);

        TextView name = text(title, featured ? 17 : 14, ink, MEDIUM);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (featured) {
            tile.addView(emblem, new LinearLayout.LayoutParams(dp(44), dp(44)));
            LinearLayout words = column();
            words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            words.addView(name, new LinearLayout.LayoutParams(MATCH, WRAP));
            TextView description = text(detail, 12, muted, Typeface.DEFAULT);
            LinearLayout.LayoutParams secondary = new LinearLayout.LayoutParams(MATCH, WRAP);
            secondary.topMargin = dp(3);
            words.addView(description, secondary);
            LinearLayout.LayoutParams copy = new LinearLayout.LayoutParams(0, WRAP, 1);
            copy.setMarginStart(dp(10));
            tile.addView(words, copy);
            tile.addView(arrow, new LinearLayout.LayoutParams(dp(25), dp(32)));
        } else {
            LinearLayout topline = new LinearLayout(owner);
            topline.setGravity(Gravity.CENTER_VERTICAL);
            topline.addView(emblem, new LinearLayout.LayoutParams(dp(32), dp(32)));
            View space = new View(owner);
            topline.addView(space, new LinearLayout.LayoutParams(0, 1, 1));
            topline.addView(arrow, new LinearLayout.LayoutParams(dp(22), dp(26)));
            tile.addView(topline, new LinearLayout.LayoutParams(MATCH, WRAP));
            LinearLayout.LayoutParams caption = new LinearLayout.LayoutParams(MATCH, WRAP);
            caption.topMargin = dp(6);
            tile.addView(name, caption);
        }
        return tile;
    }

    private void open() {
        Window window = getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setWindowAnimations(0);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            scene.setOnApplyWindowInsetsListener((view, insets) -> {
                android.graphics.Insets safe = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                positionPanel(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
        scene.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop,
                oldRight, oldBottom) -> {
            if (Build.VERSION.SDK_INT >= 30) scene.requestApplyInsets();
            else positionPanel(0, 0, 0, 0);
        });

        if (motion) {
            scrim.setAlpha(0f);
            panel.setAlpha(0f);
            for (View step : steps) {
                step.setAlpha(0f);
                step.setTranslationY(dp(15));
            }
        }
        super.show();
        window.setLayout(MATCH, MATCH);
        if (motion) panel.post(this::animateEntry);
    }

    private void positionPanel(int left, int top, int right, int bottom) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) panel.getLayoutParams();
        int extra = Math.max(left, right);
        int anchorGap = dp(88);
        if (scene.getHeight() > 0 && anchor.isShown()) {
            int[] from = new int[2];
            int[] to = new int[2];
            scene.getLocationOnScreen(from);
            anchor.getLocationOnScreen(to);
            anchorGap = from[1] + scene.getHeight() - to[1] + dp(12);
        }
        int side = extra + dp(12);
        int header = top + dp(12);
        int footer = Math.max(bottom + dp(12), anchorGap);
        if (lp.leftMargin == side && lp.topMargin == header && lp.bottomMargin == footer) return;
        lp.setMargins(side, header, side, footer);
        panel.setLayoutParams(lp);
    }

    private void animateEntry() {
        if (!isShowing() || closing) return;
        int[] origin = new int[2];
        int[] target = new int[2];
        anchor.getLocationOnScreen(origin);
        panel.getLocationOnScreen(target);
        panel.setPivotX(Math.max(0, Math.min(panel.getWidth(),
            origin[0] + anchor.getWidth() * .5f - target[0])));
        panel.setPivotY(panel.getHeight());
        panel.setTranslationY(dp(34));
        panel.setScaleX(.88f);
        panel.setScaleY(.90f);
        scrim.animate().alpha(1f).setDuration(220).setInterpolator(SETTLE).start();
        panel.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(340).setInterpolator(ARRIVE).start();
        for (int i = 0; i < steps.size(); i++) {
            steps.get(i).animate().alpha(1f).translationY(0f).setStartDelay(28 + i * 35L)
                .setDuration(220).setInterpolator(SETTLE).start();
        }
    }

    @Override public void onBackPressed() {
        close(null);
    }

    @Override public void cancel() {
        close(null);
    }

    private void close(Runnable continuation) {
        if (closing || !isShowing()) return;
        closing = true;
        if (!motion || !ValueAnimator.areAnimatorsEnabled()) {
            finish(continuation);
            return;
        }
        panel.animate().cancel();
        scrim.animate().cancel();
        for (View step : steps) step.animate().cancel();
        scrim.animate().alpha(0f).setStartDelay(0).setDuration(155).setInterpolator(EXIT).start();
        panel.animate().alpha(0f).translationY(dp(28)).scaleX(.93f).scaleY(.93f)
            .setStartDelay(0).setDuration(170).setInterpolator(EXIT)
            .withEndAction(() -> finish(continuation)).start();
    }

    private void finish(Runnable continuation) {
        dismiss();
        if (continuation == null) return;
        if (owner instanceof Activity activity && (activity.isFinishing() || activity.isDestroyed()))
            return;
        continuation.run();
    }

    @Override protected void onStop() {
        closing = true;
        panel.animate().cancel();
        scrim.animate().cancel();
        for (View step : steps) step.animate().cancel();
        super.onStop();
    }

    private int dp(float size) {
        return Visuals.dp(owner, size);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(owner);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout pair(View first, View second) {
        LinearLayout row = new LinearLayout(owner);
        row.addView(first, new LinearLayout.LayoutParams(0, MATCH, 1));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, MATCH, 1);
        right.setMarginStart(dp(8));
        row.addView(second, right);
        return row;
    }

    private void addStep(LinearLayout content, View step, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(margin);
        content.addView(step, lp);
        steps.add(step);
    }

    private TextView text(String value, int size, int color, Typeface face) {
        TextView view = new TextView(owner);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(face);
        return view;
    }

    private ImageView icon(String name, int color, int size) {
        ImageView image = new ImageView(owner);
        image.setImageDrawable(new Visuals.Icon(owner, name, color, size));
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private void asButton(View view) {
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host,
                    AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
            }
        });
    }

    private GradientDrawable pill(int radius, int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (stroke != 0) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private Drawable ripple(int radius, Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(dark ? 0x37ade9d4 : 0x38285b5d),
            content, pill(radius, Color.WHITE, 0));
    }

    /** Glass tint, an edge highlight, and a quiet orbital etching behind the featured action. */
    private final class GlassArt extends Drawable {
        private final boolean featured;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final RectF body = new RectF();
        private Shader tint, halo, rim;

        GlassArt(boolean featured) {
            this.featured = featured;
        }

        @Override protected void onBoundsChange(Rect bounds) {
            body.set(bounds);
            body.inset(dp(1) / 2f, dp(1) / 2f);
            if (body.isEmpty()) return;
            float width = body.width(), height = body.height();
            int[] fill = featured
                ? (dark ? new int[] {0xff273a40, 0xff242936, 0xff342b44}
                    : new int[] {0xffe0efef, 0xffeaf1f6, 0xffe9e2f4})
                : (dark ? new int[] {0xfb162026, 0xfd171926, 0xfc212036}
                    : new int[] {0xfdf5fafa, 0xfcebf0f4, 0xfcece7f6});
            tint = new LinearGradient(body.left, body.top, body.right * .66f, body.bottom,
                fill, null, Shader.TileMode.CLAMP);
            halo = new RadialGradient(body.left + width * .13f, body.top + height * .04f,
                Math.max(width, height) * .72f,
                dark ? 0x338ee6d3 : 0x6effffff, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            rim = new LinearGradient(body.left, body.top, body.right, body.bottom,
                dark ? new int[] {0xb8ade9d4, 0x557387a1, 0x99c1baee}
                    : new int[] {0xffffffff, 0xff9fbcc4, 0xffb1a2cf},
                null, Shader.TileMode.CLAMP);
        }

        @Override public void draw(Canvas canvas) {
            if (body.isEmpty()) return;
            float radius = dp(featured ? 18 : 27);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(tint);
            canvas.drawRoundRect(body, radius, radius, paint);
            paint.setShader(halo);
            canvas.drawRoundRect(body, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setShader(rim);
            canvas.drawRoundRect(body, radius, radius, paint);
            paint.setShader(null);
            if (featured) {
                float cx = body.right - dp(46), cy = body.centerY();
                paint.setColor(dark ? 0x35c1baee : 0x38574877);
                canvas.drawOval(cx - dp(28), cy - dp(21), cx + dp(28), cy + dp(21), paint);
                canvas.drawOval(cx - dp(19), cy - dp(15), cx + dp(19), cy + dp(15), paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(cx + dp(21), cy - dp(14), dp(2), paint);
            }
        }

        @Override public void getOutline(Outline outline) {
            outline.setRoundRect(getBounds(), dp(featured ? 18 : 27));
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
