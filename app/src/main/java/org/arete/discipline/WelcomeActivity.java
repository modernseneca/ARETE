package org.arete.discipline;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewAnimationUtils;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONObject;

public final class WelcomeActivity extends Activity {
    private static final String PROGRESS = "arete_welcome";
    private static final String OPENED = "opened";
    private static final String DRAFT_NAME = "draft_name";
    private static final String COMPLETE = "welcomeCompleted";
    private static final int ACCOUNT_SETUP = 401;
    private static final int MATCH = -1;
    private static final int WRAP = -2;
    private static final PathInterpolator EASE = new PathInterpolator(.24f,.72f,.16f,1f);

    private FrameLayout root;
    private boolean dark;
    private MistDialog mist;
    private AuraIntroduction introduction;
    private Scene current;
    private EditText firstName;
    private String draftName = "";
    private boolean nameStep, accountOpen, leaving, motion;
    private int insetLeft, insetTop, insetRight, insetBottom;
    private Animator portal;

    static boolean isNeeded(Context context) {
        SharedPreferences connections = LifeConnections.preferences(context);
        if (connections.getBoolean(COMPLETE, false)) return false;
        if (context.getSharedPreferences(PROGRESS, MODE_PRIVATE).getBoolean(OPENED, false)) return true;
        if (connections.contains("displayName") || connections.contains("googleAccount")
                || context.getSharedPreferences("native_state", MODE_PRIVATE).contains("data")) return false;
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.firstInstallTime >= info.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException ignored) {
            return true;
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!isNeeded(this)) {
            openDay();
            return;
        }
        progress().edit().putBoolean(OPENED,true).apply();
        JSONObject preferences = new Store(this).data;
        motion = ValueAnimator.areAnimatorsEnabled() && !preferences.optBoolean("reducedMotion")
            && !preferences.optBoolean("batterySaver");
        draftName = progress().getString(DRAFT_NAME, "");
        nameStep = !draftName.isEmpty();
        if (state != null) {
            draftName = state.getString(DRAFT_NAME,draftName);
            nameStep = state.getBoolean("name_step",nameStep);
            accountOpen = state.getBoolean("account_open");
        }
        root = new FrameLayout(this);
        dark = ReviewPalette.current(this, java.time.ZonedDateTime.now()).dark();
        mist = MistDialog.of(dark);
        root.setBackgroundColor(dark ? 0xff13141c : 0xfffcfcfd);
        prepareWindow();
        setContentView(root);
        root.post(this::updateBars);
        root.setOnApplyWindowInsetsListener((view,insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                insetLeft = safe.left;
                insetTop = safe.top;
                insetRight = safe.right;
                insetBottom = Math.max(safe.bottom,insets.getInsets(WindowInsets.Type.ime()).bottom);
            } else {
                insetLeft = insets.getSystemWindowInsetLeft();
                insetTop = insets.getSystemWindowInsetTop();
                insetRight = insets.getSystemWindowInsetRight();
                insetBottom = insets.getSystemWindowInsetBottom();
            }
            if (current != null) current.applyInsets();
            return insets;
        });
        display(nameStep ? nameScene() : welcomeScene());
        root.requestApplyInsets();
    }

    private void updateBars() {
        if (Build.VERSION.SDK_INT < 30 || isFinishing()) return;
        WindowInsetsController controller = getWindow().getInsetsController();
        int flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        if (controller != null) controller.setSystemBarsAppearance(dark ? 0 : flags, flags);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) updateBars();
    }

    private void prepareWindow() {
        Window window = getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        else window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION |
                (dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));
    }

    private Scene welcomeScene() {
        firstName = null;
        Scene scene = new Scene(false);
        scene.body.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean compact = getResources().getConfiguration().screenHeightDp < 680;
        scene.body.addView(new View(this),new LinearLayout.LayoutParams(MATCH,d(14),.90f));
        int size = d(compact ? 84 : 108);
        ImageView logo = brandIcon();
        scene.body.addView(logo,new LinearLayout.LayoutParams(size,size));
        fadeIn(logo,0,.86f);
        TextView title = label("Aretē",compact ? 48 : 57,mist.ink,680);
        title.setLetterSpacing(-.055f);
        title.setGravity(Gravity.CENTER);
        title.setIncludeFontPadding(true);
        heading(title);
        add(scene.body,title,compact ? 8 : 15);
        fadeIn(title,85,.975f);
        TextView tagline = label("A day well lived.",compact ? 22 : 25,mist.ink,500);
        tagline.setLetterSpacing(-.035f);
        tagline.setGravity(Gravity.CENTER);
        add(scene.body,tagline,0);
        fadeIn(tagline,140,.985f);
        TextView meaning = label("An ancient Greek word for excellence. Living well begins with the little things you do every day.",
                15,dark ? 0xffc4c3d6 : 0xff565667,480);
        meaning.setGravity(Gravity.CENTER);
        meaning.setLineSpacing(d(4),1f);
        if (Build.VERSION.SDK_INT >= 29) {
            meaning.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        }
        LinearLayout.LayoutParams copy = new LinearLayout.LayoutParams(WRAP,WRAP);
        copy.topMargin = d(compact ? 15 : 22);
        meaning.setMaxWidth(d(316));
        scene.body.addView(meaning,copy);
        fadeIn(meaning,205,1f);
        scene.body.addView(new View(this),new LinearLayout.LayoutParams(MATCH,d(28),1.1f));
        Button hear = button("Hear from Aura",false);
        hear.setTextColor(mist.accent);
        hear.setCompoundDrawablesRelativeWithIntrinsicBounds(new Visuals.Icon(this,"play",mist.accent,18),null,null,null);
        hear.setCompoundDrawablePadding(d(9));
        hear.setOnClickListener(view -> {
            if (leaving || nameStep) return;
            if (introduction == null) introduction = new AuraIntroduction(this,mist,motion);
            introduction.show();
        });
        scene.body.addView(hear,new LinearLayout.LayoutParams(WRAP,WRAP));
        fadeIn(hear,265,.98f);

        StartSlider slider = new StartSlider(this,motion,() -> {
            if (nameStep || leaving || scene.slider == null) return;
            closeIntroduction();
            nameStep = true;
            int[] center = new int[2];
            scene.slider.getRevealCenter(center);
            reveal(nameScene(),center);
        });
        scene.slider = slider;
        LinearLayout.LayoutParams track = new LinearLayout.LayoutParams(MATCH,d(64));
        track.topMargin = d(14);
        scene.body.addView(slider,track);
        fadeIn(slider,315,.965f);
        return scene;
    }

    private ImageView brandIcon() {
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_arete_brand);
        icon.setScaleType(ImageView.ScaleType.FIT_XY);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    private void fadeIn(View view, int delay, float scale) {
        if (!motion) return;
        view.setAlpha(0f);
        view.setScaleX(scale);
        view.setScaleY(scale);
        view.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay)
            .setDuration(500).setInterpolator(EASE).start();
    }

    private Scene nameScene() {
        Scene scene = new Scene(true);
        addBrand(scene.body, () -> onBackPressed());
        scene.body.addView(new View(this),new LinearLayout.LayoutParams(MATCH,d(45),1));
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        scene.form = form;
        TextView title = label("Let’s make it yours",37,mist.ink,700);
        title.setLetterSpacing(-.042f);
        heading(title);
        add(form,title,0);
        add(form,label("Your name will appear in your daily greeting.",15,mist.muted,500),9);
        firstName = new EditText(this);
        firstName.setId(View.generateViewId());
        firstName.setTextColor(mist.ink);
        firstName.setHintTextColor(mist.muted);
        firstName.setHint("First name");
        firstName.setTextSize(18);
        firstName.setTypeface(WelcomeArt.font(this,550));
        firstName.setSingleLine(true);
        firstName.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS |
                InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        firstName.setAutofillHints(View.AUTOFILL_HINT_NAME);
        firstName.setFilters(new InputFilter[]{new InputFilter.LengthFilter(60)});
        firstName.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        firstName.setMinHeight(d(60));
        firstName.setBackground(shape(19,mist.surface,mist.edge));
        firstName.setPadding(d(17),d(9),d(17),d(9));
        firstName.setText(draftName);
        firstName.setSelection(firstName.length());
        firstName.setOnEditorActionListener((view,action,event) -> {
            if (action != EditorInfo.IME_ACTION_NEXT) return false;
            next();
            return true;
        });
        add(form,firstName,21);
        Button advance = button("Next",true);
        advance.setOnClickListener(view -> next());
        add(form,advance,12);
        add(scene.body,form,0);
        scene.body.addView(new View(this),new LinearLayout.LayoutParams(MATCH,d(30),1));
        add(scene.body,progressMark(1),0);
        return scene;
    }

    private void addBrand(LinearLayout body,Runnable goBack) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(brandIcon(),new LinearLayout.LayoutParams(d(36),d(36)));
        TextView mark = label("Aretē",22,mist.ink,680);
        mark.setPaddingRelative(d(10),0,0,0);
        mark.setLetterSpacing(-.035f);
        row.addView(mark,new LinearLayout.LayoutParams(0,WRAP,1));
        if (goBack != null) {
            Button back = button("Back",false);
            back.setOnClickListener(view -> goBack.run());
            row.addView(back,new LinearLayout.LayoutParams(WRAP,d(46)));
        }
        add(body,row,0);
    }

    private View progressMark(int active) {
        LinearLayout marks = new LinearLayout(this);
        marks.setGravity(Gravity.CENTER_VERTICAL);
        marks.setContentDescription("Step "+(active+1)+" of 3");
        marks.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for (int i=0;i<3;i++) {
            View mark = new View(this);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mark.setBackground(shape(3,i==active?mist.accent:mist.edge,Color.TRANSPARENT));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(d(i==active?26:8),d(i==active?4:3));
            if(i!=0)size.setMarginStart(d(5));
            marks.addView(mark,size);
        }
        return marks;
    }

    private void display(Scene next) {
        if (portal != null) portal.cancel();
        root.removeAllViews();
        current = next;
        root.addView(next,new FrameLayout.LayoutParams(MATCH,MATCH));
        next.applyInsets();
        next.body.requestFocus();
    }

    private void reveal(Scene next,int[] windowCenter) {
        if (!motion || !root.isLaidOut()) {
            display(next);
            return;
        }
        Scene previous = current;
        previous.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        current = next;
        next.setVisibility(View.INVISIBLE);
        next.form.setAlpha(0f);
        next.form.setTranslationY(d(27));
        root.addView(next,new FrameLayout.LayoutParams(MATCH,MATCH));
        next.applyInsets();
        next.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View view,int l,int t,int r,int b,int ol,int ot,int or,int ob) {
                next.removeOnLayoutChangeListener(this);
                if (current != next || !next.isAttachedToWindow()) return;
                int[] location = new int[2];
                next.getLocationInWindow(location);
                int x = Math.max(0,Math.min(next.getWidth(),windowCenter[0]-location[0]));
                int y = Math.max(0,Math.min(next.getHeight(),windowCenter[1]-location[1]));
                float radius = (float)Math.hypot(Math.max(x,next.getWidth()-x),Math.max(y,next.getHeight()-y));
                next.setVisibility(View.VISIBLE);
                Pulse pulse = new Pulse(WelcomeActivity.this,x,y,radius);
                root.addView(pulse,new FrameLayout.LayoutParams(MATCH,MATCH));
                ValueAnimator rings = ValueAnimator.ofFloat(0f,1f);
                rings.addUpdateListener(frame -> pulse.update((float)frame.getAnimatedValue()));
                Animator aperture = ViewAnimationUtils.createCircularReveal(next,x,y,d(22),radius);
                android.animation.AnimatorSet sequence = new android.animation.AnimatorSet();
                sequence.playTogether(aperture,rings);
                sequence.setInterpolator(EASE);
                sequence.setDuration(650);
                sequence.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        root.removeView(previous);
                        root.removeView(pulse);
                        if (portal == animation) portal = null;
                    }
                });
                portal = sequence;
                sequence.start();
                next.form.animate().alpha(1f).translationY(0f).setStartDelay(148)
                    .setDuration(425).setInterpolator(EASE).start();
                next.body.requestFocus();
            }
        });
    }

    private void next() {
        if (accountOpen || leaving || firstName == null) return;
        draftName = clean(firstName.getText().toString());
        if (draftName.isEmpty()) {
            firstName.setError("Enter the name you’d like us to use.");
            firstName.requestFocus();
            return;
        }
        progress().edit().putString(DRAFT_NAME,draftName).apply();
        hideKeyboard();
        accountOpen = true;
        startActivityForResult(AreteAccountActivity.onboarding(this),ACCOUNT_SETUP);
        if (motion) overridePendingTransition(android.R.anim.fade_in,android.R.anim.fade_out);
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request != ACCOUNT_SETUP) return;
        accountOpen = false;
        if (result != RESULT_OK || leaving) return;
        String name = clean(draftName);
        if (name.isEmpty()) return;
        LifeConnections.preferences(this).edit().putString("displayName",name).putBoolean(COMPLETE,true).apply();
        progress().edit().clear().apply();
        openDay();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("name_step",nameStep);
        out.putBoolean("account_open",accountOpen);
        out.putString(DRAFT_NAME,firstName==null?draftName:firstName.getText().toString());
        super.onSaveInstanceState(out);
    }

    @Override public void onBackPressed() {
        if (!nameStep || leaving) {
            super.onBackPressed();
            return;
        }
        if (firstName != null) draftName = firstName.getText().toString();
        hideKeyboard();
        nameStep = false;
        display(welcomeScene());
    }

    private void closeIntroduction() {
        if (introduction != null) introduction.close();
        introduction = null;
    }

    @Override protected void onPause() {
        closeIntroduction();
        super.onPause();
    }

    @Override protected void onDestroy() {
        closeIntroduction();
        if (portal != null) portal.cancel();
        super.onDestroy();
    }

    private static String clean(String name) {
        return name.replaceAll("^[\\p{Z}\\s]+|[\\p{Z}\\s]+$","");
    }

    private void openDay() {
        leaving = true;
        startActivity(new Intent(this,CalendarActivity.class));
        finish();
    }

    private SharedPreferences progress() {
        return getSharedPreferences(PROGRESS,MODE_PRIVATE);
    }

    private void hideKeyboard() {
        if (firstName == null) return;
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(firstName.getWindowToken(),0);
        firstName.clearFocus();
    }

    private void heading(TextView text) {
        if (Build.VERSION.SDK_INT >= 28) text.setAccessibilityHeading(true);
    }

    private TextView label(String value,int size,int color,int weight) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setTypeface(WelcomeArt.font(this,weight));
        return text;
    }

    private Button button(String value,boolean filled) {
        Button button = new Button(this);
        button.setText(value);
        button.setAllCaps(false);
        button.setLetterSpacing(.02f);
        button.setTextSize(15);
        button.setTypeface(WelcomeArt.font(this,700));
        button.setMinHeight(d(53));
        button.setMinimumWidth(d(48));
        button.setPadding(d(16),0,d(16),0);
        button.setTextColor(filled ? mist.onAccent : mist.ink);
        button.setElevation(0);
        button.setStateListAnimator(null);
        GradientDrawable shell = shape(26,filled?mist.accent:mist.surface,filled?Color.TRANSPARENT:mist.edge);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(mist.ripple),shell,null));
        return button;
    }

    private GradientDrawable shape(int radius,int fill,int outline) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(d(radius));
        shape.setColor(fill);
        if (outline != Color.TRANSPARENT) shape.setStroke(d(1),outline);
        return shape;
    }

    private void add(LinearLayout column,View child,int gap) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(MATCH,WRAP);
        size.topMargin = d(gap);
        column.addView(child,size);
    }

    private int d(float value) {
        return Math.round(getResources().getDisplayMetrics().density*value);
    }

    private final class Scene extends FrameLayout {
        final LinearLayout body;
        LinearLayout form;
        StartSlider slider;

        Scene(boolean name) {
            super(WelcomeActivity.this);
            addView(new WelcomeArt(WelcomeActivity.this,name,dark),new FrameLayout.LayoutParams(MATCH,MATCH));
            ScrollView scroll = new ScrollView(WelcomeActivity.this);
            scroll.setFillViewport(true);
            scroll.setVerticalScrollBarEnabled(false);
            addView(scroll,new FrameLayout.LayoutParams(MATCH,MATCH));
            body = new LinearLayout(WelcomeActivity.this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setFocusableInTouchMode(true);
            scroll.addView(body,new ScrollView.LayoutParams(MATCH,WRAP));
        }

        void applyInsets() {
            int side = d(Math.max(26,(getResources().getConfiguration().screenWidthDp-430)/2));
            body.setPadding(side+insetLeft,insetTop+d(22),side+insetRight,insetBottom+d(20));
        }
    }

    private static final class Pulse extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float x,y,reach;
        private float progress;

        Pulse(Context context,float x,float y,float reach) {
            super(context);
            this.x=x;
            this.y=y;
            this.reach=reach;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2*getResources().getDisplayMetrics().density);
        }

        void update(float value) {
            progress = value;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float remaining = 1f-progress;
            paint.setColor(0xffcedaff);
            paint.setAlpha(Math.round(128*remaining*remaining));
            canvas.drawCircle(x,y,reach*progress,paint);
            paint.setColor(0xff83d7e0);
            paint.setAlpha(Math.round(80*remaining));
            canvas.drawCircle(x,y,reach*progress*.86f,paint);
        }
    }
}
