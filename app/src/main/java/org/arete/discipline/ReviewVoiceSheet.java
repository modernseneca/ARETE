package org.arete.discipline;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** The review's voice picker, with a single confirmation to apply the selection. */
final class ReviewVoiceSheet {
    private static final int MATCH=-1, WRAP=-2;
    private final Activity host;
    private final Dialog dialog;
    private final LinearLayout body;
    private final Map<ReviewVoice.Option,LinearLayout> rows=new EnumMap<>(ReviewVoice.Option.class);
    private final Map<ReviewVoice.Option,ImageView> checks=new EnumMap<>(ReviewVoice.Option.class);
    private final List<Consumer<MistDialog>> updates=new ArrayList<>();
    private MistDialog palette;
    private ReviewVoice.Option chosen;

    ReviewVoiceSheet(Activity host, ReviewPalette palette, ReviewVoice.Option initial, boolean connected,
                     Consumer<ReviewVoice.Option> use,Runnable dismissed) {
        this.host=host;
        chosen=initial;
        dialog=new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(ignored->dismissed.run());

        body=column();
        body.setPadding(dp(20),dp(20),dp(20),dp(18));
        updates.add(colors->body.setBackground(panel(colors.surface,Color.TRANSPARENT,26)));
        TextView title=text("Review voice",23,true);
        updates.add(colors->title.setTextColor(colors.ink));
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        add(body,title,0);
        title.setPadding(0,0,0,dp(8));
        option(ReviewVoice.Option.HELIOS,"sparkle");
        option(ReviewVoice.Option.DRACO,"mic");
        option(ReviewVoice.Option.PANDORA,"moon");
        option(ReviewVoice.Option.PHONE,"play");
        String optionsNote=connected
            ? "Online voices use your ARETĒ account, review period, planner counts and next event time. Health Connect totals stay on this phone. Choose Phone voice to hear them in your review."
            : "Phone styles use installed offline speech voices. Health Connect totals stay on this phone.";
        TextView note=text(optionsNote,12,false);
        updates.add(colors->note.setTextColor(colors.muted));
        note.setPadding(dp(5),0,dp(5),dp(3));
        add(body,note,12);

        LinearLayout actions=row();
        Button back=button("Cancel",false,dialog::dismiss);
        actions.addView(back,new LinearLayout.LayoutParams(0,WRAP,1));
        Button apply=button("Use voice",true,()-> {
            dialog.dismiss();
            use.accept(chosen);
        });
        LinearLayout.LayoutParams main=new LinearLayout.LayoutParams(0,WRAP,1.65f);
        main.setMarginStart(dp(8));
        actions.addView(apply,main);
        add(body,actions,11);
        setPalette(palette);
    }

    void setPalette(ReviewPalette next) {
        palette=MistDialog.of(next.dark());
        for(Consumer<MistDialog> update:updates)update.accept(palette);
        paintSelection();
    }

    void show(boolean motion) {MistDialog.show(dialog,body,440,motion);}

    void close() {dialog.dismiss();}

    private void option(ReviewVoice.Option voice, String symbol) {
        LinearLayout card=row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(dp(60));
        card.setPadding(dp(9),dp(6),dp(10),dp(6));
        ImageView mark=icon();
        card.addView(mark,new LinearLayout.LayoutParams(dp(36),dp(36)));

        LinearLayout captions=column();
        TextView label=text(voice.label,16,true);
        TextView detail=text(voice.description,12,false);
        add(captions,label,0);
        add(captions,detail,1);
        updates.add(colors-> {
            mark.setImageDrawable(new Visuals.Icon(host,symbol,colors.accent,19));
            mark.setBackground(panel(colors.soft,Color.TRANSPARENT,12));
            label.setTextColor(colors.ink);
            detail.setTextColor(colors.muted);
        });
        captions.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout.LayoutParams stretch=new LinearLayout.LayoutParams(0,WRAP,1);
        stretch.setMarginStart(dp(10));
        card.addView(captions,stretch);
        ImageView selected=icon();
        card.addView(selected,new LinearLayout.LayoutParams(dp(22),dp(22)));
        card.setContentDescription(voice.label+", "+voice.description);
        card.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view,info);
                info.setClassName(RadioButton.class.getName());
                info.setCheckable(true);
                info.setChecked(chosen==voice);
            }
        });
        card.setFocusable(true);
        card.setOnClickListener(view-> {
            chosen=voice;
            paintSelection();
        });
        rows.put(voice,card);
        checks.put(voice,selected);
        add(body,card,7);
    }

    private void paintSelection() {
        for(ReviewVoice.Option voice:rows.keySet()) {
            boolean selected=chosen==voice;
            LinearLayout card=rows.get(voice);
            card.setSelected(selected);
            card.setBackground(pill(selected?palette.soft:palette.surface,selected?palette.accent:palette.edge,17));
            ImageView check=checks.get(voice);
            check.setImageDrawable(new Visuals.Icon(host,"check",palette.onAccent,13));
            check.setBackground(panel(selected?palette.accent:Color.TRANSPARENT,selected?palette.accent:palette.muted,11));
            check.setImageAlpha(selected?255:0);
        }
    }

    private Button button(String words, boolean primary, Runnable run) {
        Button result=new Button(host);
        result.setAllCaps(false);
        result.setText(words);
        result.setTextSize(15);
        result.setMinHeight(dp(47));
        result.setPadding(dp(9),dp(6),dp(9),dp(6));
        result.setStateListAnimator(null);
        updates.add(colors->colors.style(result,primary));
        result.setOnClickListener(ignored->run.run());
        return result;
    }

    private ImageView icon() {
        ImageView image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return image;
    }

    private TextView text(String words,int size,boolean bold) {
        TextView text=new TextView(host);
        text.setText(words);
        text.setTextSize(size);
        if(bold)text.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        return text;
    }

    private GradientDrawable panel(int fill,int line,int radius) {
        GradientDrawable result=MistDialog.rounded(host,fill,radius);
        if(line!=Color.TRANSPARENT)result.setStroke(Math.max(1,dp(1)),line);
        return result;
    }

    private RippleDrawable pill(int fill,int line,int radius) {
        return new RippleDrawable(ColorStateList.valueOf(palette.ripple),panel(fill,line,radius),
            panel(Color.WHITE,Color.TRANSPARENT,radius));
    }

    private LinearLayout column() {
        LinearLayout result=new LinearLayout(host);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private LinearLayout row() {return new LinearLayout(host);}

    private void add(LinearLayout group,View view,int spacing) {
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(MATCH,WRAP);
        bounds.topMargin=dp(spacing);
        group.addView(view,bounds);
    }

    private int dp(int value) {return Visuals.dp(host,value);}
}
