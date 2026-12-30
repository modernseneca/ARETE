package org.arete.discipline;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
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
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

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
    private final Map<ReviewVoice.Option,LinearLayout> rows=new EnumMap<>(ReviewVoice.Option.class);
    private final Map<ReviewVoice.Option,ImageView> checks=new EnumMap<>(ReviewVoice.Option.class);
    private final List<Consumer<ReviewPalette>> updates=new ArrayList<>();
    private ReviewPalette palette;
    private ReviewVoice.Option chosen;

    ReviewVoiceSheet(Activity host, ReviewPalette palette, ReviewVoice.Option initial, boolean connected,
                     Consumer<ReviewVoice.Option> use,Runnable dismissed) {
        this.host=host;
        chosen=initial;
        dialog=new Dialog(host);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(ignored->dismissed.run());

        LinearLayout body=column();
        body.setPadding(dp(17),dp(11),dp(17),dp(17));
        updates.add(colors->body.setBackground(panel(colors.surface,colors.edge,30)));
        View handle=new View(host);
        updates.add(colors->handle.setBackground(panel(colors.edge,Color.TRANSPARENT,4)));
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams handleSize=new LinearLayout.LayoutParams(dp(39),dp(4));
        handleSize.gravity=Gravity.CENTER_HORIZONTAL;
        body.addView(handle,handleSize);

        LinearLayout header=row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(13),dp(12),dp(8),dp(12));
        ImageView emblem=icon();
        updates.add(colors-> {
            header.setBackground(colors.dark()?gradient(0xff332b55,0xff233556,colors.edge,21)
                :gradient(0xffeee8fb,0xffebf3ff,colors.edge,21));
            emblem.setImageDrawable(new Visuals.Icon(host,"sparkle",colors.accent,23));
            emblem.setBackground(panel(colors.glass,colors.edge,16));
        });
        header.addView(emblem,new LinearLayout.LayoutParams(dp(41),dp(41)));
        TextView title=text("Review voice",23,true);
        updates.add(colors->title.setTextColor(colors.ink));
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        LinearLayout.LayoutParams heading=new LinearLayout.LayoutParams(0,WRAP,1);
        heading.setMarginStart(dp(10));
        header.addView(title,heading);
        add(body,header,12);

        ScrollView scroll=new ScrollView(host);
        scroll.setClipToPadding(false);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list=column();
        scroll.addView(list,new ScrollView.LayoutParams(MATCH,WRAP));
        option(list,ReviewVoice.Option.HELIOS,"sparkle",0xffede4fb,0xff513487);
        option(list,ReviewVoice.Option.DRACO,"mic",0xffe0eff9,0xff2c5d81);
        option(list,ReviewVoice.Option.PANDORA,"moon",0xfff4e6f0,0xff764364);
        option(list,ReviewVoice.Option.PHONE,"play",0xffe5f1ed,0xff2d674f);
        String optionsNote=connected
            ? "Online voices use your ARETĒ account, review period, planner counts and next event time. Health Connect totals stay on this phone. Choose Phone voice to hear them in your review."
            : "Phone styles use installed offline speech voices. Health Connect totals stay on this phone.";
        TextView note=text(optionsNote,12,false);
        updates.add(colors->note.setTextColor(colors.muted));
        note.setPadding(dp(5),0,dp(5),dp(3));
        add(list,note,10);
        body.addView(scroll,new LinearLayout.LayoutParams(MATCH,0,1));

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
        dialog.setContentView(body);
    }

    void setPalette(ReviewPalette next) {
        palette=next;
        for(Consumer<ReviewPalette> update:updates)update.accept(next);
        paintSelection();
    }

    void show() {
        dialog.show();
        Window window=dialog.getWindow();
        if(window==null)return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        int width=Math.max(200,Math.min(510,host.getResources().getConfiguration().screenWidthDp-14));
        int desired=510;
        float font=host.getResources().getConfiguration().fontScale;
        int height=Math.max(190,Math.min(desired+Math.round(Math.max(0,font-1)*98),
            host.getResources().getConfiguration().screenHeightDp-38));
        window.setLayout(dp(width),dp(height));
    }

    void close() {dialog.dismiss();}

    private void option(LinearLayout list, ReviewVoice.Option voice, String symbol, int wash, int tint) {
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
            int markTint=colors.dark()?ColorUtils.blendARGB(tint,Color.WHITE,.57f):tint;
            int markWash=colors.dark()?ColorUtils.blendARGB(colors.surface,tint,.32f):wash;
            mark.setImageDrawable(new Visuals.Icon(host,symbol,markTint,19));
            mark.setBackground(panel(markWash,Color.TRANSPARENT,12));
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
        add(list,card,7);
    }

    private void paintSelection() {
        for(ReviewVoice.Option voice:rows.keySet()) {
            boolean selected=chosen==voice;
            LinearLayout card=rows.get(voice);
            card.setSelected(selected);
            card.setBackground(pill(selected?palette.soft:palette.glass,selected?palette.accent:palette.edge,17));
            ImageView check=checks.get(voice);
            check.setImageDrawable(new Visuals.Icon(host,"check",palette.onPrimary,13));
            check.setBackground(panel(selected?palette.primary:Color.TRANSPARENT,selected?palette.primary:palette.muted,11));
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
        updates.add(colors-> {
            result.setTextColor(primary?colors.onPrimary:colors.ink);
            result.setBackground(pill(primary?colors.primary:colors.soft,primary?colors.primary:colors.edge,19));
        });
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

    private GradientDrawable gradient(int top,int bottom,int line,int radius) {
        GradientDrawable result=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        result.setCornerRadius(dp(radius));
        if(line!=Color.TRANSPARENT)result.setStroke(Math.max(1,dp(1)),line);
        return result;
    }

    private GradientDrawable panel(int fill,int line,int radius) {return gradient(fill,fill,line,radius);}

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
