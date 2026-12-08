package org.arete.discipline;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.google.firebase.auth.FirebaseUser;

/** Keeps the displayed identity editable separately from account sign-in and calendar connections. */
public final class AreteProfileActivity extends Activity {
    private static final int PICK_PHOTO = 412;
    private static final int MATCH = -1;
    private static final int WRAP = -2;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TITLE = Typeface.create("sans-serif", Typeface.BOLD);

    private boolean night, photoPending;
    private String pickerOwner;
    private String displayedName;
    private int ink, muted, accent, panel, soft, line, primary, onPrimary;
    private FrameLayout photo;
    private TextView heading, subtitle, photoStatus, accountStatus;
    private Button choose, remove, accountAction;
    private EditText name;

    static void open(Context context) {
        context.startActivity(new Intent(context, AreteProfileActivity.class));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        pickerOwner = saved == null ? null : saved.getString("picker_owner");
        int mode = getSharedPreferences("arete_appearance", MODE_PRIVATE).getInt("mode", 0);
        night = mode == 2 || mode == 0 && DayTheme.current().dark;
        ink = night ? 0xfff4f3ff : 0xff1b1d35;
        muted = night ? 0xffbec1db : 0xff4c536e;
        accent = night ? 0xffcdc4ff : 0xff4b3a91;
        panel = night ? 0xff1a203b : 0xfffcfcff;
        soft = night ? 0xff262b4b : 0xffecedf9;
        line = night ? 0xff3b456b : 0xffced4eb;
        primary = night ? 0xffddd3ff : 0xff42347f;
        onPrimary = night ? 0xff27203f : 0xfffbf9ff;

        FrameLayout root = new FrameLayout(this);
        int base = night ? 0xff11162c : 0xfff8f9ff;
        root.setBackgroundColor(base);
        root.addView(new LifeArtwork.Background(this, night), new FrameLayout.LayoutParams(MATCH, MATCH));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new FrameLayout.LayoutParams(MATCH, MATCH));
        FrameLayout width = new FrameLayout(this);
        scroll.addView(width, new ScrollView.LayoutParams(MATCH, WRAP));
        LinearLayout page = column();
        page.setPadding(dp(22), dp(22), dp(22), dp(28));
        page.setFocusableInTouchMode(true);
        int pageWidth = Math.min(getResources().getDisplayMetrics().widthPixels, dp(470));
        width.addView(page, new FrameLayout.LayoutParams(pageWidth, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        buildPage(page);
        displayedName = saved == null ? LifeConnections.displayName(this) : saved.getString("displayed_name", "");
        name.setText(saved == null ? displayedName : saved.getString("name", ""));
        if (saved != null) {
            name.setSelection(Math.max(0, Math.min(saved.getInt("selection", name.length()), name.length())));
            notice(saved.getString("notice", ""));
        }
        getWindow().setStatusBarColor(Build.VERSION.SDK_INT >= 30 ? Color.TRANSPARENT : base);
        getWindow().setNavigationBarColor(Build.VERSION.SDK_INT >= 30 ? Color.TRANSPARENT : base);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() |
                    WindowInsets.Type.ime());
                scroll.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return insets;
            });
        }
        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            int light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if (controller != null) controller.setSystemBarsAppearance(night ? 0 : light, light);
        } else if (night) {
            getWindow().getDecorView().setSystemUiVisibility(0);
        }
        root.requestApplyInsets();
        page.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshIdentity();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("name", name.getText().toString());
        out.putString("displayed_name", displayedName);
        out.putInt("selection", Math.max(0, name.getSelectionEnd()));
        out.putString("picker_owner", pickerOwner);
        out.putString("notice", photoStatus.getText().toString());
        super.onSaveInstanceState(out);
    }

    private void buildPage(LinearLayout page) {
        LinearLayout top = row();
        Button back = control("Back", false, this::finish);
        top.addView(back, new LinearLayout.LayoutParams(WRAP, WRAP));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        TextView title = text("Profile", 28, ink, TITLE);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        top.addView(title, new LinearLayout.LayoutParams(WRAP, WRAP));
        add(page, top, 0);

        LinearLayout profile = card();
        LinearLayout identity = row();
        photo = new FrameLayout(this);
        identity.addView(photo, new LinearLayout.LayoutParams(dp(80), dp(80)));
        LinearLayout words = column();
        heading = text("", 24, ink, TITLE);
        subtitle = text("", 14, muted, Typeface.DEFAULT);
        add(words, heading, 0);
        add(words, subtitle, 4);
        LinearLayout.LayoutParams identityWidth = new LinearLayout.LayoutParams(0, WRAP, 1);
        identityWidth.setMarginStart(dp(14));
        identity.addView(words, identityWidth);
        add(profile, identity, 0);
        LinearLayout actions = row();
        choose = control("Change photo", false, this::pickPhoto);
        actions.addView(choose, new LinearLayout.LayoutParams(0, WRAP, 1));
        remove = control("Remove photo", false, () -> {
            photoBusy(true);
            ProfileUi.removePhoto(this, ProfileUi.identity(this), removed ->
                photoReady(removed, "Photo removed", "Couldn’t remove the photo. Try again."));
        });
        LinearLayout.LayoutParams actionWidth = new LinearLayout.LayoutParams(0, WRAP, 1);
        actionWidth.setMarginStart(dp(8));
        actions.addView(remove, actionWidth);
        add(profile, actions, 16);
        photoStatus = text("", 14, muted, Typeface.DEFAULT);
        photoStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        photoStatus.setVisibility(View.GONE);
        add(profile, photoStatus, 7);
        add(page, profile, 18);

        LinearLayout preferences = card();
        TextView nameLabel = text("Display name", 16, ink, MEDIUM);
        name = new EditText(this);
        name.setId(View.generateViewId());
        nameLabel.setLabelFor(name.getId());
        add(preferences, nameLabel, 0);
        name.setSingleLine();
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS |
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        name.setTextSize(16);
        name.setTextColor(ink);
        name.setHintTextColor(muted);
        name.setHint("Name in your greeting");
        name.setAutofillHints(View.AUTOFILL_HINT_NAME);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setFilters(new InputFilter[] {new InputFilter.LengthFilter(60)});
        name.setMinHeight(dp(52));
        name.setBackground(shape(16, soft, line));
        name.setPadding(dp(13), dp(8), dp(13), dp(8));
        name.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            saveName();
            return true;
        });
        add(preferences, name, 8);
        add(preferences, control("Save name", true, this::saveName), 10);
        add(page, preferences, 14);

        LinearLayout account = card();
        add(account, text("ARETĒ account", 17, ink, TITLE), 0);
        accountStatus = text("", 14, muted, Typeface.DEFAULT);
        add(account, accountStatus, 5);
        accountAction = control("Sign in to ARETĒ", false, () -> AreteAccountActivity.open(this));
        add(account, accountAction, 10);
        add(page, account, 14);
    }

    private void refreshIdentity() {
        FirebaseUser user = ProfileUi.account(this);
        String display = LifeConnections.displayName(this);
        if (!display.equals(displayedName) && name.getText().toString().equals(displayedName)) name.setText(display);
        displayedName = display;
        heading.setText(display.isEmpty() ? "Your profile" : display);
        subtitle.setText(user == null ? "On this device" : user.getEmail() == null ? "Signed in" : user.getEmail());
        photo.removeAllViews();
        photo.addView(ProfileUi.avatar(this, display, accent, soft), new FrameLayout.LayoutParams(MATCH, MATCH));
        remove.setVisibility(ProfileUi.hasCustomPhoto(this) ? View.VISIBLE : View.GONE);
        choose.setEnabled(!photoPending);
        remove.setEnabled(!photoPending);
        accountStatus.setText(user == null ? "Use email or Google to sign in." :
            user.isEmailVerified() ? "Signed in" : "Verify your email to use account features.");
        accountAction.setText(user == null ? "Sign in to ARETĒ" : "Manage account");
    }

    private void saveName() {
        LifeConnections.setDisplayName(this, name.getText().toString());
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(name.getWindowToken(), 0);
        name.setText(LifeConnections.displayName(this));
        name.clearFocus();
        refreshIdentity();
        notice("Name saved");
    }

    private void pickPhoto() {
        if (photoPending) return;
        pickerOwner = ProfileUi.identity(this);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                startActivityForResult(new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*"), PICK_PHOTO);
                return;
            } catch (ActivityNotFoundException ignored) {
            }
        }
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*"), PICK_PHOTO);
        } catch (ActivityNotFoundException unavailable) {
            pickerOwner = null;
            notice("A photo picker is unavailable on this device.");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_PHOTO) return;
        String owner = pickerOwner;
        pickerOwner = null;
        Uri image = data == null ? null : data.getData();
        if (result != RESULT_OK || image == null || !"content".equals(image.getScheme())) return;
        if (owner == null || !owner.equals(ProfileUi.identity(this))) {
            notice("Your account changed. Choose the photo again.");
            return;
        }
        photoBusy(true);
        ProfileUi.savePhoto(this, image, owner, saved ->
            photoReady(saved, "Photo saved", "Couldn’t use that image. Try another photo up to 24 MB."));
    }

    private void photoBusy(boolean running) {
        photoPending = running;
        choose.setEnabled(!running);
        remove.setEnabled(!running);
        accountAction.setEnabled(!running);
        if (running) notice("Updating photo…");
    }

    private void photoReady(boolean success, String done, String error) {
        if (isFinishing() || isDestroyed()) return;
        photoBusy(false);
        refreshIdentity();
        notice(success ? done : error);
    }

    private void notice(String message) {
        photoStatus.setText(message);
        photoStatus.setVisibility(message.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setPadding(dp(16), dp(15), dp(16), dp(16));
        card.setBackground(shape(24, panel, line));
        return card;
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

    private Button control(String caption, boolean isPrimary, Runnable action) {
        Button view = new Button(this);
        view.setText(caption);
        view.setTextSize(14);
        view.setTypeface(MEDIUM);
        view.setTextColor(isPrimary ? onPrimary : ink);
        view.setAllCaps(false);
        view.setMinHeight(dp(48));
        view.setMinimumWidth(dp(48));
        view.setPadding(dp(12), dp(5), dp(12), dp(5));
        view.setStateListAnimator(null);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(night ? 0x33dfd8ff : 0x225347a6),
            shape(17, isPrimary ? primary : soft, isPrimary ? Color.TRANSPARENT : line), null));
        view.setOnClickListener(unused -> action.run());
        return view;
    }

    private TextView text(String value, int size, int color, Typeface font) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(font);
        return view;
    }

    private GradientDrawable shape(int radius, int fill, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setCornerRadius(dp(radius));
        drawable.setColor(fill);
        if (stroke != Color.TRANSPARENT) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private void add(LinearLayout parent, View child, int gap) {
        LinearLayout.LayoutParams placement = new LinearLayout.LayoutParams(MATCH, WRAP);
        placement.topMargin = dp(gap);
        parent.addView(child, placement);
    }

    private int dp(float size) {
        return Visuals.dp(this, size);
    }
}
