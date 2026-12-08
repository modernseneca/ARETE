package org.arete.discipline;

import android.app.Activity;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Android may present this locked-screen activity for an explicitly timed alarm. */
public final class ReminderAlertActivity extends Activity {
    static final String KEY = "key";
    static final String TITLE = "title";
    static final String KIND = "kind";
    private Intent handledTaskAction;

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
        if(title==null||hidden)title="ARETĒ reminder";
        if(kind==null)kind="Scheduled alert";

        ScrollView canvas=new ScrollView(this);
        canvas.setFillViewport(true);
        canvas.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff141a35,0xff27264d,0xff13354b}));
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER);
        body.setPadding(dp(28),dp(46),dp(28),dp(38));
        canvas.addView(body,new ScrollView.LayoutParams(-1,-2));
        TextView brand=label("ARETĒ",16,0xffded6ff,true);
        brand.setLetterSpacing(.19f);
        body.addView(brand);
        add(body,label(kind,18,0xffc5cce7,false),22);
        TextView heading=label(title,33,Color.WHITE,true);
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
        Button open=button("Open ARETĒ",false);
        open.setOnClickListener(view->openAfterUnlock(lock));
        add(body,open,12);
        setContentView(canvas);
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
        startActivity(new Intent(this,CalendarActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
        dismiss();
    }

    private void dismiss() {
        String key=getIntent().getStringExtra(KEY);
        if(key!=null)getSystemService(NotificationManager.class).cancel(key,1);
        finish();
    }

    @Override public void onBackPressed() {dismiss();}

    private TextView label(String value,int size,int color,boolean bold) {
        TextView view=new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        view.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return view;
    }

    private Button button(String title,boolean filled) {
        Button control=new Button(this);
        control.setText(title);
        control.setAllCaps(false);
        control.setTextSize(16);
        control.setTextColor(filled?0xff20203b:0xffe8e9ff);
        GradientDrawable backing=new GradientDrawable();
        backing.setColor(filled?0xffdad7ff:0x38586086);
        backing.setCornerRadius(dp(26));
        if(!filled)backing.setStroke(dp(1),0xff7d87b2);
        control.setBackground(backing);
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
