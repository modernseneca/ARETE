package org.arete.discipline;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** Full-screen spoken review for the phone's current part of the day. */
public final class EveningReviewActivity extends Activity {
    private static final int MATCH=-1, WRAP=-2;
    private static final String VOICE_SETTING="reviewVoice";
    private static final String HOSTED_VOICE_SETTING="reviewHostedVoice";
    private static final String PREVIOUS_VOICE_SETTING="cloudVoice";
    private static final String AUTO_STARTED="reviewOpened";
    private static final int DATA_WAIT_MS=1100;
    private static final DateTimeFormatter DISPLAY_DATE=DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);

    private CalendarStore store;
    private DailyReviewData day;
    private EveningReview review;
    private AuraCall call;
    private boolean calling;
    private LifeConnections connections;
    private SharedPreferences settings;
    private ReviewPalette palette;
    private FrameLayout root;
    private LifeArtwork.Background backdrop;
    private EveningOrbView orb;
    private TextView title, dateLabel, playbackStatus;
    private ImageButton close, callOptions;
    private boolean needsVoiceData;
    private Button voiceOptions, carry, read, install;
    private Dialog carrySheet, overlay;
    private Runnable styleCarry, styleOverlay;
    private ReviewVoiceSheet voices;
    private ReviewVoice.Option playingVoice;
    private HealthTilesData.Snapshot previousHealth;
    private boolean openedAutomatically, pendingStart, waitingForHealth, motion;
    private final Runnable startPlayback=()-> {
        if(!pendingStart||isFinishing())return;
        pendingStart=false;
        listen(defaultVoice());
    };
    private final BroadcastReceiver clockChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            ZonedDateTime now=ZonedDateTime.now();
            updateAppearance(now);
            boolean newDate=!day.date.equals(now.toLocalDate());
            if(newDate || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()))connections.foreground(now.toLocalDate());
            if(!review.active() && (newDate || day.period!=DailyReviewData.Period.at(now)))loadReview();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        calling=getIntent().getBooleanExtra("arete.call",false);
        store=new CalendarStore(this);
        connections=new LifeConnections(this,this::startWhenReady);
        settings=getSharedPreferences("arete_review_voice",MODE_PRIVATE);
        review=new EveningReview(this,this::updatePlayback);
        openedAutomatically=state!=null&&state.getBoolean(AUTO_STARTED);
        palette=ReviewPalette.current(this,ZonedDateTime.now());
        Store tracking=new Store(this);
        motion=android.animation.ValueAnimator.areAnimatorsEnabled()
            &&!tracking.data.optBoolean("reducedMotion")&&!tracking.data.optBoolean("batterySaver");
        Window window=getWindow();
        WindowCompat.setDecorFitsSystemWindows(window,false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(true);
        }
        root=new FrameLayout(this);
        backdrop=new LifeArtwork.Background(this,palette.dark());
        root.addView(backdrop,new FrameLayout.LayoutParams(MATCH,MATCH));
        ScrollView safe=new ScrollView(this);
        safe.setFillViewport(true);
        safe.setClipToPadding(true);
        safe.setVerticalScrollBarEnabled(false);
        root.addView(safe,new FrameLayout.LayoutParams(MATCH,MATCH));
        LinearLayout layout=column();
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        layout.setPadding(dp(22),dp(14),dp(22),dp(25));
        safe.addView(layout,new ScrollView.LayoutParams(MATCH,WRAP));
        ViewCompat.setOnApplyWindowInsetsListener(safe,(view,insets)-> {
            androidx.core.graphics.Insets bars=insets.getInsets(WindowInsetsCompat.Type.systemBars()
                |WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });

        layout.addView(header(),new LinearLayout.LayoutParams(MATCH,WRAP));
        layout.addView(player(),new LinearLayout.LayoutParams(MATCH,WRAP,1));

        carry=action("Carry forward",true,this::showCarry);
        carry.setContentDescription("Carry forward");
        layout.addView(carry,new LinearLayout.LayoutParams(WRAP,WRAP));
        if(call!=null)call.addControls(layout);
        setContentView(root);
        applyAppearance(false);
        ViewCompat.requestApplyInsets(safe);
    }

    private void updateAppearance(ZonedDateTime now) {
        ReviewPalette updated=ReviewPalette.current(this,now);
        if(updated==palette)return;
        palette=updated;
        applyAppearance(motion);
    }

    private void applyAppearance(boolean animate) {
        Window window=getWindow();
        var bars=WindowCompat.getInsetsController(window,window.getDecorView());
        bars.setAppearanceLightStatusBars(!palette.dark());
        bars.setAppearanceLightNavigationBars(!palette.dark());
        root.setBackgroundColor(palette.background);
        backdrop.setNight(palette.dark(),animate);
        orb.setPalette(palette);
        title.setTextColor(palette.ink);
        dateLabel.setTextColor(palette.muted);
        playbackStatus.setTextColor(palette.muted);
        close.setImageDrawable(new Visuals.Icon(this,"close",palette.ink,21));
        close.setBackground(pill(palette.glass,palette.edge));
        if(calling) {
            callOptions.setImageDrawable(new Visuals.Icon(this,"settings",palette.ink,21));
            callOptions.setBackground(pill(palette.glass,palette.edge));
            read.setTextColor(palette.accent);
            read.setBackground(pill(Color.TRANSPARENT,Color.TRANSPARENT));
        } else for(Button button:new Button[]{voiceOptions,read,install})styleAction(button,false);
        styleAction(carry,true);
        if(call!=null)call.apply(palette);
        if(voices!=null)voices.setPalette(palette);
        if(styleCarry!=null)styleCarry.run();
        if(styleOverlay!=null)styleOverlay.run();
    }

    @Override protected void onStart() {
        super.onStart();
        previousHealth=connections.health();
        waitingForHealth=connections.healthAvailable()&&HealthTilesData.missingPermissions(this).length<3;
        connections.foreground(ZonedDateTime.now().toLocalDate());
        loadReview();
        IntentFilter clock=new IntentFilter(Intent.ACTION_TIME_TICK);
        clock.addAction(Intent.ACTION_TIME_CHANGED);
        clock.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(clockChanges,clock,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(clockChanges,clock);
    }

    @Override protected void onResume() {
        super.onResume();
        updateAppearance(ZonedDateTime.now());
        if(call!=null)call.foreground();
        if(openedAutomatically)return;
        openedAutomatically=true;
        if(call==null||call.start())prepareReview();
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(call!=null&&request==AuraCall.PERMISSION)call.permissionResult();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if(focused&&call!=null)call.windowReady();
    }

    void prepareReview() {
        if(isFinishing()||isDestroyed())return;
        pendingStart=true;
        updatePlayback(EveningReview.Playback.PREPARING,"Getting your review ready…");
        orb.postDelayed(startPlayback,DATA_WAIT_MS);
        startWhenReady();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean(AUTO_STARTED,openedAutomatically);
        super.onSaveInstanceState(state);
    }

    private void startWhenReady() {
        if(!pendingStart||!connections.availabilityReady(ZonedDateTime.now().toLocalDate())
            ||waitingForHealth&&connections.health()==previousHealth)return;
        orb.removeCallbacks(startPlayback);
        orb.post(startPlayback);
    }

    private void cancelStartup() {
        pendingStart=false;
        if(orb!=null)orb.removeCallbacks(startPlayback);
    }

    void stopPlayback() {
        if(pendingStart) {
            cancelStartup();
            updatePlayback(EveningReview.Playback.IDLE,"Audio stopped.");
        } else review.stop();
    }

    @Override protected void onPause() {
        if(call!=null)call.background();
        super.onPause();
    }

    @Override protected void onStop() {
        cancelStartup();
        unregisterReceiver(clockChanges);
        connections.background();
        if(review!=null)review.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
        if(call!=null)call.close();
        if(voices!=null)voices.close();
        if(overlay!=null)overlay.dismiss();
        if(carrySheet!=null)carrySheet.dismiss();
        if(review!=null)review.close();
        connections.close();
        super.onDestroy();
    }

    private FrameLayout header() {
        FrameLayout header=new FrameLayout(this);
        LinearLayout words=column();
        words.setPadding(dp(48),dp(12),dp(48),0);
        title=label("",calling?22:27,palette.ink,true);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        words.addView(title,new LinearLayout.LayoutParams(MATCH,WRAP));
        dateLabel=label("",13,palette.muted,false);
        add(words,dateLabel,5);
        header.addView(words,new FrameLayout.LayoutParams(MATCH,WRAP));

        close=new ImageButton(this);
        close.setPadding(dp(10),dp(10),dp(10),dp(10));
        close.setOnClickListener(view->finish());
        header.addView(close,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.START));
        if(calling) {
            callOptions=new ImageButton(this);
            callOptions.setContentDescription("Call options");
            callOptions.setTooltipText("Call options");
            callOptions.setOnClickListener(view->showCallOptions());
            header.addView(callOptions,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END));
        }
        return header;
    }

    private LinearLayout player() {
        LinearLayout panel=column();
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(0,dp(12),0,dp(20));
        panel.setClipChildren(false);
        orb=new EveningOrbView(this,motion);
        orb.setCallMode(calling);
        int size=Math.min(340,Math.max(158,getResources().getConfiguration().screenWidthDp-44));
        int height=getResources().getConfiguration().screenHeightDp;
        size=Math.min(size,Math.max(156,height-447));
        if(calling)size=Math.min(size,getResources().getConfiguration().screenHeightDp<700?178:236);
        LinearLayout.LayoutParams sphereBounds=new LinearLayout.LayoutParams(dp(size),dp(size));
        sphereBounds.gravity=Gravity.CENTER_HORIZONTAL;
        panel.addView(orb,sphereBounds);
        orb.setFocusable(true);
        orb.setOnClickListener(view-> {
            if(pendingStart||review.active())stopPlayback();
            else listen(defaultVoice());
        });

        playbackStatus=label("",16,palette.muted,false);
        playbackStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(panel,playbackStatus,0);
        if(calling)call=new AuraCall(this,store,connections,review,orb,playbackStatus,panel);
        read=action("Read review",false,this::showTranscript);
        if(calling) {
            // Only show the transcript shortcut when audio isn't available.
            panel.addView(read,new LinearLayout.LayoutParams(WRAP,WRAP));
        } else {
            voiceOptions=action("Voice options",false,this::chooseVoice);
            install=action("Install voice data",false,this::installVoice);
            for(Button button:new Button[]{voiceOptions,read,install}) {
                LinearLayout.LayoutParams sizeOfButton=new LinearLayout.LayoutParams(WRAP,WRAP);
                sizeOfButton.gravity=Gravity.CENTER_HORIZONTAL;
                sizeOfButton.topMargin=dp(7);
                panel.addView(button,sizeOfButton);
            }
        }
        return panel;
    }

    private void showCallOptions() {
        if(call==null || overlay!=null)return;
        boolean speaking=review.active();
        call.interrupt();
        if(speaking)playbackStatus.setText("Paused · Tap the ring to continue");
        Dialog dialog=new Dialog(this);
        overlay=dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(d->{
            if(overlay==dialog){overlay=null;styleOverlay=null;}
        });
        LinearLayout body=column();
        body.setPadding(dp(18),dp(22),dp(18),dp(16));
        TextView heading=label("Call options",20,palette.ink,true);
        add(body,heading,0);
        Button voice=callOption(dialog,"Voice options · "+defaultVoice().label,this::chooseVoice);
        add(body,voice,18);
        if(call.supportsHandsFree()) {
            Button mode=callOption(dialog,call.handsFree()?"Hands-free on":"Hands-free off",call::toggleHandsFree);
            mode.setSelected(call.handsFree());
            add(body,mode,7);
        }
        add(body,callOption(dialog,"Read review",this::showTranscript),7);
        if(needsVoiceData)add(body,callOption(dialog,"Install voice data",this::installVoice),7);
        Button done=action("Done",true,dialog::dismiss);
        add(body,done,14);
        styleOverlay=()->{
            MistDialog mist=MistDialog.of(palette.dark());
            body.setBackground(rounded(mist.surface,Color.TRANSPARENT,26));
            heading.setTextColor(mist.ink);
            for(int i=1;i<body.getChildCount();i++) {
                Button item=(Button)body.getChildAt(i);
                mist.style(item,item==done);
            }
        };
        styleOverlay.run();
        showDialog(dialog,body,356);
    }

    private Button callOption(Dialog dialog,String text,Runnable action) {
        return action(text,false,()->{
            // Dialog dismissal can arrive after the next overlay is already on screen.
            overlay=null;
            styleOverlay=null;
            dialog.dismiss();
            action.run();
        });
    }

    private void loadReview() {
        refreshSnapshot();
        updatePlayback(EveningReview.Playback.IDLE,"Tap the ring to listen");
    }

    private void refreshSnapshot() {
        ZonedDateTime now=ZonedDateTime.now();
        day=new DailyReviewData(this,store,now,connections.availabilityReady(now.toLocalDate())
            ?connections.events():Collections.emptyList(),connections.health());
        title.setText(calling?"Aura":day.period.title);
        close.setContentDescription(calling?"Close Aura call":"Close "+day.period.title.toLowerCase(java.util.Locale.ROOT));
        dateLabel.setText(calling?switch(day.period) {
            case MORNING -> "Morning clarity";
            case AFTERNOON -> "Afternoon momentum";
            case EVENING -> "Evening closure";
        }:DISPLAY_DATE.format(day.date));
        carry.setText("Carry forward · "+day.unfinished.size());
        carry.setVisibility(day.period==DailyReviewData.Period.EVENING&&!day.unfinished.isEmpty()
            ?View.VISIBLE:calling?View.GONE:View.INVISIBLE);
    }

    void replay() { listen(defaultVoice()); }
    void resumeBriefing() { listen(defaultVoice(),true); }

    void reply(String text) {
        playingVoice=defaultVoice();
        review.reply(text,playingVoice);
    }

    private void listen(ReviewVoice.Option voice) {
        listen(voice,false);
    }

    private void listen(ReviewVoice.Option voice,boolean resume) {
        playingVoice=voice;
        refreshSnapshot();
        boolean hosted=hostedVoiceAllowed(voice);
        String script=call==null?day.summary():call.briefing(day);
        review.listen(day,voice,hosted,script,resume);
    }

    private ReviewVoice.Option defaultVoice() {
        return preferredVoice(this);
    }

    static ReviewVoice.Option preferredVoice(Context owner) {
        SharedPreferences settings=owner.getSharedPreferences("arete_review_voice",MODE_PRIVATE);
        if(settings.contains(VOICE_SETTING))return ReviewVoice.Option.fromId(settings.getString(VOICE_SETTING,""));
        return settings.getBoolean(PREVIOUS_VOICE_SETTING,false)?ReviewVoice.Option.HELIOS:ReviewVoice.Option.PHONE;
    }

    private boolean hostedVoiceAllowed(ReviewVoice.Option voice) {
        if(!voice.isCloud()||!ReviewVoice.available(this))return false;
        boolean priorConsent=settings.contains(VOICE_SETTING)||settings.getBoolean(PREVIOUS_VOICE_SETTING,false);
        return settings.getBoolean(HOSTED_VOICE_SETTING,priorConsent);
    }

    private void chooseVoice() {
        if(voices!=null)return;
        if(call!=null)call.interrupt();
        boolean connected=ReviewVoice.available(this);
        voices=new ReviewVoiceSheet(this,palette,defaultVoice(),connected,voice->saveVoice(voice,connected),()->voices=null);
        voices.show(motion);
    }

    static void storeVoice(Context owner,ReviewVoice.Option voice,boolean offeredHostedVoice) {
        owner.getSharedPreferences("arete_review_voice",MODE_PRIVATE).edit()
            .putString(VOICE_SETTING,voice.id).putBoolean(HOSTED_VOICE_SETTING,offeredHostedVoice&&voice.isCloud())
            .remove(PREVIOUS_VOICE_SETTING).apply();
    }

    private void saveVoice(ReviewVoice.Option voice,boolean offeredHostedVoice) {
        storeVoice(this,voice,offeredHostedVoice);
        cancelStartup();
        if(review.active()&&playingVoice==voice&&review.usingHostedVoice()==hostedVoiceAllowed(voice))return;
        if(review.active())review.stop();
        listen(voice);
    }

    private void updatePlayback(EveningReview.Playback state,String message) {
        orb.setPlayback(state);
        orb.setContentDescription(state.active()?"Stop audio":state==EveningReview.Playback.FINISHED
            ?"Replay review":"Listen to review");
        playbackStatus.setText(message);
        boolean issue=state==EveningReview.Playback.ERROR||state==EveningReview.Playback.UNAVAILABLE;
        read.setVisibility(issue?View.VISIBLE:View.GONE);
        needsVoiceData=state==EveningReview.Playback.UNAVAILABLE;
        if(install!=null)install.setVisibility(needsVoiceData?View.VISIBLE:View.GONE);
        if(call!=null)call.playback(state);
    }

    private void showTranscript() {
        if(call!=null)call.interrupt();
        refreshSnapshot();
        showOverlay(day.period.title,day.summary(),"Close",null);
    }

    private void installVoice() {
        try {startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));}
        catch(ActivityNotFoundException ignored) {
            Toast.makeText(this,"Open Text-to-speech in your phone settings to install a voice.",Toast.LENGTH_LONG).show();
        }
    }

    private void showCarry() {
        if(call!=null)call.interrupt();
        stopPlayback();
        if(carrySheet!=null)return;
        refreshSnapshot();
        DailyReviewData snapshot=day;
        if(snapshot.unfinished.isEmpty()) {
            loadReview();
            return;
        }
        Dialog sheet=new Dialog(this);
        carrySheet=sheet;
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        sheet.setOnDismissListener(dialog-> {
            carrySheet=null;
            styleCarry=null;
        });
        LinearLayout body=column();
        body.setPadding(dp(22),dp(22),dp(22),dp(18));
        TextView heading=label("Carry forward to tomorrow",23,palette.ink,true);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(body,heading,0);
        TextView explanation=label("Selected tasks will move without their old times or reminders.",14,palette.muted,false);
        add(body,explanation,7);

        LinearLayout tasks=column();
        add(body,tasks,10);
        Set<String> selected=new LinkedHashSet<>();
        Button move=action("Move selected tasks",true,()->confirmCarry(snapshot,selected,sheet));
        move.setEnabled(false);
        for(CalendarStore.Entry item:snapshot.unfinished) {
            CheckBox row=new CheckBox(this);
            row.setText(item.title);
            row.setTextSize(16);
            row.setMinHeight(dp(48));
            row.setOnCheckedChangeListener((button,checked)-> {
                if(checked)selected.add(item.id);
                else selected.remove(item.id);
                move.setEnabled(!selected.isEmpty());
                move.setAlpha(move.isEnabled()?1f:.55f);
            });
            add(tasks,row,2);
        }
        add(body,move,12);
        Button cancel=action("Cancel",false,sheet::dismiss);
        add(body,cancel,5);
        styleCarry=()-> {
            MistDialog mist=MistDialog.of(palette.dark());
            body.setBackground(rounded(mist.surface,Color.TRANSPARENT,26));
            heading.setTextColor(mist.ink);
            explanation.setTextColor(mist.muted);
            ColorStateList tint=new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{mist.accent,mist.muted});
            for(int i=0;i<tasks.getChildCount();i++) {
                CheckBox row=(CheckBox)tasks.getChildAt(i);
                row.setTextColor(mist.ink);
                row.setButtonTintList(tint);
            }
            mist.style(move,true);
            mist.style(cancel,false);
        };
        styleCarry.run();
        showDialog(sheet,body,460);
    }

    private void confirmCarry(DailyReviewData snapshot,Set<String> selected,Dialog sheet) {
        Set<String> requested=new LinkedHashSet<>(selected);
        if(requested.isEmpty())return;
        String taskCount=EveningReview.quantity(requested.size(),"task");
        showOverlay("Move to tomorrow?",taskCount+" will move to "+DISPLAY_DATE.format(snapshot.date.plusDays(1))
            +" without a time or reminder.","Move",()-> {
                boolean moved=store.carryTasks(snapshot.date,requested);
                sheet.dismiss();
                loadReview();
                playbackStatus.setText(moved?taskCount+" moved to tomorrow.":"Your tasks changed. Open carry forward again.");
            });
    }

    void showOverlay(String heading,String message,String positive,Runnable confirm) {
        if(overlay!=null)return;
        Dialog dialog=new Dialog(this);
        overlay=dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setOnDismissListener(closed-> {
            overlay=null;
            styleOverlay=null;
        });

        LinearLayout body=column();
        body.setPadding(dp(22),dp(20),dp(22),dp(18));
        TextView title=label(heading,23,palette.ink,true);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        add(body,title,0);
        TextView words=label(message,16,palette.muted,false);
        add(body,words,10);
        Button next=action(positive,true,()-> {
            dialog.dismiss();
            if(confirm!=null)confirm.run();
        });
        add(body,next,16);
        Button cancel=confirm==null?null:action("Cancel",false,dialog::dismiss);
        if(cancel!=null)add(body,cancel,5);
        styleOverlay=()-> {
            MistDialog mist=MistDialog.of(palette.dark());
            body.setBackground(rounded(mist.surface,Color.TRANSPARENT,26));
            title.setTextColor(mist.ink);
            words.setTextColor(mist.muted);
            mist.style(next,true);
            if(cancel!=null)mist.style(cancel,false);
        };
        styleOverlay.run();
        showDialog(dialog,body,420);
    }

    void showDialog(Dialog dialog,View body,int maxWidth) {
        MistDialog.show(dialog,body,maxWidth,motion);
    }

    Button action(String title,boolean filled,Runnable run) {
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(14);
        button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        button.setPadding(dp(19),dp(4),dp(19),dp(4));
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        styleAction(button,filled);
        button.setOnClickListener(view->run.run());
        return button;
    }

    void styleAction(Button button,boolean filled) {
        int[] disabled={-android.R.attr.state_enabled};
        button.setTextColor(new ColorStateList(new int[][]{disabled,{}},
            new int[]{palette.muted,filled?palette.onPrimary:palette.ink}));
        StateListDrawable background=new StateListDrawable();
        background.addState(disabled,rounded(palette.soft,palette.edge,27));
        background.addState(new int[0],pill(filled?palette.primary:palette.glass,filled?palette.primary:palette.edge));
        button.setBackground(background);
    }

    private TextView label(String title,int size,int color,boolean bold) {
        TextView label=new TextView(this);
        label.setText(title);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setGravity(Gravity.CENTER);
        label.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return label;
    }

    private LinearLayout column() {
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    void add(LinearLayout layout,View child,int margin) {
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(MATCH,WRAP);
        size.topMargin=dp(margin);
        layout.addView(child,size);
    }

    RippleDrawable pill(int color,int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(palette.ripple),rounded(color,stroke,27),
            rounded(Color.WHITE,Color.TRANSPARENT,27));
    }

    GradientDrawable rounded(int color,int stroke,int radius) {
        GradientDrawable backdrop=new GradientDrawable();
        backdrop.setColor(color);
        backdrop.setCornerRadius(dp(radius));
        if(stroke!=Color.TRANSPARENT)backdrop.setStroke(Math.max(1,dp(1)),stroke);
        return backdrop;
    }

    private int dp(int value) {return Visuals.dp(this,value);}
}
