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
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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

    static void openTerms(Context context) {
        context.startActivity(new Intent(context, AreteAboutActivity.class).putExtra(DOCUMENT, Document.TERMS.ordinal()));
    }

    static void openPrivacyPolicy(Context context) {
        context.startActivity(new Intent(context, AreteAboutActivity.class).putExtra(DOCUMENT, Document.PRIVACY.ordinal()));
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int requested = getIntent().getIntExtra(DOCUMENT, -1);
        Document[] documents = Document.values();
        Document document = requested >= 0 && requested < documents.length ? documents[requested] : null;
        MistDetailPage page = new MistDetailPage(this, document == null ? "About Aretē" : document.title, this::finish);
        night = page.night;
        MistDialog palette = page.colors;
        ink = palette.ink;
        muted = palette.muted;
        accent = palette.accent;
        panel = palette.surface;
        soft = palette.soft;
        border = palette.edge;

        if (document == null) about(page.body);
        else legal(page.body, document);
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
        TextView version = text("Version " + BuildConfig.VERSION_NAME, 13, muted, WelcomeArt.font(this, 600));
        version.setGravity(Gravity.CENTER);
        add(identity, version, 7);
        add(body, identity, 6);

        LinearLayout story = card();
        story.setPadding(dp(19), dp(18), dp(19), dp(20));
        TextView meaning = text("The meaning of Aretē", 21, ink, WelcomeArt.font(this, 650));
        meaning.setLetterSpacing(-.03f);
        heading(meaning);
        add(story, meaning, 0);
        TextView pronunciation = text("ah-reh-TEE   ·   Modern Greek", 14, accent, WelcomeArt.font(this, 600));
        pronunciation.setContentDescription("In modern Greek, pronounce it ah-reh-TEE.");
        add(story, pronunciation, 5);
        TextView origin = text("Aretē comes from the ancient Greek word ἀρετή, meaning excellence or virtue.",
            15, ink, WelcomeArt.font(this, 500));
        origin.setLineSpacing(dp(4), 1f);
        add(story, origin, 12);
        TextView philosophy = text("The Art of Living", 18, ink, WelcomeArt.font(this, 650));
        philosophy.setLetterSpacing(-.025f);
        heading(philosophy);
        add(story, philosophy, 18);
        TextView practice = text("Living well begins with the little things you do every day. "
            + "Aretē helps you make time for them, from a morning walk to a call you promised a friend.",
            15, ink, WelcomeArt.font(this, 500));
        practice.setLineSpacing(dp(4), 1f);
        add(story, practice, 6);
        TextView listen = text("Hear from Aura", 15, accent, WelcomeArt.font(this, 650));
        listen.setGravity(Gravity.CENTER);
        listen.setMinHeight(dp(48));
        listen.setBackground(ripple(soft, 24));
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
        TextView section = text(title, 14, muted, WelcomeArt.font(this, 600));
        heading(section);
        section.setPaddingRelative(dp(11), 0, 0, 0);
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
        add(body, content, 0);
        LinearLayout online = card();
        if (document == Document.PRIVACY) {
            online.addView(link("View privacy policy online", "Public copy", "arrow", () -> openUrl(PRIVACY_POLICY)));
        } else {
            online.addView(link("View on GitHub", document.repositoryFile, "arrow", () -> openUrl(MAIN_FILES + document.repositoryFile)));
        }
        add(body, online, 14);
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
        link.setPaddingRelative(dp(16), dp(11), dp(14), dp(11));
        link.setMinimumHeight(dp(61));
        link.setBackground(ripple(Color.TRANSPARENT, 19));
        link.setFocusable(true);
        link.setOnClickListener(view -> open.run());
        link.setContentDescription(title + ", " + detail);

        int tint = switch (iconName) {
            case "activity" -> night ? 0xffffc28b : 0xffa45627;
            case "check", "practice" -> night ? 0xff66ced1 : 0xff167873;
            default -> accent;
        };
        link.addView(icon(iconName, tint, 19), new LinearLayout.LayoutParams(dp(22), dp(22)));
        LinearLayout words = column();
        words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        add(words, text(title, 15, ink, WelcomeArt.font(this, 650)), 0);
        add(words, text(detail, 13, muted, WelcomeArt.font(this, 500)), 2);
        LinearLayout.LayoutParams width = new LinearLayout.LayoutParams(0, WRAP, 1);
        width.setMarginStart(dp(10));
        width.setMarginEnd(dp(9));
        link.addView(words, width);
        ImageView arrow = icon("next", muted, 15);
        if (getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL)
            arrow.setScaleX(-1f);
        link.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(22)));
        return link;
    }

    private LinearLayout card() {
        LinearLayout card = column();
        card.setBackground(MistDialog.rounded(this, panel, 22));
        card.setClipToOutline(true);
        return card;
    }

    private void divider(LinearLayout group) {
        View rule = new View(this);
        rule.setBackgroundColor(border);
        rule.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams ruleSize = new LinearLayout.LayoutParams(MATCH, 1);
        ruleSize.setMarginStart(dp(48));
        ruleSize.setMarginEnd(dp(16));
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

    private RippleDrawable ripple(int fill, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(night ? 0x33cbbdff : 0x264e408d),
            MistDialog.rounded(this, fill, radius), MistDialog.rounded(this, Color.WHITE, radius));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
