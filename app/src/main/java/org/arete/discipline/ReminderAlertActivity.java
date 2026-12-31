package org.arete.discipline;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** Android may present this locked-screen activity for an explicitly timed alarm. */
public final class ReminderAlertActivity extends Activity {
    static final String KEY = "key";
    static final String TITLE = "title";
    static final String KIND = "kind";
    private Intent handledTaskAction;
    private ReviewPalette palette;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if(Build.VERSION.SDK_INT>=27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                |WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        render();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        render();
    }

    @Override protected void onResume() {
        super.onResume();
        render();
        Intent intent=getIntent();
        boolean stop=ReminderScheduler.STOP_REPEAT_ACTION.equals(intent.getAction());
        if((stop||ReminderScheduler.DONE_ACTION.equals(intent.getAction()))&&intent!=handledTaskAction) {
            handledTaskAction=intent;
            taskActionAfterUnlock(stop);
        }
    }

    private void render() {
        KeyguardManager lock=getSystemService(KeyguardManager.class);
        boolean hidden=lock!=null&&lock.isDeviceSecure()&&lock.isKeyguardLocked()
            &&!AlarmOptions.enabled(this,AlarmOptions.TITLES);
        String title=getIntent().getStringExtra(TITLE);
        String kind=getIntent().getStringExtra(KIND);
        String key=getIntent().getStringExtra(KEY);
        long delivery=getIntent().getLongExtra(ReminderScheduler.DELIVERY,0);
        boolean snoozable=ReminderScheduler.canSnooze(this,key,delivery);
        if(title==null||hidden)title="Aretē reminder";
        if(kind==null)kind="Scheduled alert";

        palette=ReviewPalette.current(this,java.time.ZonedDateTime.now());
        FrameLayout root=new FrameLayout(this);
        root.setBackgroundColor(palette.background);
        root.addView(new MistHeader(this,palette.dark(),false),new FrameLayout.LayoutParams(-1,dp(212)));
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        ScrollView canvas=new ScrollView(this);
        canvas.setFillViewport(true);
        root.addView(canvas,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        ViewCompat.setOnApplyWindowInsetsListener(root,(view,insets)-> {
            androidx.core.graphics.Insets safe=insets.getInsets(WindowInsetsCompat.Type.systemBars()
                |WindowInsetsCompat.Type.displayCutout());
            int side=Math.max(dp(24),(getResources().getDisplayMetrics().widthPixels-dp(460))/2);
            body.setPadding(side+safe.left,dp(28)+safe.top,side+safe.right,dp(24)+safe.bottom);
            return insets;
        });
        canvas.addView(body,new ScrollView.LayoutParams(-1,-2));
        TextView brand=label("Aretē",18,palette.ink,true);
        brand.setLetterSpacing(.03f);
        body.addView(brand);
        String time=delivery>0?android.text.format.DateFormat.getTimeFormat(this)
            .format(new java.util.Date(delivery)):"";
        String caption=time.isEmpty()||kind.startsWith("Reminder due at ")?kind:kind+"  ·  "+time;
        add(body,label(caption,16,palette.muted,false),24);
        TextView heading=label(title,title.length()>54?25:32,palette.ink,true);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(body,heading,14);
        if(snoozable) {
            Button snooze=button("Snooze 10 min",true);
            snooze.setOnClickListener(view-> {
                message(ReminderScheduler.snooze(this,key,delivery)?"Snoozed for 10 minutes"
                    :"This reminder is no longer available");
                finish();
            });
            add(body,snooze,35);
        }
        if(ReminderScheduler.canCompleteTask(this,key,delivery)) {
            Button done=button("Mark done",false);
            done.setOnClickListener(view->taskActionAfterUnlock(false));
            add(body,done,12);
        }
        if(ReminderScheduler.canStopRepeat(this,key,delivery)) {
            Button stop=button("Stop repeating",false);
            stop.setOnClickListener(view->taskActionAfterUnlock(true));
            add(body,stop,12);
        }
        Button dismiss=button("Dismiss",!snoozable);
        dismiss.setOnClickListener(view->dismiss());
        add(body,dismiss,snoozable?12:35);
        Button open=button("Open Aretē",false);
        open.setOnClickListener(view->openAfterUnlock(lock));
        add(body,open,12);
        setContentView(root);
        WindowCompat.getInsetsController(getWindow(),root).setAppearanceLightStatusBars(!palette.dark());
        WindowCompat.getInsetsController(getWindow(),root).setAppearanceLightNavigationBars(!palette.dark());
        ViewCompat.requestApplyInsets(root);
    }

    private void taskActionAfterUnlock(boolean stop) {
        Intent request=getIntent();
        KeyguardManager lock=getSystemService(KeyguardManager.class);
        if(lock!=null&&lock.isDeviceSecure()&&lock.isKeyguardLocked()) {
            lock.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() {applyTaskAction(request,stop);}
            });
        } else applyTaskAction(request,stop);
    }

    private void applyTaskAction(Intent request,boolean stop) {
        if(isFinishing()||request!=getIntent())return;
        String key=request.getStringExtra(KEY);
        long delivery=request.getLongExtra(ReminderScheduler.DELIVERY,0);
        boolean changed=stop?ReminderScheduler.stopRepeat(this,key,delivery):ReminderScheduler.markDone(this,key,delivery);
        message(!changed?"This task reminder is no longer available":stop?"Repeating reminder stopped":"Task completed");
        finish();
    }

    private void message(String value) {Toast.makeText(this,value,Toast.LENGTH_SHORT).show();}

    private void openAfterUnlock(KeyguardManager lock) {
        if(lock!=null&&lock.isKeyguardLocked()) {
            lock.requestDismissKeyguard(this,new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() {openDay();}
            });
        } else openDay();
    }

    private void openDay() {
        startActivity(ReminderScheduler.openIntent(this,getIntent().getStringExtra(KEY)));
        dismiss();
    }

    private void dismiss() {
        String key=getIntent().getStringExtra(KEY);
        long delivery=getIntent().getLongExtra(ReminderScheduler.DELIVERY,0);
        if(key!=null&&(delivery<=0||ReminderScheduler.canSnooze(this,key,delivery)))
            getSystemService(NotificationManager.class).cancel(key,1);
        finish();
    }

    @Override public void onBackPressed() {dismiss();}

    private TextView label(String value,int size,int color,boolean bold) {
        TextView view=new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(WelcomeArt.font(this,bold?750:500));
        view.setLetterSpacing(bold?-.035f:0f);
        return view;
    }

    private Button button(String title,boolean filled) {
        Button control=new Button(this);
        control.setText(title);
        control.setAllCaps(false);
        control.setTextSize(16);
        control.setTextColor(filled?palette.background:palette.ink);
        control.setTextSize(16);
        control.setTypeface(WelcomeArt.font(this,650));
        GradientDrawable backing=new GradientDrawable();
        backing.setColor(filled?palette.ink:palette.surface);
        backing.setCornerRadius(dp(27));
        if(!filled)backing.setStroke(dp(1),palette.edge);
        control.setStateListAnimator(null);
        control.setElevation(0);
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(
            filled?0x40808080:palette.ripple),backing,null));
        control.setMinHeight(dp(56));
        return control;
    }

    private void add(LinearLayout layout,android.view.View view,int gap) {
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,-2);
        size.topMargin=dp(gap);
        layout.addView(view,size);
    }

    private int dp(int value) {
        return Math.round(value*getResources().getDisplayMetrics().density);
    }
}
