package org.arete.discipline;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import org.arete.discipline.MistWidgets.Kind;

/** Launcher reconfiguration and in-app fallback. The preview uses sample data only. */
public final class WidgetSettingsActivity extends Activity {
    private static final int FILL=-1, WRAP=-2;
    private static final String[] TONES={"Original","Stone","Sage","Rose","Ocean"};
    private final List<Runnable> sync = new ArrayList<>();
    private int id, ink, soft, surface, canvas, action, onAction, divider, control;
    private Kind kind;
    private FrameLayout preview;
    private TextView opacity, save;
    private SeekBar level;
    private boolean busy, updating;
    Bundle options;

    private Kind provider() {
        if(id<=0)return null;
        AppWidgetProviderInfo info=AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if(info!=null) for(Kind k:Kind.values())
            if(new ComponentName(this,k.type).equals(info.provider))return k;
        return null;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
        kind=provider();
        if(kind==null){finish();return;}
        options=state==null?null:state.getBundle("pending");
        if(options==null)options=WidgetLook.read(MistWidgets.prefs(this,id));
        // The editor follows the app, even when a widget has its own light/dark override.
        int mode=getSharedPreferences("arete_appearance",MODE_PRIVATE).getInt("mode",0);
        boolean night=mode==2 || (mode==0 && DayTheme.current().dark);
        canvas=night?0xff101018:0xfff2f2f8;
        ink=night?0xfffaf9ff:0xff202033;
        soft=night?0xffb8b6cb:0xff656378;
        surface=night?0xff1d1d29:0xffffffff;
        divider=night?0xff383747:0xffe8e7ef;
        control=night?0xff2b2a3a:0xffefeff7;
        action=night?0xffd4c6ff:0xff51428a;
        onAction=night?0xff251e3c:0xffffffff;
        Window w=getWindow();
        WindowCompat.setDecorFitsSystemWindows(w,false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        WindowCompat.getInsetsController(w,w.getDecorView()).setAppearanceLightStatusBars(!night);
        WindowCompat.getInsetsController(w,w.getDecorView()).setAppearanceLightNavigationBars(!night);
        LinearLayout root=column();
        root.setBackgroundColor(canvas);
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)->{
            Insets safe=insets.getInsets(WindowInsetsCompat.Type.systemBars()|WindowInsetsCompat.Type.displayCutout());
            int side=Math.max(dp(17),(getResources().getDisplayMetrics().widthPixels-dp(550))/2);
            view.setPadding(safe.left+side,safe.top+dp(8),safe.right+side,safe.bottom+dp(10));
            return insets;
        });
        LinearLayout header=line();
        TextView title=label("Widget settings",25,ink,true);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        header.addView(title,weight());
        TextView reset=button("Reset",false,()->{
            options=WidgetLook.read(getSharedPreferences("widget_defaults_empty",MODE_PRIVATE));
            refresh();
        });
        reset.setTextSize(14);
        reset.setMinimumHeight(dp(44));
        header.addView(reset,new LinearLayout.LayoutParams(WRAP,WRAP));
        root.addView(header);
        ScrollView scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        root.addView(scroll,new LinearLayout.LayoutParams(FILL,0,1));
        LinearLayout body=column();
        body.setPadding(0,dp(12),0,dp(12));
        scroll.addView(body);
        preview=new FrameLayout(this);
        preview.setClipToOutline(true);
        preview.setBackground(rounded(0xff555174,27));
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        int space=Math.min(256,Math.max(146,kind.height+38));
        body.addView(preview,new LinearLayout.LayoutParams(FILL,dp(space)));
        preview.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol || b-t!=ob-ot)renderSample();
        });
        TextView name=label(getString(kind.name)+"  ·  Preview",13,soft,false);
        name.setGravity(Gravity.CENTER);
        add(body,name,7);

        LinearLayout panel=card(body);
        toggle(panel,"Background",WidgetLook.PANEL);
        rule(panel);
        LinearLayout fade=line();
        fade.addView(label("Opacity",17,ink,true),weight());
        opacity=label("",15,action,true);
        fade.addView(opacity);
        add(panel,fade,14);
        level=new SeekBar(this);
        level.setContentDescription("Background opacity");
        level.setMax(100);
        level.setProgressTintList(ColorStateList.valueOf(action));
        level.setThumbTintList(ColorStateList.valueOf(action));
        level.setProgressBackgroundTintList(ColorStateList.valueOf(divider));
        level.setMinimumHeight(dp(44));
        TextView hint=label("",13,soft,false);
        level.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int v,boolean user) {
                if(!user||updating)return;
                options.putInt(WidgetLook.ALPHA,v);
                opacity.setText(getString(R.string.mist_opacity,v));
                ImageView image=preview.findViewById(kind==Kind.REVIEW?R.id.mist_sky:R.id.mist_surface);
                if(image!=null)image.setImageAlpha(Math.round(v*2.55f));
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){refresh();}
        });
        add(panel,level,2);
        rule(panel);
        add(panel,label("Colors",17,ink,true),12);
        choose(panel,WidgetLook.MODE,new String[]{"Aretē","Phone","Light","Dark"},new Object[]{0,1,2,3});
        LinearLayout tint=line();
        for(int i=0;i<TONES.length;i++) {
            final int index=i;
            FrameLayout swatch=new FrameLayout(this);
            swatch.setContentDescription(TONES[i]+" tint");
            swatch.setBackground(ripple(0x00000000,24));
            swatch.setOnClickListener(v->{options.putInt(WidgetLook.TINT,index);refresh();});
            TextView sample=label("",18,ink,true);
            sample.setGravity(Gravity.CENTER);
            swatch.addView(sample,new FrameLayout.LayoutParams(dp(36),dp(36),Gravity.CENTER));
            LinearLayout.LayoutParams size=weight();size.height=dp(51);
            tint.addView(swatch,size);
            sync.add(()->{
                boolean selected=options.getInt(WidgetLook.TINT)==index;
                boolean dark=WidgetLook.dark(this,id,ZonedDateTime.now());
                int[] palette=WidgetLook.COLORS[index];
                GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{palette[dark?2:0],palette[dark?3:1]});
                g.setShape(GradientDrawable.OVAL);
                g.setStroke(dp(selected?2:1),selected?action:divider);
                sample.setBackground(g);sample.setText(selected?"✓":"");
                sample.setTextColor(dark?Color.WHITE:0xff272534);
                swatch.setSelected(selected);
            });
        }
        add(panel,tint,7);
        add(panel,hint,0);
        sync.add(()->{
            boolean on=options.getBoolean(WidgetLook.PANEL);
            level.setEnabled(on);
            level.setProgress(options.getInt(WidgetLook.ALPHA));
            opacity.setText(on?getString(R.string.mist_opacity,level.getProgress()):"Off");
            hint.setText(!on || level.getProgress()<=30 ?
                "Choose Dark for white text on dark wallpaper, or Light for dark text." :
                TONES[options.getInt(WidgetLook.TINT)]+"  ·  "+new String[]{"Follows Aretē","Matches your phone","Light","Dark"}[options.getInt(WidgetLook.MODE)]);
            tint.setVisibility(on?View.VISIBLE:View.GONE);
        });

        switch(kind) {
            case GLANCE -> {
                LinearLayout extra=card(body);
                add(extra,label("Calendars to show",17,ink,true),6);
                choose(extra,"calendars",new String[]{"All","Aretē","Linked"},new Object[]{"all","local","linked"});
                add(extra,label("Linked shows the calendars selected in Aretē.",13,soft,false),7);
                rule(extra);
                add(extra,label("Look ahead",17,ink,true),12);
                choose(extra,"range",new String[]{"7 days","14 days","30 days"},new Object[]{7,14,30});
            }
            case WEEK -> {
                LinearLayout extra=card(body);
                add(extra,label("Dates around today",17,ink,true),6);
                choose(extra,"days",new String[]{"5 days","7 days"},new Object[]{5,7});
            }
            case HABIT -> toggle(card(body),"Show weekly history","history");
            case TASKS -> toggle(card(body),"Show task details","details");
            case AURA -> toggle(card(body),"Show subtitle","details");
            case REVIEW,BRIEF -> toggle(card(body),"Show task summary","details");
            default -> {}
        }
        LinearLayout bottom=line();
        TextView cancel=button("Cancel",false,this::finish);
        save=button("Save",true,this::save);
        bottom.addView(cancel,weight());
        bottom.addView(new Space(this),new LinearLayout.LayoutParams(dp(10),1));
        bottom.addView(save,weight());
        bottom.setPadding(0,dp(9),0,0);
        root.addView(bottom);
        setContentView(root);
        ViewCompat.requestApplyInsets(root);
        refresh();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBundle("pending",options);
    }
    private void save() {
        if(busy)return;
        if(provider()!=kind){finish();return;}
        busy=true;save.setEnabled(false);
        WidgetLook.save(MistWidgets.prefs(this,id),options,kind);
        android.content.Context app=getApplicationContext();
        LauncherWidgets.READER.execute(()->{
            MistWidgets.renderIds(app,AppWidgetManager.getInstance(app),kind,new int[]{id},ZonedDateTime.now());
            runOnUiThread(()->{
                if(isDestroyed() || isFinishing())return;
                setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id));
                finish();
            });
        });
    }
    private void refresh() {
        updating=true;
        for(Runnable r:sync)r.run();
        updating=false;
        renderSample();
    }
    private void renderSample() {
        if(preview.getWidth()==0||preview.getHeight()==0)return;
        boolean dark=WidgetLook.dark(this,id,ZonedDateTime.now());
        preview.removeAllViews();
        preview.addView(new Horizon(dark),new FrameLayout.LayoutParams(FILL,FILL));
        // Give every copy its own unsaved preview. Show a larger tile if it can display more data.
        int w=kind.width, h=kind.height;
        if(kind==Kind.BRIEF){w=245;h=142;}
        if(kind==Kind.REVIEW)h=113;
        View sample=MistWidgets.render(this,id,kind,ZonedDateTime.now(),dark,w,h,true).apply(this,preview);
        float fit=Math.min(1f,Math.min((preview.getWidth()-dp(32))/(float)dp(w),
            (preview.getHeight()-dp(32))/(float)dp(h)));
        sample.setScaleX(fit);sample.setScaleY(fit);
        preview.addView(sample,new FrameLayout.LayoutParams(dp(w),dp(h),Gravity.CENTER));
        View mask=new View(this);
        mask.setClickable(true);
        preview.addView(mask,new FrameLayout.LayoutParams(FILL,FILL));
    }
    private final class Horizon extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean dark;
        Horizon(boolean dark){super(WidgetSettingsActivity.this);this.dark=dark;}
        private Shader sky, glow;
        private final Path[] ridges={new Path(),new Path(),new Path()};
        @Override protected void onSizeChanged(int w,int h,int oldWidth,int oldHeight){
            if(w<1||h<1)return;
            sky=new LinearGradient(0,0,w,h,dark?
                new int[]{0xff13182e,0xff453667,0xff124557}:new int[]{0xffb4d6eb,0xffd9c7eb,0xffffe2cc},null,Shader.TileMode.CLAMP);
            glow=new RadialGradient(w*.76f,h*.14f,w*.55f,
                dark?0x997b92eb:0xdafff3d8,0x00ffe2b0,Shader.TileMode.CLAMP);
            for(int i=0;i<ridges.length;i++){
                Path ridge=ridges[i];
                ridge.rewind();
                ridge.moveTo(0,h*(.62f+i*.12f));
                ridge.cubicTo(w*.27f,h*(.24f+i*.17f),w*.61f,h*(1.31f-i*.04f),w,h*(.37f+i*.16f));
                ridge.lineTo(w,h);ridge.lineTo(0,h);ridge.close();
            }
        }
        @Override protected void onDraw(Canvas c){
            paint.setAlpha(255);
            paint.setShader(sky);
            c.drawPaint(paint);
            paint.setShader(glow);
            c.drawPaint(paint);
            paint.setShader(null);
            paint.setColor(dark?0x4c080f2f:0x335c6eae);
            for(Path ridge:ridges)c.drawPath(ridge,paint);
        }
    }
    private void toggle(LinearLayout box,String title,String key) {
        LinearLayout row=line();
        row.setMinimumHeight(dp(48));
        row.addView(label(title,17,ink,true),weight());
        Switch sw=new Switch(this);
        sw.setContentDescription(title);
        sw.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{action,0xff9898a8}));
        sw.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{action,0xff9898a8}));
        row.addView(sw);
        row.setOnClickListener(v->sw.toggle());
        sw.setOnCheckedChangeListener((button,value)->{
            if(!updating){options.putBoolean(key,value);refresh();}
        });
        sync.add(()->sw.setChecked(options.getBoolean(key,true)));
        add(box,row,0);
    }
    private void choose(LinearLayout box,String key,String[] labels,Object[] values) {
        LinearLayout row=line();
        row.setPadding(dp(3),dp(3),dp(3),dp(3));
        row.setBackground(rounded(control,17));
        for(int i=0;i<values.length;i++){
            Object value=values[i];
            TextView option=label(labels[i],14,ink,true);
            option.setGravity(Gravity.CENTER);
            option.setMinimumHeight(dp(43));
            option.setPadding(dp(2),dp(4),dp(2),dp(4));
            option.setOnClickListener(v->{
                if(value instanceof Integer n)options.putInt(key,n);else options.putString(key,(String)value);
                refresh();
            });
            row.addView(option,weight());
            sync.add(()->{
                boolean chosen=value.equals(options.get(key));
                option.setSelected(chosen);
                option.setBackground(ripple(chosen?action:Color.TRANSPARENT,15));
                option.setTextColor(chosen?onAction:soft);
            });
        }
        add(box,row,9);
    }
    private TextView button(String text,boolean primary,Runnable callback) {
        TextView v=label(text,16,primary?onAction:ink,true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(16),dp(7),dp(16),dp(7));
        v.setMinimumHeight(dp(52));
        v.setBackground(ripple(primary?action:surface,27));
        v.setOnClickListener(ignored->callback.run());
        return v;
    }
    private void rule(LinearLayout p) {
        View v=new View(this);v.setBackgroundColor(divider);
        p.addView(v,new LinearLayout.LayoutParams(FILL,1));
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout line(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);l.setBaselineAligned(false);return l;}
    private LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,WRAP,1);}
    private void add(LinearLayout parent,View view,int gap){
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(FILL,WRAP);params.topMargin=dp(gap);
        parent.addView(view,params);
    }
    private LinearLayout card(LinearLayout p){
        LinearLayout box=column();box.setBackground(rounded(surface,24));box.setPadding(dp(17),dp(9),dp(17),dp(14));
        add(p,box,15);return box;
    }
    private GradientDrawable rounded(int color,int radius){
        GradientDrawable shape=new GradientDrawable();shape.setCornerRadius(dp(radius));shape.setColor(color);return shape;
    }
    private RippleDrawable ripple(int color,int radius){
        return new RippleDrawable(ColorStateList.valueOf(0x30695cb0),rounded(color,radius),rounded(Color.WHITE,radius));
    }
    private TextView label(String label,int size,int color,boolean medium){
        TextView v=new TextView(this);v.setText(label);v.setTextSize(size);v.setTextColor(color);
        if(medium)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        v.setLetterSpacing(-.018f);v.setIncludeFontPadding(false);return v;
    }
}
