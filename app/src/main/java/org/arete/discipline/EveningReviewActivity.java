package org.arete.discipline;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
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
    private static final int INK=0xff1b1d35, MUTED=0xff515773, ACCENT=0xff59459a;
    private static final int BUTTON_GLASS=0xcaffffff, BUTTON_EDGE=0xffd8d8ef;
    private static final String VOICE_SETTING="reviewVoice";
    private static final String HOSTED_VOICE_SETTING="reviewHostedVoice";
    private static final String PREVIOUS_VOICE_SETTING="cloudVoice";
    private static final String AUTO_STARTED="reviewOpened";
    private static final int DATA_WAIT_MS=1100;
    private static final DateTimeFormatter DISPLAY_DATE=DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM);

    private CalendarStore store;
    private DailyReviewData day;
    private EveningReview review;
    private LifeConnections connections;
    private SharedPreferences settings;
    private EveningOrbView orb;
    private TextView title, dateLabel, playbackStatus;
    private ImageButton close;
    private Button voiceOptions, carry, read, install;
    private Dialog carrySheet;
    private AlertDialog overlay;
    private ReviewVoiceSheet voices;
    private ReviewVoice.Option playingVoice;
    private HealthTilesData.Snapshot previousHealth;
    private boolean openedAutomatically, pendingStart, waitingForHealth;
    private final Runnable startPlayback=()-> {
        if(!pendingStart||isFinishing())return;
        pendingStart=false;
        listen(defaultVoice());
    };
    private final BroadcastReceiver clockChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            ZonedDateTime now=ZonedDateTime.now();
            boolean newDate=!day.date.equals(now.toLocalDate());
            if(newDate || Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()))connections.foreground(now.toLocalDate());
            if(!review.active() && (newDate || day.period!=DailyReviewData.Period.at(now)))loadReview();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store=new CalendarStore(this);
        connections=new LifeConnections(this,this::startWhenReady);
        settings=getSharedPreferences("arete_review_voice",MODE_PRIVATE);
        review=new EveningReview(this,this::updatePlayback);
        openedAutomatically=state!=null&&state.getBoolean(AUTO_STARTED);
        Window window=getWindow();
        WindowCompat.setDecorFitsSystemWindows(window,false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        WindowCompat.getInsetsController(window,window.getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(window,window.getDecorView()).setAppearanceLightNavigationBars(true);

        FrameLayout root=new FrameLayout(this);
        root.addView(new EveningBackdropView(this),new FrameLayout.LayoutParams(MATCH,MATCH));
        ScrollView safe=new ScrollView(this);
        safe.setFillViewport(true);
        safe.setClipToPadding(false);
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
        layout.addView(player(),new LinearLayout.LayoutParams(MATCH,0,1));

        carry=action("Carry forward",true,this::showCarry);
        carry.setContentDescription("Carry forward");
        layout.addView(carry,new LinearLayout.LayoutParams(WRAP,WRAP));
        setContentView(root);
        ViewCompat.requestApplyInsets(safe);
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
        if(openedAutomatically)return;
        openedAutomatically=true;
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

    private void stopPlayback() {
        if(pendingStart) {
            cancelStartup();
            updatePlayback(EveningReview.Playback.IDLE,"Audio stopped.");
        } else review.stop();
    }

    @Override protected void onStop() {
        cancelStartup();
        unregisterReceiver(clockChanges);
        connections.background();
        if(review!=null)review.stop();
        super.onStop();
    }

    @Override protected void onDestroy() {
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
        title=label("",27,INK,true);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        words.addView(title,new LinearLayout.LayoutParams(MATCH,WRAP));
        dateLabel=label("",13,MUTED,false);
        add(words,dateLabel,5);
        header.addView(words,new FrameLayout.LayoutParams(MATCH,WRAP));

        close=new ImageButton(this);
        close.setImageDrawable(new Visuals.Icon(this,"close",INK,21));
        close.setPadding(dp(10),dp(10),dp(10),dp(10));
        close.setBackground(pill(BUTTON_GLASS,BUTTON_EDGE));
        close.setOnClickListener(view->finish());
        header.addView(close,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.START));
        return header;
    }

    private LinearLayout player() {
        LinearLayout panel=column();
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(0,dp(12),0,dp(20));
        panel.setClipChildren(false);
        Store tracking=new Store(this);
        boolean motion=android.animation.ValueAnimator.areAnimatorsEnabled()
            &&!tracking.data.optBoolean("reducedMotion")&&!tracking.data.optBoolean("batterySaver");
        orb=new EveningOrbView(this,motion);
        int size=Math.min(340,Math.max(158,getResources().getConfiguration().screenWidthDp-44));
        if(getResources().getConfiguration().screenHeightDp<550)size=Math.min(size,230);
        LinearLayout.LayoutParams sphereBounds=new LinearLayout.LayoutParams(dp(size),dp(size));
        sphereBounds.gravity=Gravity.CENTER_HORIZONTAL;
        panel.addView(orb,sphereBounds);
        orb.setFocusable(true);
        orb.setOnClickListener(view-> {
            if(pendingStart||review.active())stopPlayback();
            else listen(defaultVoice());
        });

        playbackStatus=label("",16,MUTED,false);
        playbackStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(panel,playbackStatus,0);
        voiceOptions=action("Voice options",false,this::chooseVoice);
        read=action("Read review",false,this::showTranscript);
        install=action("Install voice data",false,this::installVoice);
        for(Button button:new Button[]{voiceOptions,read,install}) {
            LinearLayout.LayoutParams sizeOfButton=new LinearLayout.LayoutParams(WRAP,WRAP);
            sizeOfButton.gravity=Gravity.CENTER_HORIZONTAL;
            sizeOfButton.topMargin=dp(7);
            panel.addView(button,sizeOfButton);
        }
        return panel;
    }

    private void loadReview() {
        refreshSnapshot();
        updatePlayback(EveningReview.Playback.IDLE,"Tap the ring to listen");
    }

    private void refreshSnapshot() {
        ZonedDateTime now=ZonedDateTime.now();
        day=new DailyReviewData(this,store,now,connections.availabilityReady(now.toLocalDate())
            ?connections.events():Collections.emptyList(),connections.health());
        title.setText(day.period.title);
        close.setContentDescription("Close "+day.period.title.toLowerCase(java.util.Locale.ROOT));
        dateLabel.setText(DISPLAY_DATE.format(day.date));
        carry.setText("Carry forward · "+day.unfinished.size());
        carry.setVisibility(day.period==DailyReviewData.Period.EVENING&&!day.unfinished.isEmpty()?View.VISIBLE:View.INVISIBLE);
    }

    private void listen(ReviewVoice.Option voice) {
        playingVoice=voice;
        refreshSnapshot();
        review.listen(day,voice,hostedVoiceAllowed(voice));
    }

    private ReviewVoice.Option defaultVoice() {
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
        boolean connected=ReviewVoice.available(this);
        voices=new ReviewVoiceSheet(this,defaultVoice(),connected,voice->saveVoice(voice,connected),()->voices=null);
        voices.show();
    }

    private void saveVoice(ReviewVoice.Option voice,boolean offeredHostedVoice) {
        settings.edit().putString(VOICE_SETTING,voice.id).putBoolean(HOSTED_VOICE_SETTING,offeredHostedVoice&&voice.isCloud())
            .remove(PREVIOUS_VOICE_SETTING).apply();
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
        install.setVisibility(state==EveningReview.Playback.UNAVAILABLE?View.VISIBLE:View.GONE);
    }

    private void showTranscript() {
        refreshSnapshot();
        showOverlay(new AlertDialog.Builder(this).setTitle(day.period.title)
            .setMessage(day.summary()).setPositiveButton("Close",null).create());
    }

    private void installVoice() {
        try {startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));}
        catch(ActivityNotFoundException ignored) {
            Toast.makeText(this,"Open Text-to-speech in your phone settings to install a voice.",Toast.LENGTH_LONG).show();
        }
    }

    private void showCarry() {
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
        sheet.setOnDismissListener(dialog->carrySheet=null);
        LinearLayout body=column();
        body.setPadding(dp(22),dp(22),dp(22),dp(18));
        body.setBackground(rounded(0xfffbfaff,BUTTON_EDGE,26));
        TextView heading=label("Carry forward to tomorrow",23,INK,true);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(body,heading,0);
        add(body,label("Selected tasks will move without their old times or reminders.",14,MUTED,false),7);

        ScrollView scroller=new ScrollView(this);
        LinearLayout tasks=column();
        scroller.addView(tasks,new ScrollView.LayoutParams(MATCH,WRAP));
        int listLimit=Math.max(84,getResources().getConfiguration().screenHeightDp/3);
        body.addView(scroller,new LinearLayout.LayoutParams(MATCH,dp(Math.min(listLimit,snapshot.unfinished.size()*54))));
        Set<String> selected=new LinkedHashSet<>();
        Button move=action("Move selected tasks",true,()->confirmCarry(snapshot,selected,sheet));
        move.setEnabled(false);
        for(CalendarStore.Entry item:snapshot.unfinished) {
            CheckBox row=new CheckBox(this);
            row.setText(item.title);
            row.setTextSize(16);
            row.setTextColor(INK);
            row.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{ACCENT,MUTED}));
            row.setMinHeight(dp(48));
            row.setOnCheckedChangeListener((button,checked)-> {
                if(checked)selected.add(item.id);
                else selected.remove(item.id);
                move.setEnabled(!selected.isEmpty());
            });
            add(tasks,row,2);
        }
        add(body,move,12);
        add(body,action("Cancel",false,sheet::dismiss),5);
        sheet.setContentView(body);
        sheet.show();
        Window window=sheet.getWindow();
        if(window!=null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            window.setLayout(dp(Math.min(500,getResources().getConfiguration().screenWidthDp-20)),WRAP);
        }
    }

    private void confirmCarry(DailyReviewData snapshot,Set<String> selected,Dialog sheet) {
        Set<String> requested=new LinkedHashSet<>(selected);
        if(requested.isEmpty())return;
        String taskCount=EveningReview.quantity(requested.size(),"task");
        showOverlay(new AlertDialog.Builder(this).setTitle("Move to tomorrow?")
            .setMessage(taskCount+" will move to "+DISPLAY_DATE.format(snapshot.date.plusDays(1))+" without a time or reminder.")
            .setNegativeButton("Cancel",null).setPositiveButton("Move",(dialog,which)-> {
                boolean moved=store.carryTasks(snapshot.date,requested);
                sheet.dismiss();
                loadReview();
                playbackStatus.setText(moved?taskCount+" moved to tomorrow.":"Your tasks changed. Open carry forward again.");
            }).create());
    }

    private void showOverlay(AlertDialog dialog) {
        overlay=dialog;
        dialog.setOnDismissListener(closed-> {if(overlay==dialog)overlay=null;});
        dialog.show();
    }

    private Button action(String title,boolean filled,Runnable run) {
        Button button=new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setTextSize(14);
        button.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{0xff797b91,INK}));
        button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        button.setPadding(dp(19),dp(4),dp(19),dp(4));
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setBackground(pill(filled?0xffeae5ff:BUTTON_GLASS,BUTTON_EDGE));
        button.setOnClickListener(view->run.run());
        return button;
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

    private void add(LinearLayout layout,View child,int margin) {
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(MATCH,WRAP);
        size.topMargin=dp(margin);
        layout.addView(child,size);
    }

    private RippleDrawable pill(int color,int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x304b3a91),rounded(color,stroke,27),
            rounded(Color.WHITE,Color.TRANSPARENT,27));
    }

    private GradientDrawable rounded(int color,int stroke,int radius) {
        GradientDrawable backdrop=new GradientDrawable();
        backdrop.setColor(color);
        backdrop.setCornerRadius(dp(radius));
        if(stroke!=Color.TRANSPARENT)backdrop.setStroke(Math.max(1,dp(1)),stroke);
        return backdrop;
    }

    private int dp(int value) {return Visuals.dp(this,value);}
}
