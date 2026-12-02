package org.arete.discipline;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Native guide detail content. The host owns navigation and its scroll container. */
final class PhilosopherProfile extends LinearLayout {
    static final class Palette {
        final boolean night;
        final int text, muted, accent;

        Palette(boolean night,int text,int muted,int accent) {
            this.night=night;
            this.text=text;
            this.muted=muted;
            this.accent=accent;
        }
    }

    private static final Typeface EDITORIAL=Typeface.create("serif",Typeface.NORMAL);
    private static final Typeface CONTROL=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final Typeface BODY=Typeface.create("sans-serif",Typeface.NORMAL);
    private final Palette palette;

    PhilosopherProfile(Context context,JSONObject guide,JSONObject dailyReading,boolean selected,
            Palette palette,Runnable chooseGuide,Runnable openReading,Runnable writeReflection,
            Runnable openStudio) {
        super(context);
        this.palette=palette;
        setOrientation(VERTICAL);
        setClipChildren(false);

        add(hero(guide),0);
        if(selected) {
            TextView current=text("Current guide",13,palette.accent,CONTROL);
            current.setPadding(dp(14),dp(6),dp(14),dp(6));
            current.setBackground(Visuals.shape(context,18,palette.night?0xff253638:0xffdceae3));
            LinearLayout.LayoutParams tag=new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,LayoutParams.WRAP_CONTENT);
            tag.topMargin=dp(10);
            addView(current,tag);
        } else if(chooseGuide!=null) {
            add(action("Choose as my guide","check",true,chooseGuide),10);
        }
        if(openStudio!=null)add(action("View the sculpture","academy",false,openStudio),6);

        String biography=guide.optString("bio").trim();
        String teachings=guide.optString("teachings").trim();
        String focus=guide.optString("focus").trim();
        if(!biography.isEmpty()||!teachings.isEmpty()||!focus.isEmpty()) {
            LinearLayout about=panel();
            if(!biography.isEmpty()) {
                add(about,heading("About"),0);
                add(about,paragraph(biography),7);
            }
            if(!teachings.isEmpty()) {
                add(about,heading("Ideas"),biography.isEmpty()?0:16);
                add(about,paragraph(teachings),7);
            } else if(!focus.isEmpty()) {
                add(about,text(focus,14,palette.accent,CONTROL),biography.isEmpty()?0:11);
            }
            add(about,12);
        }

        if(dailyReading!=null)addPractice(dailyReading,writeReflection);
        String book=guide.optString("book").trim();
        if(!book.isEmpty()) {
            LinearLayout reading=panel();
            add(reading,heading("Reading"),0);
            add(reading,text(book,23,palette.text,EDITORIAL),7);
            String sourceLabel=guide.optString("sourceLabel").trim();
            if(!sourceLabel.isEmpty())add(reading,text(sourceLabel,13,palette.muted,BODY),5);
            if(openReading!=null)add(reading,action("Open source text","book",false,openReading),10);
            add(reading,10);
        }
    }

    private FrameLayout hero(JSONObject guide) {
        Context context=getContext();
        FrameLayout frame=new FrameLayout(context);
        frame.setBackground(Visuals.shape(context,30,0xff202d30));
        frame.setClipToOutline(true);
        float fontScale=getResources().getConfiguration().fontScale;
        frame.setMinimumHeight(dp(fontScale>1.3f?302:266));
        boolean marcus="marcus".equals(guide.optString("id"));
        frame.addView(new PortraitArtwork(context,marcus),
                new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT));

        LinearLayout words=new LinearLayout(context);
        words.setOrientation(VERTICAL);
        words.setPadding(dp(20),dp(14),dp(20),dp(19));
        String name=guide.optString("name","Philosopher");
        TextView title=text(name,37,0xfffbfbf4,EDITORIAL);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        add(words,title,0);

        String school=guide.optString("school").trim();
        String era=guide.optString("era").trim();
        String subtitle=school.isEmpty()?era:era.isEmpty()?school:school+" · "+era;
        if(!subtitle.isEmpty())add(words,text(subtitle,14,0xffe1eadf,CONTROL),6);
        frame.addView(words,new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT,Gravity.BOTTOM));
        return frame;
    }

    private void addPractice(JSONObject reflection,Runnable writeReflection) {
        String quote=reflection.optString("quote").trim();
        String passage=quote.isEmpty()?reflection.optString("text"):"“"+quote+"”";
        String reference=reflection.optString("ref").trim();
        String exercise=reflection.optString("practice").trim();
        if(passage.isEmpty()&&exercise.isEmpty())return;

        LinearLayout practice=panel();
        if(!passage.isEmpty()) {
            add(practice,heading(quote.isEmpty()?"Reflection for today":"From the writings"),0);
            add(practice,text(passage,25,palette.text,EDITORIAL),8);
            if(!reference.isEmpty())add(practice,text(reference,13,palette.muted,BODY),9);
        }
        if(!exercise.isEmpty()) {
            add(practice,heading("Put it into practice"),passage.isEmpty()?0:17);
            add(practice,paragraph(exercise),7);
            if(writeReflection!=null)
                add(practice,action("Write a reflection","journal",false,writeReflection),10);
        }
        add(practice,10);
    }

    private LinearLayout panel() {
        LinearLayout panel=new LinearLayout(getContext());
        panel.setOrientation(VERTICAL);
        panel.setPadding(dp(17),dp(17),dp(17),dp(16));
        GradientDrawable surface=palette.night
                ?Visuals.shape(getContext(),24,0xe91c2b30,0xe8233037)
                :Visuals.shape(getContext(),24,0xeef9fcf8,0xe2e5efeb);
        surface.setStroke(dp(1),palette.night?0x337db7aa:0xcaffffff);
        panel.setBackground(surface);
        return panel;
    }

    private Button action(String label,String icon,boolean important,Runnable callback) {
        Context context=getContext();
        Button button=new Button(context,null,android.R.attr.borderlessButtonStyle);
        int foreground=important?(palette.night?0xff1b3331:0xfff5fcf8):palette.text;
        int fill=important?(palette.night?0xffc7dfd3:0xff315b52):
                (palette.night?0xff24373b:0xffe7f0ea);
        GradientDrawable surface=Visuals.shape(context,20,fill);
        surface.setStroke(dp(1),palette.night?0x336f9f91:0x6079958b);
        button.setBackgroundTintList(null);
        button.setBackground(new RippleDrawable(
                ColorStateList.valueOf(0x2477a199),surface,Visuals.shape(context,20,0xffffffff)));
        button.setStateListAnimator(null);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextColor(foreground);
        button.setTextSize(15);
        button.setTypeface(CONTROL);
        button.setMinHeight(dp(49));
        button.setPadding(dp(15),dp(10),dp(15),dp(10));
        button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        button.setCompoundDrawablePadding(dp(8));
        button.setCompoundDrawablesRelativeWithIntrinsicBounds(
                null,null,new Visuals.Icon(context,icon,foreground,18),null);
        button.setOnClickListener(view->callback.run());
        return button;
    }

    private TextView heading(String label) {
        TextView view=text(label,15,palette.accent,CONTROL);
        if(Build.VERSION.SDK_INT>=28)view.setAccessibilityHeading(true);
        return view;
    }

    private TextView paragraph(String value) {
        TextView view=text(value,15,palette.text,BODY);
        view.setLineSpacing(dp(3),1);
        return view;
    }

    private TextView text(String value,int size,int color,Typeface typeface) {
        TextView view=new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(typeface);
        return view;
    }

    private void add(View child,int margin) {
        add(this,child,margin);
    }

    private void add(LinearLayout parent,View child,int margin) {
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);
        layout.topMargin=dp(margin);
        parent.addView(child,layout);
    }

    private int dp(float amount) {
        return Visuals.dp(getContext(),amount);
    }

    private static final class PortraitArtwork extends View {
        private final Bitmap portrait;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint photoPaint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final RectF photoBounds=new RectF();
        private Shader wall, halo, scrim;

        PortraitArtwork(Context context,boolean marcus) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            portrait=marcus?BitmapFactory.decodeResource(getResources(),R.drawable.marcus_profile):null;
            ColorMatrix bronze=new ColorMatrix();
            bronze.setSaturation(.40f);
            photoPaint.setColorFilter(new ColorMatrixColorFilter(bronze));
        }

        @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight) {
            super.onSizeChanged(width,height,oldWidth,oldHeight);
            if(width<=0||height<=0)return;
            wall=new LinearGradient(0,0,width,height,0xff2a383a,0xff122125,Shader.TileMode.CLAMP);
            halo=new RadialGradient(width*.79f,height*.15f,width*.68f,
                    new int[]{0xb885a59c,0x58567076,0x00295e52},null,Shader.TileMode.CLAMP);
            scrim=new LinearGradient(0,0,0,height,
                    new int[]{0x050f1c1b,0x100f1c1b,0x8c0f1c1b,0xf6111d20},
                    new float[]{0,.37f,.66f,1},Shader.TileMode.CLAMP);
            if(portrait!=null) {
                float scale=Math.max((float)width/portrait.getWidth(),(float)height/portrait.getHeight());
                float scaledWidth=portrait.getWidth()*scale;
                float scaledHeight=portrait.getHeight()*scale;
                float left=(width-scaledWidth)/2f;
                float top=(height-scaledHeight)*.22f;
                photoBounds.set(left,top,left+scaledWidth,top+scaledHeight);
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float width=getWidth(),height=getHeight();
            if(width<=0||height<=0)return;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xffffffff);
            paint.setShader(wall);
            canvas.drawRect(0,0,width,height,paint);
            if(portrait==null) {
                paint.setShader(halo);
                canvas.drawRect(0,0,width,height,paint);
                paint.setShader(null);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(getResources().getDisplayMetrics().density);
                paint.setColor(0x45d8e5d9);
                float center=width*.74f;
                float radius=Math.min(width,height)*.38f;
                for(int i=0;i<3;i++) {
                    float offset=i*radius*.22f;
                    canvas.drawRoundRect(center-radius-offset,-height*.22f-offset,
                            center+radius+offset,height*.72f+offset,
                            radius+offset,radius+offset,paint);
                }
                paint.setStyle(Paint.Style.FILL);
            } else {
                canvas.drawBitmap(portrait,null,photoBounds,photoPaint);
            }
            paint.setColor(0xffffffff);
            paint.setShader(scrim);
            canvas.drawRect(0,0,width,height,paint);
            paint.setShader(null);
        }
    }
}
