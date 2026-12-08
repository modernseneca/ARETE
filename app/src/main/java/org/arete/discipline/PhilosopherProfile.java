package org.arete.discipline;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** A guide’s artwork record, biography, and reading and practice material. */
final class PhilosopherProfile extends LinearLayout {
    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Pattern CC_LICENSE = Pattern.compile("CC (BY(?:-SA)?) ([0-9]+[.][0-9]+)");
    private final DayTheme theme;
    private final JSONObject guide;
    private final JSONObject reading;
    private final GuidePortrait artwork;
    private final Runnable openReading;
    private final Runnable writeReflection;
    private final LinearLayout details;
    private final Button[] tabs = new Button[3];

    PhilosopherProfile(Context context, JSONObject guide, JSONObject reading, boolean selected,
            DayTheme theme, int selectedTab, IntConsumer updateTab, Runnable chooseGuide,
            Runnable openReading, Runnable writeReflection,
            Runnable openStudio, Consumer<String> openSource) {
        super(context);
        this.guide = guide;
        this.reading = reading;
        this.theme = theme;
        this.openReading = openReading;
        this.writeReflection = writeReflection;
        setOrientation(VERTICAL);

        String subject = guide.optString("name", "Philosopher");
        TextView name = text(subject, 40, theme.ink, SERIF);
        name.setLetterSpacing(-.035f);
        if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
        add(this, name, 0);
        String school = guide.optString("school").trim();
        String era = guide.optString("era").trim();
        String subtitle = school.isEmpty() ? era : era.isEmpty() ? school : school + "  ·  " + era;
        if (!subtitle.isEmpty()) add(this, text(subtitle, 14, theme.muted, MEDIUM), 4);
        artwork = GuidePortrait.find(guide.optString("id"));
        if (artwork != null) add(this, portrait(artwork, openSource), 16);

        if (selected) {
            TextView status = text("Current guide", 13, theme.accent, MEDIUM);
            status.setPadding(dp(12), dp(7), dp(12), dp(7));
            status.setBackground(Visuals.glass(context, 16, theme.surfaceAlt));
            LayoutParams tag = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            tag.topMargin = dp(12);
            addView(status, tag);
        } else {
            add(this, action("Choose as my guide", "check", true, chooseGuide), 12);
        }
        if (openStudio != null) add(this, action("View 3D sculpture", "academy", false, openStudio), 8);

        LinearLayout rail = new LinearLayout(context);
        rail.setGravity(Gravity.CENTER);
        rail.setPadding(dp(4), dp(4), dp(4), dp(4));
        rail.setBackground(Visuals.glass(context, 22, theme.surfaceAlt));
        String[] labels = {"About", "Practice", "Reading"};
        for (int i = 0; i < labels.length; i++) {
            final int tab = i;
            Button button = button(labels[i], () -> {
                select(tab);
                updateTab.accept(tab);
            });
            button.setPadding(dp(4), dp(7), dp(4), dp(7));
            button.setGravity(Gravity.CENTER);
            tabs[i] = button;
            rail.addView(button, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        }
        add(this, rail, 20);
        details = panel();
        add(this, details, 10);
        select(selectedTab);
    }

    private LinearLayout portrait(GuidePortrait artwork, Consumer<String> openSource) {
        Context context = getContext();
        LinearLayout frame = new LinearLayout(context);
        frame.setOrientation(VERTICAL);
        frame.setPadding(dp(8), dp(8), dp(8), dp(8));
        frame.setBackground(Visuals.glass(context, 25, theme.surface));
        FrameLayout mount = new FrameLayout(context);
        mount.setBackground(Visuals.shape(context, 18, theme.dark ? 0xff181715 : 0xffe9e3db));
        mount.setClipToOutline(true);
        ImageView image = new ImageView(context);
        image.setImageResource(artwork.image);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription(artwork.title + ". " + artwork.dating);
        mount.addView(image, new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        int width = getResources().getConfiguration().screenWidthDp;
        add(frame, mount, 0, dp(width < 365 ? 252 : 300));

        LinearLayout caption = new LinearLayout(context);
        caption.setOrientation(VERTICAL);
        caption.setPadding(dp(8), dp(4), dp(8), dp(3));
        add(caption, text(artwork.title, 15, theme.ink, MEDIUM), 0);
        add(caption, text(artwork.dating, 13, theme.muted, Typeface.DEFAULT), 4);
        add(caption, credit(artwork), 5);
        if (!artwork.url.isEmpty()) {
            add(caption, action("Portrait source", "arrow", false, () -> openSource.accept(artwork.url)), 7);
        }
        add(frame, caption, 7);
        return frame;
    }

    private TextView credit(GuidePortrait artwork) {
        TextView credit = text(artwork.credit, 12, theme.muted, Typeface.DEFAULT);
        Matcher license = CC_LICENSE.matcher(artwork.credit);
        if (license.find()) {
            String url = "https://creativecommons.org/licenses/"
                + license.group(1).toLowerCase(Locale.ROOT) + "/" + license.group(2) + "/";
            SpannableString linkedCredit = new SpannableString(artwork.credit);
            linkedCredit.setSpan(new URLSpan(url), license.start(), license.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            credit.setText(linkedCredit);
            credit.setLinkTextColor(theme.accent);
            credit.setMovementMethod(LinkMovementMethod.getInstance());
        }
        return credit;
    }

    private void select(int selection) {
        for (int i = 0; i < tabs.length; i++) {
            boolean current = i == selection;
            Button tab = tabs[i];
            tab.setSelected(current);
            tab.setTextColor(current ? theme.ink : theme.muted);
            tab.setBackground(Visuals.ripple(getContext(),
                Visuals.shape(getContext(), 18, current ? theme.surface : 0x00000000), 18));
        }
        details.removeAllViews();
        switch (selection) {
            case 0: showAbout(); break;
            case 1: showPractice(); break;
            case 2: showReading(); break;
            default: throw new IllegalArgumentException("Unknown profile section");
        }
    }

    private void showAbout() {
        String biography = guide.optString("bio").trim();
        String teachings = guide.optString("teachings").trim();
        String focus = guide.optString("focus").trim();
        if (!biography.isEmpty()) add(details, paragraph(biography), 0);
        if (!teachings.isEmpty()) {
            add(details, heading("Ideas"), biography.isEmpty() ? 0 : 16);
            add(details, paragraph(teachings), 6);
        } else if (!focus.isEmpty()) {
            add(details, text(focus, 14, theme.accent, MEDIUM), biography.isEmpty() ? 0 : 12);
        }
        if (artwork == null) {
            add(details, text("Verified portrait unavailable", 13, theme.muted, Typeface.DEFAULT), 13);
        }
    }

    private void showPractice() {
        if (reading == null) return;
        String quote = reading.optString("quote").trim();
        String passage = quote.isEmpty() ? reading.optString("text") : "“" + quote + "”";
        String reference = reading.optString("ref").trim();
        String exercise = reading.optString("practice").trim();
        if (!passage.isEmpty()) {
            add(details, heading(quote.isEmpty() ? "Reflection for today" : "From the writings"), 0);
            add(details, text(passage, 25, theme.ink, SERIF), 7);
            if (!reference.isEmpty()) add(details, text(reference, 13, theme.muted, Typeface.DEFAULT), 8);
        }
        if (!exercise.isEmpty()) {
            add(details, heading("Put it into practice"), passage.isEmpty() ? 0 : 16);
            add(details, paragraph(exercise), 7);
            if (writeReflection != null) add(details, action("Write a reflection", "journal", false, writeReflection), 10);
        }
    }

    private void showReading() {
        String book = guide.optString("book").trim();
        if (!book.isEmpty()) add(details, text(book, 25, theme.ink, SERIF), 0);
        String source = guide.optString("sourceLabel").trim();
        if (!source.isEmpty()) add(details, text(source, 13, theme.muted, Typeface.DEFAULT), 6);
        if (openReading != null) add(details, action("Open source text", "book", false, openReading), 11);
    }

    private LinearLayout panel() {
        LinearLayout content = new LinearLayout(getContext());
        content.setOrientation(VERTICAL);
        content.setPadding(dp(17), dp(15), dp(17), dp(16));
        content.setBackground(Visuals.glass(getContext(), 24, theme.surface));
        return content;
    }

    private Button action(String label, String icon, boolean primary, Runnable callback) {
        Button button = button(label, callback);
        int ink = primary ? theme.paper : theme.ink;
        button.setTextColor(ink);
        button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        button.setPadding(dp(13), dp(9), dp(13), dp(9));
        button.setCompoundDrawablePadding(dp(8));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(
            null, null, new Visuals.Icon(getContext(), icon, ink, 18), null);
        button.setBackground(Visuals.ripple(getContext(),
            Visuals.glass(getContext(), 17, primary ? theme.accent : theme.surfaceAlt), 17));
        return button;
    }

    private Button button(String label, Runnable callback) {
        Button button = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        button.setText(label);
        button.setTextSize(14);
        button.setTypeface(MEDIUM);
        button.setAllCaps(false);
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setBackgroundTintList(null);
        button.setOnClickListener(view -> callback.run());
        return button;
    }

    private TextView heading(String value) {
        TextView heading = text(value, 15, theme.accent, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        return heading;
    }

    private TextView paragraph(String value) {
        TextView body = text(value, 16, theme.ink, Typeface.DEFAULT);
        body.setLineSpacing(dp(3), 1);
        return body;
    }

    private TextView text(String value, int size, int color, Typeface font) {
        TextView text = new TextView(getContext());
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setTypeface(font);
        return text;
    }

    private void add(LinearLayout parent, View child, int margin) {
        add(parent, child, margin, LayoutParams.WRAP_CONTENT);
    }

    private void add(LinearLayout parent, View child, int margin, int height) {
        LayoutParams layout = new LayoutParams(LayoutParams.MATCH_PARENT, height);
        layout.topMargin = dp(margin);
        parent.addView(child, layout);
    }

    private int dp(float size) {
        return Visuals.dp(getContext(), size);
    }
}
