package org.arete.discipline;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** App identity, support links and offline legal notices. */
public final class AreteAboutActivity extends Activity {
    private static final String REPOSITORY = "https://github.com/modernseneca/ARETE";
    private static final String MAIN_FILES = REPOSITORY + "/blob/main/";
    private static final String PRIVACY_POLICY = "https://modernseneca.github.io/ARETE/privacy/";
    private static final String DELETE_ACCOUNT = "https://modernseneca.github.io/ARETE/delete-account/";
    private static final String DOCUMENT = "document";
    private static final int MATCH = -1;
    private static final int WRAP = -2;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    private AuraIntroduction introduction;
    private boolean night;
    private int ink, muted, accent, panel, soft, border;

    private enum Document {
        LICENSE("License", "arete-mit.txt", "LICENSE"),
        TERMS("Terms of use", "arete-terms.txt", "TERMS.md"),
        PRIVACY("Privacy Policy", "arete-privacy.txt", "PRIVACY.md");

        final String title, asset, repositoryFile;

        Document(String title, String asset, String repositoryFile) {
            this.title = title;
            this.asset = asset;
            this.repositoryFile = repositoryFile;
        }
    }

    static void open(Context context) {
        context.startActivity(new Intent(context, AreteAboutActivity.class));
    }

    static void openPrivacyPolicy(Context context) {
        context.startActivity(new Intent(context, AreteAboutActivity.class).putExtra(DOCUMENT, Document.PRIVACY.ordinal()));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int mode = getSharedPreferences("arete_appearance", MODE_PRIVATE).getInt("mode", 0);
        night = mode == 2 || mode == 0 && DayTheme.current().dark;
        MistDialog palette = MistDialog.of(night);
        ink = palette.ink;
        muted = palette.muted;
        accent = palette.accent;
        panel = palette.surface;
        soft = palette.soft;
        border = palette.edge;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(night ? 0xff13141c : 0xfffcfcfd);
        root.addView(new MistHeader(this, night, false), new FrameLayout.LayoutParams(MATCH, dp(280)));
        ScrollView scrolling = new ScrollView(this);
        scrolling.setFillViewport(true);
        scrolling.setClipToPadding(false);
        root.addView(scrolling, new FrameLayout.LayoutParams(MATCH, MATCH));
        FrameLayout content = new FrameLayout(this);
        scrolling.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));
        LinearLayout body = column();
        body.setPadding(dp(22), dp(13), dp(22), dp(32));
        int safeWidth = Math.min(getResources().getDisplayMetrics().widthPixels, dp(568));
        FrameLayout.LayoutParams contentWidth = new FrameLayout.LayoutParams(safeWidth, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        content.addView(body, contentWidth);

        int requested = getIntent().getIntExtra(DOCUMENT, -1);
        Document[] documents = Document.values();
        Document document = requested >= 0 && requested < documents.length ? documents[requested] : null;
        header(body, document == null ? "About Aretē" : document.title);
        if (document == null) about(body);
        else legal(body, document);

        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        ViewCompat.setOnApplyWindowInsetsListener(scrolling, (view, insets) -> {
            androidx.core.graphics.Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                | WindowInsetsCompat.Type.displayCutout());
            scrolling.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            int available = Math.min(getResources().getDisplayMetrics().widthPixels - safe.left - safe.right, dp(568));
            if (contentWidth.width != available) {
                contentWidth.width = available;
                body.setLayoutParams(contentWidth);
            }
            return insets;
        });
        setContentView(root);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(!night);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightNavigationBars(!night);
        ViewCompat.requestApplyInsets(scrolling);
    }

    private void header(LinearLayout body, String title) {
        LinearLayout row = row();
        ImageView back = icon("back", accent, 22);
        back.setContentDescription("Back");
        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        back.setFocusable(true);
        back.setBackground(ripple(night ? 0x55262639 : 0x99ffffff, Color.TRANSPARENT, 24));
        back.setOnClickListener(view -> finish());
        row.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView heading = text(title, 22, ink, WelcomeArt.font(this, 650));
        heading.setLetterSpacing(-.035f);
        heading(heading);
        LinearLayout.LayoutParams width = new LinearLayout.LayoutParams(0, WRAP, 1);
        width.setMarginStart(dp(12));
        row.addView(heading, width);
        add(body, row, 0);
    }

    @Override protected void onPause() {
        if (introduction != null) introduction.close();
        super.onPause();
    }

    private void about(LinearLayout body) {
        LinearLayout identity = column();
        identity.setGravity(Gravity.CENTER_HORIZONTAL);
        identity.setPadding(dp(12), dp(10), dp(12), dp(4));
        ImageView mark = new ImageView(this);
        mark.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        mark.setImageResource(R.drawable.ic_arete_brand);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        identity.addView(mark, new LinearLayout.LayoutParams(dp(86), dp(86)));

        TextView wordmark = text("Aretē", 38, ink, WelcomeArt.font(this, 750));
        wordmark.setLetterSpacing(-.045f);
        wordmark.setGravity(Gravity.CENTER);
        add(identity, wordmark, 6);
        TextView motto = text("A day well lived.", 17, ink, WelcomeArt.font(this, 500));
        motto.setGravity(Gravity.CENTER);
        add(identity, motto, 0);
        TextView version = text("Version " + BuildConfig.VERSION_NAME, 13, muted, MEDIUM);
        version.setGravity(Gravity.CENTER);
        add(identity, version, 7);
        add(body, identity, 6);

        LinearLayout story = card();
        story.setPadding(dp(19), dp(18), dp(19), dp(20));
        TextView meaning = text("The meaning of Aretē", 21, ink, WelcomeArt.font(this, 650));
        meaning.setLetterSpacing(-.03f);
        heading(meaning);
        add(story, meaning, 0);
        TextView pronunciation = text("ah-reh-TEE   ·   Modern Greek", 14, accent, MEDIUM);
        pronunciation.setContentDescription("In modern Greek, pronounce it ah-reh-TEE.");
        add(story, pronunciation, 5);
        TextView origin = text("Aretē comes from the ancient Greek word ἀρετή, meaning excellence or virtue.",
            16, ink, Typeface.DEFAULT);
        origin.setLineSpacing(dp(4), 1f);
        add(story, origin, 12);
        TextView philosophy = text("The Art of Living", 18, ink, WelcomeArt.font(this, 650));
        philosophy.setLetterSpacing(-.025f);
        heading(philosophy);
        add(story, philosophy, 18);
        TextView practice = text("Living well begins with the little things you do every day. "
            + "Aretē helps you make time for them, from a morning walk to a call you promised a friend.",
            16, ink, Typeface.DEFAULT);
        practice.setLineSpacing(dp(4), 1f);
        add(story, practice, 6);
        TextView listen = text("Hear from Aura", 15, accent, WelcomeArt.font(this, 650));
        listen.setGravity(Gravity.CENTER);
        listen.setMinHeight(dp(48));
        listen.setBackground(ripple(soft, border, 24));
        listen.setOnClickListener(view -> {
            if (introduction == null) {
                org.json.JSONObject prefs = new Store(this).data;
                boolean motion = android.animation.ValueAnimator.areAnimatorsEnabled()
                    && !prefs.optBoolean("reducedMotion") && !prefs.optBoolean("batterySaver");
                introduction = new AuraIntroduction(this, MistDialog.of(night), motion);
            }
            introduction.show();
        });
        add(story, listen, 14);
        add(body, story, 20);

        section(body, "Project links");
        LinearLayout project = card();
        project.addView(link("Source code", "GitHub repository", "academy", () -> openUrl(REPOSITORY)));
        divider(project);
        project.addView(link("Releases", "Latest published release", "down", () -> openUrl(REPOSITORY + "/releases/latest")));
        divider(project);
        project.addView(link("Report a problem", "Choose a GitHub report template", "activity",
            () -> openUrl(REPOSITORY + "/issues/new/choose")));
        divider(project);
        project.addView(link("Changelog", "Version history", "journal", () -> openUrl(MAIN_FILES + "CHANGELOG.md")));
        add(body, project, 9);

        section(body, "Legal");
        LinearLayout notices = card();
        notices.addView(link("License", "MIT License", "book", () -> showDocument(Document.LICENSE)));
        divider(notices);
        notices.addView(link("Terms of use", "Using Aretē and its connected services", "practice", () -> showDocument(Document.TERMS)));
        divider(notices);
        notices.addView(link("Privacy Policy", "What the app uses and sends", "journal", () -> showDocument(Document.PRIVACY)));
        divider(notices);
        notices.addView(link("Account deletion help", "How to delete your Aretē account", "arrow", () -> openUrl(DELETE_ACCOUNT)));
        add(body, notices, 9);

        String certificate = fingerprints();
        if (!certificate.isEmpty()) {
            section(body, "Installed build");
            LinearLayout installed = card();
            installed.addView(link("Copy SHA-256 fingerprint", "Signing certificate on this device", "check", () -> copy(certificate)));
            add(body, installed, 9);
        }
    }

    private void section(LinearLayout body, String title) {
        TextView section = text(title, 14, accent, MEDIUM);
        heading(section);
        section.setPaddingRelative(dp(3), 0, 0, 0);
        add(body, section, 22);
    }

    private void showDocument(Document document) {
        startActivity(new Intent(this, AreteAboutActivity.class).putExtra(DOCUMENT, document.ordinal()));
    }

    private void legal(LinearLayout body, Document document) {
        LinearLayout content = card();
        String value = readNotice(document);
        CharSequence legalText = value == null ? "Read the current text online."
            : document == Document.LICENSE ? value : markHeadings(value);
        TextView fullText = text(legalText, 16, ink, Typeface.DEFAULT);
        fullText.setPadding(dp(17), dp(16), dp(17), dp(16));
        fullText.setLineSpacing(dp(4), 1f);
        fullText.setTextIsSelectable(true);
        add(content, fullText, 0);
        add(body, content, 16);
        if (document == Document.PRIVACY) {
            add(body, link("View privacy policy online", "Public copy", "arrow", () -> openUrl(PRIVACY_POLICY)), 14);
        } else {
            add(body, link("View on GitHub", document.repositoryFile, "arrow", () -> openUrl(MAIN_FILES + document.repositoryFile)), 14);
        }
    }

    private CharSequence markHeadings(String legalText) {
        SpannableStringBuilder styled = new SpannableStringBuilder();
        for (String line : legalText.split("\\R")) {
            if (styled.length() > 0) styled.append('\n');
            int start = styled.length();
            String words = line.replaceFirst("^#{1,3}\\s+", "");
            styled.append(words);
            if (!words.equals(line)) styled.setSpan(new StyleSpan(Typeface.BOLD), start, styled.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return styled;
    }

    private String readNotice(Document document) {
        try (InputStream input = getAssets().open("licenses/" + document.asset);
             ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[2048];
            int count;
            while ((count = input.read(buffer)) != -1) data.write(buffer, 0, count);
            return new String(data.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (IOException missing) {
            return null;
        }
    }

    private void openUrl(String destination) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(destination)).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, "Open the link in a web browser to continue.", Toast.LENGTH_LONG).show();
        }
    }

    @SuppressWarnings("deprecation")
    private String fingerprints() {
        try {
            PackageManager manager = getPackageManager();
            Signature[] signed;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo info = manager.getPackageInfo(getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                signed = info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
            } else {
                signed = manager.getPackageInfo(getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            }
            if (signed == null) return "";
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            StringBuilder text = new StringBuilder();
            for (Signature signer : signed) {
                if (text.length() > 0) text.append('\n');
                text.append(hexFingerprint(sha.digest(signer.toByteArray())));
            }
            return text.toString();
        } catch (PackageManager.NameNotFoundException | NoSuchAlgorithmException unavailable) {
            return "";
        }
    }

    private static String hexFingerprint(byte[] hash) {
        String digits = "0123456789ABCDEF";
        StringBuilder text = new StringBuilder(hash.length * 3);
        for (byte octet : hash) {
            if (text.length() > 0) text.append(':');
            text.append(digits.charAt((octet & 0xff) >> 4)).append(digits.charAt(octet & 0x0f));
        }
        return text.toString();
    }

    private void copy(String fingerprints) {
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        clipboard.setPrimaryClip(ClipData.newPlainText("Aretē signing certificate", fingerprints));
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, "Fingerprint copied", Toast.LENGTH_SHORT).show();
    }

    private LinearLayout link(String title, String detail, String iconName, Runnable open) {
        LinearLayout link = row();
        link.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
        link.setMinimumHeight(dp(63));
        link.setBackground(ripple(Color.TRANSPARENT, Color.TRANSPARENT, 19));
        link.setFocusable(true);
        link.setOnClickListener(view -> open.run());
        link.setContentDescription(title + ", " + detail);

        ImageView symbol = icon(iconName, accent, 20);
        symbol.setBackground(shape(soft, Color.TRANSPARENT, 12));
        link.addView(symbol, new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout words = column();
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        add(words, text(title, 16, ink, MEDIUM), 0);
        add(words, text(detail, 13, muted, Typeface.DEFAULT), 2);
        LinearLayout.LayoutParams width = new LinearLayout.LayoutParams(0, WRAP, 1);
        width.setMarginStart(dp(10));
        width.setMarginEnd(dp(9));
        link.addView(words, width);
        link.addView(icon("arrow", accent, 16), new LinearLayout.LayoutParams(dp(24), dp(24)));
        return link;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setBackground(shape(panel, border, 21));
        card.setClipToOutline(true);
        return card;
    }

    private void divider(LinearLayout group) {
        View rule = new View(this);
        rule.setBackgroundColor(border);
        rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ruleSize = new LinearLayout.LayoutParams(MATCH, dp(1));
        ruleSize.setMarginStart(dp(60));
        ruleSize.setMarginEnd(dp(13));
        group.addView(rule, ruleSize);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private void add(LinearLayout container, View item, int top) {
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(MATCH, WRAP);
        bounds.topMargin = dp(top);
        container.addView(item, bounds);
    }

    private TextView text(CharSequence value, int size, int color, Typeface font) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(color);
        text.setTextSize(size);
        text.setTypeface(font);
        return text;
    }

    private void heading(TextView title) {
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
    }

    private ImageView icon(String name, int color, int size) {
        ImageView image = new ImageView(this);
        image.setImageDrawable(new Visuals.Icon(this, name, color, size));
        image.setScaleType(ImageView.ScaleType.CENTER);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(fill);
        result.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) result.setStroke(dp(1), stroke);
        return result;
    }

    private RippleDrawable ripple(int fill, int stroke, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(night ? 0x33cbbdff : 0x264e408d),
            shape(fill, stroke, radius), shape(Color.WHITE, Color.TRANSPARENT, radius));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
