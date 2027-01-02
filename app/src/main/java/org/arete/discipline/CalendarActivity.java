package org.arete.discipline;

import android.Manifest;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.arete.discipline.CalendarStore.Entry;
import org.json.JSONObject;

/** Today, Plan and You share one local calendar and the same editor. */
public final class CalendarActivity extends Activity {
    private static final int MATCH=-1, WRAP=-2;
    private static final int HOME=0, PLAN=1, YOU=2, TASKS=3, SETTINGS=4;
    private int historyIndex=6;
    private boolean dailyPermission;
    private static final int SECTION_IMPORTANT=0, SECTION_TODO=1, SECTION_CALENDAR=2, SECTION_HABITS=3,
        SECTION_MEETINGS=4, SECTION_AI=5;
    private static final String[] HOME_SECTIONS={"Important","To-do","Calendar","Habits","Meetings","Aura"};
    private static final int AUTO=0, DAY=1, NIGHT=2;
    private static final int ALERT_NOTIFICATION_PERMISSION=211, REQUEST_AURA=310;
    private static final Typeface NORMAL=Typeface.create("sans-serif",Typeface.NORMAL);
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final Typeface TITLE=Typeface.create("sans-serif",Typeface.BOLD);
    private static final PathInterpolator EASE=new PathInterpolator(.22f,.78f,.16f,1f);
    private static final PathInterpolator SETTLE=new PathInterpolator(.2f,0f,.15f,1f);
    private static final Pattern QUICK_TIME=Pattern.compile("(?i)\\s+at\\s+([01]?\\d|2[0-3]):([0-5]\\d)\\b");
    private static final Pattern QUICK_DAY=Pattern.compile("(?i)\\b(today|tomorrow)\\b");
    private static final Pattern VOICE_MOVE=Pattern.compile("(?i)^(?:please\\s+)?(?:move|reschedule)\\s+(?:(?:the|my)\\s+)?(.+)$");
    private static final Pattern MOVE_WHEN=Pattern.compile("(?i)^(.+?)\\s+to\\s+(?:the\\s+)?(next free slot|this evening|today|tomorrow|(?:(?:today|tomorrow)\\s+(?:at\\s+)?)?(?:[01]?\\d|2[0-3]):[0-5]\\d(?:\\s*[ap]\\.?m\\.?)?)$");
    private static final DateTimeFormatter SPOKEN_TIME=DateTimeFormatter.ofPattern("h:mm a",Locale.ROOT);
    private static final LocalTime PLANNING_OPEN=LocalTime.of(9,0),PLANNING_CLOSE=LocalTime.of(18,0);

    private final ExecutorService aiExecutor=Executors.newSingleThreadExecutor();
    private final ExecutorService voiceExecutor=Executors.newSingleThreadExecutor();
    private CalendarStore store;
    private PlanningVoiceSheet voiceSheet;
    private LifeConnections connections;
    private FrameLayout root,content,dock;
    private FrameLayout backdrop;
    private String landscapeKey="";
    private DailyReviewData.Period period=DailyReviewData.Period.at(java.time.ZonedDateTime.now());
    private ScrollView scroll;
    private LinearLayout page;
    private LinearLayout homeAgenda;
    private final LinearLayout[] sectionRows=new LinearLayout[HOME_SECTIONS.length];
    private static final int COLLAPSED=-1;
    private View agendaCard,briefingCard,dateGestures,briefGestures;
    private PlanGrid calendarGrid;
    private LinearLayout calendarTail,planReset;
    private TextView planStamp,monthTitle,yearTitle,range;
    private ImageView previousPeriod,nextPeriod;
    private boolean calendarTouch,calendarPending;
    private final TextView[] sectionSummaries=new TextView[HOME_SECTIONS.length];
    private LocalDate date=LocalDate.now();
    private LocalDate lastToday=date;
    private DayTheme localPhase=DayTheme.current();
    private boolean night=localPhase.dark;
    private boolean motionPreference=true;
    private boolean firstResume=true;
    private boolean resumeAlerts,alertsAfterPermission;
    private long settlingUntil;
    private int appearance,tab,dayFilter=COLLAPSED;
    private boolean wordingInProgress;
    private Runnable pendingBrief;
    private boolean fullMonth, briefOpen, working;
    private String prompt="",answer="";
    private Entry draft;
    private AiReportTarget plannerReport;
    private final Runnable connectedUpdate=()-> {
        if(root==null||isDestroyed()||plannerInputFocused())return;
        if(calendarShowing()) {
            if(calendarTouch){calendarPending=true;return;}
            refreshCalendar(0);
        } else render(false,true);
    };
    private final BroadcastReceiver clockChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            LocalDate today=LocalDate.now();
            boolean changed=!lastToday.equals(today);
            if(changed&&date.equals(lastToday))date=today;
            lastToday=today;
            if(changed||Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())) {
                connections.loadCalendar(date);
                connections.loadHealth();
            }
            if(!plannerInputFocused()&&(changed||localPhase!=DayTheme.current()
                ||tab==HOME||tab==PLAN||Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction())
                ||AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED.equals(intent.getAction())))render(false,true);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(WelcomeActivity.isNeeded(this)) {
            startActivity(new Intent(this,WelcomeActivity.class));
            finish();
            return;
        }
        store=new CalendarStore(this);
        appearance=getSharedPreferences("arete_appearance",MODE_PRIVATE).getInt("mode",AUTO);
        night=appearance==NIGHT||appearance==AUTO&&localPhase.dark;
        loadMotionPreference();
        connections=new LifeConnections(this,this::connectionChanged);
        ReminderScheduler.ensureChannel(this);
        if(state!=null) {
            date=LocalDate.parse(state.getString("date",LocalDate.now().toString()));
            tab=state.getInt("livingTab",HOME);
            historyIndex=state.getInt("historyIndex",6);
            dailyPermission=state.getBoolean("dailyPermission");
            alertsAfterPermission=state.getBoolean("alertsAfterPermission");
            if(tab==HOME||tab==YOU)date=LocalDate.now();
            fullMonth=state.getBoolean("month");
            briefOpen=state.getBoolean("brief");
            dayFilter=Math.max(COLLAPSED,Math.min(SECTION_AI,state.getInt("filter",COLLAPSED)));
            prompt=state.getString("prompt","");
        }
        root=new FrameLayout(this);
        root.setBackgroundColor(background());
        backdrop=new FrameLayout(this);
        root.addView(backdrop,new FrameLayout.LayoutParams(MATCH,MATCH));
        content=new SwipeFrame();
        root.addView(content,new FrameLayout.LayoutParams(MATCH,MATCH));
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOnScrollChangeListener((v,x,y,oldX,oldY)->moveLandscape(y));
        content.addView(scroll,new FrameLayout.LayoutParams(MATCH,MATCH));
        dock=new FrameLayout(this);
        int dockWidth=getResources().getConfiguration().screenWidthDp>=480?d(440):MATCH;
        FrameLayout.LayoutParams dockBounds=new FrameLayout.LayoutParams(dockWidth,d(62),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dockBounds.setMargins(d(14),0,d(14),d(10));
        content.addView(dock,dockBounds);
        prepareWindow();
        setContentView(root);
        root.requestApplyInsets();
        render(false,false);
    }

    @Override protected void onResume() {
        super.onResume();
        if(root==null)return;
        loadMotionPreference();
        LocalDate today=LocalDate.now();
        if(tab==HOME||tab==YOU||date.equals(lastToday))date=today;
        lastToday=today;
        render(firstResume,true);
        firstResume=false;
        connections.foreground(date);
        openWidgetDestination(getIntent());
        new Store(this).sync();
        if(AlarmOptions.enabled(this,AlarmOptions.LINKED))LinkedAlarmJob.update(this);
        if(resumeAlerts) {
            resumeAlerts=false;
            root.post(()-> {if(!isFinishing())alertsSettings();});
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if(root!=null&&hasWindowFocus())openWidgetDestination(intent);
    }

    private void openWidgetDestination(Intent intent) {
        if(intent==null)return;
        if(!intent.hasExtra(LauncherWidgets.EXTRA_DESTINATION))return;
        String destination=intent.getStringExtra(LauncherWidgets.EXTRA_DESTINATION);
        intent.removeExtra(LauncherWidgets.EXTRA_DESTINATION);
        if(destination==null)return;
        if(intent.getComponent()!=null&&(getPackageName()+".MistLaunch").equals(intent.getComponent().getClassName())) {
            LocalDate selected=LocalDate.now();
            String day=intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_DAY);
            if(day!=null)try {selected=LocalDate.parse(day);} catch(java.time.DateTimeException ignored) {}
            switch(destination) {
                case "callAura" -> { callAura(new LivingPlan(this,store,java.time.ZonedDateTime.now()).focus);return; }
                case "dictate" -> {root.post(()->{if(!isFinishing()&&!isDestroyed())voice();});return;}
                case "review" -> {showDailyReview();return;}
                case "dailyBrief" -> {
                    selectTab(HOME);
                    root.post(()-> {
                        if(isFinishing()||isDestroyed()||tab!=HOME)return;
                        dailyBrief(LocalDate.now());
                    });
                    return;
                }
                case "todo" -> {setDate(selected);openHomeSection(SECTION_TODO);return;}
                case "addTask","addEvent" -> {
                    boolean event="addEvent".equals(destination);
                    setDate(selected);
                    openHomeSection(event?SECTION_CALENDAR:SECTION_TODO);
                    edit(null,event);
                    return;
                }
                case "addHabit" -> {
                    setDate(selected);openHomeSection(SECTION_HABITS);editHabit(null,"");return;
                }
                case "agenda" -> {setDate(selected);openHomeSection(SECTION_CALENDAR);return;}
            }
        }
        switch(destination) {
            case "today" -> {
                selectTab(HOME);
                scroll.scrollTo(0,0);
            }
            case "reminder" -> {
                String id=intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_ID);
                Entry entry=id==null?null:store.find(id);
                if(entry==null)selectTab(HOME);
                else {
                    setDate(entry.date);
                    openHomeSection(entry.event?SECTION_CALENDAR:SECTION_TODO);
                    showEntry(entry);
                }
            }
            case "habits" -> {
                setDate(LocalDate.now());
                openHomeSection(SECTION_HABITS);
                String id=intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_ID);
                JSONObject habit=id==null?null:new Store(this).find("habits",id);
                if(habit!=null&&!isArchived(habit))showHabit(habit);
            }
            case "agenda" -> {setDate(LocalDate.now());openHomeSection(SECTION_CALENDAR);}
            case "health" -> connectionsSettings();
        }
    }

    private void connectionChanged() {
        if(root==null)return;
        root.removeCallbacks(connectedUpdate);
        long wait=settlingUntil-SystemClock.uptimeMillis();
        if(wait>0)root.postDelayed(connectedUpdate,wait);
        else connectedUpdate.run();
    }

    private void loadMotionPreference() {
        JSONObject settings=new Store(this).data;
        motionPreference=!settings.optBoolean("reducedMotion")&&!settings.optBoolean("batterySaver")
            &&!getSystemService(android.os.PowerManager.class).isPowerSaveMode();
    }

    @Override protected void onStart() {
        super.onStart();
        if(root==null)return;
        IntentFilter updates=new IntentFilter(Intent.ACTION_TIME_TICK);
        updates.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        updates.addAction(Intent.ACTION_TIME_CHANGED);
        updates.addAction(Intent.ACTION_DATE_CHANGED);
        updates.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(clockChanges,updates,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(clockChanges,updates);
    }

    private Runnable keepDraft;

    @Override protected void onStop() {
        if(keepDraft!=null)keepDraft.run();
        if(voiceSheet!=null)voiceSheet.background();
        if(root!=null) {
            root.removeCallbacks(connectedUpdate);
            if(pendingBrief!=null)root.removeCallbacks(pendingBrief);
            pendingBrief=null;
            connections.background();
            unregisterReceiver(clockChanges);
        }
        if(openBrief!=null)openBrief.dismiss();
        tabMotion.finish();
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("date",date.toString());
        out.putInt("livingTab",tab);
        out.putInt("historyIndex",historyIndex);
        out.putBoolean("dailyPermission",dailyPermission);
        out.putBoolean("alertsAfterPermission",alertsAfterPermission);
        out.putBoolean("month",fullMonth);
        out.putBoolean("brief",briefOpen);
        out.putInt("filter",dayFilter);
        out.putString("prompt",prompt);
        super.onSaveInstanceState(out);
    }

    @Override protected void onDestroy() {
        if(voiceSheet!=null)voiceSheet.close();
        if(connections!=null)connections.close();
        aiExecutor.shutdownNow();
        voiceExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if(tab==SETTINGS)selectTab(YOU);
        else if(tab==TASKS)selectTab(PLAN);
        else if(tab==PLAN&&dayFilter!=COLLAPSED)selectFilter(COLLAPSED);
        else if(tab!=HOME)selectTab(HOME);
        else super.onBackPressed();
    }

    private void prepareWindow() {
        Window window=getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if(Build.VERSION.SDK_INT>=30) {
            window.setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,i)-> {
                android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                android.graphics.Insets keyboard=i.getInsets(WindowInsets.Type.ime());
                content.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,keyboard.bottom));
                dock.setVisibility(keyboard.bottom>bars.bottom||tab==SETTINGS?View.GONE:View.VISIBLE);
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setOnApplyWindowInsetsListener((v,i)-> {
                content.setPadding(0,i.getSystemWindowInsetTop(),0,0);
                return i.consumeSystemWindowInsets();
            });
        }
    }

    private void bars() {
        Window window=getWindow();
        if(Build.VERSION.SDK_INT>=30) {
            WindowInsetsController controller=window.getInsetsController();
            int flags=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(controller!=null)controller.setSystemBarsAppearance(dark()?0:flags,flags);
        } else {
            int light=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|(dark()?0:light));
            window.setNavigationBarColor(background());
        }
    }

    boolean dark() {return night;}
    boolean motion() {return ValueAnimator.areAnimatorsEnabled()&&motionPreference;}
    private boolean dawn() {return period==DailyReviewData.Period.MORNING;}
    private boolean dusk() {return period==DailyReviewData.Period.EVENING;}
    int ink() {return dark()?0xfff7f7fc:0xff191922;}
    int muted() {return dark()?0xffb3b5c6:0xff686876;}
    private int accent() {return dark()?0xffb9afff:0xff5542bc;}
    private int lilac() {return dark()?0xffcf9fff:0xff8050a9;}
    int soft() {return dark()?0xff262733:0xffeeeef4;}
    private int surface() {return dark()?0xff1d1e27:0xffffffff;}
    private int background() {return dark()?0xff13141c:0xfffcfcfd;}
    private int line() {return dark()?0xff393a46:0xffe2e2e9;}
    int primary() {return ink();}
    int onPrimary() {return background();}
    int d(float dp) {return Visuals.dp(this,dp);}

    private void render(boolean animated,boolean preserve) {
        root.removeCallbacks(connectedUpdate);
        settlingUntil=animated&&motion()?SystemClock.uptimeMillis()+470:0;
        localPhase=DayTheme.current();
        period=DailyReviewData.Period.at(java.time.ZonedDateTime.now());
        night=appearance==NIGHT||appearance==AUTO&&localPhase.dark;
        bars();
        root.setBackgroundColor(background());
        updateLandscape();
        int before=preserve?scroll.getScrollY():0;
        releaseCalendar();
        boolean switching=tabMotion.prepare(scroll,tab,animated&&motion());
        scroll.removeAllViews();
        planStamp=null;
        planReset=null;
        java.util.Arrays.fill(sectionSummaries,null);
        homeAgenda=null;
        java.util.Arrays.fill(sectionRows,null);
        agendaCard=null;
        briefingCard=null;
        dateGestures=null;
        briefGestures=null;
        FrameLayout wrapper=new FrameLayout(this);
        page=column();
        int inset=getResources().getConfiguration().screenWidthDp<355?18:24;
        page.setPadding(d(inset),d(9),d(inset),d(99));
        int width=getResources().getConfiguration().screenWidthDp>=660?d(620):MATCH;
        wrapper.addView(page,new FrameLayout.LayoutParams(width,WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        scroll.addView(wrapper,new ScrollView.LayoutParams(MATCH,WRAP));
        if(tab==HOME)today();
        else if(tab==PLAN)plan();
        else if(tab==YOU)you();
        else if(tab==SETTINGS)settingsPage();
        else {
            add(page,button("Back to Plan",false,()->selectTab(PLAN)),0);
            tasks();
        }
        navigation();
        LinearLayout renderedPage=page;
        androidx.core.view.OneShotPreDrawListener.add(renderedPage,()-> {if(page==renderedPage)scroll.scrollTo(0,before);});
        if(switching)tabMotion.enter(wrapper);
    }

    private int sceneHeight() {
        int viewport=getResources().getConfiguration().screenHeightDp;
        return Math.min(tab==HOME?268:247,Math.max(168,Math.round(viewport*.32f)));
    }

    private void updateLandscape() {
        String key=tab+"/"+night+"/"+motion()+"/"+sceneHeight()+"/"+localPhase;
        if(landscapeKey.equals(key))return;
        landscapeKey=key;
        backdrop.removeAllViews();
        backdrop.addView(new MistHeader(this,night,tab==YOU,tab==HOME?localPhase:null),new FrameLayout.LayoutParams(MATCH,d(sceneHeight())));
        moveLandscape(scroll.getScrollY());
    }

    private void moveLandscape(int y) {
        if(backdrop.getChildCount()==0)return;
        float distance=Math.max(0,y);
        backdrop.setTranslationY(-distance*(motion()?.76f:1f));
        backdrop.setAlpha(1f-Math.min(1f,distance/d(sceneHeight()*.73f)));
    }

    private void navigation() {
        dock.removeAllViews();
        if(tab==SETTINGS) {dock.setVisibility(View.GONE);return;}
        if(dock.getVisibility()!=View.VISIBLE) {
            dock.setVisibility(View.VISIBLE);
            root.requestApplyInsets();
        }
        dock.setBackground(fill(d(32),dark()?0xff20212d:0xffffffff,line()));
        dock.setElevation(d(5));
        LinearLayout bar=tabMotion.bar(this,dark(),motion());
        pad(bar,6,5,6,5);
        String[] labels={"Today","Plan","You"};
        String[] symbols={"home","practice","person"};
        for(int i=0;i<labels.length;i++) {
            int dest=i;
            boolean active=tab==i||i==PLAN&&tab==TASKS;
            LinearLayout cell=column();
            cell.setGravity(Gravity.CENTER);
            cell.setSelected(active);
            cell.setContentDescription(labels[i]);
            cell.setBackground(touch(d(27),Color.TRANSPARENT,Color.TRANSPARENT));
            cell.addView(icon(symbols[i],active?accent():muted(),20),new LinearLayout.LayoutParams(d(24),d(24)));
            TextView title=text(labels[i],12,active?accent():muted(),MEDIUM);
            title.setSingleLine();
            title.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            title.setGravity(Gravity.CENTER);
            title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            cell.addView(title,new LinearLayout.LayoutParams(MATCH,d(19)));
            click(cell,()->selectTab(dest));
            bar.addView(cell,new LinearLayout.LayoutParams(0,MATCH,1));
        }
        ImageView add=iconControl("plus","Add",this::addSheet);
        add.setImageDrawable(new Visuals.Icon(this,"plus",onPrimary(),24));
        add.setBackground(touch(d(25),primary(),Color.TRANSPARENT));
        ImageView voice=iconControl("mic","Voice",this::voice);
        voice.setImageDrawable(new Visuals.Icon(this,"mic",primary(),22));
        voice.setBackground(touch(d(25),soft(),Color.TRANSPARENT));
        for(ImageView action:new ImageView[]{add,voice}) {
            LinearLayout.LayoutParams b=new LinearLayout.LayoutParams(d(49),d(49));
            b.setMarginStart(d(5));
            bar.addView(action,b);
        }
        dock.addView(bar,new FrameLayout.LayoutParams(MATCH,MATCH));
    }

    private void selectTab(int selected) {
        if(tab==selected) {
            if(motion())scroll.smoothScrollTo(0,0);else scroll.scrollTo(0,0);
            return;
        }
        if(plannerInputFocused())finishPlannerInput(getCurrentFocus());
        MistFeedback.clear(content);
        if(selected==PLAN&&tab!=TASKS)dayFilter=COLLAPSED;
        tab=selected;
        if((tab==HOME||tab==YOU)&&!date.equals(LocalDate.now())) {
            date=LocalDate.now();
            connections.loadCalendar(date);
        }
        render(true,false);
    }

    private int readingDirection() {
        return root.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?-1:1;
    }
    private TextView headline(String value,int sp) {
        TextView heading=text(value,sp,ink(),MEDIUM);
        heading.setLetterSpacing(-.047f);
        heading.setLineSpacing(0,.99f);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        return heading;
    }

    private TextView capsule(String name,boolean solid,Runnable action) {
        TextView v=button(name,solid,action);
        v.setBackground(touch(d(28),solid?primary():soft(),Color.TRANSPARENT));
        v.setMinHeight(d(52));
        return v;
    }

    private final TabMotion tabMotion=new TabMotion();
    private AuraDailyBrief openBrief;

    private void dailyBrief(LocalDate selected) {
        if(openBrief!=null&&openBrief.visible())return;
        LocalDate today=LocalDate.now();
        if(selected.isAfter(today)||selected.isBefore(today.minusDays(6))) {
            render(false,true);
            return;
        }
        openBrief=new AuraDailyBrief(this,connections,selected,aiExecutor);
        openBrief.show();
    }

    void briefClosed(AuraDailyBrief panel) {
        if(openBrief==panel)openBrief=null;
    }

    private void today() {
        java.time.ZonedDateTime now=java.time.ZonedDateTime.now();
        LivingPlan day=new LivingPlan(this,store,connections,now);
        LinearLayout top=row();
        TextView stamp=text(now.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault())),16,ink(),MEDIUM);
        stamp.setSingleLine();
        stamp.setAutoSizeTextTypeUniformWithConfiguration(13,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        stamp.setGravity(Gravity.CENTER_VERTICAL);
        stamp.setMinimumHeight(d(49));
        stamp.setContentDescription(longDate(date)+". Open calendar");
        click(stamp,()->selectFilter(SECTION_CALENDAR));
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,WRAP,1);
        left.setMarginEnd(d(6));
        top.addView(stamp,left);
        top.addView(callButton(day.focus));
        add(page,top,0);

        AuraInsights.Report history=AuraInsights.local(this,date);
        AuraInsights.Day current=history.day(date);
        String name=connections.name().trim();
        String firstName=name.isEmpty()?"":name.split("\\s+")[0];
        TodayDashboard dashboard=new TodayDashboard(this,history,firstName,period.greeting,
            day.open.size(),this::dailyBrief,()->selectFilter(SECTION_TODO),
            ()->selectFilter(SECTION_HABITS));
        add(page,dashboard,14);
        AuraMemory.Suggestion routine=AuraMemory.read(this,now).suggestion;
        boolean combined=!dusk()&&routine!=null&&!routine.habit&&day.focus!=null&&day.focus.id.equals(routine.id);
        if(routine!=null)showRoutine(routine,now,combined);
        if(combined) {
            if(day.open.size()>1)add(page,plainAction("Choose another task",()->chooseFocus(day.open)),2);
        } else {
            LinearLayout main=column();
            main.setTag("priority");
            add(page,main,22);
            pad(main,1,0,1,day.open.size()>1&&!dusk()?0:8);
            LinearLayout heading=row();
            String chapter=dusk()?"This evening":day.missed?"A fresh start":dawn()?"Morning focus":"Right now";
            heading.addView(text(chapter,14,accent(),MEDIUM),new LinearLayout.LayoutParams(0,WRAP,1));
            if(day.completed>0&&!dusk()) {
                TextView wins=text(day.completed+" done",14,muted(),MEDIUM);
                click(wins,()->selectTab(YOU));
                heading.addView(wins);
            }
            add(main,heading,0);
            if(dusk())closeDay(main,day);
            else focusNow(main,day,now);
        }
        todayTimeline(day,now);
        todayHabits(current);
        if(now.getDayOfWeek()==DayOfWeek.SUNDAY||now.getDayOfWeek()==DayOfWeek.MONDAY)
            add(page,timelineRow("chart","Your week","Review",()->WeeklyReview.show(this,dark())),6);
        add(page,timelineRow("play",period.title,"Listen",this::showDailyReview),9);
    }

    private void todayHabits(AuraInsights.Day current) {
        if(current.habitsDone+current.habitsOpen==0)return;
        Store tracker=new Store(this);
        List<JSONObject> habits=tracker.active(date);
        habits=new ArrayList<>(habits);
        habits.sort(java.util.Comparator.comparing(h->tracker.done(h.optString("id"),date.toString())));
        LinearLayout head=row();
        head.addView(headline("Habits",22),new LinearLayout.LayoutParams(0,WRAP,1));
        head.addView(plainAction(current.habitsDone+" of "+habits.size()+"  →",()->selectFilter(SECTION_HABITS)));
        add(page,head,8);
        for(int i=0;i<Math.min(3,habits.size());i++) {
            JSONObject item=habits.get(i);
            boolean done=tracker.done(item.optString("id"),date.toString());
            add(page,habitRow(item,done),0);
        }
        if(habits.size()>3)add(page,plainAction("See all habits",()->selectFilter(SECTION_HABITS)),0);
    }

    private void todayTimeline(LivingPlan day,java.time.ZonedDateTime now) {
        LinearLayout head=row();
        head.addView(headline("Your day",23),new LinearLayout.LayoutParams(0,WRAP,1));
        head.addView(plainAction("Calendar  →",()->selectFilter(SECTION_CALENDAR)));
        add(page,head,12);
        List<Entry> entries=store.on(date);
        TodayRail rail=new TodayRail(this,now);
        for(Entry e:entries) {
            if(e.start==null&&(!e.event||e.done))continue;
            rail.local(e,()->showEntry(e));
        }
        for(DeviceCalendar.Occurrence e:connections.events())rail.linked(e,()->showDeviceEvent(e));
        TimePlanning.Slot free=homePlanningWindow(entries);
        if(free!=null&&!dusk())rail.free(free,()-> {
            if(taskForFreeTime(free.day)==null)edit(new Entry(null,"",free.day,free.start,free.end,"",false,false),false);
            else reviewPlan(null,free.day,free.start,false);
        });
        rail.finish(()->selectFilter(SECTION_CALENDAR),()->edit(null,true));
        add(page,rail,1);
    }

    private LinearLayout callButton(Entry focus) {
        LinearLayout call=row();
        call.setGravity(Gravity.CENTER);
        pad(call,11,5,15,5);
        call.setMinimumHeight(d(50));
        call.setBackground(touch(d(26),dark()?0xed21222e:0xedffffff,dark()?0x33ffffff:0xbbffffff));
        call.addView(MistHeader.orb(this,25),new LinearLayout.LayoutParams(d(25),d(25)));
        TextView label=text("Call Aura",15,ink(),MEDIUM);
        pad(label,7,0,0,0);
        label.setSingleLine();
        label.setAutoSizeTextTypeUniformWithConfiguration(12,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        call.addView(label);
        call.setContentDescription("Call Aura");
        call.setTooltipText("Hear your brief and talk to Aura");
        click(call,()->callAura(focus));
        return call;
    }

    private void callAura(Entry focus) {
        Intent intent=new Intent(this,EveningReviewActivity.class).putExtra("arete.call",true);
        if(focus!=null)intent.putExtra("arete.focus",focus.id);
        startActivityForResult(intent,REQUEST_AURA);
    }

    private void memorySettings() {
        AuraRoutine.settings(this,()->render(false,true));
    }

    private void showRoutine(AuraMemory.Suggestion hint,java.time.ZonedDateTime now,boolean combined) {
        LocalDate day=now.toLocalDate();
        Runnable skip=()->{AuraMemory.skip(this,hint);render(false,true);};
        if(hint.habit) {
            AuraRoutine.show(this,page,hint,"Check in",()->{
                if(day.equals(LocalDate.now())&&day.equals(date)&&!new Store(this).done(hint.id,day.toString()))
                    toggleHabit(hint.id);
                else render(false,true);
            },this::memorySettings,skip,null,null,null);
            return;
        }
        Entry task=store.find(hint.id);
        if(task==null||task.done||task.event)return;
        TimePlanning.Slot candidate=null;
        if(connections.availabilityReady(day)) {
            int minutes=taskMinutes(task);
            List<TimePlanning.Block> busy=busyTimes(store.between(day.minusDays(1),day),
                connections.events(),task.id,now.getZone());
            LocalTime open=planningHour("start",PLANNING_OPEN),close=planningHour("end",PLANNING_CLOSE);
            if(hint.preferred!=null&&hint.preferred.isAfter(open)&&hint.preferred.isBefore(close))
                candidate=TimePlanning.find(day,hint.preferred,close,now.getZone(),nextFiveMinutes(now),minutes,minutes,busy);
            if(candidate==null)
                candidate=TimePlanning.find(day,open,close,now.getZone(),nextFiveMinutes(now),minutes,minutes,busy);
        }
        TimePlanning.Slot slot=candidate;
        AuraRoutine.show(this,page,hint,slot==null?"Find a time":"Review "+clock(slot.start),()->{
            if(slot==null)reviewPlan(task,null,null,false);
            else reviewPlan(task,slot.day,slot.start,false);
        },this::memorySettings,skip,combined?()->finishFocus(task):null,()->showEntry(task),task);
    }

    private void focusNow(LinearLayout main,LivingPlan day,java.time.ZonedDateTime now) {
        Entry task=day.focus;
        String title=task!=null?task.title:day.completed>0?"All caught up.":"What matters today?";
        TextView heading=headline(title,title.length()>32?23:27);
        if(task==null)add(main,heading,8);
        else {
            LinearLayout focus=row();
            focus.addView(ItemStyle.tile(this,ItemStyle.of(task),48));
            pad(heading,12,3,4,3);
            click(heading,()->showEntry(task));
            click(focus,()->showEntry(task));
            focus.addView(heading,new LinearLayout.LayoutParams(0,WRAP,1));
            focus.addView(priorityControl(task));
            add(main,focus,8);
        }
        String context=day.contextLine;
        if(task==null&&day.completed==0&&day.upcoming.isEmpty())
            context="Pick one thing to start with. You can also tell Aura.";
        TextView hint=text(context,16,muted(),NORMAL);
        hint.setLineSpacing(d(3),1f);
        add(main,hint,10);
        LinearLayout actions=row();
        if(task==null) {
            actions.addView(capsule("Add a task",true,()->edit(null,false)),new LinearLayout.LayoutParams(MATCH,WRAP));
        } else {
            TimePlanning.Slot slot=null;
            if((day.missed||task.start==null)&&connections.availabilityReady(date)) {
                int duration=taskMinutes(task);
                slot=TimePlanning.find(date,planningHour("start",PLANNING_OPEN),planningHour("end",PLANNING_CLOSE),
                    now.getZone(),nextFiveMinutes(now),duration,duration,busyTimes(store.between(date.minusDays(1),date),
                    connections.events(),task.id,now.getZone()));
            }
            final TimePlanning.Slot suggestion=slot;
            TextView finish=capsule("Done",!day.missed,()->finishFocus(task));
            finish.setText("✓  Done");
            finish.setContentDescription("Done");
            String label=suggestion==null?"Find a time":(task.start==null?"Set for ":"Move to ")+clock(suggestion.start);
            TextView move=capsule(label,day.missed,()-> {
                if(suggestion==null)reviewPlan(task,null,null,false);
                else reviewPlan(task,suggestion.day,suggestion.start,false);
            });
            if(day.missed)pair(actions,move,finish);else pair(actions,finish,move);
        }
        add(main,actions,14);
        if(day.open.size()>1) {
            TextView change=plainAction("Choose another task",()->chooseFocus(day.open));
            add(main,change,2);
        }
    }

    private static Instant nextFiveMinutes(java.time.ZonedDateTime now) {
        // Give the user time to read and approve a proposed slot before its start.
        return now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(5-now.getMinute()%5).toInstant();
    }

    private void chooseFocus(List<Entry> open) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,headline("What comes first?",26),0);
        for(Entry entry:open) {
            add(body,timelineRow(entry.important?"sparkle":"target",entry.title,entry.date.equals(date)?"Today":longDate(entry.date),()-> {
                dialog.dismiss();
                if(entry.date.equals(LocalDate.now())) {
                    LivingPlan.rememberFirst(this,entry.id,entry.date);
                    render(true,false);
                } else reviewPlan(entry,LocalDate.now(),null,false,true);
            }),7);
        }
        showSheet(dialog,body);
    }

    private void finishFocus(Entry task) {
        CalendarStore.CompletionUndo completion=store.completeForUndo(task.id);
        if(completion==null) {render(false,true);return;}
        render(true,tab!=HOME);
        boolean allDone=store.all().stream().noneMatch(e->!e.event&&!e.done&&!e.date.isAfter(LocalDate.now()));
        MistFeedback.completed(this,content,allDone,()->{
            if(!store.undoCompletion(completion))
                Toast.makeText(this,"This task has changed. Reopen it in Plan.",Toast.LENGTH_SHORT).show();
            render(true,tab!=HOME);
        });
    }
    private void closeDay(LinearLayout main,LivingPlan day) {
        LocalDate tomorrow=date.plusDays(1);
        String title=day.completed>0?quantity(day.completed,"task")+" done.":"Time to wind down";
        add(main,headline(title,27),9);
        String status=day.open.isEmpty()?(day.completed>0?"All caught up for today.":"What will you take into tomorrow?")
            :quantity(day.open.size(),"task")+" left to decide on.";
        long overdue=day.open.stream().filter(task->task.date.isBefore(date)).count();
        if(overdue>0)status=quantity(day.open.size(),"task")+" left, including "+overdue+" overdue.";
        add(main,text(status,16,muted(),NORMAL),8);
        if(!day.open.isEmpty()) {
            add(main,text("Still on your list",14,muted(),MEDIUM),22);
            for(int i=0;i<Math.min(3,day.open.size());i++) {
                Entry task=day.open.get(i);
                LinearLayout item=row();
                item.addView(itemTile(ItemStyle.of(task),false,"Complete "+task.title,()->finishFocus(task)));
                String timing=task.date.isBefore(date)?task.date.format(DateTimeFormatter.ofPattern("d MMM",Locale.getDefault())):
                    task.start==null?"":clock(task.start);
                TextView label=text(task.title+(timing.isEmpty()?"":"  ·  "+timing),16,ink(),MEDIUM);
                label.setMinHeight(d(48));
                label.setGravity(Gravity.CENTER_VERTICAL);
                pad(label,9,0,6,0);
                click(label,()->showEntry(task));
                if(task.important)item.addView(priorityMark());
                item.addView(label,new LinearLayout.LayoutParams(0,WRAP,1));
                item.addView(plainAction("Tomorrow  →",()->reviewPlan(task,tomorrow,null,false,day.tomorrowFirst==null)));
                add(main,item,3);
            }
            if(day.open.size()>3)add(main,plainAction("All tasks",()->selectTab(TASKS)),4);
        }
        Entry selected=day.tomorrowFirst;
        if(selected!=null) {
            add(main,text("First tomorrow"+(selected.start==null?"":" at "+clock(selected.start)),15,muted(),MEDIUM),15);
            add(main,timelineRow("check",selected.title,"Edit",()->showEntry(selected)),1);
        }
        List<Entry> candidates=new ArrayList<>();
        for(Entry e:store.on(tomorrow))if(!e.done&&!e.event&&(selected==null||!e.id.equals(selected.id)))candidates.add(e);
        if(selected==null) {
            if(!candidates.isEmpty())add(main,text("First tomorrow",14,muted(),MEDIUM),19);
            for(int i=0;i<Math.min(2,candidates.size());i++) {
                Entry item=candidates.get(i);
                LinearLayout action=timelineRow("target",item.title,item.date.equals(tomorrow)?"Pick":"Move",()->setFirst(item,tomorrow));
                pad(action,14,3,13,3);
                action.setBackground(touch(d(20),soft(),line()));
                add(main,action,9);
            }
        }
        Runnable create=()->edit(new Entry(null,"",tomorrow,null,null,"",false,false),false,null,null,true);
        if(selected!=null||candidates.size()>2) {
            add(main,capsule(selected!=null?"Change first task":"See all choices",false,()-> {
                LinearLayout body=column();
                Dialog dialog=sheet(body);
                add(body,headline("First tomorrow",26),0);
                for(Entry e:candidates)add(body,timelineRow("target",e.title,e.date.equals(tomorrow)?"Pick":"Move",()-> {
                    dialog.dismiss();
                    setFirst(e,tomorrow);
                }),4);
                add(body,capsule("New task for tomorrow",true,()-> {dialog.dismiss();create.run();}),12);
                showSheet(dialog,body);
            }),13);
        } else add(main,capsule("New task for tomorrow",candidates.isEmpty(),create),14);
    }

    private void setFirst(Entry task,LocalDate tomorrow) {
        if(!tomorrow.equals(LocalDate.now().plusDays(1))) {render(false,false);return;}
        if(!task.date.equals(tomorrow)) {
            reviewPlan(task,tomorrow,null,false,true);
            return;
        }
        LivingPlan.rememberFirst(this,task.id,tomorrow);
        render(true,false);
    }

    private TextView plainAction(String label,Runnable action) {
        TextView link=text(label,14,accent(),MEDIUM);
        link.setGravity(Gravity.CENTER);
        link.setMinHeight(d(48));
        link.setMinWidth(d(48));
        link.setBackground(touch(d(22),Color.TRANSPARENT,Color.TRANSPARENT));
        click(link,action);
        return link;
    }

    private void separator(LinearLayout parent) {
        View lineView=new View(this);
        lineView.setBackgroundColor(line());
        parent.addView(lineView,new LinearLayout.LayoutParams(MATCH,Math.max(1,d(.6f))));
    }

    private LinearLayout timelineRow(String symbol,String label,String detail,Runnable action) {
        LinearLayout line=row();
        line.setMinimumHeight(d(50));
        line.setBackground(touch(d(16),Color.TRANSPARENT,Color.TRANSPARENT));
        line.addView(icon(symbol,accent(),19),new LinearLayout.LayoutParams(d(23),d(28)));
        TextView title=text(label,16,ink(),MEDIUM);
        pad(title,10,6,9,6);
        line.addView(title,new LinearLayout.LayoutParams(0,WRAP,1));
        TextView value=text(detail,14,muted(),MEDIUM);
        value.setMaxWidth(d(114));
        line.addView(value);
        click(line,action);
        return line;
    }

    private int headerHeight() {
        return Math.max(106,Math.min(156,Math.round(getResources().getConfiguration().screenHeightDp*.185f)));
    }

    private ImageView headerControl(String symbol,String label,Runnable action) {
        ImageView control=iconControl(symbol,label,action);
        control.setBackground(touch(d(24),dark()?0x29ffffff:0x99ffffff,dark()?0x2affffff:0xc0ffffff));
        return control;
    }

    private void you() {
        LinearLayout header=row();
        header.setMinimumHeight(d(headerHeight()));
        LinearLayout profile=row();
        String name=connections.name().trim();
        int size=getResources().getConfiguration().screenWidthDp<360?56:68;
        profile.addView(ProfileUi.avatar(this,name,Color.WHITE,Color.TRANSPARENT),new LinearLayout.LayoutParams(d(size),d(size)));
        LinearLayout words=column();
        pad(words,14,5,6,5);
        TextView title=headline(name.isEmpty()?"Your profile":name,name.length()>23?24:35);
        add(words,title,0);
        add(words,text("View profile",14,ink(),NORMAL),4);
        profile.addView(words,new LinearLayout.LayoutParams(0,WRAP,1));
        click(profile,()->AreteProfileActivity.open(this));
        header.addView(profile,new LinearLayout.LayoutParams(0,WRAP,1));
        header.addView(headerControl("settings","Settings",this::settings),new LinearLayout.LayoutParams(d(48),d(48)));
        add(page,header,0);

        WeeklyReview.Summary week=WeeklyReview.summary(this);
        LinearLayout heading=row();
        heading.setMinimumHeight(d(48));
        heading.addView(text("This week",19,ink(),MEDIUM),new LinearLayout.LayoutParams(0,WRAP,1));
        heading.addView(text(week.activeDays()==0?"Review":(week.completed+week.checkedIn)+" done",14,muted(),NORMAL));
        heading.addView(icon("next",muted(),17),new LinearLayout.LayoutParams(d(22),d(24)));
        click(heading,()->WeeklyReview.show(this,dark()));
        add(page,heading,6);
        LinearLayout recap=column();
        recap.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        List<Entry> all=store.all();
        Store tracking=new Store(this);
        add(page,new MistWeek(this,week,historyIndex,index->{
            historyIndex=index;
            recapDay(recap,week,all,tracking);
            if(motion())reveal(recap,0);
        }),5);
        recapDay(recap,week,all,tracking);
        add(page,recap,18);
        String insight=week.habitHighlight();
        if(insight.isEmpty())insight=week.highPoint();
        if(!insight.isEmpty()) {
            LinearLayout note=column();
            note.setBackground(touch(d(21),soft(),Color.TRANSPARENT));
            pad(note,16,14,16,14);
            add(note,text("Your week",14,accent(),MEDIUM),0);
            add(note,text(insight,15,ink(),NORMAL),4);
            click(note,()->WeeklyReview.show(this,dark()));
            add(page,note,10);
        }
        LocalDate today=LocalDate.now();
        int finished=0;
        java.util.Set<LocalDate> active=new java.util.HashSet<>();
        for(Entry task:all)if(task.done&&task.completedOn!=null&&!task.completedOn.isBefore(today.withDayOfMonth(1))
                &&!task.completedOn.isAfter(today)) {
            finished++;
            active.add(task.completedOn);
        }
        for(LocalDate day=today.withDayOfMonth(1);!day.isAfter(today);day=day.plusDays(1)) {
            for(JSONObject habit:tracking.active(day))if(tracking.done(habit.optString("id"),day.toString())) {
                active.add(day);
                finished++;
            }
        }
        if(finished>0) {
            String month=today.format(DateTimeFormatter.ofPattern("MMMM",Locale.getDefault()));
            String tally=finished+" done across "+quantity(active.size(),"day");
            add(page,text(month+"  ·  "+tally,14,muted(),MEDIUM),16);
            if(active.size()>=7)add(page,text("✦  "+active.size()+" active days this month",14,accent(),MEDIUM),5);
        }
        add(page,profileLink("aura",period.title,this::showDailyReview),15);
        add(page,profileLink("repeat","My habits",()->selectFilter(SECTION_HABITS)),0);
        add(page,profileLink("health","Calendar & health",this::connectionsSettings),0);
        add(page,profileLink("membership","Membership",this::showMembership),0);
        add(page,profileLink("settings","All settings",this::settings),0);
    }

    private void recapDay(LinearLayout recap,WeeklyReview.Summary week,List<Entry> all,Store tracking) {
        recap.removeAllViews();
        LocalDate chosen=week.start.plusDays(historyIndex);
        String when=historyIndex==6?"Today":chosen.format(DateTimeFormatter.ofPattern("EEE, d MMM"));
        List<String> titles=new ArrayList<>();
        for(Entry entry:all)if(entry.done&&chosen.equals(entry.completedOn))titles.add(entry.title);
        for(JSONObject habit:tracking.active(chosen))
            if(tracking.done(habit.optString("id"),chosen.toString()))titles.add(habit.optString("name"));
        add(recap,headline(titles.isEmpty()&&historyIndex==6?"Today’s recap":when+(titles.isEmpty()?"":"  ·  "+titles.size()+" done"),22),0);
        if(titles.isEmpty())add(recap,text(historyIndex==6?"Finished tasks and habit check-ins will appear here.":
            "No check-ins or completed tasks on this day.",15,muted(),NORMAL),8);
        for(int i=0;i<Math.min(titles.size(),3);i++) {
            TextView label=text("✓   "+titles.get(i),15,muted(),NORMAL);
            add(recap,label,7);
        }
        if(titles.size()>3)add(recap,plainAction("See all "+titles.size(),()->{
            LinearLayout body=column();
            Dialog dialog=sheet(body);
            add(body,headline(when,23),0);
            for(String name:titles)add(body,text("✓   "+name,16,ink(),NORMAL),10);
            add(body,button("Close",false,dialog::dismiss),15);
            showSheet(dialog,body);
        }),0);
        pad(recap,0,0,0,10);
    }

    private LinearLayout profileLink(String symbol,String label,Runnable open) {
        LinearLayout link=row();
        link.setMinimumHeight(d(59));
        link.setBackground(touch(d(16),Color.TRANSPARENT,Color.TRANSPARENT));
        link.addView(symbol.equals("aura")?MistHeader.orb(this,22):icon(symbol,ink(),22),
            new LinearLayout.LayoutParams(d(23),d(23)));
        TextView title=text(label,17,ink(),MEDIUM);
        pad(title,14,7,4,7);
        title.setLetterSpacing(-.02f);
        link.addView(title,new LinearLayout.LayoutParams(0,WRAP,1));
        link.addView(icon("next",muted(),17),new LinearLayout.LayoutParams(d(20),d(24)));
        click(link,open);
        return link;
    }


    private void healthMetrics(LinearLayout body) {
        HealthTilesData.Snapshot health=connections.health();
        if(health.steps==null&&health.sleepMinutes==null&&health.exerciseMinutes==null)return;
        LinearLayout metrics=row();
        metric(metrics,"walk","Steps",health.steps==null?"—":java.text.NumberFormat.getIntegerInstance().format(health.steps),
            dark()?0xff96dcff:0xff166080);
        metric(metrics,"moon","Sleep",health.sleepMinutes==null?"—":minutes(health.sleepMinutes),lilac());
        metric(metrics,"workout","Workout",health.exerciseMinutes==null?"—":minutes(health.exerciseMinutes),
            dark()?0xff8fe1cc:0xff246e61);
        add(body,metrics,18);
    }

    /** Glanceable values belong to the displayed date, even when browsing another week. */
    private String[] sectionHints(List<Entry> entries) {
        String[] hints={"","","","","",""};
        int tasks=0,done=0,meetings=0,important=0;
        java.util.Set<String> marked=importantOccurrences();
        LocalTime next=null;
        LocalTime earliest=date.equals(LocalDate.now())?LocalTime.now().truncatedTo(ChronoUnit.MINUTES):LocalTime.MIN;
        for(Entry entry:entries) {
            if(entry.important)important++;
            if(entry.event)meetings++;
            else if(entry.done)done++;
            else tasks++;
            if(!entry.done&&entry.start!=null&&!entry.start.isBefore(earliest)&&(next==null||entry.start.isBefore(next)))next=entry.start;
        }
        for(DeviceCalendar.Occurrence event:connections.events()) {
            if(marked.contains(event.key()))important++;
            meetings++;
            if(!event.allDay&&date.equals(event.startDate)&&event.start!=null&&!event.start.isBefore(earliest)
                &&(next==null||event.start.isBefore(next)))next=event.start;
        }
        // Short counts keep long titles from reflowing the rows above Calendar.
        if(important>0)hints[SECTION_IMPORTANT]=important+" marked";
        if(tasks>0)hints[SECTION_TODO]=tasks+" open";
        if(tasks==0&&done>0)hints[SECTION_TODO]="All done";
        if(meetings>0)hints[SECTION_MEETINGS]=quantity(meetings,"event");
        if(next!=null)hints[SECTION_CALENDAR]=(date.equals(LocalDate.now())?"Next · ":"")+clock(next);
        else if(!entries.isEmpty()||meetings>0)hints[SECTION_CALENDAR]=quantity(meetings+tasks+done,"item");
        Store tracking=new Store(this);
        List<JSONObject> habits=tracking.active(date);
        int checks=0;
        for(JSONObject habit:habits)if(tracking.done(habit.optString("id"),date.toString()))checks++;
        if(!habits.isEmpty())hints[SECTION_HABITS]=checks+" of "+habits.size();
        return hints;
    }

    private void plan() {
        LinearLayout header=row();
        header.setMinimumHeight(d(headerHeight()));
        LinearLayout when=column();
        TextView planTitle=headline("Plan",48);
        planTitle.setMaxLines(1);
        planTitle.setAutoSizeTextTypeUniformWithConfiguration(24,48,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        add(when,planTitle,0);
        TextView stamp=text(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault())),14,ink(),NORMAL);
        stamp.setAlpha(.82f);
        stamp.setMaxLines(1);
        stamp.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        stamp.setContentDescription(longDate(date)+". Choose date");
        add(when,stamp,5);
        click(when,()->pickDate(date,this::setDate));
        header.addView(when,new LinearLayout.LayoutParams(0,WRAP,1));
        planStamp=stamp;
        planReset=column();
        add(planReset,plainAction("Back to today",()->setDate(LocalDate.now())),0);
        add(planReset,plainAction("Reset Plan",()->{dayFilter=COLLAPSED;setDate(LocalDate.now());}),0);
        planReset.setVisibility(date.equals(LocalDate.now())?View.INVISIBLE:View.VISIBLE);
        header.addView(planReset,new LinearLayout.LayoutParams(d(110),WRAP));
        header.addView(headerControl("search","Search",this::search),new LinearLayout.LayoutParams(d(48),d(48)));
        add(page,header,0);

        List<Entry> entries=store.on(date);
        String[] hints=sectionHints(entries);
        for(int i=0;i<HOME_SECTIONS.length;i++) {
            sectionRows[i]=sectionRow(i,hints[i]);
            add(page,sectionRows[i],0);
        }
        if(dayFilter!=COLLAPSED)insertSection(entries,false);
    }

    private int sectionColor(int section) {
        return switch(section) {
            case SECTION_IMPORTANT -> dark()?0xffff9865:0xffca5835;
            case SECTION_TODO -> dark()?0xff8da7ff:0xff385cdc;
            case SECTION_CALENDAR -> dark()?0xffcc9def:0xff9254bb;
            case SECTION_HABITS -> dark()?0xff7ad3b4:0xff18836b;
            case SECTION_MEETINGS -> dark()?0xff71cae7:0xff28718e;
            default -> accent();
        };
    }

    private LinearLayout sectionRow(int index,String hint) {
        String[] marks={"star","todo","calendar","repeat","people","aura"};
        LinearLayout header=row();
        int height=Math.min(78,Math.max(56,Math.round((getResources().getConfiguration().screenHeightDp-headerHeight()-158)/6f)));
        header.setMinimumHeight(d(height));
        header.setBackground(touch(d(17),Color.TRANSPARENT,Color.TRANSPARENT));
        header.addView(index==SECTION_AI?MistHeader.orb(this,25):icon(marks[index],sectionColor(index),26),
            new LinearLayout.LayoutParams(d(27),d(27)));
        TextView name=text(HOME_SECTIONS[index],19,ink(),NORMAL);
        name.setLetterSpacing(-.027f);
        pad(name,12,8,5,8);
        header.addView(name,new LinearLayout.LayoutParams(0,WRAP,1));
        if(index==SECTION_AI)header.addView(icon("wave",accent(),22),new LinearLayout.LayoutParams(d(23),d(24)));
        else {
            TextView summary=text(hint,13,muted(),NORMAL);
            sectionSummaries[index]=summary;
            summary.setHorizontallyScrolling(false);
            summary.setMaxLines(1);
            summary.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            int room=getResources().getConfiguration().screenWidthDp;
            summary.setMaxWidth(d(Math.max(65,Math.min(168,room*.36f))));
            if(getResources().getConfiguration().fontScale<1.36f)header.addView(summary);
            else name.setContentDescription(HOME_SECTIONS[index]+", "+hint);
        }
        header.addView(icon("down",muted(),16),new LinearLayout.LayoutParams(d(29),d(26)));
        click(header,()->selectFilter(dayFilter==index?COLLAPSED:index));
        setExpanded(header,index==dayFilter,false);
        return header;
    }

    private void setExpanded(LinearLayout header,boolean open,boolean animate) {
        TextView label=(TextView)header.getChildAt(1);
        label.setTypeface(open?MEDIUM:NORMAL);
        label.setTextColor(open?accent():ink());
        View chevron=header.getChildAt(header.getChildCount()-1);
        chevron.animate().cancel();
        if(animate&&motion())chevron.animate().rotation(open?180:0).setInterpolator(EASE).setDuration(235).start();
        else chevron.setRotation(open?180:0);
        androidx.core.view.ViewCompat.setStateDescription(header,open?"Expanded":"Collapsed");
    }

    private void showDailyReview() {
        startActivity(new Intent(this,EveningReviewActivity.class));
    }

    private void selectFilter(int filter) {
        if(plannerInputFocused())finishPlannerInput(getCurrentFocus());
        if(tab!=PLAN) {
            tab=PLAN;
            dayFilter=filter;
            render(true,false);
        } else if(dayFilter!=filter) {
            int previous=dayFilter;
            if(previous!=COLLAPSED)setExpanded(sectionRows[previous],false,true);
            releaseCalendar();
            if(homeAgenda!=null)page.removeView(homeAgenda);
            homeAgenda=null;
            dateGestures=null;
            briefGestures=null;
            agendaCard=null;
            briefingCard=null;
            dayFilter=filter;
            if(filter!=COLLAPSED) {
                setExpanded(sectionRows[filter],true,true);
                insertSection(store.on(date),true);
            }
            if(motion()) {
                int first=filter==COLLAPSED?previous:filter;
                for(int i=first+1;i<sectionRows.length;i++) {
                    View row=sectionRows[i];
                    row.animate().cancel();
                    row.setTranslationY(d(filter==COLLAPSED?21:-21));
                    row.animate().translationY(0).setDuration(245).setInterpolator(EASE).start();
                }
            }
        }
        if(filter!=COLLAPSED)bringSectionIntoView();
        else if(motion())scroll.smoothScrollTo(0,0);
        else scroll.scrollTo(0,0);
    }

    private void insertSection(List<Entry> entries,boolean animate) {
        homeAgenda=column();
        pad(homeAgenda,0,0,0,16);
        page.addView(homeAgenda,page.indexOfChild(sectionRows[dayFilter])+1,new LinearLayout.LayoutParams(MATCH,WRAP));
        renderSection(entries);
        if(animate&&motion()) {
            homeAgenda.setAlpha(0f);
            homeAgenda.setTranslationY(-d(10));
            homeAgenda.animate().alpha(1).translationY(0).setDuration(255).setInterpolator(EASE).start();
        }
    }

    private void bringSectionIntoView() {
        LinearLayout agenda=homeAgenda;
        if(agenda==null)return;
        View heading=sectionRows[dayFilter];
        androidx.core.view.OneShotPreDrawListener.add(agenda,()-> {
            if(homeAgenda!=agenda)return;
            int top=Math.max(0,heading.getTop()-d(7));
            int bottom=agenda.getBottom()+d(92)-scroll.getHeight();
            int target=Math.min(top,Math.max(bottom,scroll.getScrollY()));
            if(motion())scroll.smoothScrollTo(0,Math.max(0,target));
            else scroll.scrollTo(0,Math.max(0,target));
        });
    }

    private void openHomeSection(int section) {selectFilter(section);}

    private void renderSection(List<Entry> entries) {
        if(homeAgenda==null)return;
        homeAgenda.removeAllViews();
        dateGestures=null;
        briefGestures=null;
        agendaCard=null;
        briefingCard=null;
        switch(dayFilter) {
            case SECTION_CALENDAR:
                calendar(homeAgenda,entries);
                break;
            case SECTION_TODO:
                todoSection(homeAgenda,entries);
                break;
            case SECTION_HABITS:
                habitsSection(homeAgenda);
                break;
            case SECTION_MEETINGS:
                meetingsSection(homeAgenda,entries);
                break;
            case SECTION_AI:
                planner(homeAgenda,entries);
                break;
            default:
                importantSection(homeAgenda,entries);
        }
    }

    private void importantSection(LinearLayout panel,List<Entry> entries) {
        java.util.Set<String> marked=importantOccurrences();
        boolean hasItems=false;
        for(Entry item:entries)if(item.important) {
            add(panel,entryRow(item,false),7);
            hasItems=true;
        }
        for(DeviceCalendar.Occurrence event:connections.events())if(marked.contains(event.key())) {
            add(panel,deviceRow(event),7);
            hasItems=true;
        }
        if(!hasItems) {
            if(entries.isEmpty()&&connections.events().isEmpty())
                MistFeedback.empty(this,panel,"important","Add a priority",()->edit(null,false,null,null,false,false,null,true));
            else MistFeedback.empty(this,panel,"important",()->pickPriority(entries));
        }
    }

    private void pickPriority(List<Entry> entries) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,headline("Choose a priority",25),0);
        for(Entry item:entries)add(body,quickAction(item.event?"calendar":"todo",item.title,()->{
            dialog.dismiss();
            if(store.find(item.id)!=null)store.setImportant(item.id,true);
            render(false,true);
        }),5);
        for(DeviceCalendar.Occurrence event:connections.events())add(body,quickAction("calendar",event.title,()->{
            dialog.dismiss();
            setOccurrenceImportant(event,true);
            render(false,true);
        }),5);
        add(body,button("Cancel",false,dialog::dismiss),12);
        showSheet(dialog,body);
    }

    private void todoSection(LinearLayout panel,List<Entry> entries) {
        if(entries.stream().noneMatch(e->!e.event)) {
            MistFeedback.empty(this,panel,"tasks",()->edit(null,false));
            add(panel,plainAction("View all tasks",()->selectTab(TASKS)),8);
            return;
        }
        sectionTitle(panel,"New task",()->edit(null,false));
        boolean hasOpen=false;
        for(Entry item:entries)if(!item.event&&!item.done) {
            add(panel,entryRow(item,false),7);
            hasOpen=true;
        }
        if(!hasOpen)emptyPlan(panel,"check","You’re caught up for this day.","Add a task when you’re ready.");
        boolean hasDone=false;
        for(Entry item:entries)if(!item.event&&item.done) {
            if(!hasDone)add(panel,text("Completed",15,muted(),MEDIUM),15);
            add(panel,entryRow(item,false),7);
            hasDone=true;
        }
        add(panel,plainAction("View all tasks",()->selectTab(TASKS)),8);
    }

    private void habitsSection(LinearLayout panel) {
        Store tracking=new Store(this);
        List<JSONObject> habits=tracking.active(date);
        if(habits.isEmpty())MistFeedback.empty(this,panel,"habits",()->editHabit(null,""));
        else sectionTitle(panel,"New habit",()->editHabit(null,""));
        for(JSONObject habit:habits) {
            add(panel,habitRow(habit,tracking.done(habit.optString("id"),date.toString())),7);
        }
        List<JSONObject> archived=new ArrayList<>();
        for(JSONObject habit:Store.items(tracking.get("habits")))if(isArchived(habit))archived.add(habit);
        if(!archived.isEmpty())add(panel,button("Archived habits",false,()->showArchivedHabits(archived)),12);
    }

    private boolean isArchived(JSONObject habit) {
        String end=habit.optString("end");
        return DailyMath.validDate(end)&&end.compareTo(Store.today())<=0;
    }

    private void showArchivedHabits(List<JSONObject> habits) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Archived habits",27,ink(),TITLE),0);
        for(JSONObject habit:habits) {
            TextView item=button(habit.optString("name"),false,()-> {dialog.dismiss();editHabit(habit,"");});
            item.setContentDescription("Edit archived habit "+habit.optString("name"));
            add(body,item,8);
        }
        add(body,button("Close",false,dialog::dismiss),12);
        showSheet(dialog,body);
    }

    private void meetingsSection(LinearLayout panel,List<Entry> entries) {
        Runnable addMeeting=()->edit(null,true,null,null,false,true);
        if(entries.stream().noneMatch(e->e.event)&&connections.events().isEmpty()) {
            MistFeedback.empty(this,panel,"meetings",addMeeting);
            return;
        }
        sectionTitle(panel,"New meeting",addMeeting);
        for(Entry item:entries)if(item.event)add(panel,entryRow(item,false),7);
        for(DeviceCalendar.Occurrence event:connections.events())add(panel,deviceRow(event),7);
    }

    private void emptyPlan(LinearLayout parent,String symbol,String title,String detail) {
        LinearLayout empty=row();
        pad(empty,14,17,14,17);
        empty.setBackground(fill(d(21),soft(),Color.TRANSPARENT));
        empty.addView(icon(symbol,accent(),23),new LinearLayout.LayoutParams(d(27),d(35)));
        LinearLayout copy=column();
        pad(copy,12,0,0,0);
        add(copy,text(title,15,ink(),MEDIUM),0);
        add(copy,text(detail,13,muted(),NORMAL),3);
        empty.addView(copy,new LinearLayout.LayoutParams(0,WRAP,1));
        add(parent,empty,6);
    }

    private void sectionTitle(LinearLayout panel,String action,Runnable run) {
        TextView create=plainAction(action,run);
        create.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        create.setCompoundDrawablesRelative(new Visuals.Icon(this,"plus",accent(),18),null,null,null);
        create.setCompoundDrawablePadding(d(10));
        pad(create,10,0,4,0);
        add(panel,create,0);
    }

    private void briefingSummary(LinearLayout block,List<Entry> entries) {
        int meetings=connections.events().size(),tasks=0,habits=0;
        for(Entry item:entries) {
            if(item.event)meetings++;
            else if(!item.done)tasks++;
        }
        Store tracker=new Store(this);
        for(JSONObject habit:tracker.active(date))
            if(!tracker.done(habit.optString("id"),date.toString()))habits++;
        maybeRefreshBriefing();
        String statement=dayWording(meetings,tasks,habits);
        TimePlanning.Slot free=homePlanningWindow(entries);
        String slot=free==null?"":freeWindowLabel(free);
        if(free!=null)statement+=" "+slot+".";
        TextView summary=text("",17,muted(),NORMAL);
        String meetingsLabel=quantity(meetings,"meeting"),tasksLabel=quantity(tasks,"open task");
        String habitsLabel=quantity(habits,"habit left");
        android.text.SpannableString linked=new android.text.SpannableString(emphasis(statement,meetingsLabel,tasksLabel,habitsLabel,slot));
        briefingLink(linked,meetingsLabel,()->openHomeSection(SECTION_MEETINGS));
        briefingLink(linked,tasksLabel,()->openHomeSection(SECTION_TODO));
        briefingLink(linked,habitsLabel,()->openHomeSection(SECTION_HABITS));
        if(free!=null)briefingLink(linked,slot,()->reviewPlan(null,free.day,null,false));
        summary.setText(linked);
        summary.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        summary.setHighlightColor(dark()?0x3346acda:0x2842347f);
        summary.setLineSpacing(d(3),1f);
        for(String action:new String[]{"Meetings","To-do","Habits"}) {
            int section=action.equals("Meetings")?SECTION_MEETINGS:action.equals("To-do")?SECTION_TODO:SECTION_HABITS;
            androidx.core.view.ViewCompat.addAccessibilityAction(summary,"Open "+action,(view,args)-> {
                openHomeSection(section);
                return true;
            });
        }
        if(free!=null)androidx.core.view.ViewCompat.addAccessibilityAction(summary,"Use this free time",(view,args)-> {
            reviewPlan(null,free.day,null,false);
            return true;
        });
        add(block,summary,9);
    }

    private void briefingLink(android.text.SpannableString summary,String phrase,Runnable open) {
        int position=summary.toString().indexOf(phrase);
        if(position<0)return;
        summary.setSpan(new android.text.style.ClickableSpan() {
            @Override public void onClick(View view) {open.run();}
            @Override public void updateDrawState(android.text.TextPaint paint) {
                paint.setColor(ink());
                paint.setUnderlineText(true);
            }
        },position,position+phrase.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private CharSequence emphasis(String content,String... phrases) {
        android.text.SpannableString value=new android.text.SpannableString(content);
        for(String phrase:phrases)if(!phrase.isEmpty()) {
            int start=content.indexOf(phrase);
            if(start<0)continue;
            int end=start+phrase.length();
            value.setSpan(new android.text.style.ForegroundColorSpan(ink()),start,end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            value.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),start,end,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return value;
    }

    private GradientDrawable panelGradient(int radius,int one,int two,int three,int edge) {
        GradientDrawable result=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{one,two,three});
        result.setCornerRadius(d(radius));
        result.setStroke(Math.max(1,d(.5f)),edge);
        return result;
    }

    private String dayWording(int meetings,int tasks,int habits) {
        String a=quantity(meetings,"meeting"),b=quantity(tasks,"open task"),c=quantity(habits,"habit left");
        int dailyTone=date.toString().equals(briefingPreferences().getString("date",""))
            ?briefingPreferences().getInt("tone",0):date.getDayOfYear();
        switch(Math.floorMod(dailyTone,4)) {
            case 1:return "On the agenda: "+a+", "+b+" and "+c+".";
            case 2:return "Your day includes "+a+". You have "+b+" and "+c+".";
            case 3:return "On your calendar, "+a+". You also have "+b+" and "+c+".";
            default:return "You have "+a+", "+b+" and "+c+".";
        }
    }

    private String quantity(int amount,String singular) {
        if(singular.equals("habit left"))return amount+" "+(amount==1?"habit left":"habits left");
        return amount+" "+singular+(amount==1?"":"s");
    }

    private android.content.SharedPreferences briefingPreferences() {
        return getSharedPreferences("arete_ai_brief",MODE_PRIVATE);
    }

    private boolean shouldRefreshBriefing() {
        android.content.SharedPreferences preferences=briefingPreferences();
        return !wordingInProgress&&date.equals(LocalDate.now())&&preferences.getBoolean("automatic",true)
            &&!date.toString().equals(preferences.getString("date",""))
            &&System.currentTimeMillis()>=preferences.getLong("retryAfter",0)
            &&CalendarAi.configured(this);
    }

    private void maybeRefreshBriefing() {
        if(pendingBrief!=null||!shouldRefreshBriefing())return;
        pendingBrief=()-> {
            pendingBrief=null;
            if(tab!=PLAN||!shouldRefreshBriefing())return;
            refreshDailyBriefing();
        };
        root.postDelayed(pendingBrief,900);
    }

    private void refreshDailyBriefing() {
        int meetings=connections.events().size(),tasks=0,habits=0;
        for(Entry item:store.on(date))if(item.event)meetings++;else if(!item.done)tasks++;
        Store tracking=new Store(this);
        for(JSONObject habit:tracking.active(date))if(!tracking.done(habit.optString("id"),date.toString()))habits++;
        wordingInProgress=true;
        LocalDate selected=date;
        ZoneId zone=ZoneId.systemDefault();
        android.content.SharedPreferences preferences=briefingPreferences();
        preferences.edit().putLong("retryAfter",System.currentTimeMillis()+900_000).apply();
        int previous=preferences.getInt("tone",-1);
        String request="Select a short briefing tone for "+meetings+" meetings, "+tasks+" open tasks and "+habits+
            " remaining habits. Answer exactly one letter: A direct, B concise, C warm, D reflective. Return no draft."+
            (previous<0||previous>3?"":" Prefer a tone other than "+(char)('A'+previous)+".");
        aiExecutor.execute(()-> {
            int result=-1;
            try {
                String letter=CalendarAi.ask(this,request,selected,zone).trim().toUpperCase(Locale.ROOT);
                if(letter.matches("[A-D][.]?"))result=letter.charAt(0)-'A';
            } catch(java.io.IOException ignored) {}
            int tone=result==previous&&result>=0?(result+1)%4:result;
            runOnUiThread(()-> {
                if(isDestroyed())return;
                wordingInProgress=false;
                if(tone<0||!preferences.getBoolean("automatic",true)||!CalendarAi.configured(this))return;
                preferences.edit().putString("date",selected.toString()).putInt("tone",tone).remove("retryAfter").apply();
                if(tab==PLAN&&date.equals(selected)&&!plannerInputFocused())render(false,true);
            });
        });
    }

    private void metric(LinearLayout group,String symbol,String label,String value,int tint) {
        LinearLayout part=row();
        part.setMinimumHeight(d(38));
        part.addView(icon(symbol,tint,15),new LinearLayout.LayoutParams(d(18),d(23)));
        String content=value.equals("—")?label+" —":symbol.equals("walk")?value+" steps":
            symbol.equals("moon")?value+" sleep":value+" workout";
        TextView summary=text(content,12,ink(),MEDIUM);
        summary.setMaxLines(1);
        summary.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        summary.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams labelSize=new LinearLayout.LayoutParams(0,d(24),1);
        labelSize.leftMargin=d(3);
        summary.setGravity(Gravity.CENTER_VERTICAL);
        part.addView(summary,labelSize);
        part.setContentDescription(label+(value.equals("—")?" unavailable":", "+value));
        click(part,connections::connectHealth);
        group.addView(part,new LinearLayout.LayoutParams(0,WRAP,1));
    }

    private String minutes(long value) {
        return value<60?value+" min":value/60+"h "+value%60+"m";
    }

    private void screenTop(String heading,String detail) {
        LinearLayout header=row();
        LinearLayout words=column();
        add(words,text(heading,37,ink(),TITLE),0);
        add(words,text(detail,14,muted(),NORMAL),5);
        header.addView(words,new LinearLayout.LayoutParams(0,WRAP,1));
        header.addView(iconControl("settings","Settings",this::settings),new LinearLayout.LayoutParams(d(48),d(48)));
        add(page,header,16);
    }

    private void calendar(LinearLayout panel,List<Entry> entries) {
        FrameLayout hero=new FrameLayout(this);
        hero.setBackground(fill(d(32),soft(),Color.TRANSPARENT));
        hero.setClipToOutline(true);
        hero.addView(new MistHeader(this,dark(),false),new FrameLayout.LayoutParams(MATCH,MATCH));
        dateGestures=hero;
        GestureDeck deck=new GestureDeck(new GestureAction() {
            @Override public void run(int sign) {moveDate(sign);}
        },false);
        deck.setOrientation(LinearLayout.VERTICAL);
        pad(deck,13,13,13,14);
        LinearLayout heading=row();
        LinearLayout month=column();
        monthTitle=headline("",30);
        monthTitle.setLetterSpacing(-.045f);
        monthTitle.setMaxLines(1);
        monthTitle.setAutoSizeTextTypeUniformWithConfiguration(15,30,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        monthTitle.setMinHeight((int)Math.ceil(monthTitle.getLineHeight()));
        click(monthTitle,()->pickDate(date,this::setDate));
        add(month,monthTitle,0);
        yearTitle=text("",14,muted(),MEDIUM);
        add(month,yearTitle,3);
        heading.addView(month,new LinearLayout.LayoutParams(0,WRAP,1));
        ImageView create=iconControl("plus","Add task or event",this::addSheet);
        create.setBackground(touch(d(19),primary(),Color.TRANSPARENT));
        create.setImageDrawable(new Visuals.Icon(this,"plus",onPrimary(),25));
        heading.addView(create,new LinearLayout.LayoutParams(d(48),d(48)));
        add(deck,heading,0);
        calendarGrid=new PlanGrid(this,this::setDate);
        add(deck,calendarGrid,14);
        LinearLayout period=row();
        previousPeriod=iconControl("back","Previous week",()->moveDate(-1));
        period.addView(previousPeriod,new LinearLayout.LayoutParams(d(48),d(48)));
        range=button("",false,()->{
            fullMonth=!fullMonth;
            refreshCalendar(0);
        });
        period.addView(range,new LinearLayout.LayoutParams(0,d(48),1));
        nextPeriod=iconControl("arrow","Next week",()->moveDate(1));
        period.addView(nextPeriod,new LinearLayout.LayoutParams(d(48),d(48)));
        add(deck,period,3);

        hero.addView(deck,new FrameLayout.LayoutParams(MATCH,WRAP));
        add(panel,hero,0);
        calendarTail=column();
        add(panel,calendarTail,0);
        bindGrid(0);
        calendarAgenda(calendarTail,entries);
    }

    private void releaseCalendar() {
        calendarGrid=null;
        calendarTail=null;
        monthTitle=yearTitle=range=null;
        previousPeriod=nextPeriod=null;
        calendarTouch=calendarPending=false;
    }

    private boolean calendarShowing() {
        return tab==PLAN&&dayFilter==SECTION_CALENDAR&&calendarGrid!=null&&calendarGrid.isAttachedToWindow();
    }

    private void bindGrid(int direction) {
        String label=date.format(DateTimeFormatter.ofPattern("LLLL",Locale.getDefault()));
        monthTitle.setText(label);
        monthTitle.setContentDescription(label+" "+date.getYear()+". Choose date");
        yearTitle.setText(String.format(Locale.getDefault(),"%d",date.getYear()));
        previousPeriod.setContentDescription(fullMonth?"Previous month":"Previous week");
        nextPeriod.setContentDescription(fullMonth?"Next month":"Next week");
        range.setText(fullMonth?"Show week":"Show month");
        calendarGrid.bind(date,fullMonth,store,connections,motion()?direction:0);
    }

    private void refreshCalendar(int direction) {
        if(!calendarShowing())return;
        PlanGrid anchor=calendarGrid;
        int previousY=scroll.getScrollY();
        int position=homeAgenda.getTop();
        planStamp.setText(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault())));
        planStamp.setContentDescription(longDate(date)+". Choose date");
        planReset.setVisibility(date.equals(LocalDate.now())?View.INVISIBLE:View.VISIBLE);
        List<Entry> entries=store.on(date);
        String[] hints=sectionHints(entries);
        for(int i=0;i<SECTION_AI;i++) {
            TextView summary=sectionSummaries[i];
            if(summary.getParent()!=null)summary.setText(hints[i]);
            else sectionRows[i].getChildAt(1).setContentDescription(HOME_SECTIONS[i]+", "+hints[i]);
        }
        bindGrid(direction);
        calendarAgenda(calendarTail,entries);
        // Keep the grid anchored if the agenda or the rows above change height.
        if(previousY>0)androidx.core.view.OneShotPreDrawListener.add(anchor,()->{
            if(calendarGrid==anchor&&homeAgenda!=null&&scroll.getScrollY()==previousY)
                scroll.scrollTo(0,previousY+homeAgenda.getTop()-position);
        });
    }

    private void calendarAgenda(LinearLayout panel,List<Entry> entries) {
        panel.removeAllViews();
        briefingCard=null;
        LinearLayout switcher=row();
        ImageView spark=icon("sparkle",accent(),19);
        switcher.addView(spark,new LinearLayout.LayoutParams(d(26),d(26)));
        TextView show=text(briefOpen?"Hide day brief":"Show day brief",15,ink(),MEDIUM);
        LinearLayout.LayoutParams titled=new LinearLayout.LayoutParams(0,WRAP,1);
        titled.leftMargin=d(8);
        switcher.addView(show,titled);
        switcher.addView(icon(briefOpen?"up":"down",accent(),19),new LinearLayout.LayoutParams(d(25),d(25)));
        pad(switcher,14,12,14,12);
        switcher.setBackground(touch(d(17),soft(),line()));
        switcher.setContentDescription(show.getText());
        click(switcher,this::toggleBrief);
        add(panel,switcher,11);
        if(briefOpen) {
            briefingCard=brief(entries);
            add(panel,briefingCard,9);
        }

        LinearLayout agenda=column();
        agendaCard=agenda;
        pad(agenda,15,0,15,13);
        agenda.setBackground(fill(d(28),surface(),line()));
        GestureDeck handle=new GestureDeck(sign-> {
            if((sign>0&&!briefOpen)||(sign<0&&briefOpen))toggleBrief();
        },true);
        briefGestures=handle;
        handle.setGravity(Gravity.CENTER);
        View grip=new View(this);
        grip.setBackground(fill(d(3),line(),Color.TRANSPARENT));
        handle.addView(grip,new LinearLayout.LayoutParams(d(38),d(4)));
        handle.setMinimumHeight(d(29));
        handle.setContentDescription(briefOpen?"Hide agenda briefing":"Reveal agenda briefing");
        click(handle,this::toggleBrief);
        add(agenda,handle,0);
        add(agenda,headline(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault())),22),0);
        if(entries.isEmpty()&&connections.calendarLinked()&&!connections.availabilityReady(date)) {
            add(agenda,text("Checking your calendar…",15,muted(),NORMAL),10);
        } else if(entries.isEmpty()&&connections.events().isEmpty()) {
            MistFeedback.empty(this,agenda,"calendar",()->edit(null,true));
        } else {
            for(Entry entry:entries)add(agenda,entryRow(entry,false),8);
        }
        for(DeviceCalendar.Occurrence deviceEvent:connections.events())add(agenda,deviceRow(deviceEvent),8);
        add(panel,agenda,12);
        AlarmManager.AlarmClockInfo alarm=getSystemService(AlarmManager.class).getNextAlarmClock();
        if(alarm!=null&&date.equals(LocalDate.now())) {
            java.time.ZonedDateTime at=Instant.ofEpochMilli(alarm.getTriggerTime()).atZone(ZoneId.systemDefault());
            boolean arete=alarm.getShowIntent()!=null&&getPackageName().equals(alarm.getShowIntent().getCreatorPackage());
            add(panel,plainAction((arete?"Next Aretē alarm":"Next phone alarm")+" · "+clock(at.toLocalTime()),
                arete?this::alertsSettings:this::openClock),8);
        }
    }

    private void toggleBrief() {
        float oldPosition=agendaCard==null?0:agendaCard.getY();
        briefOpen=!briefOpen;
        if(calendarShowing())calendarAgenda(calendarTail,store.on(date));
        else render(false,true);
        if(!motion()||agendaCard==null)return;
        View card=agendaCard, briefing=briefingCard;
        if(briefing!=null)briefing.setAlpha(0);
        card.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                card.getViewTreeObserver().removeOnPreDrawListener(this);
                if(card==agendaCard) {
                    card.setTranslationY(oldPosition-card.getTop());
                    card.animate().translationY(0).setDuration(295).setInterpolator(EASE).start();
                    if(briefing!=null)briefing.animate().alpha(1).setDuration(250).setInterpolator(EASE).start();
                }
                return true;
            }
        });
    }


    private void moveDate(int amount) {setDate(fullMonth?date.plusMonths(amount):date.plusWeeks(amount));}

    private void setDate(LocalDate next) {
        if(tab==HOME||tab==YOU)tab=PLAN;
        int direction=Integer.signum(next.compareTo(date))*readingDirection();
        date=next;
        connections.loadCalendar(next);
        if(calendarShowing()) {
            calendarPending=false;
            root.removeCallbacks(connectedUpdate);
            settlingUntil=motion()?SystemClock.uptimeMillis()+195:0;
            refreshCalendar(direction);
        } else render(true,false);
    }

    private LinearLayout brief(List<Entry> entries) {
        LinearLayout block=column();
        pad(block,16,14,16,14);
        block.setBackground(fill(d(23),soft(),line()));
        Entry next=null;
        for(Entry e:entries) {
            if(next==null&&e.start!=null&&!e.done
                &&(!date.equals(LocalDate.now())||!e.start.isBefore(LocalTime.now())))next=e;
        }
        add(block,text("Day brief",20,ink(),TITLE),0);
        briefingSummary(block,entries);
        if(next!=null)add(block,text("Next  "+clock(next.start)+"  ·  "+next.title,14,muted(),NORMAL),5);
        return block;
    }

    private TimePlanning.Slot homePlanningWindow(List<Entry> entries) {
        if(date.isBefore(LocalDate.now())||!connections.availabilityReady(date))return null;
        List<Entry> local=new ArrayList<>(entries);
        local.addAll(store.on(date.minusDays(1)));
        ZoneId zone=ZoneId.systemDefault();
        return TimePlanning.find(date,planningHour("start",PLANNING_OPEN),planningHour("end",PLANNING_CLOSE),zone,
            nextFiveMinutes(java.time.ZonedDateTime.now(zone)),TimePlanning.DEFAULT_MINUTES,60,busyTimes(local,connections.events(),null,zone));
    }

    private String freeWindowLabel(TimePlanning.Slot free) {
        return (free.minutes(ZoneId.systemDefault())==60?"Free hour ":"Free time ")+clock(free.start)+"–"+clock(free.end);
    }

    private android.content.SharedPreferences planningPreferences() {
        return getSharedPreferences("arete_planning",MODE_PRIVATE);
    }

    private LocalTime planningHour(String key,LocalTime fallback) {
        LocalTime hour=parseTime(planningPreferences().getString(key,""));
        return hour==null?fallback:hour;
    }

    static List<TimePlanning.Block> busyTimes(List<Entry> local,List<DeviceCalendar.Occurrence> linked,String except,ZoneId zone) {
        List<TimePlanning.Block> busy=new ArrayList<>();
        for(Entry item:local) {
            if(item.done||item.id.equals(except))continue;
            if(item.start==null) {
                if(item.event)busy.add(new TimePlanning.Block(item.date.atStartOfDay(zone).toInstant(),
                    item.date.plusDays(1).atStartOfDay(zone).toInstant()));
                continue;
            }
            Instant start=item.date.atTime(item.start).atZone(zone).toInstant();
            Instant end=item.end==null?start.plus(item.event?30:TimePlanning.DEFAULT_MINUTES,ChronoUnit.MINUTES)
                :item.date.atTime(item.end).atZone(zone).toInstant();
            busy.add(new TimePlanning.Block(start,end));
        }
        for(DeviceCalendar.Occurrence item:linked) {
            if(!item.busy)continue;
            if(item.allDay)busy.add(new TimePlanning.Block(item.startDate.atStartOfDay(zone).toInstant(),
                item.endDate.atStartOfDay(zone).toInstant()));
            else {
                Instant start=Instant.ofEpochMilli(item.beginMillis),end=Instant.ofEpochMilli(item.endMillis);
                busy.add(new TimePlanning.Block(start,end.isAfter(start)?end:start.plus(30,ChronoUnit.MINUTES)));
            }
        }
        return busy;
    }

    private Entry taskForFreeTime(LocalDate day) {
        Entry preferred=null;
        for(Entry task:store.all()) {
            if(task.event||task.done||task.start!=null||task.date.isAfter(day))continue;
            if(preferred==null||task.important&&!preferred.important)preferred=task;
        }
        return preferred;
    }

    static int taskMinutes(Entry task) {
        return task.start==null||task.end==null||!task.end.isAfter(task.start)?TimePlanning.DEFAULT_MINUTES
            :(int)java.time.Duration.between(task.start,task.end).toMinutes();
    }

    private boolean samePlan(Entry previous,Entry current) {
        return current!=null&&!current.event&&!current.done&&previous.title.equals(current.title)
            &&previous.date.equals(current.date)&&java.util.Objects.equals(previous.start,current.start)
            &&java.util.Objects.equals(previous.end,current.end);
    }

    private void reviewPlan(Entry target,LocalDate requested,LocalTime exact,boolean evening) {
        reviewPlan(target,requested,exact,evening,false);
    }

    private void reviewPlan(Entry target,LocalDate requested,LocalTime exact,boolean evening,boolean firstTomorrow) {
        ZoneId zone=ZoneId.systemDefault();
        Instant earliest=Instant.now();
        LocalDate first=requested==null?LocalDate.now(zone):requested;
        if(requested==null&&target!=null&&target.start!=null) {
            Instant after=target.date.atTime(target.start).atZone(zone).toInstant().plus(taskMinutes(target),ChronoUnit.MINUTES);
            if(after.isAfter(earliest))earliest=after;
            first=earliest.atZone(zone).toLocalDate();
        }
        LocalDate last=requested==null?first.plusDays(6):first;
        final LocalDate from=first;
        final Instant notBefore=earliest;
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text(target==null?"Use this time":"Review new time",25,ink(),TITLE),0);
        TextView status=text("Checking your calendar…",14,muted(),NORMAL);
        add(body,status,8);
        TextView cancel=button("Cancel",false,dialog::dismiss);
        add(body,cancel,12);
        showSheet(dialog,body);
        connections.planningEvents(from,last,zone,linked-> {
            if(!dialog.isShowing())return;
            if(linked==null) {
                status.setText(R.string.plan_retry);
                add(body,button("Try again",true,()->{
                    dialog.dismiss();
                    reviewPlan(target,requested,exact,evening,firstTomorrow);
                }),8);
                return;
            }
            Entry task=target==null?taskForFreeTime(from):store.find(target.id);
            if(task==null||task.done||task.event) {
                status.setText(target==null?"No open tasks without a time for this day.":"This task is no longer open.");
                if(target==null)add(body,button("Add a task",true,()->{
                    dialog.dismiss();
                    edit(new Entry(null,"",from,null,null,"",false,false),false);
                }),8);
                return;
            }
            List<TimePlanning.Block> busy=busyTimes(store.between(from.minusDays(1),last),linked,task.id,zone);
            Instant now=Instant.now();
            Instant bound=now.isAfter(notBefore)?now:notBefore;
            int minutes=taskMinutes(task);
            TimePlanning.Slot slot=exact==null?findTaskSlot(from,last,zone,bound,minutes,evening,busy)
                :TimePlanning.at(from,exact,minutes,zone,bound,busy);
            if(slot==null||task.date.equals(slot.day)&&slot.start.equals(task.start)) {
                status.setText(exact!=null?"That time is unavailable or already set. Try the next free slot.":
                    requested!=null?"No free slot fits this task on the selected day.":"No free slot fits this task in the next seven days.");
                if(requested!=null&&!firstTomorrow)add(body,button("Find another time",true,()->{
                    dialog.dismiss();
                    reviewPlan(task,null,null,evening);
                }),8);
                add(body,button("Edit task",false,()->{dialog.dismiss();edit(task,false);}),8);
                return;
            }
            LocalTime reminder=store.reminder(task.id);
            int repeats=store.repeatReminder(task.id);
            long offset=task.start==null||reminder==null?0:ChronoUnit.MINUTES.between(task.start,reminder);
            LocalDateTime movedReminder=reminder==null?null:slot.day.atTime(slot.start).plusMinutes(offset);
            if(movedReminder!=null&&(!slot.day.equals(movedReminder.toLocalDate())
                ||zone.getRules().getValidOffsets(movedReminder).size()!=1||!movedReminder.atZone(zone).toInstant().isAfter(now))) {
                status.setText(R.string.plan_reminder_outside);
                add(body,button("Edit reminder",true,()->{dialog.dismiss();showEntry(task);}),8);
                return;
            }
            status.setText(task.title);
            status.setTextColor(ink());
            status.setTextSize(19);
            body.removeView(cancel);
            add(body,text(schedule(slot.day,slot.start,slot.end,"")+"  ·  "+minutes(minutes),15,muted(),NORMAL),7);
            TextView confirm=button(firstTomorrow?(slot.day.equals(LocalDate.now())?"Make this today’s first task":"Make this tomorrow’s first task"):target==null?"Schedule task":"Move task",true,()->{});
            if(movedReminder!=null)add(body,text("Reminder at "+clock(movedReminder.toLocalTime()),14,muted(),NORMAL),5);
            if(repeats>0)add(body,text("Your repeating reminder stays on its current interval.",14,muted(),NORMAL),5);
            click(confirm,()->confirmPlan(task,slot,zone,dialog,status,confirm,firstTomorrow,reminder,movedReminder,repeats));
            add(body,confirm,14);
            add(body,cancel,7);
        });
    }

    private TimePlanning.Slot findTaskSlot(LocalDate first,LocalDate last,ZoneId zone,Instant earliest,int minutes,
                                           boolean evening,List<TimePlanning.Block> busy) {
        LocalTime open=evening?LocalTime.of(18,0):planningHour("start",PLANNING_OPEN);
        LocalTime close=evening?LocalTime.of(22,0):planningHour("end",PLANNING_CLOSE);
        for(LocalDate day=first;!day.isAfter(last);day=day.plusDays(1)) {
            TimePlanning.Slot slot=TimePlanning.find(day,open,close,zone,earliest,minutes,minutes,busy);
            if(slot!=null)return slot;
        }
        return null;
    }

    private void confirmPlan(Entry task,TimePlanning.Slot slot,ZoneId zone,Dialog dialog,TextView status,TextView confirm,boolean firstTomorrow,
                             LocalTime reminder,LocalDateTime movedReminder,int repeats) {
        confirm.setEnabled(false);
        connections.planningEvents(slot.day,slot.day,zone,linked-> {
            if(!dialog.isShowing())return;
            Entry current=store.find(task.id);
            if(linked==null||!zone.equals(ZoneId.systemDefault())||!samePlan(task,current)
                ||firstTomorrow&&(!slot.day.equals(LocalDate.now())&&!slot.day.equals(LocalDate.now().plusDays(1)))
                ||repeats!=store.repeatReminder(task.id)||!java.util.Objects.equals(reminder,store.reminder(task.id))
                ||movedReminder!=null&&!movedReminder.atZone(zone).toInstant().isAfter(Instant.now())
                ||!TimePlanning.available(slot,zone,Instant.now(),
                    busyTimes(store.between(slot.day.minusDays(1),slot.day),linked,task.id,zone))) {
                status.setText(R.string.plan_changed);
                confirm.setText(R.string.plan_check_again);
                confirm.setEnabled(true);
                click(confirm,()->{
                    dialog.dismiss();
                    reviewPlan(task,firstTomorrow?slot.day:null,null,false,firstTomorrow);
                });
                return;
            }
            try {
                Entry moved=new Entry(current.id,current.title,slot.day,slot.start,slot.end,current.notes,false,false);
                if(movedReminder==null)store.save(moved);else store.save(moved,0,movedReminder);
                dialog.dismiss();
                if(firstTomorrow)LivingPlan.rememberFirst(this,current.id,slot.day);
                if(tab==HOME)render(true,false);
                else {
                    setDate(slot.day);
                    openHomeSection(SECTION_TODO);
                }
                if(movedReminder!=null||repeats>0||AlarmOptions.enabled(this,AlarmOptions.STARTS))reminderFeedback(store.find(current.id),false);
                else MistFeedback.success(this,content,"Scheduled for "+schedule(slot.day,slot.start,slot.end,""),null);
            } catch(IllegalArgumentException unavailable) {
                status.setText(unavailable.getMessage());
            }
        });
    }

    private void tasks() {
        screenTop("Tasks","A clear list of what needs doing.");
        add(page,button("New task",true,()->edit(null,false)),16);
        List<Entry> open=new ArrayList<>(),done=new ArrayList<>();
        for(Entry entry:store.all())if(!entry.event)(entry.done?done:open).add(entry);
        add(page,text("Open",22,ink(),TITLE),19);
        if(open.isEmpty())add(page,text("You’re all caught up.",15,muted(),NORMAL),7);
        for(Entry entry:open)add(page,entryRow(entry,true),7);
        if(!done.isEmpty()) {
            add(page,text("Completed",22,ink(),TITLE),18);
            for(Entry entry:done)add(page,entryRow(entry,true),7);
        }
    }

    private View itemTile(ItemStyle style,boolean done,String description,Runnable action) {
        ImageView tile=ItemStyle.tile(this,style,48);
        if(!done) {
            tile.setContentDescription(description);
            click(tile,action);
            return tile;
        }
        FrameLayout checked=new FrameLayout(this);
        checked.setLayoutParams(new LinearLayout.LayoutParams(d(48),d(48)));
        tile.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        checked.addView(tile,new FrameLayout.LayoutParams(d(46),d(46)));
        ImageView tick=icon("check",dark()?0xff151721:Color.WHITE,13);
        tick.setBackground(fill(d(11),style.color(dark()),surface()));
        checked.addView(tick,new FrameLayout.LayoutParams(d(21),d(21),Gravity.BOTTOM|Gravity.END));
        checked.setContentDescription(description);
        click(checked,action);
        return checked;
    }

    private ImageView priorityControl(Entry entry) {
        return ItemStyle.bookmark(this,entry.important,marked->{
            store.setImportant(entry.id,marked);
            render(false,true);
        });
    }

    ImageView priorityMark() {
        ImageView badge=icon("bookmark-on",accent(),18);
        badge.setContentDescription("Important");
        badge.setLayoutParams(new LinearLayout.LayoutParams(d(24),d(28)));
        return badge;
    }

    private LinearLayout entryRow(Entry entry,boolean dayLabel) {
        LinearLayout card=row();
        card.setBackground(touch(d(19),Color.TRANSPARENT,Color.TRANSPARENT));
        pad(card,0,3,0,3);
        card.setMinimumHeight(d(54));
        card.setTag(entry);
        if(entry.event)card.addView(ItemStyle.tile(this,ItemStyle.of(entry),48));
        else card.addView(itemTile(ItemStyle.of(entry),entry.done,(entry.done?"Reopen ":"Complete ")+entry.title,()->{
            if(entry.done){store.setDone(entry.id,false);MistFeedback.clear(content);render(false,true);}
            else finishFocus(entry);
        }));
        LinearLayout words=column();
        TextView title=text(entry.title,17,ink(),MEDIUM);
        if(entry.done)title.setPaintFlags(title.getPaintFlags()|Paint.STRIKE_THRU_TEXT_FLAG);
        add(words,title,0);
        String detail=dayLabel?entry.date.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.getDefault())):
            entry.event?"Event":"Task";
        if(entry.start!=null)detail+=" · "+clock(entry.start)+(entry.end==null?"":"–"+clock(entry.end));
        add(words,text(detail,13,muted(),NORMAL),4);
        LinearLayout.LayoutParams wordsSize=new LinearLayout.LayoutParams(0,WRAP,1);
        wordsSize.leftMargin=d(7);
        card.addView(words,wordsSize);
        card.addView(priorityControl(entry));
        click(card,()->showEntry(entry));
        click(words,()->showEntry(entry));
        return card;
    }

    private LinearLayout deviceRow(DeviceCalendar.Occurrence event) {
        LinearLayout card=row();
        pad(card,5,8,2,8);
        card.setBackground(touch(d(18),Color.TRANSPARENT,Color.TRANSPARENT));
        card.addView(icon("widgets",lilac(),20),new LinearLayout.LayoutParams(d(32),d(38)));
        LinearLayout words=column();
        add(words,text(event.title,17,ink(),MEDIUM),0);
        String time=event.allDay?"All day":linkedTime(event);
        add(words,text(time+" · Linked calendar",13,muted(),NORMAL),4);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,WRAP,1);
        size.leftMargin=d(7);
        card.addView(words,size);
        card.addView(ItemStyle.bookmark(this,importantOccurrences().contains(event.key()),marked->{
            setOccurrenceImportant(event,marked);render(false,true);
        }));
        click(card,()->showDeviceEvent(event));
        return card;
    }

    private LinearLayout habitRow(JSONObject habit,boolean done) {
        LinearLayout card=row();
        pad(card,0,3,0,3);
        card.setMinimumHeight(d(54));
        card.setBackground(touch(d(18),Color.TRANSPARENT,Color.TRANSPARENT));
        String title=habit.optString("name","Habit");
        card.addView(itemTile(ItemStyle.habit(habit),done,(done?"Undo ":"Check in ")+title,
            ()->toggleHabit(habit.optString("id"))));
        LinearLayout words=column();
        TextView label=text(title,17,done?muted():ink(),MEDIUM);
        if(done)label.setPaintFlags(label.getPaintFlags()|Paint.STRIKE_THRU_TEXT_FLAG);
        add(words,label,0);
        String intention=habit.optString("target");
        add(words,text(intention.isEmpty()?"Habit":intention,13,muted(),NORMAL),4);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,WRAP,1);
        size.leftMargin=d(8);
        card.addView(words,size);
        click(words,()->showHabit(habit));
        click(card,()->showHabit(habit));
        card.addView(iconControl("pen","Edit "+title,()->editHabit(habit,"")),new LinearLayout.LayoutParams(d(44),d(44)));
        return card;
    }

    private void toggleHabit(String id) {
        Store tracking=new Store(this);
        LocalDate day=date;
        String key=day.toString();
        for(JSONObject habit:tracking.active(day))if(id.equals(habit.optString("id"))) {
            boolean done=tracking.done(id,key);
            tracking.toggle(id,key);
            render(false,true);
            if(done)MistFeedback.clear(content);
            else MistFeedback.habit(this,content,day,()->{
                Store fresh=new Store(this);
                if(fresh.done(id,key)&&fresh.active(day).stream().anyMatch(h->id.equals(h.optString("id"))))
                    fresh.toggle(id,key);
                render(false,true);
            });
            break;
        }
    }

    private void addSheet() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        LinearLayout head=row();
        head.addView(text("Aretē",13,accent(),MEDIUM),new LinearLayout.LayoutParams(0,WRAP,1));
        ImageView close=iconControl("close","Close",()->closeSheet(dialog));
        close.setBackground(touch(d(22),Color.TRANSPARENT,Color.TRANSPARENT));
        head.addView(close,new LinearLayout.LayoutParams(d(44),d(44)));
        add(body,head,0);
        add(body,headline("Add to your day",27),0);
        for(PlannerDraft draft:PlannerDraft.pending(this)) {
            LinearLayout row=row();
            String label=draft.entry.title.trim();
            if(label.isEmpty())label=draft.meeting?"meeting":draft.entry.event?"event":"task";
            if(label.length()>48)label=label.substring(0,label.offsetByCodePoints(0,Math.min(46,label.codePointCount(0,label.length()))))+"…";
            LinearLayout resume=quickAction("pen","Resume "+label,()->{
                dialog.dismiss();
                edit(draft.entry,draft.entry.event,null,null,false,draft.meeting,draft,draft.priority);
            });
            row.addView(resume,new LinearLayout.LayoutParams(0,WRAP,1));
            row.addView(iconControl("close","Discard draft "+label,()->{
                draft.discard(this);
                body.removeView(row);
            }),new LinearLayout.LayoutParams(d(48),d(48)));
            add(body,row,6);
        }
        add(body,quickAction("todo","Task",()->{dialog.dismiss();edit(null,false);}),14);
        separator(body);
        add(body,quickAction("calendar","Event",()->{dialog.dismiss();edit(null,true);}),0);
        separator(body);
        add(body,quickAction("repeat","Habit",()->{dialog.dismiss();editHabit(null,"");}),0);
        separator(body);
        add(body,quickAction("people","Meeting",()->{dialog.dismiss();edit(null,true,null,null,false,true);}),0);
        showSheet(dialog,body);
    }

    private LinearLayout quickAction(String symbol,String label,Runnable action) {
        LinearLayout link=profileLink(symbol,label,action);
        link.setMinimumHeight(d(53));
        link.setContentDescription(label);
        return link;
    }

    private TextView quietAction(String label,boolean danger,Runnable action) {
        TextView control=text(label,14,danger?(dark()?0xffffacb7:0xffa72a42):muted(),MEDIUM);
        control.setGravity(Gravity.CENTER);
        control.setMinHeight(d(48));
        control.setBackground(touch(d(20),Color.TRANSPARENT,Color.TRANSPARENT));
        click(control,action);
        return control;
    }

    private TextView detailButton(String label,boolean emphasized,Runnable action) {
        TextView control=text(label,14,emphasized?onPrimary():ink(),MEDIUM);
        control.setGravity(Gravity.CENTER);
        control.setMinHeight(d(48));
        pad(control,12,9,12,9);
        control.setBackground(touch(d(24),emphasized?primary():surface(),
            emphasized?Color.TRANSPARENT:line()));
        click(control,action);
        return control;
    }

    private void detailRow(LinearLayout body,String symbol,String label,String value) {
        if(value==null||value.isEmpty())return;
        LinearLayout row=row();
        row.setBackground(fill(d(16),soft(),Color.TRANSPARENT));
        pad(row,13,10,14,10);
        row.setMinimumHeight(d(59));
        row.addView(icon(symbol,accent(),19),new LinearLayout.LayoutParams(d(34),d(35)));
        LinearLayout words=column();
        add(words,text(value,15,ink(),MEDIUM),0);
        add(words,text(label,12,muted(),NORMAL),2);
        LinearLayout.LayoutParams width=new LinearLayout.LayoutParams(0,WRAP,1);
        width.leftMargin=d(8);
        row.addView(words,width);
        add(body,row,8);
    }

    private String schedule(LocalDate day,LocalTime start,LocalTime end,String untimed) {
        String dateText=day.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.getDefault()));
        String time=start==null?untimed:clock(start)+(end==null?"":" – "+clock(end));
        return time.isEmpty()?dateText:dateText+"  ·  "+time;
    }

    private String linkedTime(DeviceCalendar.Occurrence event) {
        if(event.start==null)return "Calendar event";
        String start=clock(event.start);
        if(event.end==null)return start;
        if(!event.startDate.equals(event.endDate)) {
            return linkedDate(event.startDate)+" "+start+" – "+linkedDate(event.endDate)+" "+clock(event.end);
        }
        return event.start.equals(event.end)?start:start+"–"+clock(event.end);
    }

    private String linkedSchedule(DeviceCalendar.Occurrence event) {
        if(event.allDay) {
            LocalDate last=event.endDate.minusDays(1);
            String range=linkedDate(event.startDate);
            if(last.isAfter(event.startDate))range+=" – "+linkedDate(last);
            return range+"  ·  All day";
        }
        String times=linkedTime(event);
        return event.startDate.equals(event.endDate)?linkedDate(event.startDate)+"  ·  "+times:times;
    }

    private String linkedDate(LocalDate day) {
        return day.getYear()==date.getYear()
            ?day.format(DateTimeFormatter.ofPattern("EEE, d MMM",Locale.getDefault())):longDate(day);
    }

    java.util.Set<String> importantOccurrences() {
        return getSharedPreferences("arete_linked_events",MODE_PRIVATE)
            .getStringSet("important",java.util.Collections.emptySet());
    }

    private void setOccurrenceImportant(DeviceCalendar.Occurrence occurrence,boolean marked) {
        java.util.Set<String> important=new java.util.HashSet<>(importantOccurrences());
        if(marked)important.add(occurrence.key());
        else important.remove(occurrence.key());
        getSharedPreferences("arete_linked_events",MODE_PRIVATE).edit().putStringSet("important",important).apply();
    }

    private void showEntry(Entry item) {
        LinearLayout body=column();
        Dialog dialog=sheet(body,true);
        ItemStyle style=ItemStyle.of(item);
        ItemPanels.heading(this,body,style,item.event?"Event":"Task",item.title,
            schedule(item.date,item.start,item.end,item.event?"No time set":"Any time"),()->closeSheet(dialog),()->{
                dialog.dismiss();
                Entry fresh=store.find(item.id);
                if(fresh!=null)edit(fresh,fresh.event);
            },item.important,marked->{store.setImportant(item.id,marked);render(false,true);});
        detailRow(body,"journal","Notes",item.notes);
        LocalTime alert=store.reminder(item.id);
        int repeat=store.repeatReminder(item.id);
        if(repeat>0) {
            String description=repeatLabel(repeat);
            long next=store.nextRepeatReminder(item.id);
            if(next>0) {
                java.time.ZonedDateTime at=Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault());
                description+=" · Next "+(at.toLocalDate().equals(LocalDate.now())?
                    clock(at.toLocalTime()):schedule(at.toLocalDate(),at.toLocalTime(),null,""));
            }
            detailRow(body,"bell","Repeating reminder",description);
        } else if(alert!=null)detailRow(body,"bell","Reminder",clock(alert));
        if(item.event||!item.done)ItemPanels.action(this,body,style,"bell",
            alert==null&&repeat==0?"Set reminder":"Change or clear reminder","",()->{
                if(item.event)chooseReminder(item,dialog,alert);
                else taskReminderOptions(item,dialog,alert,repeat);
            });
        if(!item.event&&!item.done)ItemPanels.action(this,body,style,"calendar","Move to next free slot","",()->{
            dialog.dismiss();
            Entry fresh=store.find(item.id);
            if(fresh!=null)reviewPlan(fresh,null,null,false);
        });
        if(item.start!=null)ItemPanels.action(this,body,style,"timer","Open in phone Clock","",()->clockAlarm(item.title,item.start));
        if(item.event)add(body,detailButton("Copy to phone calendar",true,()->connections.saveToDevice(item)),12);
        else add(body,detailButton(item.done?"Reopen task":"Mark complete",true,()->{
            dialog.dismiss();
            Entry fresh=store.find(item.id);
            if(fresh==null)return;
            if(fresh.done){store.setDone(fresh.id,false);MistFeedback.clear(content);render(false,true);}
            else finishFocus(fresh);
        }),12);
        showSheet(dialog,body);
    }

    private void showDeviceEvent(DeviceCalendar.Occurrence item) {
        LinearLayout body=column();
        Dialog dialog=sheet(body,true);
        ItemStyle style=ItemStyle.event();
        ItemPanels.heading(this,body,style,"Linked event",item.title,linkedSchedule(item),
            ()->closeSheet(dialog),()->connections.openEvent(item,true),importantOccurrences().contains(item.key()),
            marked->{setOccurrenceImportant(item,marked);render(false,true);});
        detailRow(body,"target","Location",item.location);
        if(item.start!=null)ItemPanels.action(this,body,style,"timer","Open in phone Clock","",()->clockAlarm(item.title,item.start));
        add(body,detailButton("Open in phone calendar",true,()->connections.openEvent(item,false)),20);
        showSheet(dialog,body);
    }

    private void chooseReminder(Entry item,Dialog dialog,LocalTime current) {
        pickTime("Reminder time",current,selected-> {
            if(selected!=null&&!item.date.atTime(selected).isAfter(java.time.LocalDateTime.now())) {
                Toast.makeText(this,"Choose a reminder in the future",Toast.LENGTH_LONG).show();
                return;
            }
            boolean fresh=current==null&&store.repeatReminder(item.id)==0;
            store.setReminder(item.id,selected);
            dialog.dismiss();
            render(false,true);
            if(selected!=null)reminderFeedback(item,fresh);
            else reminderRemoved(item);
        });
    }

    private void taskReminderOptions(Entry item,Dialog detail,LocalTime oneTime,int repeat) {
        LinearLayout body=column();
        Dialog options=sheet(body);
        add(body,text("Task reminder",25,ink(),TITLE),0);
        add(body,button("One time",false,()-> {
            options.dismiss();
            chooseReminder(item,detail,oneTime);
        }),12);
        add(body,button(repeat==0?"Repeat at an interval":repeatLabel(repeat),true,()-> {
            options.dismiss();
            chooseRepeat(repeat,selected-> {
                detail.dismiss();
                try {
                    store.setRepeatReminder(item.id,selected);
                    render(false,true);
                    if(selected>0)reminderFeedback(item,repeat==0&&oneTime==null);
                    else reminderRemoved(item);
                } catch(IllegalArgumentException unavailable) {
                    Toast.makeText(this,unavailable.getMessage(),Toast.LENGTH_LONG).show();
                    render(false,true);
                }
            });
        }),7);
        if(oneTime!=null||repeat>0)add(body,button("Turn reminder off",false,()-> {
            store.setReminder(item.id,null);
            options.dismiss();
            detail.dismiss();
            render(false,true);
            reminderRemoved(item);
        }),7);
        add(body,button("Cancel",false,options::dismiss),7);
        showSheet(options,body);
    }

    private static String repeatLabel(int minutes) {
        return "Every "+minutes+(minutes==1?" minute":" minutes");
    }

    private void chooseRepeat(int current,IntConsumer onSelected) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Repeat reminder",25,ink(),TITLE),0);
        add(body,text("Repeats until you mark the task done or turn the reminder off.",14,muted(),NORMAL),6);
        int[] intervals={5,10,15,20,30,60};
        for(int i=0;i<intervals.length;i+=2) {
            int left=intervals[i],right=intervals[i+1];
            LinearLayout row=row();
            pair(row,button(repeatLabel(left),left==current,()-> {dialog.dismiss();onSelected.accept(left);}),
                button(repeatLabel(right),right==current,()-> {dialog.dismiss();onSelected.accept(right);}));
            add(body,row,i==0?12:6);
        }
        EditText custom=field(body,"Custom interval in minutes","",false);
        custom.setInputType(InputType.TYPE_CLASS_NUMBER);
        add(body,button("Use custom interval",false,()-> {
            int minutes;
            try {minutes=Integer.parseInt(custom.getText().toString().trim());}
            catch(NumberFormatException ignored) {minutes=0;}
            if(minutes<1||minutes>CalendarStore.MAX_REPEAT_MINUTES) {
                custom.setError("Enter 1 to "+CalendarStore.MAX_REPEAT_MINUTES+" minutes");
                return;
            }
            dialog.dismiss();
            onSelected.accept(minutes);
        }),8);
        if(current!=0)add(body,button("Don’t repeat",false,()-> {dialog.dismiss();onSelected.accept(0);}),6);
        add(body,button("Cancel",false,dialog::dismiss),6);
        showSheet(dialog,body);
    }

    private void reminderRemoved(Entry item) {
        if(item.start!=null&&(AlarmOptions.enabled(this,AlarmOptions.STARTS)
            ||item.event&&item.end!=null&&AlarmOptions.enabled(this,AlarmOptions.ENDS)))
            MistFeedback.success(this,content,"Reminder off. Automatic alerts are still on.",null);
        else MistFeedback.success(this,content,"Reminder off",null);
    }

    private void reminderFeedback(Entry item,boolean allowUndo) {
        if(item==null||checkAlertSetup())return;
        int minutes=store.repeatReminder(item.id);
        LocalTime manual=store.reminder(item.id);
        JSONObject task=minutes>0?new Store(this).find("tasks",item.id):null;
        long anchor=task==null?0:task.optLong(RepeatReminder.ANCHOR);
        boolean starts=item.start!=null&&AlarmOptions.enabled(this,AlarmOptions.STARTS);
        boolean ends=item.event&&item.end!=null&&AlarmOptions.enabled(this,AlarmOptions.ENDS);
        LocalTime explicit=manual==null&&anchor>0?Instant.ofEpochMilli(anchor).atZone(ZoneId.systemDefault()).toLocalTime():manual;
        // An automatic alert at the same minute would silently replace an undone reminder.
        boolean sameMinute=explicit!=null&&(starts&&item.start.equals(explicit.truncatedTo(ChronoUnit.MINUTES))
            ||ends&&item.end.equals(explicit.truncatedTo(ChronoUnit.MINUTES)));
        Runnable undo=allowUndo&&!sameMinute&&(manual!=null||minutes>0)?()->{
            Entry latest=store.find(item.id);
            JSONObject row=minutes>0?new Store(this).find("tasks",item.id):null;
            if(latest!=null&&!latest.done&&item.date.equals(latest.date)&&store.repeatReminder(item.id)==minutes
                &&java.util.Objects.equals(store.reminder(item.id),manual)
                &&(minutes==0||row!=null&&row.optLong(RepeatReminder.ANCHOR)==anchor)) {
                store.setReminder(item.id,null);
                render(false,true);
                MistFeedback.success(this,content,starts||ends?"Reminder removed. Automatic alerts are still on.":"Reminder removed",null);
            } else Toast.makeText(this,"The reminder has changed. Check it in Plan.",Toast.LENGTH_SHORT).show();
        }:null;
        MistFeedback.reminder(this,content,item,()->{
            Entry latest=store.find(item.id);
            if(latest!=null)showEntry(latest);
        },undo);
    }

    private void editHabit(JSONObject original,String proposed) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        ItemPanels.Editor look=new ItemPanels.Editor(this,body,original==null?"New habit":"Edit habit",
            ItemStyle.habit(original),original!=null,false,false,dialog::dismiss);
        EditText name=field(body,"Habit name",original==null?proposed:original.optString("name"),false);
        EditText intention=field(body,"Daily intention",original==null?"":original.optString("target"),false);
        name.setHint("e.g. Morning jog");
        intention.setHint("e.g. Walk for 20 minutes");
        LocalTime[] daily={original==null?null:parseTime(original.optString("time"))};
        boolean live=original==null||!isArchived(original);
        if(live) {
            TextView time=button(daily[0]==null?"Add daily reminder":"Daily at "+clock(daily[0]),false,()->{});
            click(time,()->pickTime("Daily habit reminder",daily[0],picked->{
                daily[0]=picked;
                time.setText(picked==null?"Add daily reminder":"Daily at "+clock(picked));
            }));
            add(body,time,10);
        }
        add(body,button("Save habit",true,()-> {
            String title=name.getText().toString().trim();
            if(title.isEmpty()) {name.setError("Enter a name");return;}
            if(!ItemPanels.fits(name,100,"Habit name")||!ItemPanels.fits(intention,120,"Daily intention"))return;
            Store tracking=new Store(this);
            JSONObject habit=original==null?Store.obj("id",Store.id(),"start",Store.today(),"icon","check"):
                tracking.find("habits",original.optString("id"));
            if(habit==null) {dialog.dismiss();return;}
            Store.put(habit,"name",Store.clip(title,100));
            look.style.write(habit);
            Store.put(habit,"target",Store.clip(intention.getText().toString().trim(),120));
            if(live)Store.put(habit,"time",daily[0]==null?"":daily[0].toString());
            if(original==null)tracking.get("habits").put(habit);
            tracking.save();
            dialog.dismiss();
            if(original==null&&date.isBefore(LocalDate.now()))setDate(LocalDate.now());
            if(original==null&&tab==PLAN&&dayFilter!=SECTION_HABITS) {
                dayFilter=SECTION_HABITS;
                render(false,false);
                bringSectionIntoView();
            } else render(false,true);
            if(!live||daily[0]==null||!checkAlertSetup(true))
                MistFeedback.success(this,content,original==null?"Habit created":"Habit updated",null);
        }),12);
        if(original!=null)add(body,quietAction("Delete habit",true,()->confirmHabitDeletion(original,dialog)),4);
        showSheet(dialog,body);
    }

    private void showHabit(JSONObject habit) {
        String id=habit.optString("id");
        Store tracking=new Store(this);
        boolean done=tracking.done(id,date.toString());
        LinearLayout body=column();
        Dialog dialog=sheet(body,true);
        ItemStyle style=ItemStyle.habit(habit);
        ItemPanels.heading(this,body,style,"Habit",habit.optString("name"),schedule(date,null,null,""),
            ()->closeSheet(dialog),()->{dialog.dismiss();editHabit(habit,"");},false,null);
        ItemPanels.week(this,body,habit,tracking,date,style);
        detailRow(body,"target","Intention",habit.optString("target"));
        LocalTime daily=parseTime(habit.optString("time"));
        if(daily!=null&&!isArchived(habit))detailRow(body,"bell","Daily reminder",clock(daily));
        add(body,detailButton(done?"Undo check-in":"Check in",true,()-> {dialog.dismiss();toggleHabit(id);}),20);
        TextView delete=quietAction("Delete habit",true,()->confirmHabitDeletion(habit,dialog));
        if(!isArchived(habit)) {
            LinearLayout secondary=row();
            pair(secondary,quietAction("Archive habit",false,()->confirmHabitArchive(id,habit.optString("name"),dialog)),delete);
            add(body,secondary,4);
        } else add(body,delete,4);
        showSheet(dialog,body);
    }

    private void confirmHabitDeletion(JSONObject habit,Dialog detail) {
        new AlertDialog.Builder(this).setTitle("Delete habit?")
            .setMessage(habit.optString("name")+" and its check-in history will be permanently deleted.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(dialog,which)-> {
                if(new Store(this).deleteHabit(habit.optString("id")))
                    Toast.makeText(this,"Habit deleted",Toast.LENGTH_SHORT).show();
                if(detail!=null)detail.dismiss();
                render(false,true);
            }).show();
    }

    private void confirmHabitArchive(String id,String title,Dialog detail) {
        new AlertDialog.Builder(this).setTitle("Archive habit?").setMessage(title+" will leave your current list. Its history stays saved.")
            .setNegativeButton("Cancel",null).setPositiveButton("Archive",(dialog,which)-> {
                Store snapshot=new Store(this);
                JSONObject habit=snapshot.find("habits",id);
                if(habit!=null) {
                    Store.put(habit,"end",Store.today());
                    snapshot.save();
                }
                if(detail!=null)detail.dismiss();
                render(false,true);
            }).show();
    }

    private void openClock() {openPlatform(new Intent(AlarmClock.ACTION_SHOW_ALARMS),"No clock app is available");}

    private void clockAlarm(String title,LocalTime time) {
        Intent alarm=new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_MESSAGE,title).putExtra(AlarmClock.EXTRA_HOUR,time.getHour())
            .putExtra(AlarmClock.EXTRA_MINUTES,time.getMinute()).putExtra(AlarmClock.EXTRA_SKIP_UI,false);
        openPlatform(alarm,"No clock app can set an alarm");
    }

    private void openPlatform(Intent intent,String unavailable) {
        try {startActivity(intent);}
        catch(ActivityNotFoundException|SecurityException failure) {Toast.makeText(this,unavailable,Toast.LENGTH_LONG).show();}
    }

    private void voice() {
        if(voiceSheet!=null)return;
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        voiceSheet=new PlanningVoiceSheet(this,body,dialog,this::runVoice,this::typeVoiceCommand,()->voiceSheet=null);
        showSheet(dialog,body);
        voiceSheet.begin();
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==REQUEST_AURA) {
            if(result==RESULT_OK&&data!=null) {
                String command=data.getStringExtra("arete.dictate");
                if(data.getBooleanExtra("arete.aura.report",false))showAiReport(new AiReportTarget("planner"));
                else if(command!=null)runVoice(command);
            }
            return;
        }
        if(connections!=null)connections.activityResult(request,result,data);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==DailyPlanningReminder.PERMISSION_REQUEST) {
            DailyPlanningReminder.permissionResult(this);
            render(false,true);
            return;
        }
        if(request==PlanningVoiceSheet.MICROPHONE_REQUEST) {
            if(voiceSheet!=null)voiceSheet.permissionChanged();
            return;
        }
        if(request==ALERT_NOTIFICATION_PERMISSION) {
            new Store(this).sync();
            if(alertsAfterPermission) {
                alertsAfterPermission=false;
                alertsSettings();
            } else showMissingAlertSetup();
            return;
        }
        if(connections!=null)connections.permissionsResult(request);
    }

    private void typeVoiceCommand(String recognized) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Type a command",25,ink(),TITLE),0);
        EditText words=field(body,"Command",recognized,true);
        words.setHint("Add a task tomorrow at 14:00");
        add(body,button("Make draft",true,()-> {
            String value=words.getText().toString().trim();
            if(value.isEmpty()){words.setError("Enter a command");return;}
            dialog.dismiss();
            runVoice(value);
        }),12);
        add(body,button("Cancel",false,dialog::dismiss),7);
        showSheet(dialog,body);
    }

    private void runVoice(String command) {
        String stripped=command.trim();
        if(stripped.isEmpty())return;
        if(tryVoiceMove(stripped))return;
        Matcher remove=Pattern.compile("(?i)^(?:please\\s+)?(remove|delete|archive)\\s+(?:(?:the|my)\\s+)?(?:(task|event|habit)\\s+)?(.+)$").matcher(stripped);
        if(remove.matches()) {
            confirmVoiceTarget(remove.group(2),remove.group(3),remove.group(1).equalsIgnoreCase("delete"));
            return;
        }
        Matcher habit=Pattern.compile("(?i)^(?:please\\s+)?(?:add|create|start)\\s+(?:a\\s+)?habit(?:\\s+(?:called|to))?\\s+(.+)$").matcher(stripped);
        if(habit.matches()) {
            editHabit(null,habit.group(1).trim());
            return;
        }
        SpokenPlan plan=SpokenPlan.parse(stripped,date,LocalDateTime.now(),CalendarStore.MAX_REPEAT_MINUTES);
        edit(new Entry(null,plan.title,plan.date,plan.start,null,"",plan.event,false),plan.event,plan,stripped);
    }

    private boolean tryVoiceMove(String command) {
        Matcher move=VOICE_MOVE.matcher(command);
        if(!move.matches())return false;
        String spoken=move.group(1).replaceFirst("[.!?]$", "").trim();
        List<Entry> matches=moveMatches(spoken);
        String when="";
        if(matches.isEmpty()) {
            Matcher details=MOVE_WHEN.matcher(spoken);
            if(details.matches()) {
                matches=moveMatches(details.group(1));
                when=details.group(2).toLowerCase(Locale.ROOT).replace(".","");
            }
        }
        if(matches.size()!=1) {
            new AlertDialog.Builder(this).setTitle("Choose an open task")
                .setMessage("Say the exact name of one open task, followed by a time if you have one.")
                .setPositiveButton("OK",null).show();
            return true;
        }
        boolean evening=when.equals("this evening");
        LocalDate day=when.isEmpty()||when.equals("next free slot")?null:LocalDate.now();
        if(when.startsWith("tomorrow"))day=day.plusDays(1);
        LocalTime exact=null;
        if(when.contains(":")) {
            String value=when.replaceFirst("^(?:today|tomorrow)\\s+(?:at\\s+)?","");
            try {
                exact=value.matches(".*[ap]m$")
                    ?LocalTime.parse(value.replaceFirst("\\s*([ap]m)$"," $1").toUpperCase(Locale.ROOT),SPOKEN_TIME)
                    :LocalTime.parse(value,DateTimeFormatter.ofPattern("H:mm",Locale.ROOT));
            } catch(java.time.DateTimeException invalid) {
                Toast.makeText(this,"Choose a valid time for this task",Toast.LENGTH_LONG).show();
                return true;
            }
        }
        reviewPlan(matches.get(0),day,exact,evening);
        return true;
    }

    private List<Entry> moveMatches(String title) {
        List<Entry> matches=store.search(title);
        matches.removeIf(item->item.done||item.event||!item.title.equalsIgnoreCase(title));
        if(matches.isEmpty()&&title.regionMatches(true,0,"task ",0,5)) {
            String name=title.substring(5).trim();
            matches=store.search(name);
            matches.removeIf(item->item.done||item.event||!item.title.equalsIgnoreCase(name));
        }
        return matches;
    }

    private void confirmVoiceTarget(String kind,String spoken,boolean delete) {
        String cleaned=spoken.replaceFirst("[.!?]$","").trim();
        boolean any=kind==null,habit=any||kind.equalsIgnoreCase("habit");
        List<Entry> entries=new ArrayList<>();
        List<JSONObject> habits=new ArrayList<>();
        if(any||!habit)for(Entry item:store.all()) {
            if(item.title.equalsIgnoreCase(cleaned)&&(any||item.event==kind.equalsIgnoreCase("event")))entries.add(item);
        }
        if(habit) {
            Store tracking=new Store(this);
            List<JSONObject> candidates=delete?Store.items(tracking.get("habits")):tracking.active(LocalDate.now());
            for(JSONObject row:candidates)if(row.optString("name").equalsIgnoreCase(cleaned))habits.add(row);
        }
        if(entries.size()+habits.size()!=1) {
            new AlertDialog.Builder(this).setTitle("Choose an exact item").setMessage("Use the exact name of one task, event or habit.")
                .setPositiveButton("OK",null).show();
        } else if(!habits.isEmpty()) {
            JSONObject row=habits.get(0);
            if(delete)confirmHabitDeletion(row,null);
            else confirmHabitArchive(row.optString("id"),row.optString("name"),null);
        } else {
            Entry selected=entries.get(0);
            new AlertDialog.Builder(this).setTitle("Delete "+(selected.event?"event":"task")+"?")
                .setMessage(selected.title+" · "+longDate(selected.date)).setNegativeButton("Cancel",null)
                .setPositiveButton("Delete",(dialog,which)-> {store.remove(selected.id);render(false,true);}).show();
        }
    }

    private void edit(Entry initial,boolean eventByDefault) {
        edit(initial,eventByDefault,null,null);
    }

    private void edit(Entry initial,boolean eventByDefault,SpokenPlan spoken,String transcript) {
        edit(initial,eventByDefault,spoken,transcript,false);
    }

    private void edit(Entry initial,boolean eventByDefault,SpokenPlan spoken,String transcript,boolean firstTomorrow) {
        edit(initial,eventByDefault,spoken,transcript,firstTomorrow,false);
    }

    private void edit(Entry initial,boolean eventByDefault,SpokenPlan spoken,String transcript,boolean firstTomorrow,boolean meeting) {
        edit(initial,eventByDefault,spoken,transcript,firstTomorrow,meeting,null,false);
    }

    private void edit(Entry initial,boolean eventByDefault,SpokenPlan spoken,String transcript,boolean firstTomorrow,
                      boolean meeting,PlannerDraft restored,boolean priority) {
        boolean existing=initial!=null&&initial.id!=null;
        boolean dictation=spoken!=null;
        PlannerDraft capture=restored!=null?restored:!existing&&!dictation&&!firstTomorrow?PlannerDraft.start(this):null;
        final boolean[] event={initial==null?eventByDefault:initial.event};
        final LocalDate[] chosen={initial==null?date:initial.date};
        final LocalTime[] start={initial==null?null:initial.start},end={initial==null?null:initial.end};
        int originalRepeat=existing?store.repeatReminder(initial.id):0;
        int[] repeat={restored!=null?restored.interval:dictation?spoken.repeat:originalRepeat};
        boolean[] pickedKind={false},pickedDate={false},pickedTime={false};
        LinearLayout form=column();
        Dialog dialog=sheet(form);
        boolean[] closed={false};
        Runnable cancel=()->{
            closed[0]=true;
            if(capture!=null)capture.discard(this);
            dialog.dismiss();
        };
        String heading=firstTomorrow?"Tomorrow’s first task":dictation?"Voice draft":existing?"Edit "+(event[0]?"event":"task"):
            meeting?"New meeting":priority?"New priority":"New item";
        ItemPanels.Editor look=new ItemPanels.Editor(this,form,heading,
            initial==null?(event[0]?ItemStyle.event():ItemStyle.task()):ItemStyle.of(initial),
            initial!=null&&initial.style!=null,existing?initial.important:priority,true,cancel);
        TextView cleanupStatus=text("Polishing your draft with Aura…",13,muted(),NORMAL);
        cleanupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        boolean polish=dictation&&CalendarAi.configured(this)&&!spoken.title.isEmpty();
        if(polish)add(form,cleanupStatus,5);
        LinearLayout kinds=row();
        TextView task=button("Task",!event[0],()->{}),appointment=button("Event",event[0],()->{});
        pair(kinds,task,appointment);
        if(!meeting)add(form,kinds,11);
        Runnable refreshKind=()-> {
            if(!look.custom)look.update(event[0]?ItemStyle.event():ItemStyle.task());
            decorateButton(task,!event[0]);
            decorateButton(appointment,event[0]);
            task.setSelected(!event[0]);
            appointment.setSelected(event[0]);
        };
        refreshKind.run();
        EditText name=field(form,"Title",initial==null?"":initial.title,false);
        name.setTag("planner-title");
        name.setHint(meeting?"Meeting title":event[0]?"Event title":"What needs doing?");
        TextView day=button(longDate(chosen[0]),false,()->{});
        click(day,()->pickDate(chosen[0],picked-> {
            pickedDate[0]=true;
            chosen[0]=picked;
            day.setText(longDate(picked));
        }));
        caption(form,"Date",day);
        LinearLayout times=row();
        TextView begin=button(start[0]==null?"No start time":clock(start[0]),false,()->{});
        TextView finish=button(end[0]==null?"No end time":clock(end[0]),false,()->{});
        click(begin,()->pickTime("Start time",start[0],picked-> {
            pickedTime[0]=true;
            start[0]=picked;
            begin.setText(picked==null?"No start time":clock(picked));
            if(picked==null) {
                end[0]=null;
                finish.setText("No end time");
            }
        }));
        click(finish,()->pickTime("End time",end[0],picked-> {
            pickedTime[0]=true;
            end[0]=picked;
            finish.setText(picked==null?"No end time":clock(picked));
        }));
        pair(times,begin,finish);
        add(form,times,8);
        TextView repeatControl=button(repeatControlLabel(repeat[0]),false,()->{});
        click(repeatControl,()->chooseRepeat(repeat[0],selected-> {
            repeat[0]=selected;
            repeatControl.setText(repeatControlLabel(selected));
        }));
        boolean canRepeat=!existing||!initial.done;
        if(canRepeat)add(form,repeatControl,8);
        repeatControl.setVisibility(canRepeat&&!event[0]?View.VISIBLE:View.GONE);
        EditText notes=field(form,"Notes",initial==null?"":initial.notes,true);
        if(capture!=null) {
            Runnable snapshot=()->{
                if(!closed[0])capture.keep(this,name.getText().toString(),notes.getText().toString(),
                    chosen[0],start[0],end[0],event[0],meeting,repeat[0],look.important,look.custom?look.style:null);
            };
            keepDraft=snapshot;
            dialog.setOnDismissListener(d->{
                if(keepDraft==snapshot)keepDraft=null;
                snapshot.run();
            });
            add(form,text("Back keeps a draft in Add for 7 days. Cancel discards it.",13,muted(),NORMAL),10);
        }
        LinearLayout actions=row();
        TextView save=button(existing?"Save changes":meeting?"Add meeting":event[0]?"Add event":"Add task",true,()-> {
            String title=name.getText().toString().trim();
            if(title.isEmpty()) {name.setError(meeting?"Name this meeting":event[0]?"Add an event title":"Give this task a name");name.requestFocus();return;}
            if(!ItemPanels.fits(name,180,"Title")||!ItemPanels.fits(notes,5000,"Notes"))return;
            if(!event[0]&&repeat[0]<0) {
                repeatControl.performClick();
                return;
            }
            try {
                Entry item=new Entry(existing?initial.id:null,title,chosen[0],start[0],end[0],
                    notes.getText().toString(),event[0],existing&&initial.done).withStyle(look.custom?look.style:null);
                int interval=event[0]?0:repeat[0];
                LocalDateTime single=dictation&&spoken.reminder&&interval==0
                    &&start[0]!=null?spoken.reminderAt(chosen[0],start[0]):null;
                if(dictation&&spoken.reminder&&interval==0&&start[0]==null) {
                    Toast.makeText(this,"Choose a time for the reminder",Toast.LENGTH_LONG).show();
                    begin.performClick();
                    return;
                }
                if(single!=null&&!single.isAfter(LocalDateTime.now())) {
                    Toast.makeText(this,"Choose a reminder in the future",Toast.LENGTH_LONG).show();
                    return;
                }
                Entry saved=existing?store.saveEdited(initial,item,originalRepeat,interval):
                    interval==0&&single==null?store.save(item):store.save(item,interval,single);
                closed[0]=true;
                if(capture!=null)capture.discard(this);
                if(look.important!=saved.important) {
                    store.setImportant(saved.id,look.important);
                    saved=store.find(saved.id);
                }
                boolean first=firstTomorrow&&!saved.event&&saved.date.equals(LocalDate.now().plusDays(1));
                if(first)LivingPlan.rememberFirst(this,saved.id,saved.date);
                if(plannerVisible()&&!dictation) {draft=null;answer="";prompt="";plannerReport=null;}
                if(!first&&(tab==PLAN||tab==TASKS||!saved.date.equals(LocalDate.now())||saved.event)) {
                    date=saved.date;
                    boolean visibleHere=dayFilter==SECTION_CALENDAR||dayFilter==SECTION_IMPORTANT&&saved.important
                        ||dayFilter==(saved.event?SECTION_MEETINGS:SECTION_TODO);
                    if(tab==HOME||tab==YOU||tab==PLAN&&!visibleHere) {
                        tab=PLAN;
                        dayFilter=meeting?SECTION_MEETINGS:saved.event?SECTION_CALENDAR:SECTION_TODO;
                    }
                    connections.loadCalendar(date);
                }
                dialog.dismiss();
                render(true,false);
                if(tab==PLAN)bringSectionIntoView();
                if(interval>0||single!=null||store.reminder(saved.id)!=null||saved.start!=null&&
                    (AlarmOptions.enabled(this,AlarmOptions.STARTS)||saved.event&&saved.end!=null&&AlarmOptions.enabled(this,AlarmOptions.ENDS)))
                    reminderFeedback(saved,!existing);
                else MistFeedback.success(this,content,existing?"Changes saved":meeting?"Meeting added":saved.event?"Event added":"Task added",null);
            } catch(IllegalArgumentException error) {
                Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
            }
        });
        Runnable updateKind=()-> {
            refreshKind.run();
            repeatControl.setVisibility(canRepeat&&!event[0]?View.VISIBLE:View.GONE);
            if(!existing&&!meeting)save.setText(event[0]?"Add event":"Add task");
            if(!meeting)name.setHint(event[0]?"Event title":"What needs doing?");
        };
        click(task,()-> {pickedKind[0]=true;event[0]=false;updateKind.run();});
        click(appointment,()-> {pickedKind[0]=true;event[0]=true;updateKind.run();});
        TextView report=polish?aiReportButton(new AiReportTarget("dictation")):null;
        if(report!=null) {
            report.setVisibility(View.GONE);
            add(form,report,8);
        }
        pair(actions,button("Cancel",false,cancel),save);
        add(form,actions,12);
        if(existing)add(form,quietAction("Delete "+(event[0]?"event":"task"),true,()->new AlertDialog.Builder(this)
            .setMessage("Delete this item from your calendar?").setNegativeButton("Cancel",null)
            .setPositiveButton("Delete",(a,b)-> {store.remove(initial.id);dialog.dismiss();render(false,true);}).show()),4);
        if(polish)save.setEnabled(false);
        showSheet(dialog,form);
        if(polish)polishVoiceDraft(dialog,cleanupStatus,save,spoken,transcript,cleaned-> {
            report.setVisibility(View.VISIBLE);
            if(name.getText().toString().equals(spoken.title))name.setText(cleaned.title);
            if(spoken.repeat!=0)return;
            if(!spoken.explicitDate&&!pickedDate[0]&&!spoken.reminder) {
                chosen[0]=cleaned.date;
                day.setText(longDate(chosen[0]));
            }
            if(!spoken.explicitStart&&!pickedTime[0]&&cleaned.start!=null) {
                start[0]=cleaned.start;
                end[0]=cleaned.end;
                begin.setText(clock(start[0]));
                finish.setText(end[0]==null?"No end time":clock(end[0]));
            }
            if(!spoken.explicitKind&&!pickedKind[0]&&repeat[0]==0) {
                event[0]=cleaned.event;
                updateKind.run();
            }
        });
    }

    private static String repeatControlLabel(int repeat) {
        if(repeat<0)return "Choose a repeat interval";
        return repeat==0?"Repeat reminder · Off":"Repeat reminder · "+repeatLabel(repeat);
    }

    private void polishVoiceDraft(Dialog dialog,TextView status,TextView save,SpokenPlan spoken,String transcript,
                                  java.util.function.Consumer<Entry> onDraft) {
        if(spoken.repeat!=0)transcript="Create a task to "+spoken.title+". Keep names and details in the title.";
        String request=Store.clip(transcript,1600);
        ZoneId zone=ZoneId.systemDefault();
        Runnable finish=()-> {
            status.setVisibility(View.GONE);
            save.setEnabled(true);
        };
        Future<?> future=voiceExecutor.submit(()-> {
            Entry cleaned=null;
            try {
                CalendarAi.Result result=CalendarAi.planVoice(this,request,spoken.date,zone);
                cleaned=fromCloud(result.draft,spoken.date);
            } catch(java.io.IOException ignored) {}
            Entry candidate=cleaned;
            runOnUiThread(()-> {
                if(!dialog.isShowing()||isDestroyed()||save.isEnabled())return;
                status.removeCallbacks(finish);
                if(candidate!=null)onDraft.accept(candidate);
                finish.run();
            });
        });
        status.postDelayed(finish,4_000);
        dialog.setOnDismissListener(ignored->{
            status.removeCallbacks(finish);
            future.cancel(true);
        });
    }

    private boolean plannerVisible() {
        return tab==PLAN&&dayFilter==SECTION_AI;
    }

    private boolean plannerInputFocused() {
        return plannerVisible()&&getCurrentFocus() instanceof EditText;
    }

    private void finishPlannerInput(View input) {
        android.view.inputmethod.InputMethodManager keyboard=getSystemService(android.view.inputmethod.InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(input.getWindowToken(),0);
        input.clearFocus();
    }

    private void planner(LinearLayout panel,List<Entry> entries) {
        add(panel,plainAction("Call Aura",()->callAura(new LivingPlan(this,store,connections,java.time.ZonedDateTime.now()).focus)),0);
        LinearLayout card=column();
        card.setBackground(fill(d(25),surface(),line()));
        pad(card,14,14,14,14);
        boolean connected=CalendarAi.configured(this);
        add(card,text(connected?"Plan your day":"Quick draft",18,ink(),TITLE),0);
        add(card,text(connected?"Shares your request, selected date and time zone with Aura.":
            "Try a title with today, tomorrow or a time like 14:00.",14,muted(),NORMAL),5);
        EditText words=field(card,"What would you like to plan?",prompt,true);
        words.setHint("Review the proposal tomorrow at 14:00");
        words.addTextChangedListener(watch(value->prompt=value));
        words.setEnabled(!working);
        TextView generate=button(working?"Working…":connected?"Ask Aura":"Build draft",true,()->buildDraft(connected,words));
        generate.setEnabled(!working);
        add(card,generate,12);
        if(!connected)add(card,button(CalendarAi.accountServiceAvailable(this)?"Sign in for Aura":"Aura settings",false,
            ()-> {if(CalendarAi.accountServiceAvailable(this))AreteAccountActivity.open(this);else cloudSettings();}),7);
        if(!answer.isEmpty())add(card,text(answer,15,ink(),NORMAL),12);
        if(draft!=null)add(card,button("Review draft",false,()->edit(draft,draft.event)),8);
        if(plannerReport!=null)add(card,aiReportButton(plannerReport),7);
        add(panel,card,4);
        add(panel,brief(entries),13);
    }

    private void buildDraft(boolean connected,EditText input) {
        String message=input.getText().toString().trim();
        if(message.isEmpty()) {input.setError("Write what you want to plan");return;}
        finishPlannerInput(input);
        if(!connected) {
            draft=quickDraft(message);
            answer="Draft ready. Review the date and time before saving.";
            plannerReport=null;
            renderSection(store.on(date));
            return;
        }
        requestCloudDraft(message);
    }

    private void requestCloudDraft(String message) {
        if(working)return;
        working=true;
        draft=null;
        answer="";
        plannerReport=null;
        LocalDate selected=date;
        if(plannerVisible())renderSection(store.on(date));
        aiExecutor.execute(()-> {
            try {
                CalendarAi.Result result=CalendarAi.plan(this,message,selected,ZoneId.systemDefault());
                runOnUiThread(()-> {
                    if(isDestroyed())return;
                    working=false;
                    answer=result.answer;
                    draft=fromCloud(result.draft,selected);
                    plannerReport=new AiReportTarget("planner");
                    if(plannerVisible())renderSection(store.on(date));
                });
            } catch(Exception error) {
                runOnUiThread(()-> {
                    if(isDestroyed())return;
                    working=false;
                    answer="Aura could not respond. Check your connection or try again.";
                    if(plannerVisible())renderSection(store.on(date));
                });
            }
        });
    }

    private enum AiReportReason {
        OFFENSIVE("offensive","Harmful or offensive"),
        MISLEADING("misleading","Misleading or unsafe"),
        OTHER("other","Something else");

        final String code,label;
        AiReportReason(String code,String label) {this.code=code;this.label=label;}
    }

    private static final class AiReportTarget {
        final String surface;
        final String id=UUID.randomUUID().toString();
        TextView control;
        boolean sending,sent;

        AiReportTarget(String surface) {this.surface=surface;}
    }

    private TextView aiReportButton(AiReportTarget target) {
        target.control=button("Report AI output",false,()->showAiReport(target));
        updateReportButton(target);
        return target.control;
    }

    private void updateReportButton(AiReportTarget target) {
        target.control.setText(target.sent?"Report sent":target.sending?"Sending report…":"Report AI output");
        target.control.setEnabled(!target.sent&&!target.sending);
    }

    private void showAiReport(AiReportTarget target) {
        if(target.sent||target.sending)return;
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Report AI output",25,ink(),TITLE),0);
        add(body,text("The Aretē team receives your reason and any details you enter below. "
            +"Leave out names and other personal details.",14,muted(),NORMAL),7);
        if(AreteAccounts.verifiedUser(this)==null) {
            add(body,text("Use a verified Aretē account to send a report.",14,muted(),NORMAL),9);
            add(body,button("Sign in",true,()-> {dialog.dismiss();AreteAccountActivity.open(this);}),12);
            add(body,button("Cancel",false,dialog::dismiss),6);
            showSheet(dialog,body);
            return;
        }

        RadioGroup reasons=new RadioGroup(this);
        for(AiReportReason reason:AiReportReason.values()) {
            RadioButton choice=new RadioButton(this);
            choice.setId(View.generateViewId());
            choice.setTag(reason);
            choice.setText(reason.label);
            choice.setTextColor(ink());
            choice.setTextSize(15);
            choice.setMinHeight(d(48));
            choice.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},
                new int[]{accent(),muted()}));
            reasons.addView(choice,new RadioGroup.LayoutParams(MATCH,WRAP));
        }
        add(body,reasons,8);
        EditText details=field(body,"What did the AI show? (optional)","",true);
        details.setFilters(new InputFilter[]{new InputFilter.LengthFilter(CalendarAi.MAX_REPORT_DETAILS_CHARS)});
        TextView status=text("",14,muted(),NORMAL);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setVisibility(View.GONE);
        add(body,status,8);
        LinearLayout actions=row();
        TextView cancel=button("Cancel",false,dialog::dismiss);
        TextView send=button("Send report",true,()->{});
        send.setEnabled(false);
        reasons.setOnCheckedChangeListener((group,id)->send.setEnabled(id!=View.NO_ID&&!target.sending));
        click(send,()-> {
            View selected=reasons.findViewById(reasons.getCheckedRadioButtonId());
            if(selected==null||target.sending||target.sent)return;
            AiReportReason reason=(AiReportReason)selected.getTag();
            String words=details.getText().toString().trim();
            target.sending=true;
            updateReportButton(target);
            setReportFormEnabled(reasons,details,send,false);
            cancel.setText("Close");
            status.setText("Sending report…");
            status.setVisibility(View.VISIBLE);
            finishPlannerInput(details);
            aiExecutor.execute(()-> {
                String error=null;
                try {CalendarAi.report(this,target.id,reason.code,target.surface,words);}
                catch(java.io.IOException failure) {error=failure.getMessage()==null?"Could not send the report. Try again.":failure.getMessage();}
                String failure=error;
                runOnUiThread(()-> {
                    if(isDestroyed())return;
                    target.sending=false;
                    target.sent=failure==null;
                    updateReportButton(target);
                    if(!dialog.isShowing())return;
                    if(target.sent) {
                        status.setText("Report sent. Thank you.");
                        cancel.setText("Done");
                        send.setVisibility(View.GONE);
                    } else {
                        status.setText(failure);
                        cancel.setText("Cancel");
                        setReportFormEnabled(reasons,details,send,true);
                    }
                });
            });
        });
        pair(actions,cancel,send);
        add(body,actions,12);
        showSheet(dialog,body);
    }

    private void setReportFormEnabled(RadioGroup reasons,EditText details,TextView send,boolean enabled) {
        for(int i=0;i<reasons.getChildCount();i++)reasons.getChildAt(i).setEnabled(enabled);
        details.setEnabled(enabled);
        send.setEnabled(enabled);
    }

    private Entry quickDraft(String message) {
        LocalDate chosen=date;
        final Matcher when=QUICK_DAY.matcher(message);
        if(when.find()) {
            chosen=when.group(1).equalsIgnoreCase("tomorrow")?LocalDate.now().plusDays(1):LocalDate.now();
            message=when.replaceFirst("");
        }
        LocalTime at=null;
        Matcher time=QUICK_TIME.matcher(message);
        if(time.find()) {
            at=LocalTime.of(Integer.parseInt(time.group(1)),Integer.parseInt(time.group(2)));
            message=time.replaceFirst("");
        }
        String cleaned=message.trim().replaceAll("\\s+"," ");
        return new Entry(null,cleaned.isEmpty()?"New task":cleaned,chosen,at,null,"",false,false);
    }

    private Entry fromCloud(JSONObject value,LocalDate fallback) {
        if(value==null)return null;
        String title=value.optString("title").trim();
        if(title.isEmpty())return null;
        LocalDate day=fallback;
        try { day=LocalDate.parse(value.optString("date")); } catch(java.time.DateTimeException ignored) {}
        LocalTime start=parseTime(value.optString("time")), end=parseTime(value.optString("endTime"));
        if(start==null||end!=null&&!end.isAfter(start))end=null;
        return new Entry(null,title,day,start,end,"","event".equalsIgnoreCase(value.optString("kind")),false);
    }

    private LocalTime parseTime(String value) {
        try {return LocalTime.parse(value);}
        catch(java.time.DateTimeException ignored) {return null;}
    }

    private void showMembership() {
        startActivity(new Intent(this,MembershipActivity.class));
    }

    private void settings() {
        if(tab!=SETTINGS)selectTab(SETTINGS);
    }

    private void settingsPage() {
        LinearLayout header=row();
        header.addView(headerControl("back","Back to You",()->selectTab(YOU)),
            new LinearLayout.LayoutParams(d(48),d(48)));
        TextView title=headline("Settings",32);
        pad(title,12,0,0,0);
        header.addView(title,new LinearLayout.LayoutParams(0,WRAP,1));
        add(page,header,7);
        String name=connections.name().trim();
        LinearLayout profile=row();
        profile.setBackground(touch(d(23),surface(),Color.TRANSPARENT));
        pad(profile,14,13,12,13);
        profile.addView(ProfileUi.avatar(this,name,Color.WHITE,Color.TRANSPARENT),new LinearLayout.LayoutParams(d(47),d(47)));
        LinearLayout labels=column();
        pad(labels,12,0,6,0);
        TextView display=text(name.isEmpty()?"Profile":name,18,ink(),MEDIUM);
        display.setMaxLines(2);
        display.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(labels,display,0);
        add(labels,text("Profile and account",13,muted(),NORMAL),2);
        profile.addView(labels,new LinearLayout.LayoutParams(0,WRAP,1));
        profile.addView(icon("next",muted(),17));
        click(profile,()->AreteProfileActivity.open(this));
        add(page,profile,20);

        LinearLayout tiles=row();
        LinearLayout look=shortcut("Appearance",appearanceName(appearance),true,this::appearanceSheet);
        String daily=DailyPlanningReminder.summary(this).replace("Daily around ","Around ");
        LinearLayout reminder=shortcut("Daily reminder",daily,false,
            ()->DailyPlanningReminder.configure(this,()->render(false,true)));
        if(getResources().getConfiguration().fontScale>1.32f) {
            add(page,look,12);
            add(page,reminder,10);
        } else {
            pair(tiles,look,reminder);
            for(int i=0;i<tiles.getChildCount();i++)tiles.getChildAt(i).getLayoutParams().height=MATCH;
            add(page,tiles,12);
        }
        LinearLayout schedule=settingsGroup("My day");
        settingsRow(schedule,"timer","Planning hours",clock(planningHour("start",PLANNING_OPEN))+" – "+
            clock(planningHour("end",PLANNING_CLOSE)),this::planningHours);
        boolean timed=AlarmOptions.notifications(this)&&AlarmOptions.channelEnabled(this,ReminderScheduler.alertChannelId(this));
        String alerts=!timed?"Check access":!AlarmOptions.exact(this)?"Approximate":"Exact timing";
        settingsRow(schedule,"bell","Alerts and alarms",alerts,this::alertsSettings);
        settingsRow(schedule,"health","Calendar & health",connections.calendarLinked()?"Linked":"",this::connectionsSettings);
        LinearLayout personalize=settingsGroup("Personalization");
        settingsRow(personalize,"memory","Aura memory",AuraMemory.enabled(this)?"On":"Paused",this::memorySettings);
        settingsRow(personalize,"aura","Aura & voice",EveningReviewActivity.preferredVoice(this).label,this::chooseReviewVoice);
        settingsRow(personalize,"wave","Aura settings","",this::cloudSettings);
        settingsRow(personalize,"widgets","Home-screen widgets","",()->startActivity(new Intent(this,WidgetWeatherActivity.class)));
        LinearLayout extra=settingsGroup("Account & support");
        settingsRow(extra,"membership","Membership","Aretē & Aretē+",this::showMembership);
        settingsRow(extra,"book","About Aretē","v"+BuildConfig.VERSION_NAME,()->AreteAboutActivity.open(this));
        settingsRow(extra,"practice","More","",this::otherSettings);
    }

    private void chooseReviewVoice() {
        boolean connected=ReviewVoice.available(this);
        ReviewVoiceSheet picker=new ReviewVoiceSheet(this,ReviewPalette.current(this,java.time.ZonedDateTime.now()),
            EveningReviewActivity.preferredVoice(this),connected,voice->{
                EveningReviewActivity.storeVoice(this,voice,connected);
                render(false,true);
            },()->{});
        picker.show(motion());
    }

    private LinearLayout shortcut(String name,String value,boolean landscape,Runnable action) {
        LinearLayout tile=column();
        tile.setBackground(touch(d(22),surface(),Color.TRANSPARENT));
        pad(tile,13,12,13,13);
        FrameLayout art=new FrameLayout(this);
        art.setBackground(fill(d(14),dark()?0xff383041:0xfffff0e7,Color.TRANSPARENT));
        art.setClipToOutline(true);
        if(landscape)art.addView(new DayLandscape(this,period,dark(),false,surface()),
            new FrameLayout.LayoutParams(MATCH,d(90)));
        else {
            art.setBackground(panelGradient(14,dark()?0xff42344f:0xfffae6fa,dark()?0xff594151:0xffffe4cf,
                dark()?0xff413253:0xfff2eaff,Color.TRANSPARENT));
            art.addView(icon("bell",dark()?0xffffc69d:0xff9e5034,30),new FrameLayout.LayoutParams(d(42),d(42),Gravity.CENTER));
        }
        tile.addView(art,new LinearLayout.LayoutParams(MATCH,d(58)));
        add(tile,text(name,15,ink(),MEDIUM),10);
        add(tile,text(value,13,muted(),NORMAL),3);
        click(tile,action);
        return tile;
    }

    private LinearLayout settingsGroup(String heading) {
        TextView name=text(heading,13,muted(),MEDIUM);
        if(Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        pad(name,9,0,0,0);
        add(page,name,20);
        LinearLayout group=column();
        group.setBackground(fill(d(23),surface(),Color.TRANSPARENT));
        pad(group,13,3,13,3);
        add(page,group,8);
        return group;
    }

    private void settingsRow(LinearLayout group,String mark,String title,String value,Runnable action) {
        if(group.getChildCount()!=0)separator(group);
        LinearLayout link=row();
        link.setMinimumHeight(d(56));
        link.setBackground(touch(d(15),Color.TRANSPARENT,Color.TRANSPARENT));
        link.addView(mark.equals("aura")?MistHeader.orb(this,22):icon(mark,mark.equals("health")?
            sectionColor(SECTION_HABITS):accent(),20),new LinearLayout.LayoutParams(d(25),d(26)));
        TextView label=text(title,15,ink(),MEDIUM);
        pad(label,10,8,5,8);
        link.addView(label,new LinearLayout.LayoutParams(0,WRAP,1));
        if(!value.isEmpty()) {
            TextView status=text(value,13,muted(),NORMAL);
            status.setGravity(Gravity.END);
            status.setMaxWidth(d(Math.min(165,getResources().getConfiguration().screenWidthDp*.32f)));
            link.addView(status);
        }
        link.addView(icon("next",muted(),16),new LinearLayout.LayoutParams(d(22),d(30)));
        click(link,action);
        add(group,link,0);
    }

    private void connectionsSettings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,headline("Calendar & health",25),0);
        healthMetrics(body);
        add(body,text("Time zone · "+ZoneId.systemDefault().getId(),14,muted(),NORMAL),8);
        add(body,button("Planning hours",false,()-> {dialog.dismiss();planningHours();}),8);
        if(!connections.account().isEmpty())
            add(body,text("Calendar account · "+connections.account(),14,muted(),NORMAL),5);
        add(body,button("Link Google Calendar",false,()-> {
            dialog.dismiss();
            connections.chooseGoogle();
        }),12);
        add(body,button(connections.calendarLinked()?"Choose calendars":"Connect calendars",false,()-> {
            dialog.dismiss();
            connections.connectCalendar();
        }),6);
        if(connections.calendarLinked()||!connections.account().isEmpty())add(body,button("Disconnect calendars",false,()-> {
            dialog.dismiss();
            connections.disconnect();
        }),6);
        add(body,button("Connect Samsung Health",false,()-> {
            dialog.dismiss();
            connections.connectHealth();
        }),6);
        add(body,button("Back to settings",false,()-> {
            dialog.dismiss();
            settings();
        }),12);
        showSheet(dialog,body);
    }

    private void planningHours() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Planning hours",25,ink(),TITLE),0);
        add(body,text("Choose when Aretē should suggest time for tasks.",14,muted(),NORMAL),6);
        LocalTime[] hours={planningHour("start",PLANNING_OPEN),planningHour("end",PLANNING_CLOSE)};
        for(int i=0;i<hours.length;i++) {
            int index=i;
            String label=i==0?"Start":"End";
            TextView option=button(label+" · "+clock(hours[i]),false,()->{});
            click(option,()->pickTime(label,hours[index],false,picked-> {
                hours[index]=picked;
                option.setText(label+" · "+clock(picked));
            }));
            add(body,option,8);
        }
        add(body,button("Save planning hours",true,()-> {
            if(!hours[1].isAfter(hours[0])) {
                Toast.makeText(this,"Choose an end time after the start time",Toast.LENGTH_LONG).show();
                return;
            }
            planningPreferences().edit().putString("start",hours[0].toString()).putString("end",hours[1].toString()).apply();
            dialog.dismiss();
            render(false,true);
            if(tab!=SETTINGS)connectionsSettings();
        }),12);
        add(body,button(tab==SETTINGS?"Cancel":"Back to Calendar and Health",false,()-> {
            dialog.dismiss();
            if(tab!=SETTINGS)connectionsSettings();
        }),7);
        showSheet(dialog,body);
    }

    private void otherSettings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("More",25,ink(),TITLE),0);
        add(body,button("Open phone Clock",false,this::openClock),12);
        add(body,button("Open task list",false,()-> {
            dialog.dismiss();
            selectTab(TASKS);
        }),6);
        add(body,button("Open Aura",false,()-> {
            dialog.dismiss();
            openHomeSection(SECTION_AI);
        }),6);
        add(body,button("Open previous Aretē",false,()-> {
            dialog.dismiss();
            startActivity(new Intent(this,MainActivity.class));
        }),6);
        add(body,button("Back to settings",false,()-> {
            dialog.dismiss();
            settings();
        }),12);
        showSheet(dialog,body);
    }

    private void alertsSettings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        ReminderScheduler.ensureChannel(this);
        add(body,text("Alerts and alarms",25,ink(),TITLE),0);
        TextView testStatus=text(ReminderScheduler.testStatus(this),14,muted(),NORMAL);
        testStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(body,testStatus,6);
        boolean notifications=AlarmOptions.notifications(this);
        String alarmChannelId=ReminderScheduler.alertChannelId(this);
        String dailyChannelId=ReminderScheduler.dailyChannelId(this);
        boolean alarmChannel=AlarmOptions.channelEnabled(this,alarmChannelId);
        if(notifications&&alarmChannel)add(body,button("Test alert in 20 seconds",true,()-> {
            if(ReminderScheduler.scheduleTest(this)>0)testStatus.setText(ReminderScheduler.testStatus(this));
            else {
                dialog.dismiss();
                alertsSettings();
            }
        }),10);
        Runnable updateTest=new Runnable() {
            @Override public void run() {
                if(!dialog.isShowing())return;
                String status=ReminderScheduler.testStatus(CalendarActivity.this);
                if(!status.contentEquals(testStatus.getText()))testStatus.setText(status);
                testStatus.postDelayed(this,1000);
            }
        };
        dialog.setOnDismissListener(ignored->testStatus.removeCallbacks(updateTest));

        add(body,button(notifications?"Notifications · On":"Turn on notifications",!notifications,()-> {
            if(!notifications&&requestAlertNotifications(true))dialog.dismiss();
            else openAlertSettings(dialog,new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
        }),14);
        String alarmStatus=!alarmChannel?"Blocked":!AlarmOptions.alarmSounds(this)?"Silent":
            AlarmOptions.channelHighPriority(this,alarmChannelId)?"Priority":"Sound on";
        add(body,button("Timed reminders · "+alarmStatus,notifications&&!alarmChannel,()->
            openAlertSettings(dialog,alertChannelSettings(alarmChannelId))),7);
        boolean dailyChannel=AlarmOptions.channelEnabled(this,dailyChannelId);
        add(body,button(dailyChannel?"Daily reminders":"Daily reminders · Blocked",false,()->
            openAlertSettings(dialog,alertChannelSettings(dailyChannelId))),7);
        add(body,text("Tap a category to change its sound and pop-up settings in Android.",13,muted(),NORMAL),6);
        boolean exact=AlarmOptions.exact(this);
        if(!exact&&Build.VERSION.SDK_INT>=31&&Build.VERSION.SDK_INT<=32) {
            add(body,button("Allow exact alarms",true,()->openAlertSettings(dialog,
                new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,appSettingsUri()))),7);
        }
        add(body,text(exact?"Exact alarm timing is available.":"Android may delay alerts while exact alarm access is off.",
            13,muted(),NORMAL),5);
        boolean fullScreen=AlarmOptions.enabled(this,AlarmOptions.FULL_SCREEN);
        if(Build.VERSION.SDK_INT>=34&&fullScreen&&!AlarmOptions.fullScreenPermission(this)) {
            add(body,button("Allow lock-screen popups",true,()->openAlertSettings(dialog,
                new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,appSettingsUri()))),7);
        }
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager.getCurrentInterruptionFilter()==NotificationManager.INTERRUPTION_FILTER_NONE) {
            add(body,text("Do Not Disturb is silencing alarms and notifications.",13,muted(),NORMAL),7);
        }
        boolean samsung="samsung".equalsIgnoreCase(Build.MANUFACTURER);
        boolean restricted=AlarmOptions.restricted(this);
        if(samsung||restricted) {
            add(body,text(restricted?"Android is restricting Aretē in the background. Open App info and check Battery.":
                "On Samsung, remove Aretē from Sleeping apps or Deep sleeping apps under Battery → Background usage limits.",
                13,muted(),NORMAL),9);
            add(body,button("Open Android app info",false,()->openAlertSettings(dialog,
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,appSettingsUri()))),5);
        }
        alarmToggle(body,dialog,"Timed task and event starts",AlarmOptions.STARTS);
        alarmToggle(body,dialog,"Linked calendar alerts",AlarmOptions.LINKED);
        alarmToggle(body,dialog,"Event end alerts",AlarmOptions.ENDS);
        alarmToggle(body,dialog,"Full-screen alarms",AlarmOptions.FULL_SCREEN);
        alarmToggle(body,dialog,"Event titles on lock screen",AlarmOptions.TITLES);
        add(body,button("Open phone Clock",false,this::openClock),12);
        add(body,button("Close",false,()->closeSheet(dialog)),7);
        showSheet(dialog,body);
        testStatus.postDelayed(updateTest,1000);
    }

    private void alarmToggle(LinearLayout body,Dialog dialog,String label,String option) {
        boolean current=AlarmOptions.enabled(this,option);
        add(body,button(label+(current?" · On":" · Off"),false,()-> {
            AlarmOptions.set(this,option,!current);
            dialog.dismiss();
            alertsSettings();
        }),8);
    }

    private Uri appSettingsUri() {return Uri.fromParts("package",getPackageName(),null);}

    private Intent alertChannelSettings(String channel) {
        return new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,channel);
    }

    private void openAlertSettings(Dialog dialog,Intent intent) {
        try {
            startActivity(intent);
            resumeAlerts=true;
            dialog.dismiss();
        } catch(ActivityNotFoundException|SecurityException unavailable) {
            Toast.makeText(this,"Open Android Settings → Apps → Aretē to manage alerts.",Toast.LENGTH_LONG).show();
        }
    }

    private boolean requestAlertNotifications(boolean returnToSettings) {
        if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            return false;
        android.content.SharedPreferences choices=getSharedPreferences("arete_alert_choices",MODE_PRIVATE);
        boolean requested=choices.getBoolean("notification_requested",false);
        if(requested&&(!returnToSettings||!shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)))return false;
        choices.edit().putBoolean("notification_requested",true).apply();
        alertsAfterPermission=returnToSettings;
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},ALERT_NOTIFICATION_PERMISSION);
        return true;
    }

    private boolean checkAlertSetup() {
        return checkAlertSetup(false);
    }

    private boolean checkAlertSetup(boolean daily) {
        dailyPermission=daily;
        return requestAlertNotifications(false)||showMissingAlertSetup();
    }

    private boolean showMissingAlertSetup() {
        ReminderScheduler.ensureChannel(this);
        String missing;
        if(!AlarmOptions.notifications(this))missing="Turn on Android notifications to receive this reminder.";
        else if(dailyPermission&&!AlarmOptions.channelEnabled(this,ReminderScheduler.dailyChannelId(this)))
            missing="Turn on the daily reminders notification category.";
        else if(!dailyPermission&&!AlarmOptions.channelEnabled(this,ReminderScheduler.alertChannelId(this)))
            missing="Turn on the timed reminders notification category.";
        else if(!AlarmOptions.exact(this))missing="Allow exact timing for on-time reminders.";
        else return false;
        String title=missing.startsWith("Allow exact")?"Timing may be delayed":"Notifications are off";
        new AlertDialog.Builder(this).setTitle(title).setMessage("Your reminder is saved. "+missing)
            .setNegativeButton("Later",null).setPositiveButton("Open alert settings",(ignored,choice)->alertsSettings()).show();
        return true;
    }

    private String appearanceName(int mode) {
        if(mode==DAY)return "Day";
        if(mode==NIGHT)return "Night";
        return "Automatic";
    }

    private void appearanceSheet() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Appearance",26,ink(),TITLE),0);
        add(body,text("Automatic follows your phone’s local time.",14,muted(),NORMAL),6);
        android.widget.Switch reduced=new android.widget.Switch(this);
        reduced.setText("Reduce motion");
        reduced.setTextSize(16);
        reduced.setTextColor(ink());
        reduced.setMinHeight(d(50));
        reduced.setChecked(new Store(this).data.optBoolean("reducedMotion"));
        reduced.setOnCheckedChangeListener((view,checked)-> {
            Store tracking=new Store(this);
            Store.put(tracking.data,"reducedMotion",checked);
            tracking.save();
            loadMotionPreference();
            render(false,true);
        });
        add(body,reduced,12);
        for(int mode=AUTO;mode<=NIGHT;mode++) {
            int selected=mode;
            TextView option=button(appearanceName(mode),appearance==mode,()-> {
                appearance=selected;
                getSharedPreferences("arete_appearance",MODE_PRIVATE).edit().putInt("mode",selected).apply();
                LauncherWidgets.refresh(this);
                dialog.dismiss();
                render(true,true);
            });
            option.setSelected(appearance==mode);
            add(body,option,mode==AUTO?13:7);
        }
        add(body,button("Close",false,()->closeSheet(dialog)),8);
        showSheet(dialog,body);
    }

    private void cloudSettings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Aura settings",25,ink(),TITLE),0);
        if(CalendarAi.accountServiceAvailable(this)) {
            add(body,text(AreteAccounts.verifiedUser(this)==null?"Sign in to a verified Aretē account to use Aura.":
                "Aura is available for this account.",14,muted(),NORMAL),6);
            if(AreteAccounts.verifiedUser(this)==null)add(body,button("Sign in to Aretē",true,()-> {
                dialog.dismiss();AreteAccountActivity.open(this);
            }),8);
        }
        boolean automatic=briefingPreferences().getBoolean("automatic",true);
        add(body,button(automatic?"Daily briefing · On":"Daily briefing · Off",false,()-> {
            briefingPreferences().edit().putBoolean("automatic",!automatic).apply();
            dialog.dismiss();render(false,true);
        }),9);
        add(body,text("Aura can use the date, time zone and counts of meetings, open tasks and remaining habits for online planning suggestions. Daily brief reads health data and speaks on your phone.",13,muted(),NORMAL),6);
        add(body,text("Custom Cloudflare Worker",17,ink(),MEDIUM),15);
        EditText endpoint=field(body,"Worker URL",CalendarAi.endpoint(this),false);
        endpoint.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        EditText key=field(body,"Access key","",false);
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout actions=row();
        pair(actions,button("Cancel",false,dialog::dismiss),button("Save connection",true,()-> {
            try {
                CalendarAi.configure(this,endpoint.getText().toString().trim(),key.getText().toString().trim());
                dialog.dismiss();
                render(false,true);
            } catch(IllegalArgumentException error) {
                endpoint.setError(error.getMessage());
            }
        }));
        add(body,actions,12);
        if(CalendarAi.manualConfigured(this))add(body,button("Remove custom Worker",false,()-> {
            CalendarAi.configure(this,"","");
            dialog.dismiss();
            render(false,true);
        }),8);
        showSheet(dialog,body);
    }

    private void search() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,headline("Search Plan",25),0);
        EditText field=field(body,"Search", "",false);
        field.setHint("Task, event or habit");
        TextView clear=plainAction("Clear search",()->{field.setText("");field.requestFocus();});
        clear.setVisibility(View.GONE);
        add(body,clear,0);
        LinearLayout results=column();
        add(body,results,9);
        add(body,button("Close",false,dialog::dismiss),8);
        field.addTextChangedListener(watch(value-> {
            results.removeAllViews();
            clear.setVisibility(value.isEmpty()?View.GONE:View.VISIBLE);
            String needle=value.trim().toLowerCase(Locale.ROOT);
            if(needle.isEmpty())return;
            List<Entry> matches=store.search(value);
            for(Entry e:matches) {
                TextView match=button(e.title+"  ·  "+longDate(e.date),false,()-> {dialog.dismiss();edit(e,e.event);});
                add(results,match,6);
            }
            for(DeviceCalendar.Occurrence event:connections.events()) {
                if(!event.title.toLowerCase(Locale.ROOT).contains(needle)
                    &&!event.location.toLowerCase(Locale.ROOT).contains(needle))continue;
                add(results,button(event.title+" · Linked calendar",false,()-> {
                    dialog.dismiss();
                    showDeviceEvent(event);
                }),6);
            }
            for(JSONObject h:new Store(this).active(date)) {
                String name=h.optString("name");
                if(name.toLowerCase(Locale.ROOT).contains(needle))
                    add(results,button(name+" · Habit",false,()-> {dialog.dismiss();showHabit(h);}),6);
            }
            if(results.getChildCount()==0)add(results,text("No matching tasks, events or habits.",14,muted(),NORMAL),6);
        }));
        showSheet(dialog,body);
    }

    private void pickDate(LocalDate current,java.util.function.Consumer<LocalDate> onDate) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        new PlanningDatePicker(this,current,dialog,body,onDate);
        showSheet(dialog,body);
    }

    private void pickTime(String title,LocalTime current,java.util.function.Consumer<LocalTime> onTime) {
        pickTime(title,current,true,onTime);
    }

    private void pickTime(String title,LocalTime current,boolean clearable,java.util.function.Consumer<LocalTime> onTime) {
        TimePickerSheet.show(this,title,current,clearable&&current!=null?"Clear time":null,onTime);
    }

    Dialog sheet(LinearLayout body) {return sheet(body,false);}

    private Dialog sheet(LinearLayout body,boolean detail) {
        Dialog dialog=new Dialog(this) {
            @Override public void onBackPressed() {closeSheet(this);}
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        int side=getResources().getConfiguration().screenWidthDp<360?15:21;
        pad(body,side,detail?14:21,side,21);
        body.setBackground(fill(d(26),surface(),Color.TRANSPARENT));
        body.setFocusableInTouchMode(true);
        Window window=dialog.getWindow();
        if(window!=null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            if(Build.VERSION.SDK_INT>=31&&getSystemService(WindowManager.class).isCrossWindowBlurEnabled()) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams attributes=window.getAttributes();
                attributes.setBlurBehindRadius(d(6));
                window.setAttributes(attributes);
            }
        }
        return dialog;
    }

    void showSheet(Dialog dialog,LinearLayout body) {
        body.requestFocus();
        MistDialog.show(dialog,body,480,motion());
    }

    private void closeSheet(Dialog dialog) {
        Window window=dialog.getWindow();
        View panel=window==null?null:window.findViewById(android.R.id.content);
        if(panel==null||!motion()||!dialog.isShowing()) {
            dialog.dismiss();
            return;
        }
        panel.animate().cancel();
        panel.animate().alpha(.05f).scaleX(.94f).scaleY(.94f).setInterpolator(EASE)
            .setDuration(150).withEndAction(dialog::dismiss).start();
    }

    private void reveal(View view,long delay) {
        if(!motion())return;
        view.setAlpha(.72f);
        view.setTranslationY(d(13));
        view.setScaleX(.975f);
        view.setScaleY(.975f);
        view.animate().translationY(0).scaleX(1).scaleY(1).alpha(1)
            .setStartDelay(delay).setDuration(290).setInterpolator(EASE).start();
    }

    private String clock(LocalTime value) {
        String format=android.text.format.DateFormat.is24HourFormat(this)?"HH:mm":"h:mm a";
        return value.format(DateTimeFormatter.ofPattern(format,Locale.getDefault()));
    }

    private String longDate(LocalDate value) {return value.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));}

    LinearLayout row() {
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    LinearLayout column() {
        LinearLayout col=new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        return col;
    }

    void add(LinearLayout column,View view,int top) {
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(MATCH,WRAP);
        params.topMargin=d(top);
        column.addView(view,params);
    }

    void pair(LinearLayout row,View one,View two) {
        row.addView(one,new LinearLayout.LayoutParams(0,WRAP,1));
        LinearLayout.LayoutParams second=new LinearLayout.LayoutParams(0,WRAP,1);
        second.leftMargin=d(8);
        row.addView(two,second);
    }

    void pad(View view,int left,int top,int right,int bottom) {
        view.setPadding(d(left),d(top),d(right),d(bottom));
    }

    TextView text(String value,int size,int color,Typeface family) {
        TextView label=new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(family);
        label.setIncludeFontPadding(false);
        return label;
    }

    TextView button(String name,boolean primary,Runnable action) {
        TextView label=text(name,14,ink(),MEDIUM);
        label.setGravity(Gravity.CENTER);
        label.setMinHeight(d(46));
        pad(label,10,8,10,8);
        decorateButton(label,primary);
        click(label,action);
        return label;
    }

    private void decorateButton(TextView label,boolean emphasized) {
        label.setTextColor(emphasized?onPrimary():ink());
        label.setBackground(touch(d(22),emphasized?primary():soft(),Color.TRANSPARENT));
    }

    void click(View view,Runnable action) {
        view.setFocusable(true);
        view.setOnClickListener(v->action.run());
        if(motion()) {
            StateListAnimator animator=new StateListAnimator();
            animator.addState(new int[]{android.R.attr.state_pressed,android.R.attr.state_enabled},press(view,.984f,85));
            animator.addState(new int[0],press(view,1,155));
            view.setStateListAnimator(animator);
        }
    }

    private AnimatorSet press(View view,float scale,long duration) {
        AnimatorSet set=new AnimatorSet();
        set.playTogether(ObjectAnimator.ofFloat(view,View.SCALE_X,scale),
            ObjectAnimator.ofFloat(view,View.SCALE_Y,scale));
        set.setDuration(duration);
        set.setInterpolator(scale==1?SETTLE:EASE);
        return set;
    }

    private ImageView icon(String name,int color,int size) {
        ImageView view=new ImageView(this);
        view.setImageDrawable(new Visuals.Icon(this,name,color,size));
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    ImageView iconControl(String name,String description,Runnable click) {
        ImageView view=icon(name,ink(),21);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        view.setContentDescription(description);
        view.setBackground(touch(d(17),soft(),line()));
        click(view,click);
        return view;
    }



    private void caption(LinearLayout target,String label,View input) {
        if(input.getId()==View.NO_ID)input.setId(View.generateViewId());
        TextView title=text(label,13,muted(),MEDIUM);
        title.setLabelFor(input.getId());
        add(target,title,11);
        add(target,input,5);
    }

    private EditText field(LinearLayout target,String label,String initial,boolean multiline) {
        EditText edit=new EditText(this);
        edit.setTextColor(ink());
        edit.setHintTextColor(muted());
        edit.setTextSize(16);
        edit.setSingleLine(!multiline);
        if(multiline) {
            edit.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            edit.setMinLines(2);
            edit.setMaxLines(4);
            edit.setGravity(Gravity.TOP|Gravity.START);
        }
        edit.setText(initial);
        edit.setBackground(fill(d(16),soft(),line()));
        pad(edit,12,10,12,10);
        caption(target,label,edit);
        return edit;
    }

    private TextWatcher watch(java.util.function.Consumer<String> callback) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {callback.accept(s.toString());}
            @Override public void afterTextChanged(Editable content) {}
        };
    }

    GradientDrawable fill(int radius,int color,int stroke) {
        GradientDrawable background=new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(radius);
        if(stroke!=Color.TRANSPARENT)background.setStroke(Math.max(1,d(.5f)),stroke);
        return background;
    }

    RippleDrawable touch(int radius,int color,int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(dark()?0x3ec8b6fb:0x304f499b),fill(radius,color,stroke),
            fill(radius,Color.WHITE,Color.TRANSPARENT));
    }

    private interface GestureAction {void run(int direction);}

    private final class SwipeFrame extends FrameLayout {
        private final int slop=ViewConfiguration.get(CalendarActivity.this).getScaledTouchSlop();
        private final Rect gestureBounds=new Rect();
        private final int[] rootPosition=new int[2];
        private LinearLayout touchedPage;
        private View touchedSurface;
        private float x,y;
        private boolean sectionGesture;
        private View entryTarget;
        private boolean starring;
        private boolean dragging;

        SwipeFrame() {super(CalendarActivity.this);}

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x=event.getRawX();
                    y=event.getRawY();
                    touchedPage=canStart(event)?page:null;
                    sectionGesture=tab==PLAN&&hit(homeAgenda,(int)x-rootPosition[0],(int)y-rootPosition[1]);
                    touchedSurface=touchedPage==null?null:sectionGesture?homeAgenda:touchedPage;
                    starring=false;
                    entryTarget=null;
                    if(touchedSurface!=null&&sectionGesture&&dayFilter!=SECTION_CALENDAR) {
                        for(int i=0;i<homeAgenda.getChildCount();i++) {
                            View child=homeAgenda.getChildAt(i);
                            if(child.getTag() instanceof Entry&&hit(child,(int)x-rootPosition[0],(int)y-rootPosition[1])) {
                                entryTarget=child;
                                break;
                            }
                        }
                    }
                    dragging=false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if(touchedPage==page&&touchedSurface!=null) {
                        float dx=Math.abs(event.getRawX()-x);
                        float dy=Math.abs(event.getRawY()-y);
                        if(dy>slop&&dy>dx) {
                            touchedPage=null;
                            touchedSurface=null;
                            return false;
                        }
                        if(dx>slop*1.6f&&dx>dy*1.5f) {
                            dragging=true;
                            starring=entryTarget!=null&&(event.getRawX()-x)*readingDirection()>0;
                            if(starring)touchedSurface=entryTarget;
                            touchedSurface.animate().cancel();
                            if(!sectionGesture)touchedSurface.setTranslationY(0);
                            return true;
                        }
                    }
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    touchedPage=null;
                    touchedSurface=null;
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if(!dragging)return super.onTouchEvent(event);
            float dx=event.getRawX()-x;
            int step=(dx<0?1:-1)*readingDirection();
            int next=(sectionGesture?dayFilter:tab)+step;
            boolean available=sectionGesture?next>=SECTION_IMPORTANT&&next<=SECTION_AI:tab!=TASKS&&next>=HOME&&next<=YOU;
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if(touchedPage==page&&touchedSurface!=null&&motion()) {
                        float limit=available||starring?d(sectionGesture?44:86):d(18);
                        if(starring)dx=readingDirection()*Math.max(0,dx*readingDirection());
                        touchedSurface.setTranslationX(Math.max(-limit,Math.min(limit,dx*.30f)));
                        touchedSurface.setAlpha(1-Math.abs(touchedSurface.getTranslationX())/d(560));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    float dy=Math.abs(event.getRawY()-y);
                    if(starring) {
                        boolean mark=touchedPage==page&&entryTarget.getParent()==homeAgenda
                            &&dx*readingDirection()>d(72)&&Math.abs(dx)>dy*1.3f;
                        releaseSwipe();
                        if(mark) {
                            Entry selected=(Entry)entryTarget.getTag();
                            Entry current=store.find(selected.id);
                            if(current!=null&&current.important==selected.important) {
                                store.setImportant(current.id,!current.important);
                                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                                Toast.makeText(CalendarActivity.this,current.important?"Removed from Important":"Added to Important",Toast.LENGTH_SHORT).show();
                            }
                            render(false,true);
                        }
                        return true;
                    }
                    if(touchedPage==page&&available&&Math.abs(dx)>d(55)&&Math.abs(dx)>dy*1.3f) {
                        if(sectionGesture)selectFilter(next);
                        else selectTab(next);
                        touchedPage=null;
                        touchedSurface=null;
                        dragging=false;
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                        return true;
                    }
                    releaseSwipe();
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                case MotionEvent.ACTION_CANCEL:
                    releaseSwipe();
                    break;
            }
            return true;
        }

        private boolean canStart(MotionEvent event) {
            if(tab==SETTINGS)return false;
            AccessibilityManager manager=getSystemService(AccessibilityManager.class);
            if(manager!=null&&manager.isTouchExplorationEnabled())return false;
            float at=event.getX();
            if(at<getPaddingLeft()+d(23)||at>getWidth()-getPaddingRight()-d(23))return false;
            if(getCurrentFocus() instanceof EditText)return false;
            root.getLocationOnScreen(rootPosition);
            int windowX=(int)event.getRawX()-rootPosition[0];
            int windowY=(int)event.getRawY()-rootPosition[1];
            return !hit(dock,windowX,windowY)&&!hit(dateGestures,windowX,windowY)
                &&!hit(briefGestures,windowX,windowY);
        }

        private boolean hit(View view,int x,int y) {
            return view!=null&&view.getGlobalVisibleRect(gestureBounds)&&gestureBounds.contains(x,y);
        }

        private void releaseSwipe() {
            if(touchedSurface!=null) {
                if(motion())touchedSurface.animate().translationX(0).alpha(1).setDuration(220).setInterpolator(EASE).start();
                else {
                    touchedSurface.setTranslationX(0);
                    touchedSurface.setAlpha(1);
                }
            }
            dragging=false;
            touchedPage=null;
            touchedSurface=null;
        }
    }

    private final class GestureDeck extends LinearLayout {
        private final GestureAction action;
        private final boolean vertical;
        private final int slop=ViewConfiguration.get(CalendarActivity.this).getScaledTouchSlop();
        private float x,y;
        private boolean dragging;

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int state=e.getActionMasked();
            if(!vertical&&state==MotionEvent.ACTION_DOWN)calendarTouch=true;
            boolean handled=super.dispatchTouchEvent(e);
            if(!vertical&&(state==MotionEvent.ACTION_UP||state==MotionEvent.ACTION_CANCEL||
                state==MotionEvent.ACTION_DOWN&&!handled)) {
                calendarTouch=false;
                if(calendarPending){calendarPending=false;connectionChanged();}
            }
            return handled;
        }

        GestureDeck(GestureAction action,boolean vertical) {
            super(CalendarActivity.this);
            this.action=action;
            this.vertical=vertical;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if(event.getActionMasked()==MotionEvent.ACTION_DOWN) {
                x=event.getRawX();
                y=event.getRawY();
                dragging=false;
                if(vertical)getParent().requestDisallowInterceptTouchEvent(true);
            }
            if(event.getActionMasked()==MotionEvent.ACTION_MOVE&&direction(event)) {
                dragging=true;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int state=event.getActionMasked();
            if(state==MotionEvent.ACTION_MOVE&&direction(event)) {
                dragging=true;
                if(!vertical&&calendarGrid!=null&&motion())calendarGrid.drag(event.getRawX()-x);
                if(vertical&&agendaCard!=null&&motion()) {
                    float offset=(event.getRawY()-y)*.65f;
                    agendaCard.setTranslationY(Math.max(-d(48),Math.min(d(68),offset)));
                }
            }
            if(state==MotionEvent.ACTION_UP&&dragging) {
                float distance=vertical?event.getRawY()-y:event.getRawX()-x;
                View moved=agendaCard;
                if(Math.abs(distance)>d(30))
                    action.run(vertical?(distance>0?1:-1):(distance>0?-1:1)*readingDirection());
                else if(!vertical&&calendarGrid!=null&&motion())calendarGrid.settle();
                if(vertical&&moved!=null&&moved==agendaCard)moved.animate().translationY(0).setDuration(180).start();
                dragging=false;
                return true;
            }
            if(state==MotionEvent.ACTION_CANCEL) {
                dragging=false;
                if(vertical&&agendaCard!=null)agendaCard.setTranslationY(0);
                if(!vertical&&calendarGrid!=null&&motion())calendarGrid.settle();
            }
            return dragging||super.onTouchEvent(event)||!vertical;
        }

        private boolean direction(MotionEvent event) {
            float dx=Math.abs(event.getRawX()-x), dy=Math.abs(event.getRawY()-y);
            return vertical?dy>slop&&dy>dx*1.3f:dx>slop&&dx>dy*1.3f;
        }
    }
}
