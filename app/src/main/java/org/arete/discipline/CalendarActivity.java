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
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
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
import android.text.InputType;
import android.text.Layout;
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
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.arete.discipline.CalendarStore.Entry;
import org.json.JSONObject;

/** Calendar-first home for ARETĒ. Entries are usable offline. */
public final class CalendarActivity extends Activity {
    private static final int MATCH=-1, WRAP=-2;
    private static final int HOME=0, CALENDAR=1, TASKS=2, PLANNER=3;
    private static final int SECTION_IMPORTANT=0, SECTION_TODO=1, SECTION_CALENDAR=2, SECTION_HABITS=3,
        SECTION_MEETINGS=4, SECTION_AI=5;
    private static final String[] HOME_SECTIONS={"Important","To-do","Calendar","Habits","Meetings","ARETĒ AI"};
    private static final int AUTO=0, DAY=1, NIGHT=2;
    private static final int ALERT_NOTIFICATION_PERMISSION=211;
    private static final Typeface NORMAL=Typeface.create("sans-serif",Typeface.NORMAL);
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final Typeface TITLE=Typeface.create("sans-serif",Typeface.BOLD);
    private static final PathInterpolator EASE=new PathInterpolator(.22f,.78f,.16f,1f);
    private static final PathInterpolator SPRING=new PathInterpolator(.24f,1.12f,.33f,1f);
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
    private LifeArtwork.Background backdrop;
    private ScrollView scroll;
    private LinearLayout page;
    private LinearLayout homeAgenda;
    private HorizontalScrollView filterStrip;
    private final LinearLayout[] filterChips=new LinearLayout[HOME_SECTIONS.length];
    private int filterScrollX;
    private View agendaCard,briefingCard,dateGestures,briefGestures;
    private LocalDate date=LocalDate.now();
    private LocalDate lastToday=date;
    private DayTheme localPhase=DayTheme.current();
    private boolean night=localPhase.dark;
    private boolean motionPreference=true;
    private boolean firstResume=true;
    private boolean resumeAlerts,alertsAfterPermission;
    private long settlingUntil;
    private int appearance,tab,dayFilter;
    private boolean wordingInProgress;
    private Runnable pendingBrief;
    private boolean fullMonth, briefOpen, working;
    private String prompt="",answer="";
    private String planChange;
    private Entry draft;
    private final Runnable connectedUpdate=()-> {
        if(root!=null&&tab==HOME&&!isDestroyed()&&!plannerInputFocused())render(false,true);
    };
    private final BroadcastReceiver clockChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            LocalDate today=LocalDate.now();
            boolean changed=!lastToday.equals(today);
            if(changed&&date.equals(lastToday))date=today;
            lastToday=today;
            if(changed||Intent.ACTION_TIMEZONE_CHANGED.equals(intent.getAction()))connections.loadCalendar(date);
            if(!plannerInputFocused()&&(changed||localPhase!=DayTheme.current()
                ||tab==HOME&&dayFilter==SECTION_CALENDAR&&briefOpen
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
            tab=state.getInt("tab");
            fullMonth=state.getBoolean("month");
            briefOpen=state.getBoolean("brief");
            dayFilter=Math.max(SECTION_IMPORTANT,Math.min(SECTION_AI,state.getInt("filter")));
            if(tab==CALENDAR||tab==PLANNER) {
                dayFilter=tab==CALENDAR?SECTION_CALENDAR:SECTION_AI;
                tab=HOME;
            }
            prompt=state.getString("prompt","");
        }
        root=new FrameLayout(this);
        root.setBackgroundColor(background());
        backdrop=new LifeArtwork.Background(this,dark());
        root.addView(backdrop,new FrameLayout.LayoutParams(MATCH,MATCH));
        content=new SwipeFrame();
        root.addView(content,new FrameLayout.LayoutParams(MATCH,MATCH));
        scroll=new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content.addView(scroll,new FrameLayout.LayoutParams(MATCH,MATCH));
        dock=new FrameLayout(this);
        FrameLayout.LayoutParams dockBounds=new FrameLayout.LayoutParams(d(130),d(58),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dockBounds.setMargins(d(19),0,d(19),d(10));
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
        if(intent==null||!intent.hasExtra(LauncherWidgets.EXTRA_DESTINATION))return;
        String destination=intent.getStringExtra(LauncherWidgets.EXTRA_DESTINATION);
        intent.removeExtra(LauncherWidgets.EXTRA_DESTINATION);
        if(destination==null)return;
        switch(destination) {
            case "agenda", "journey" -> {
                LocalDate day=LocalDate.now();
                Entry event=null;
                if("journey".equals(destination)) {
                    String id=intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_ID);
                    String selectedDay=intent.getStringExtra(LauncherWidgets.EXTRA_EVENT_DAY);
                    if(id!=null)event=store.find(id);
                    if(event!=null&&event.event)day=event.date;
                    else if(selectedDay!=null) {
                        try {day=LocalDate.parse(selectedDay);}
                        catch(java.time.DateTimeException ignored) {}
                    }
                }
                setDate(day);
                openHomeSection(SECTION_CALENDAR);
                if(event!=null&&event.event)showEntry(event);
            }
            case "health" -> connectionsSettings();
            case "progress" -> {
                setDate(LocalDate.now());
                openHomeSection(SECTION_HABITS);
            }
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
        motionPreference=!settings.optBoolean("reducedMotion")&&!settings.optBoolean("batterySaver");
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

    @Override protected void onStop() {
        if(voiceSheet!=null)voiceSheet.background();
        if(root!=null) {
            root.removeCallbacks(connectedUpdate);
            if(pendingBrief!=null)root.removeCallbacks(pendingBrief);
            pendingBrief=null;
            connections.background();
            unregisterReceiver(clockChanges);
        }
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putString("date",date.toString());
        out.putInt("tab",tab);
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
        if(tab!=HOME)selectTab(HOME);
        else if(dayFilter!=SECTION_IMPORTANT)selectFilter(SECTION_IMPORTANT);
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
                dock.setVisibility(keyboard.bottom>bars.bottom?View.GONE:View.VISIBLE);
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
    int ink() {return dark()?0xfff4f3ff:0xff1b1d35;}
    int muted() {return dark()?0xffbec1db:0xff4c536e;}
    private int accent() {return dark()?0xffcdc4ff:0xff4b3a91;}
    private int lilac() {return dark()?0xffd6c1ff:0xff674197;}
    int soft() {return dark()?0xff262b4b:0xffecedf9;}
    private int surface() {return dark()?0xff1a203b:0xfffcfcff;}
    private int background() {return dark()?0xff11162c:0xfff8f9ff;}
    private int line() {return dark()?0xff3b456b:0xffced4eb;}
    int primary() {return dark()?0xffddd3ff:0xff42347f;}
    int onPrimary() {return dark()?0xff27203f:0xfffbf9ff;}
    int d(float dp) {return Visuals.dp(this,dp);}

    private void render(boolean animated,boolean preserve) {
        render(animated,preserve,0);
    }

    private void render(boolean animated,boolean preserve,int direction) {
        root.removeCallbacks(connectedUpdate);
        settlingUntil=animated&&motion()?SystemClock.uptimeMillis()+470:0;
        localPhase=DayTheme.current();
        night=appearance==NIGHT||appearance==AUTO&&localPhase.dark;
        bars();
        root.setBackgroundColor(background());
        backdrop.setNight(night,motion());
        int before=preserve?scroll.getScrollY():0;
        scroll.removeAllViews();
        homeAgenda=null;
        filterStrip=null;
        agendaCard=null;
        briefingCard=null;
        dateGestures=null;
        briefGestures=null;
        FrameLayout wrapper=new FrameLayout(this);
        page=column();
        page.setPadding(d(19),d(9),d(19),d(99));
        int width=getResources().getConfiguration().screenWidthDp>=660?d(620):MATCH;
        wrapper.addView(page,new FrameLayout.LayoutParams(width,WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        scroll.addView(wrapper,new ScrollView.LayoutParams(MATCH,WRAP));
        if(tab!=HOME)add(page,button("Back to day",false,()->selectTab(HOME)),0);
        if(tab==HOME)home();
        else tasks();
        navigation();
        scroll.post(()->scroll.scrollTo(0,before));
        if(animated&&motion()) {
            page.setAlpha(direction==0?.84f:.62f);
            if(direction==0)page.setTranslationY(d(12));
            else page.setTranslationX(d(64)*direction);
            page.animate().translationX(0).translationY(0).alpha(1)
                .setDuration(315).setInterpolator(EASE).start();
            if(tab==HOME) {
                String[] tags={"plan widget","event widget","habit widget"};
                for(int i=0;i<tags.length;i++) {
                    View widget=page.findViewWithTag(tags[i]);
                    if(widget!=null)reveal(widget,65+55L*i);
                }
            }
        }
    }

    private void navigation() {
        dock.removeAllViews();
        dock.setBackground(panelGradient(30,dark()?0xf2293155:0xfaffffff,
            dark()?0xf2212746:0xf7f6f4ff,dark()?0xf2292248:0xf5eceeff,line()));
        dock.setElevation(d(6));
        LinearLayout bar=row();
        bar.setGravity(Gravity.CENTER);
        ImageView add=iconControl("plus","Add",this::addSheet);
        add.setImageDrawable(new Visuals.Icon(this,"plus",onPrimary(),24));
        add.setBackground(touch(d(25),primary(),Color.TRANSPARENT));
        ImageView voice=iconControl("mic","Voice",this::voice);
        voice.setImageDrawable(new Visuals.Icon(this,"mic",accent(),23));
        voice.setBackground(touch(d(25),soft(),line()));
        bar.addView(add,new LinearLayout.LayoutParams(d(51),d(51)));
        LinearLayout.LayoutParams mic=new LinearLayout.LayoutParams(d(51),d(51));
        mic.leftMargin=d(5);
        bar.addView(voice,mic);
        dock.addView(bar,new FrameLayout.LayoutParams(MATCH,MATCH));
    }

    private void selectTab(int selected) {
        if(selected==CALENDAR) {
            selectFilter(SECTION_CALENDAR);
            return;
        }
        if(selected==PLANNER) {
            openHomeSection(SECTION_AI);
            return;
        }
        if(tab==selected)return;
        int direction=(selected>tab?1:-1)*readingDirection();
        tab=selected;
        render(true,false,direction);
    }

    private int readingDirection() {
        return root.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?-1:1;
    }

    private void home() {
        List<Entry> entries=store.on(date);
        Store tracking=new Store(this);
        List<JSONObject> habits=tracking.active(date);
        int meetings=connections.events().size(),openTasks=0,openHabits=0;
        for(Entry item:entries) {
            if(item.event)meetings++;
            else if(!item.done)openTasks++;
        }
        for(JSONObject habit:habits)if(!tracking.done(habit.optString("id"),date.toString()))openHabits++;

        dayHeader(meetings,openTasks,openHabits,entries);
        HealthTilesData.Snapshot health=connections.health();
        LinearLayout metrics=row();
        metric(metrics,"walk","Steps",health.steps==null?"—":java.text.NumberFormat.getIntegerInstance().format(health.steps),
            dark()?0xff96dcff:0xff166080);
        metric(metrics,"moon","Sleep",health.sleepMinutes==null?"—":minutes(health.sleepMinutes),lilac());
        metric(metrics,"workout","Workout",health.exerciseMinutes==null?"—":minutes(health.exerciseMinutes),
            dark()?0xff8fe1cc:0xff246e61);
        add(page,metrics,10);

        add(page,homeFilters(entries),12);
        add(page,newPlan(entries),13);
        add(page,button(DailyReviewData.Period.at(java.time.ZonedDateTime.now()).title,false,this::showDailyReview),10);
        homeAgenda=column();
        add(page,homeAgenda,19);
        renderSection(entries);
        AlarmManager.AlarmClockInfo alarm=getSystemService(AlarmManager.class).getNextAlarmClock();
        if(alarm!=null) {
            java.time.ZonedDateTime at=java.time.Instant.ofEpochMilli(alarm.getTriggerTime()).atZone(ZoneId.systemDefault());
            boolean arete=alarm.getShowIntent()!=null&&getPackageName().equals(alarm.getShowIntent().getCreatorPackage());
            add(page,button((arete?"Next ARETĒ alarm":"Next phone alarm")+" · "+clock(at.toLocalTime()),false,
                arete?this::alertsSettings:this::openClock),11);
        }
    }

    private void showDailyReview() {
        startActivity(new Intent(this,EveningReviewActivity.class));
    }

    private void selectFilter(int filter) {
        if(tab!=HOME) {
            tab=HOME;
            dayFilter=filter;
            render(true,false);
            return;
        }
        if(dayFilter==filter)return;
        if(plannerInputFocused())finishPlannerInput(getCurrentFocus());
        int direction=Integer.signum(filter-dayFilter)*readingDirection();
        dayFilter=filter;
        if(homeAgenda==null)return;
        homeAgenda.animate().cancel();
        renderSection(store.on(date));
        for(int i=0;i<filterChips.length;i++) {
            LinearLayout chip=filterChips[i];
            chip.setSelected(i==dayFilter);
            decorateChip(chip,i==dayFilter);
        }
        showSelectedFilter(true);
        animateSection(direction);
    }

    private void openHomeSection(int section) {
        selectFilter(section);
        HorizontalScrollView strip=filterStrip;
        if(strip==null)return;
        strip.post(()-> {
            if(filterStrip!=strip)return;
            Rect top=new Rect(0,0,strip.getWidth(),strip.getHeight());
            scroll.offsetDescendantRectToMyCoords(strip,top);
            int y=Math.max(0,top.top-d(8));
            if(motion())scroll.smoothScrollTo(0,y);
            else scroll.scrollTo(0,y);
        });
    }

    private HorizontalScrollView homeFilters(List<Entry> entries) {
        HorizontalScrollView strip=new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        filterStrip=strip;
        LinearLayout filters=row();
        int important=0;
        for(Entry item:entries)if(item.important)important++;
        java.util.Set<String> marked=importantOccurrences();
        for(DeviceCalendar.Occurrence event:connections.events())if(marked.contains(event.key()))important++;
        for(int i=0;i<HOME_SECTIONS.length;i++) {
            int section=i;
            LinearLayout chip=dayChip(HOME_SECTIONS[i],i==SECTION_IMPORTANT?important:0,i==dayFilter,
                ()-> {if(section==SECTION_AI)openHomeSection(section);else selectFilter(section);});
            filterChips[i]=chip;
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(WRAP,WRAP);
            if(i>0)size.setMarginStart(d(7));
            filters.addView(chip,size);
        }
        strip.addView(filters,new FrameLayout.LayoutParams(WRAP,WRAP));
        int savedPosition=filterScrollX;
        strip.post(()-> {
            if(filterStrip!=strip)return;
            strip.scrollTo(savedPosition,0);
            showSelectedFilter(false);
        });
        strip.setOnScrollChangeListener((view,x,y,oldX,oldY)-> {
            if(view==filterStrip)filterScrollX=x;
        });
        return strip;
    }

    private void showSelectedFilter(boolean animate) {
        HorizontalScrollView strip=filterStrip;
        LinearLayout chip=filterChips[dayFilter];
        if(strip==null||chip==null||strip.getWidth()==0)return;
        int visibleFrom=strip.getScrollX();
        int visibleTo=visibleFrom+strip.getWidth();
        if(chip.getLeft()>=visibleFrom&&chip.getRight()<=visibleTo)return;
        int next=chip.getLeft()-(strip.getWidth()-chip.getWidth())/2;
        if(animate&&motion())strip.smoothScrollTo(next,0);
        else strip.scrollTo(next,0);
    }

    private void animateSection(int direction) {
        homeAgenda.setTranslationX(0);
        homeAgenda.setAlpha(1);
        if(!motion())return;
        homeAgenda.setTranslationX(d(25)*direction);
        homeAgenda.setAlpha(.86f);
        homeAgenda.animate().alpha(1).translationX(0).setDuration(220).setInterpolator(EASE).start();
    }

    private void renderSection(List<Entry> entries) {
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
        add(panel,text("Important for this day",19,ink(),MEDIUM),0);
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
        if(!hasItems)add(panel,text("Open any task or event and choose Mark important.",14,muted(),NORMAL),8);
    }

    private void todoSection(LinearLayout panel,List<Entry> entries) {
        sectionTitle(panel,"To-do for this day","New task",()->edit(null,false));
        boolean hasOpen=false;
        for(Entry item:entries)if(!item.event&&!item.done) {
            add(panel,entryRow(item,false),7);
            hasOpen=true;
        }
        if(!hasOpen)add(panel,text("You’re caught up for this day.",14,muted(),NORMAL),8);
        boolean hasDone=false;
        for(Entry item:entries)if(!item.event&&item.done) {
            if(!hasDone)add(panel,text("Completed",15,muted(),MEDIUM),15);
            add(panel,entryRow(item,false),7);
            hasDone=true;
        }
    }

    private void habitsSection(LinearLayout panel) {
        sectionTitle(panel,"Daily habits","New habit",()->editHabit(null,""));
        Store tracking=new Store(this);
        List<JSONObject> habits=tracking.active(date);
        for(JSONObject habit:habits) {
            add(panel,habitRow(habit,tracking.done(habit.optString("id"),date.toString())),7);
        }
        if(habits.isEmpty())add(panel,text("There are no habits for this day.",14,muted(),NORMAL),8);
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
        sectionTitle(panel,"Meetings and events","New event",()->edit(null,true));
        boolean hasItems=false;
        for(Entry item:entries)if(item.event) {
            add(panel,entryRow(item,false),7);
            hasItems=true;
        }
        for(DeviceCalendar.Occurrence event:connections.events()) {
            add(panel,deviceRow(event),7);
            hasItems=true;
        }
        if(!hasItems)add(panel,text("There are no meetings or events for this day.",14,muted(),NORMAL),8);
    }

    private void sectionTitle(LinearLayout panel,String title,String action,Runnable run) {
        LinearLayout header=row();
        header.addView(text(title,19,ink(),MEDIUM),new LinearLayout.LayoutParams(0,WRAP,1));
        LinearLayout.LayoutParams actionSize=new LinearLayout.LayoutParams(WRAP,WRAP);
        actionSize.setMarginStart(d(10));
        header.addView(button(action,false,run),actionSize);
        add(panel,header,0);
    }

    private void dayHeader(int meetings,int tasks,int habits,List<Entry> entries) {
        LinearLayout header=row();
        LinearLayout dateLockup=row();
        TextView number=text(date.format(DateTimeFormatter.ofPattern("dd")),63,ink(),TITLE);
        number.setLetterSpacing(-.052f);
        number.setMaxLines(1);
        number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        dateLockup.addView(number,new LinearLayout.LayoutParams(WRAP,WRAP));
        View dot=new View(this);
        dot.setBackground(fill(d(5),dark()?0xffff8097:0xffb43b58,Color.TRANSPARENT));
        dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dotSize=new LinearLayout.LayoutParams(d(9),d(9));
        dotSize.leftMargin=d(8);
        dateLockup.addView(dot,dotSize);
        dateLockup.setContentDescription(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))+". Choose date");
        click(dateLockup,()->pickDate(date,this::setDate));
        header.addView(dateLockup,new LinearLayout.LayoutParams(0,WRAP,1));

        LinearLayout context=column();
        TextView month=text(date.format(DateTimeFormatter.ofPattern("MMM ’yy",Locale.getDefault())),16,
            dark()?0xffc5c7e1:0xff424965,MEDIUM);
        month.setGravity(Gravity.END);
        add(context,month,0);
        TextView weekday=text(date.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL,Locale.getDefault()),14,muted(),NORMAL);
        weekday.setGravity(Gravity.END);
        add(context,weekday,3);
        click(context,()->pickDate(date,this::setDate));

        int actionSize=d(48), membershipGap=d(10), settingsGap=d(6);
        int pageWidth=page.getLayoutParams().width;
        if(pageWidth==MATCH)pageWidth=d(getResources().getConfiguration().screenWidthDp);
        float headerWidth=pageWidth-page.getPaddingLeft()-page.getPaddingRight();
        float dateWidth=Layout.getDesiredWidth(number.getText(),number.getPaint())+d(17);
        float contextWidth=Math.max(Layout.getDesiredWidth(month.getText(),month.getPaint()),
            Layout.getDesiredWidth(weekday.getText(),weekday.getPaint()));
        boolean inlineContext=headerWidth>=dateWidth+contextWidth+2*actionSize+membershipGap+settingsGap+d(8);
        if(inlineContext)header.addView(context,new LinearLayout.LayoutParams(WRAP,WRAP));

        ImageView membership=iconControl("membership","Membership status, Free plan",this::showMembership);
        if(Build.VERSION.SDK_INT>=30) {
            membership.setContentDescription("Membership status");
            membership.setStateDescription("Free plan");
        }
        membership.setTooltipText("Membership status");
        membership.setImageDrawable(new Visuals.Icon(this,"membership",accent(),23));
        membership.setBackground(touch(d(24),soft(),line()));
        LinearLayout.LayoutParams membershipSize=new LinearLayout.LayoutParams(actionSize,actionSize);
        membershipSize.setMarginStart(membershipGap);
        header.addView(membership,membershipSize);

        ImageView settings=iconControl("settings","Settings",this::settings);
        settings.setImageDrawable(new Visuals.Icon(this,"settings",accent(),18));
        settings.setBackground(touch(d(24),surface(),line()));
        LinearLayout.LayoutParams settingsSize=new LinearLayout.LayoutParams(actionSize,actionSize);
        settingsSize.setMarginStart(settingsGap);
        header.addView(settings,settingsSize);
        add(page,header,3);
        if(!inlineContext) {
            month.setGravity(Gravity.START);
            weekday.setGravity(Gravity.START);
            add(page,context,0);
        }

        String salute=localPhase.greeting.replaceFirst("[.]$","");
        String name=connections.name();
        LinearLayout greetingLine=row();
        View avatar=ProfileUi.avatar(this,name,accent(),soft());
        avatar.setContentDescription("Open profile");
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        click(avatar,()->AreteProfileActivity.open(this));
        greetingLine.addView(avatar,new LinearLayout.LayoutParams(d(44),d(44)));
        TextView greeting=text("",21,muted(),NORMAL);
        greeting.setText(emphasis(salute+(name.isEmpty()?".":", "+name+"."),name));
        greeting.setLetterSpacing(-.017f);
        LinearLayout.LayoutParams words=new LinearLayout.LayoutParams(0,WRAP,1);
        words.setMarginStart(d(9));
        greetingLine.addView(greeting,words);
        add(page,greetingLine,7);

        maybeRefreshBriefing();
        String statement=dayWording(meetings,tasks,habits);
        TimePlanning.Slot free=homePlanningWindow(entries);
        String slot=free==null?"":freeWindowLabel(free);
        if(free!=null)statement+=" "+slot+".";
        TextView summary=text("",20,muted(),NORMAL);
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
        add(page,summary,4);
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

    private LinearLayout dayChip(String name,int count,boolean selected,Runnable action) {
        LinearLayout chip=row();
        chip.setGravity(Gravity.CENTER);
        chip.setMinimumHeight(d(44));
        pad(chip,12,4,12,4);
        if(count>0) {
            TextView bubble=text(count>99?"99+":Integer.toString(count),11,accent(),MEDIUM);
            bubble.setGravity(Gravity.CENTER);
            bubble.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(d(23),d(23));
            bounds.setMarginEnd(d(5));
            chip.addView(bubble,bounds);
            if(Build.VERSION.SDK_INT>=30)chip.setStateDescription(count+" marked");
        }
        TextView label=text(name,13,ink(),MEDIUM);
        label.setMaxLines(1);
        label.setGravity(Gravity.CENTER);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(label,new LinearLayout.LayoutParams(WRAP,WRAP));
        chip.setContentDescription(name);
        chip.setSelected(selected);
        decorateChip(chip,selected);
        click(chip,action);
        return chip;
    }

    private void decorateChip(LinearLayout chip,boolean selected) {
        GradientDrawable glass;
        if(dark()) {
            glass=selected?panelGradient(23,0xf0e8e0ff,0xe2d3c6ff,0xd0b8acf0,0x9df4ecff)
                :panelGradient(23,0xa53a4264,0xbc293252,0xc3171d35,0xa968749e);
        } else {
            glass=selected?panelGradient(23,0xef6651aa,0xe74c3b91,0xdf39317c,0xab6d5eaa)
                :panelGradient(23,0xe0ffffff,0xd2f5f3ff,0xc3e6eafa,0xa7a1aed2);
        }
        chip.setBackground(new RippleDrawable(ColorStateList.valueOf(dark()?0x42c5b5f9:0x32584a94),
            glass,fill(d(23),Color.WHITE,Color.TRANSPARENT)));
        ((TextView)chip.getChildAt(chip.getChildCount()-1)).setTextColor(selected?onPrimary():ink());
        if(chip.getChildCount()>1) {
            TextView bubble=(TextView)chip.getChildAt(0);
            bubble.setTextColor(selected?0xff473075:accent());
            bubble.setBackground(fill(d(14),selected?0xfff0e7ff:soft(),Color.TRANSPARENT));
        }
    }

    private LinearLayout newPlan(List<Entry> entries) {
        LinearLayout plan=column();
        plan.setTag("plan widget");
        pad(plan,10,12,10,11);
        plan.setBackground(dark()
            ?panelGradient(27,0xff292b54,0xff29234a,0xff1a1f3c,0xff4f5382)
            :panelGradient(27,0xffecedff,0xfff2eaff,0xffe0ebff,0xffc9cfef));
        LifeArtwork.PlanMark mark=new LifeArtwork.PlanMark(this,dark()?0xffede8ff:0xff483479);
        plan.addView(mark,new LinearLayout.LayoutParams(MATCH,d(75)));
        int shown=0;
        for(Entry item:entries)if(!item.event&&shown<3) {
            add(plan,planCheck(item.id,item.title,item.done,()-> {
                planChange=item.id;
                store.setDone(item.id,!item.done);
                render(false,true);
            }),shown++==0?6:4);
        }
        planChange=null;
        if(shown==0)add(plan,button("Add a task",false,()->edit(null,false)),6);

        return plan;
    }

    private LinearLayout planCheck(String id,String title,boolean checked,Runnable action) {
        LinearLayout button=row();
        button.setMinimumHeight(d(42));
        pad(button,7,4,8,4);
        int tint=checked?(dark()?0xff302653:0xffe1d7f8):(dark()?0xff323759:0xfff7f5ff);
        button.setBackground(touch(d(20),tint,Color.TRANSPARENT));
        ImageView mark=icon("check",onPrimary(),13);
        if(!checked)mark.setImageDrawable(null);
        mark.setBackground(fill(d(11),checked?primary():Color.TRANSPARENT,checked?Color.TRANSPARENT:muted()));
        button.addView(mark,new LinearLayout.LayoutParams(d(21),d(21)));
        TextView name=text(title,13,ink(),NORMAL);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,WRAP,1);
        size.leftMargin=d(8);
        button.addView(name,size);
        button.setContentDescription((checked?"Reopen ":"Complete ")+title);
        button.setSelected(checked);
        click(button,action);
        if(id.equals(planChange)&&motion()) {
            mark.setScaleX(.60f);
            mark.setScaleY(.60f);
            mark.animate().scaleX(1).scaleY(1).setDuration(300).setInterpolator(SPRING).start();
        }
        return button;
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
            default:return "You have "+a+", "+b+" and "+c+" to check in on.";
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
            if(tab!=HOME||!shouldRefreshBriefing())return;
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
                if(tab==HOME&&date.equals(selected)&&!plannerInputFocused())render(false,true);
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
        hero.addView(new Atmosphere(),new FrameLayout.LayoutParams(MATCH,MATCH));
        dateGestures=hero;
        GestureDeck deck=new GestureDeck(new GestureAction() {
            @Override public void run(int sign) {moveDate(sign);}
        },false);
        deck.setOrientation(LinearLayout.VERTICAL);
        pad(deck,13,13,13,14);
        LinearLayout heading=row();
        LinearLayout month=column();
        String label=date.format(DateTimeFormatter.ofPattern("LLLL",Locale.getDefault()));
        TextView monthTitle=text(label,39,ink(),TITLE);
        monthTitle.setLetterSpacing(-.045f);
        monthTitle.setContentDescription(label+" "+date.getYear()+". Choose date");
        click(monthTitle,()->pickDate(date,this::setDate));
        add(month,monthTitle,0);
        add(month,text(Integer.toString(date.getYear()),14,muted(),MEDIUM),3);
        heading.addView(month,new LinearLayout.LayoutParams(0,WRAP,1));
        ImageView create=iconControl("plus","Add task or event",this::addSheet);
        create.setBackground(touch(d(19),primary(),Color.TRANSPARENT));
        create.setImageDrawable(new Visuals.Icon(this,"plus",onPrimary(),25));
        heading.addView(create,new LinearLayout.LayoutParams(d(48),d(48)));
        add(deck,heading,0);
        add(deck,dayGrid(),14);

        LinearLayout period=row();
        appendIcon(period,"back",fullMonth?"Previous month":"Previous week",()->moveDate(-1),0);
        TextView range=button(fullMonth?"Show week":"Show month",false,()-> {
            fullMonth=!fullMonth;
            render(false,true);
        });
        period.addView(range,new LinearLayout.LayoutParams(0,d(44),1));
        appendIcon(period,"arrow",fullMonth?"Next month":"Next week",()->moveDate(1),0);
        add(deck,period,3);

        LinearLayout tools=row();
        pair(tools,button("Today",false,()->setDate(LocalDate.now())),
            button("Search calendar",false,this::search));
        add(deck,tools,8);
        hero.addView(deck,new FrameLayout.LayoutParams(MATCH,WRAP));
        add(panel,hero,0);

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
        add(agenda,text(date.format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault())),25,ink(),TITLE),0);
        if(entries.isEmpty()&&connections.events().isEmpty()) {
            add(agenda,text("Nothing scheduled for this day.",14,muted(),NORMAL),8);
            add(agenda,button("Add to this day",false,()->edit(null,false)),11);
        } else {
            for(Entry entry:entries)add(agenda,entryRow(entry,false),8);
        }
        for(DeviceCalendar.Occurrence deviceEvent:connections.events())add(agenda,deviceRow(deviceEvent),8);
        add(panel,agenda,12);
    }

    private void toggleBrief() {
        float oldPosition=agendaCard==null?0:agendaCard.getY();
        briefOpen=!briefOpen;
        render(false,true);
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

    private LinearLayout dayGrid() {
        LinearLayout grid=column();
        LocalDate first=fullMonth?date.withDayOfMonth(1):date;
        first=first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate last=fullMonth?YearMonth.from(date).atEndOfMonth():first.plusDays(6);
        int days=(int)(last.toEpochDay()-first.toEpochDay()+1);
        int weeks=(days+6)/7;
        LocalDate gridEnd=first.plusDays(weeks*7L-1);
        List<Entry> scheduled=store.between(first,gridEnd);
        LinearLayout weekdays=row();
        for(DayOfWeek day:DayOfWeek.values()) {
            TextView text=text(day.getDisplayName(java.time.format.TextStyle.SHORT,Locale.getDefault()),10,muted(),MEDIUM);
            text.setGravity(Gravity.CENTER);
            weekdays.addView(text,new LinearLayout.LayoutParams(0,d(25),1));
        }
        add(grid,weekdays,0);
        LocalDate today=LocalDate.now();
        List<DeviceCalendar.Occurrence> linked=connections.gridEvents(first,gridEnd);
        ZoneId zone=ZoneId.systemDefault();
        for(int week=0;week<weeks;week++) {
            LinearLayout row=row();
            for(int column=0;column<7;column++) {
                LocalDate day=first.plusDays(week*7L+column);
                boolean occupied=false;
                for(Entry entry:scheduled)if(entry.date.equals(day)) {occupied=true;break;}
                if(!occupied)for(DeviceCalendar.Occurrence event:linked)if(event.occursOn(day,zone)) {
                    occupied=true;
                    break;
                }
                boolean selected=day.equals(date);
                LinearLayout cell=column();
                cell.setGravity(Gravity.CENTER);
                int fg=selected?onPrimary():day.getMonth()==date.getMonth()?ink():muted();
                cell.setBackground(touch(d(16),selected?primary():
                    day.equals(today)?(dark()?0xff354061:0xccffffff):Color.TRANSPARENT,Color.TRANSPARENT));
                TextView number=text(Integer.toString(day.getDayOfMonth()),15,fg,MEDIUM);
                number.setGravity(Gravity.CENTER);
                number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                cell.addView(number);
                View dot=new View(this);
                dot.setBackground(fill(d(3),occupied?fg:Color.TRANSPARENT,Color.TRANSPARENT));
                LinearLayout.LayoutParams dotSize=new LinearLayout.LayoutParams(d(4),d(4));
                dotSize.topMargin=d(3);
                cell.addView(dot,dotSize);
                cell.setSelected(selected);
                cell.setContentDescription(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))+(occupied?", entries scheduled":""));
                click(cell,()->setDate(day));
                LinearLayout.LayoutParams cellSize=new LinearLayout.LayoutParams(0,d(46),1);
                cellSize.setMargins(d(1),d(2),d(1),0);
                row.addView(cell,cellSize);
            }
            add(grid,row,0);
        }
        return grid;
    }

    private void moveDate(int amount) {setDate(fullMonth?date.plusMonths(amount):date.plusWeeks(amount));}

    private void setDate(LocalDate next) {
        int direction=Integer.signum(next.compareTo(date))*readingDirection();
        date=next;
        connections.loadCalendar(next);
        if(tab==HOME&&dayFilter==SECTION_CALENDAR) {
            render(false,true);
            if(motion()&&dateGestures!=null&&direction!=0) {
                dateGestures.setAlpha(.88f);
                dateGestures.setTranslationX(direction*d(13));
                dateGestures.animate().alpha(1).translationX(0).setDuration(200).setInterpolator(EASE).start();
            }
        } else render(true,false,direction);
    }

    private LinearLayout brief(List<Entry> entries) {
        LinearLayout block=column();
        pad(block,16,14,16,14);
        block.setBackground(fill(d(23),soft(),line()));
        long events=connections.events().size(), open=0;
        Entry next=null;
        for(Entry e:entries) {
            if(e.event)events++;
            if(!e.event&&!e.done)open++;
            if(next==null&&e.start!=null&&!e.done
                &&(!date.equals(LocalDate.now())||!e.start.isBefore(LocalTime.now())))next=e;
        }
        add(block,text("Day brief",20,ink(),TITLE),0);
        add(block,text(events+" "+(events==1?"event":"events")+" · "+open+" open "+(open==1?"task":"tasks"),
            15,ink(),MEDIUM),5);
        TimePlanning.Slot free=homePlanningWindow(entries);
        if(next!=null)add(block,text("Next  "+clock(next.start)+"  ·  "+next.title,14,muted(),NORMAL),5);
        if(free!=null)add(block,button(freeWindowLabel(free),false,()->reviewPlan(null,free.day,null,false)),8);
        return block;
    }

    private TimePlanning.Slot homePlanningWindow(List<Entry> entries) {
        if(date.isBefore(LocalDate.now())||!connections.availabilityReady(date))return null;
        List<Entry> local=new ArrayList<>(entries);
        local.addAll(store.on(date.minusDays(1)));
        ZoneId zone=ZoneId.systemDefault();
        return TimePlanning.find(date,planningHour("start",PLANNING_OPEN),planningHour("end",PLANNING_CLOSE),zone,
            Instant.now(),TimePlanning.DEFAULT_MINUTES,60,busyTimes(local,connections.events(),null,zone));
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

    private List<TimePlanning.Block> busyTimes(List<Entry> local,List<DeviceCalendar.Occurrence> linked,String except,ZoneId zone) {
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

    private int taskMinutes(Entry task) {
        return task.start==null||task.end==null||!task.end.isAfter(task.start)?TimePlanning.DEFAULT_MINUTES
            :(int)java.time.Duration.between(task.start,task.end).toMinutes();
    }

    private boolean samePlan(Entry previous,Entry current) {
        return current!=null&&!current.event&&!current.done&&previous.title.equals(current.title)
            &&previous.date.equals(current.date)&&java.util.Objects.equals(previous.start,current.start)
            &&java.util.Objects.equals(previous.end,current.end);
    }

    private void reviewPlan(Entry target,LocalDate requested,LocalTime exact,boolean evening) {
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
            if(linked==null) {status.setText("Calendar availability could not be checked. Please try again.");return;}
            Entry task=target==null?taskForFreeTime(from):store.find(target.id);
            if(task==null||task.done||task.event) {
                status.setText(target==null?"No open tasks without a time for this day.":"This task is no longer open.");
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
                return;
            }
            status.setText(task.title);
            status.setTextColor(ink());
            status.setTextSize(19);
            body.removeView(cancel);
            add(body,text(schedule(slot.day,slot.start,slot.end,"")+"  ·  "+minutes(minutes),15,muted(),NORMAL),7);
            TextView confirm=button(target==null?"Schedule task":"Move task",true,()->{});
            click(confirm,()->confirmPlan(task,slot,zone,dialog,status,confirm));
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

    private void confirmPlan(Entry task,TimePlanning.Slot slot,ZoneId zone,Dialog dialog,TextView status,TextView confirm) {
        confirm.setEnabled(false);
        connections.planningEvents(slot.day,slot.day,zone,linked-> {
            if(!dialog.isShowing())return;
            Entry current=store.find(task.id);
            if(linked==null||!zone.equals(ZoneId.systemDefault())||!samePlan(task,current)
                ||!TimePlanning.available(slot,zone,Instant.now(),
                    busyTimes(store.between(slot.day.minusDays(1),slot.day),linked,task.id,zone))) {
                status.setText("Your schedule changed. Open the planner again for a fresh time.");
                return;
            }
            try {
                store.save(new Entry(current.id,current.title,slot.day,slot.start,slot.end,current.notes,false,false));
                dialog.dismiss();
                setDate(slot.day);
                openHomeSection(SECTION_TODO);
                if(AlarmOptions.enabled(this,AlarmOptions.STARTS))checkAlertSetup();
                Toast.makeText(this,"Task scheduled",Toast.LENGTH_SHORT).show();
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

    private LinearLayout entryRow(Entry entry,boolean dayLabel) {
        LinearLayout card=row();
        card.setBackground(touch(d(19),tab==HOME&&dayFilter==SECTION_CALENDAR?soft():surface(),line()));
        pad(card,9,8,10,8);
        card.setMinimumHeight(d(64));
        if(entry.event) {
            ImageView dot=icon("timer",lilac(),21);
            card.addView(dot,new LinearLayout.LayoutParams(d(44),d(44)));
        } else {
            card.addView(iconControl(entry.done?"check":"target",
                (entry.done?"Reopen ":"Complete ")+entry.title,()-> {
                    store.setDone(entry.id,!entry.done);
                    render(false,true);
                }),new LinearLayout.LayoutParams(d(44),d(44)));
        }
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
        card.addView(icon("arrow",muted(),17),new LinearLayout.LayoutParams(d(25),d(35)));
        click(card,()->showEntry(entry));
        click(words,()->showEntry(entry));
        return card;
    }

    private LinearLayout deviceRow(DeviceCalendar.Occurrence event) {
        LinearLayout card=row();
        pad(card,12,11,12,11);
        card.setBackground(touch(d(20),surface(),line()));
        card.addView(icon("widgets",lilac(),20),new LinearLayout.LayoutParams(d(32),d(38)));
        LinearLayout words=column();
        add(words,text(event.title,17,ink(),MEDIUM),0);
        String time=event.allDay?"All day":linkedTime(event);
        add(words,text(time+" · Linked calendar",13,muted(),NORMAL),4);
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,WRAP,1);
        size.leftMargin=d(7);
        card.addView(words,size);
        card.addView(icon("arrow",muted(),17),new LinearLayout.LayoutParams(d(25),d(32)));
        click(card,()->showDeviceEvent(event));
        return card;
    }

    private LinearLayout habitRow(JSONObject habit,boolean done) {
        LinearLayout card=row();
        pad(card,9,8,10,8);
        card.setMinimumHeight(d(62));
        card.setBackground(touch(d(20),surface(),line()));
        String title=habit.optString("name","Habit");
        card.addView(iconControl(done?"check":"target",(done?"Undo ":"Check in ")+title,
            ()->toggleHabit(habit.optString("id"))),new LinearLayout.LayoutParams(d(44),d(44)));
        LinearLayout words=column();
        add(words,text(title,17,ink(),MEDIUM),0);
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
        for(JSONObject habit:tracking.active(date))if(id.equals(habit.optString("id"))) {
            tracking.toggle(id,date.toString());
            render(false,true);
            break;
        }
    }

    private void addSheet() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Add to your day",27,ink(),TITLE),0);
        LinearLayout task=quickAction("check","Task",accent(),()-> {dialog.dismiss();edit(null,false);});
        LinearLayout event=quickAction("widgets","Event",dark()?0xff9ddeff:0xff19597d,
            ()-> {dialog.dismiss();edit(null,true);});
        LinearLayout habit=quickAction("target","Habit",dark()?0xffaddfcc:0xff286b60,
            ()-> {dialog.dismiss();editHabit(null,"");});
        add(body,task,15);
        add(body,event,8);
        add(body,habit,8);
        add(body,button("Close",false,()->closeSheet(dialog)),8);
        showSheet(dialog,body);
        reveal(task,45);
        reveal(event,85);
        reveal(habit,125);
    }

    private LinearLayout quickAction(String symbol,String name,int tint,Runnable action) {
        LinearLayout card=row();
        card.setMinimumHeight(d(57));
        pad(card,9,6,13,6);
        card.setBackground(touch(d(18),soft(),line()));
        ImageView stamp=icon(symbol,tint,19);
        stamp.setBackground(fill(d(13),surface(),line()));
        card.addView(stamp,new LinearLayout.LayoutParams(d(39),d(39)));
        TextView label=text(name,17,ink(),MEDIUM);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams labelSize=new LinearLayout.LayoutParams(0,WRAP,1);
        labelSize.leftMargin=d(11);
        card.addView(label,labelSize);
        card.addView(icon("arrow",tint,16),new LinearLayout.LayoutParams(d(24),d(32)));
        card.setContentDescription(name);
        click(card,action);
        return card;
    }

    private void itemHeading(LinearLayout body,Dialog dialog,String kind,String title,Runnable edit) {
        LinearLayout controls=row();
        controls.addView(detailIcon("close","Close details",()->closeSheet(dialog)),new LinearLayout.LayoutParams(d(46),d(46)));
        controls.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        controls.addView(detailIcon("pen","Edit",edit),new LinearLayout.LayoutParams(d(46),d(46)));
        add(body,controls,0);

        TextView tag=text(kind,13,onPrimary(),MEDIUM);
        tag.setGravity(Gravity.CENTER);
        tag.setBackground(fill(d(17),primary(),Color.TRANSPARENT));
        pad(tag,14,6,14,6);
        LinearLayout.LayoutParams badge=new LinearLayout.LayoutParams(WRAP,WRAP);
        badge.gravity=Gravity.CENTER_HORIZONTAL;
        badge.topMargin=d(26);
        body.addView(tag,badge);

        TextView heading=text(title,36,ink(),TITLE);
        heading.setGravity(Gravity.CENTER);
        heading.setLetterSpacing(-.032f);
        pad(heading,5,0,5,0);
        add(body,heading,13);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);

        View rule=new View(this);
        rule.setBackgroundColor(line());
        LinearLayout.LayoutParams measure=new LinearLayout.LayoutParams(d(38),d(1));
        measure.gravity=Gravity.CENTER_HORIZONTAL;
        measure.topMargin=d(18);
        measure.bottomMargin=d(22);
        body.addView(rule,measure);
    }

    private ImageView detailIcon(String symbol,String description,Runnable action) {
        ImageView control=icon(symbol,ink(),19);
        control.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        control.setContentDescription(description);
        control.setBackground(touch(d(24),surface(),line()));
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
        row.setBackground(DetailsArt.row(this,dark()));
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

    private java.util.Set<String> importantOccurrences() {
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
        itemHeading(body,dialog,item.event?"Event":"Task",item.title,()-> {dialog.dismiss();edit(item,item.event);});
        detailRow(body,"timer","Schedule",schedule(item.date,item.start,item.end,item.event?"No time set":""));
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
        boolean important=item.important;
        add(body,detailButton(important?"Remove from important":"Mark important",false,()-> {
            store.setImportant(item.id,!important);dialog.dismiss();render(false,true);
        }),19);
        if(!item.event&&!item.done)add(body,detailButton("Move to next free slot",false,()-> {
            dialog.dismiss();
            reviewPlan(item,null,null,false);
        }),8);
        if(item.event||!item.done)add(body,detailButton(alert==null&&repeat==0?"Set reminder":"Change or clear reminder",true,
            ()-> {
                if(item.event)chooseReminder(item,dialog,alert);
                else taskReminderOptions(item,dialog,alert,repeat);
            }),8);
        if(item.start!=null)add(body,detailButton("Open in phone Clock",false,()->clockAlarm(item.title,item.start)),8);
        if(item.event)add(body,detailButton("Copy to phone calendar",false,()->connections.saveToDevice(item)),8);
        showSheet(dialog,body);
    }

    private void showDeviceEvent(DeviceCalendar.Occurrence item) {
        LinearLayout body=column();
        Dialog dialog=sheet(body,true);
        itemHeading(body,dialog,"Linked event",item.title,()->connections.openEvent(item,true));
        detailRow(body,"timer","Schedule",linkedSchedule(item));
        detailRow(body,"target","Location",item.location);
        boolean important=importantOccurrences().contains(item.key());
        add(body,detailButton(important?"Remove from important":"Mark important",false,()-> {
            setOccurrenceImportant(item,!important);
            dialog.dismiss();
            render(false,true);
        }),12);
        add(body,detailButton("Open in phone calendar",true,()->connections.openEvent(item,false)),20);
        if(item.start!=null)add(body,detailButton("Open in phone Clock",false,()->clockAlarm(item.title,item.start)),8);
        showSheet(dialog,body);
    }

    private void chooseReminder(Entry item,Dialog dialog,LocalTime current) {
        pickTime("Reminder time",current,selected-> {
            if(selected!=null&&!item.date.atTime(selected).isAfter(java.time.LocalDateTime.now())) {
                Toast.makeText(this,"Choose a reminder in the future",Toast.LENGTH_LONG).show();
                return;
            }
            store.setReminder(item.id,selected);
            dialog.dismiss();
            if(selected!=null)checkAlertSetup();
            render(false,true);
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
                    if(selected>0)repeatSaved(selected);
                } catch(IllegalArgumentException unavailable) {
                    Toast.makeText(this,unavailable.getMessage(),Toast.LENGTH_LONG).show();
                }
                render(false,true);
            });
        }),7);
        if(oneTime!=null||repeat>0)add(body,button("Turn reminder off",false,()-> {
            store.setReminder(item.id,null);
            options.dismiss();
            detail.dismiss();
            render(false,true);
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

    private void repeatSaved(int minutes) {
        if(!checkAlertSetup())Toast.makeText(this,"Reminder saved · "+repeatLabel(minutes),Toast.LENGTH_SHORT).show();
    }

    private void editHabit(JSONObject original,String proposed) {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text(original==null?"New habit":"Edit habit",27,ink(),TITLE),0);
        EditText name=field(body,"Habit name",original==null?proposed:original.optString("name"),false);
        EditText intention=field(body,"Daily intention",original==null?"":original.optString("target"),false);
        add(body,button("Save habit",true,()-> {
            String title=name.getText().toString().trim();
            if(title.isEmpty()) {name.setError("Enter a name");return;}
            Store tracking=new Store(this);
            JSONObject habit=original==null?Store.obj("id",Store.id(),"start",Store.today(),"icon","check"):
                tracking.find("habits",original.optString("id"));
            if(habit==null) {dialog.dismiss();return;}
            Store.put(habit,"name",Store.clip(title,100));
            Store.put(habit,"target",Store.clip(intention.getText().toString().trim(),120));
            if(original==null)tracking.get("habits").put(habit);
            tracking.save();
            dialog.dismiss();
            if(original==null&&date.isBefore(LocalDate.now()))setDate(LocalDate.now());
            else render(false,true);
        }),12);
        if(original!=null)add(body,button("Delete habit",false,()->confirmHabitDeletion(original,dialog)),6);
        add(body,button("Cancel",false,dialog::dismiss),6);
        showSheet(dialog,body);
    }

    private void showHabit(JSONObject habit) {
        String id=habit.optString("id");
        Store tracking=new Store(this);
        boolean done=tracking.done(id,date.toString());
        LinearLayout body=column();
        Dialog dialog=sheet(body,true);
        itemHeading(body,dialog,"Habit",habit.optString("name"),()-> {dialog.dismiss();editHabit(habit,"");});
        detailRow(body,"widgets","Schedule",schedule(date,null,null,""));
        detailRow(body,"target","Intention",habit.optString("target"));
        add(body,detailButton(done?"Undo check-in":"Check in",true,()-> {dialog.dismiss();toggleHabit(id);}),20);
        if(!isArchived(habit))add(body,detailButton("Archive habit",false,
            ()->confirmHabitArchive(id,habit.optString("name"),dialog)),8);
        add(body,detailButton("Delete habit",false,()->confirmHabitDeletion(habit,dialog)),8);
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
        if(connections!=null)connections.activityResult(request,result,data);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==PlanningVoiceSheet.MICROPHONE_REQUEST) {
            if(voiceSheet!=null)voiceSheet.permissionChanged();
            return;
        }
        if(request==ALERT_NOTIFICATION_PERMISSION) {
            new Store(this).sync();
            if(alertsAfterPermission) {
                alertsAfterPermission=false;
                alertsSettings();
            } else if(AlarmOptions.notifications(this))showMissingAlertSetup();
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
        boolean existing=initial!=null&&initial.id!=null;
        boolean dictation=spoken!=null;
        final boolean[] event={initial==null?eventByDefault:initial.event};
        final LocalDate[] chosen={initial==null?date:initial.date};
        final LocalTime[] start={initial==null?null:initial.start},end={initial==null?null:initial.end};
        int originalRepeat=existing?store.repeatReminder(initial.id):0;
        int[] repeat={dictation?spoken.repeat:originalRepeat};
        boolean[] pickedKind={false},pickedDate={false},pickedTime={false};
        LinearLayout form=column();
        Dialog dialog=sheet(form);
        add(form,text(dictation?"Voice draft":existing?"Edit "+(event[0]?"event":"task"):"New item",27,ink(),TITLE),0);
        TextView cleanupStatus=text("Polishing your draft with ARETĒ AI…",13,muted(),NORMAL);
        cleanupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        boolean polish=dictation&&CalendarAi.configured(this)&&!spoken.title.isEmpty();
        if(polish)add(form,cleanupStatus,5);
        LinearLayout kinds=row();
        TextView task=button("Task",!event[0],()->{}),appointment=button("Event",event[0],()->{});
        pair(kinds,task,appointment);
        add(form,kinds,11);
        Runnable refreshKind=()-> {
            decorateButton(task,!event[0]);
            decorateButton(appointment,event[0]);
            task.setSelected(!event[0]);
            appointment.setSelected(event[0]);
        };
        refreshKind.run();
        EditText name=field(form,"Title",initial==null?"":initial.title,false);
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
        if(existing)add(form,button("Delete "+(event[0]?"event":"task"),false,()->new AlertDialog.Builder(this)
            .setMessage("Delete this item from your calendar?").setNegativeButton("Cancel",null)
            .setPositiveButton("Delete",(a,b)-> {store.remove(initial.id);dialog.dismiss();render(false,true);}).show()),8);
        LinearLayout actions=row();
        TextView save=button(dictation?(event[0]?"Add event":"Add task"):"Save",true,()-> {
            String title=name.getText().toString().trim();
            if(title.isEmpty()) {name.setError("Enter a title");return;}
            if(!event[0]&&repeat[0]<0) {
                repeatControl.performClick();
                return;
            }
            try {
                Entry item=new Entry(existing?initial.id:null,title,chosen[0],start[0],end[0],
                    notes.getText().toString(),event[0],existing&&initial.done);
                int interval=event[0]?0:repeat[0];
                LocalDateTime single=dictation&&spoken.reminder&&spoken.repeat==0&&interval==0
                    &&start[0]!=null?chosen[0].atTime(start[0]):null;
                if(single!=null&&!single.isAfter(LocalDateTime.now())) {
                    Toast.makeText(this,"Choose a reminder in the future",Toast.LENGTH_LONG).show();
                    return;
                }
                Entry saved=interval==originalRepeat&&single==null?store.save(item):store.save(item,interval,single);
                date=saved.date;
                connections.loadCalendar(date);
                dialog.dismiss();
                if(interval>0&&interval!=originalRepeat)repeatSaved(interval);
                else if(single!=null||saved.start!=null&&(AlarmOptions.enabled(this,AlarmOptions.STARTS)
                    ||saved.event&&saved.end!=null&&AlarmOptions.enabled(this,AlarmOptions.ENDS)))checkAlertSetup();
                if(plannerVisible()&&!dictation) {draft=null;answer="";prompt="";}
                render(true,false);
            } catch(IllegalArgumentException error) {
                Toast.makeText(this,error.getMessage(),Toast.LENGTH_LONG).show();
            }
        });
        Runnable updateKind=()-> {
            refreshKind.run();
            repeatControl.setVisibility(canRepeat&&!event[0]?View.VISIBLE:View.GONE);
            if(dictation)save.setText(event[0]?"Add event":"Add task");
        };
        click(task,()-> {pickedKind[0]=true;event[0]=false;updateKind.run();});
        click(appointment,()-> {pickedKind[0]=true;event[0]=true;updateKind.run();});
        pair(actions,button("Cancel",false,dialog::dismiss),save);
        add(form,actions,12);
        if(polish)save.setEnabled(false);
        showSheet(dialog,form);
        if(polish)polishVoiceDraft(dialog,cleanupStatus,save,spoken,transcript,cleaned-> {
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
        return tab==HOME&&dayFilter==SECTION_AI;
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
        add(panel,text("ARETĒ AI",22,ink(),TITLE),0);
        add(panel,text("Turn a thought into a task or event.",14,muted(),NORMAL),4);
        LinearLayout card=column();
        card.setBackground(fill(d(25),surface(),line()));
        pad(card,14,14,14,14);
        boolean connected=CalendarAi.configured(this);
        add(card,text(connected?"Plan your day":"Quick draft",18,ink(),TITLE),0);
        add(card,text(connected?"Shares your request, selected date and time zone with ARETĒ AI.":
            "Try a title with today, tomorrow or a time like 14:00.",14,muted(),NORMAL),5);
        EditText words=field(card,"What would you like to plan?",prompt,true);
        words.setHint("Review the proposal tomorrow at 14:00");
        words.addTextChangedListener(watch(value->prompt=value));
        words.setEnabled(!working);
        TextView generate=button(working?"Working…":connected?"Ask ARETĒ AI":"Build draft",true,()->buildDraft(connected,words));
        generate.setEnabled(!working);
        add(card,generate,12);
        if(!connected)add(card,button(CalendarAi.accountServiceAvailable(this)?"Sign in for AI":"AI settings",false,
            ()-> {if(CalendarAi.accountServiceAvailable(this))AreteAccountActivity.open(this);else cloudSettings();}),7);
        if(!answer.isEmpty())add(card,text(answer,15,ink(),NORMAL),12);
        if(draft!=null)add(card,button("Review draft",false,()->edit(draft,draft.event)),8);
        add(panel,card,13);
        add(panel,brief(entries),13);
    }

    private void buildDraft(boolean connected,EditText input) {
        String message=input.getText().toString().trim();
        if(message.isEmpty()) {input.setError("Write what you want to plan");return;}
        finishPlannerInput(input);
        if(!connected) {
            draft=quickDraft(message);
            answer="Draft ready. Review the date and time before saving.";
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
                    if(plannerVisible())renderSection(store.on(date));
                });
            } catch(Exception error) {
                runOnUiThread(()-> {
                    if(isDestroyed())return;
                    working=false;
                    answer="ARETĒ AI could not respond. Check your connection or try again.";
                    if(plannerVisible())renderSection(store.on(date));
                });
            }
        });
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
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        if(Build.VERSION.SDK_INT>=28)body.setAccessibilityPaneTitle("ARETĒ Premium");

        LinearLayout header=row();
        ImageView badge=icon("membership",onPrimary(),27);
        badge.setBackground(fill(d(16),primary(),Color.TRANSPARENT));
        header.addView(badge,new LinearLayout.LayoutParams(d(48),d(48)));
        LinearLayout labels=column();
        TextView title=text("ARETĒ Premium",26,ink(),TITLE);
        if(Build.VERSION.SDK_INT>=28)title.setAccessibilityHeading(true);
        add(labels,title,0);
        add(labels,text("Free plan",14,accent(),MEDIUM),4);
        LinearLayout.LayoutParams titleSize=new LinearLayout.LayoutParams(0,WRAP,1);
        titleSize.setMarginStart(d(12));
        header.addView(labels,titleSize);
        add(body,header,0);

        add(body,membershipFeatures("Included free","Calendar, tasks, habits and reminders"),16);
        LinearLayout preview=membershipFeatures("Planned for Premium","AI planning and spoken daily reviews");
        add(preview,text("Available on Free during preview.",13,muted(),NORMAL),7);
        add(body,preview,8);
        add(body,button("Close",false,()->closeSheet(dialog)),12);
        showSheet(dialog,body);
    }

    private LinearLayout membershipFeatures(String title,String description) {
        LinearLayout card=column();
        pad(card,13,12,13,12);
        card.setBackground(fill(d(19),soft(),line()));
        TextView heading=text(title,17,ink(),MEDIUM);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(card,heading,0);
        add(card,text(description,14,muted(),NORMAL),6);
        return card;
    }

    private void settings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Settings",27,ink(),TITLE),0);

        String profileName=connections.name();
        add(body,settingsDestination("Profile",profileName.isEmpty()?"Name, photo and account":profileName,
            ProfileUi.avatar(this,profileName,accent(),soft()),()-> {
                dialog.dismiss();
                AreteProfileActivity.open(this);
            }),14);
        add(body,settingsDestination("Appearance",appearanceName(appearance),icon("moon",accent(),21),()-> {
            dialog.dismiss();
            appearanceSheet();
        }),6);
        add(body,settingsDestination("Calendar and Health","Calendars and Samsung Health",icon("widgets",accent(),21),()-> {
            dialog.dismiss();
            connectionsSettings();
        }),6);
        add(body,settingsDestination("Home-screen widgets","Widget placement and weather city",icon("widgets",accent(),21),()-> {
            dialog.dismiss();
            startActivity(new Intent(this,WidgetWeatherActivity.class));
        }),6);
        add(body,settingsDestination("Alerts","Reminders and alarms",icon("bell",accent(),21),()-> {
            dialog.dismiss();
            alertsSettings();
        }),6);
        add(body,settingsDestination("ARETĒ AI","Briefing and connection",icon("sparkle",accent(),21),()-> {
            dialog.dismiss();
            cloudSettings();
        }),6);
        add(body,settingsDestination("More","Clock and previous ARETĒ",icon("practice",accent(),21),()-> {
            dialog.dismiss();
            otherSettings();
        }),6);
        add(body,settingsDestination("About ARETĒ","Version, support and legal",icon("book",accent(),21),
            ()->AreteAboutActivity.open(this)),6);
        add(body,button("Close",false,()->closeSheet(dialog)),12);
        showSheet(dialog,body);
    }

    private LinearLayout settingsDestination(String title,String summary,View symbol,Runnable open) {
        LinearLayout link=row();
        link.setMinimumHeight(d(64));
        pad(link,11,9,11,9);
        link.setBackground(touch(d(19),soft(),line()));
        link.addView(symbol,new LinearLayout.LayoutParams(d(40),d(40)));
        LinearLayout labels=column();
        TextView heading=text(title,17,ink(),MEDIUM);
        TextView detail=text(summary,13,muted(),NORMAL);
        heading.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        detail.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        add(labels,heading,0);
        add(labels,detail,1);
        LinearLayout.LayoutParams width=new LinearLayout.LayoutParams(0,WRAP,1);
        width.setMarginStart(d(9));
        link.addView(labels,width);
        link.addView(icon("arrow",muted(),16),new LinearLayout.LayoutParams(d(25),d(30)));
        link.setContentDescription(title);
        click(link,open);
        return link;
    }

    private void connectionsSettings() {
        LinearLayout body=column();
        Dialog dialog=sheet(body);
        add(body,text("Calendar and Health",25,ink(),TITLE),0);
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
        add(body,text("Choose when ARETĒ should suggest time for tasks.",14,muted(),NORMAL),6);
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
            connectionsSettings();
        }),12);
        add(body,button("Back to Calendar and Health",false,()-> {
            dialog.dismiss();
            connectionsSettings();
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
        add(body,button("Open ARETĒ AI",false,()-> {
            dialog.dismiss();
            openHomeSection(SECTION_AI);
        }),6);
        add(body,button("Open previous ARETĒ",false,()-> {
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
        boolean alarmChannel=AlarmOptions.channelEnabled(this,ReminderScheduler.ALERT_CHANNEL);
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
        String alarmStatus=!alarmChannel?"Blocked":AlarmOptions.alarmSounds(this)?"Sound on":"Silent";
        add(body,button("Alarms and timers · "+alarmStatus,notifications&&!alarmChannel,()->
            openAlertSettings(dialog,alertChannelSettings(ReminderScheduler.ALERT_CHANNEL))),7);
        if(!AlarmOptions.channelEnabled(this,ReminderScheduler.CHANNEL)) {
            add(body,button("Daily commitments · Blocked",false,()->
                openAlertSettings(dialog,alertChannelSettings(ReminderScheduler.CHANNEL))),7);
        }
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
            add(body,text(restricted?"Android is restricting ARETĒ in the background. Open App info and check Battery.":
                "On Samsung, remove ARETĒ from Sleeping apps or Deep sleeping apps under Battery → Background usage limits.",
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
            Toast.makeText(this,"Open Android Settings → Apps → ARETĒ to manage alerts.",Toast.LENGTH_LONG).show();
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
        return requestAlertNotifications(false)||showMissingAlertSetup();
    }

    private boolean showMissingAlertSetup() {
        ReminderScheduler.ensureChannel(this);
        String missing;
        if(!AlarmOptions.notifications(this))missing="Turn on Android notifications to receive this reminder.";
        else if(!AlarmOptions.channelEnabled(this,ReminderScheduler.ALERT_CHANNEL))missing="Turn on the Alarms and timers notification category.";
        else if(!AlarmOptions.exact(this))missing="Allow exact timing for on-time reminders.";
        else return false;
        new AlertDialog.Builder(this).setTitle("Reminder saved").setMessage(missing)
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
        add(body,text("AI settings",25,ink(),TITLE),0);
        if(CalendarAi.accountServiceAvailable(this)) {
            add(body,text(AreteAccounts.verifiedUser(this)==null?"Sign in to a verified ARETĒ account to use AI.":
                "ARETĒ AI is available for this account.",14,muted(),NORMAL),6);
            if(AreteAccounts.verifiedUser(this)==null)add(body,button("Sign in to ARETĒ",true,()-> {
                dialog.dismiss();AreteAccountActivity.open(this);
            }),8);
        }
        boolean automatic=briefingPreferences().getBoolean("automatic",true);
        add(body,button(automatic?"Daily AI briefing · On":"Daily AI briefing · Off",false,()-> {
            briefingPreferences().edit().putBoolean("automatic",!automatic).apply();
            dialog.dismiss();render(false,true);
        }),9);
        add(body,text("Daily AI sends the date, time zone, and counts of meetings, tasks and habits to choose the wording.",13,muted(),NORMAL),6);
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
        add(body,text("Search calendar",25,ink(),TITLE),0);
        EditText field=field(body,"Search", "",false);
        LinearLayout results=column();
        add(body,results,9);
        add(body,button("Close",false,dialog::dismiss),8);
        field.addTextChangedListener(watch(value-> {
            results.removeAllViews();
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
            if(results.getChildCount()==0)add(results,text("No matching tasks or events.",14,muted(),NORMAL),6);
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
        LocalTime value=current==null?LocalTime.of(9,0):current;
        TimePickerDialog dialog=new TimePickerDialog(this,(v,h,m)->onTime.accept(LocalTime.of(h,m)),
            value.getHour(),value.getMinute(),android.text.format.DateFormat.is24HourFormat(this));
        dialog.setTitle(title);
        if(clearable&&current!=null)dialog.setButton(DialogInterface.BUTTON_NEUTRAL,"Clear time",(a,b)->onTime.accept(null));
        dialog.show();
    }

    private Dialog sheet(LinearLayout body) {return sheet(body,false);}

    private Dialog sheet(LinearLayout body,boolean detail) {
        Dialog dialog=new Dialog(this) {
            @Override public void onBackPressed() {closeSheet(this);}
        };
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scrollView=new ScrollView(this) {
            @Override protected void onMeasure(int width,int height) {
                int maximum=d(getResources().getConfiguration().screenHeightDp*(detail?.87f:.79f));
                if(MeasureSpec.getMode(height)!=MeasureSpec.UNSPECIFIED)maximum=Math.min(maximum,MeasureSpec.getSize(height));
                super.onMeasure(width,MeasureSpec.makeMeasureSpec(maximum,MeasureSpec.AT_MOST));
            }
        };
        scrollView.setFillViewport(true);
        scrollView.setBackground(detail?DetailsArt.backdrop(this,dark()):fill(d(29),surface(),line()));
        scrollView.setClipToOutline(true);
        LinearLayout shell=column();
        pad(shell,detail?20:17,12,detail?20:17,detail?22:15);
        if(detail)shell.setMinimumHeight(d(getResources().getConfiguration().screenHeightDp*.77f));
        View handle=new View(this);
        handle.setBackground(fill(d(4),line(),Color.TRANSPARENT));
        LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(d(42),d(4));
        mark.gravity=Gravity.CENTER_HORIZONTAL;
        mark.bottomMargin=d(11);
        shell.addView(handle,mark);
        body.setFocusableInTouchMode(true);
        if(detail)body.setTag("detail sheet");
        add(shell,body,0);
        scrollView.addView(shell,new ScrollView.LayoutParams(MATCH,WRAP));
        dialog.setContentView(scrollView);
        return dialog;
    }

    private void showSheet(Dialog dialog,LinearLayout body) {
        dialog.show();
        Window window=dialog.getWindow();
        if(window==null)return;
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setWindowAnimations(0);
        window.setLayout(Math.min(d(625),getResources().getDisplayMetrics().widthPixels-d(16)),WRAP);
        window.setGravity(Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        window.setDimAmount(.42f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        body.requestFocus();
        View panel=window.findViewById(android.R.id.content);
        if(panel!=null&&motion()) {
            panel.setAlpha(.64f);
            panel.setScaleX(.96f);
            panel.setTranslationY(d(76));
            panel.animate().alpha(1).scaleX(1).translationY(0).setInterpolator(SPRING).setDuration(370).start();
            if("detail sheet".equals(body.getTag())) {
                for(int i=1;i<Math.min(7,body.getChildCount());i++)reveal(body.getChildAt(i),35+28L*i);
            }
        }
    }

    private void closeSheet(Dialog dialog) {
        Window window=dialog.getWindow();
        View panel=window==null?null:window.findViewById(android.R.id.content);
        if(panel==null||!motion()||!dialog.isShowing()) {
            dialog.dismiss();
            return;
        }
        panel.animate().cancel();
        panel.animate().alpha(.12f).translationY(d(58)).setInterpolator(EASE)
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
        label.setBackground(touch(d(16),emphasized?primary():soft(),emphasized?Color.TRANSPARENT:line()));
    }

    void click(View view,Runnable action) {
        view.setFocusable(true);
        view.setOnClickListener(v->action.run());
        if(motion()) {
            StateListAnimator animator=new StateListAnimator();
            animator.addState(new int[]{android.R.attr.state_pressed,android.R.attr.state_enabled},press(view,.965f,105));
            animator.addState(new int[0],press(view,1,210));
            view.setStateListAnimator(animator);
        }
    }

    private AnimatorSet press(View view,float scale,long duration) {
        AnimatorSet set=new AnimatorSet();
        set.playTogether(ObjectAnimator.ofFloat(view,View.SCALE_X,scale),
            ObjectAnimator.ofFloat(view,View.SCALE_Y,scale));
        set.setDuration(duration);
        set.setInterpolator(scale==1?SPRING:EASE);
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

    private void appendIcon(LinearLayout row,String icon,String name,Runnable action,int gap) {
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(d(46),d(46));
        bounds.leftMargin=d(gap);
        row.addView(iconControl(icon,name,action),bounds);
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

    private GradientDrawable fill(int radius,int color,int stroke) {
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
        private boolean dragging;

        SwipeFrame() {super(CalendarActivity.this);}

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x=event.getRawX();
                    y=event.getRawY();
                    touchedPage=canStart(event)?page:null;
                    sectionGesture=tab==HOME;
                    touchedSurface=touchedPage==null?null:sectionGesture?homeAgenda:touchedPage;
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
            boolean available=sectionGesture?next>=SECTION_IMPORTANT&&next<=SECTION_AI:next>=HOME&&next<=PLANNER;
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE:
                    if(touchedPage==page&&touchedSurface!=null&&motion()) {
                        float limit=available?d(sectionGesture?44:86):d(18);
                        touchedSurface.setTranslationX(Math.max(-limit,Math.min(limit,dx*.30f)));
                        touchedSurface.setAlpha(1-Math.abs(touchedSurface.getTranslationX())/d(560));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    float dy=Math.abs(event.getRawY()-y);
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
            AccessibilityManager manager=getSystemService(AccessibilityManager.class);
            if(manager!=null&&manager.isTouchExplorationEnabled())return false;
            float at=event.getX();
            if(at<getPaddingLeft()+d(23)||at>getWidth()-getPaddingRight()-d(23))return false;
            if(getCurrentFocus() instanceof EditText)return false;
            root.getLocationOnScreen(rootPosition);
            int windowX=(int)event.getRawX()-rootPosition[0];
            int windowY=(int)event.getRawY()-rootPosition[1];
            return !hit(dock,windowX,windowY)&&!hit(dateGestures,windowX,windowY)
                &&!hit(briefGestures,windowX,windowY)&&!hit(filterStrip,windowX,windowY);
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
                if(vertical&&agendaCard!=null&&motion()) {
                    float offset=(event.getRawY()-y)*.65f;
                    agendaCard.setTranslationY(Math.max(-d(48),Math.min(d(68),offset)));
                }
            }
            if(state==MotionEvent.ACTION_UP&&dragging) {
                float distance=vertical?event.getRawY()-y:event.getRawX()-x;
                View moved=agendaCard;
                if(Math.abs(distance)>d(30))action.run(vertical?(distance>0?1:-1):(distance>0?-1:1));
                if(vertical&&moved!=null&&moved==agendaCard)moved.animate().translationY(0).setDuration(180).start();
                dragging=false;
                return true;
            }
            if(state==MotionEvent.ACTION_CANCEL) {
                dragging=false;
                if(vertical&&agendaCard!=null)agendaCard.setTranslationY(0);
            }
            return dragging||super.onTouchEvent(event);
        }

        private boolean direction(MotionEvent event) {
            float dx=Math.abs(event.getRawX()-x), dy=Math.abs(event.getRawY()-y);
            return vertical?dy>slop&&dy>dx*1.3f:dx>slop&&dx>dy*1.3f;
        }
    }

    /** An atmospheric calendar surface with fine orbital lines drawn at native resolution. */
    private final class Atmosphere extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        private final RectF orbit=new RectF();
        private Shader base,glow;
        private boolean night;

        Atmosphere() {
            super(CalendarActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        private void prepare() {
            float w=getWidth(),h=getHeight();
            if(w==0||h==0)return;
            night=dark();
            int[] stops=night?new int[]{0xff1b3352,0xff292c56,0xff33254e}:
                new int[]{0xffe1f0ff,0xffdddfff,0xfff2e6ff};
            base=new LinearGradient(0,0,w,h,stops,new float[]{0,.54f,1},Shader.TileMode.CLAMP);
            int light=night?0x555a65ba:0xd9ffffff;
            glow=new RadialGradient(w*.86f,h*.17f,w*.64f,light,light&0x00ffffff,Shader.TileMode.CLAMP);
        }

        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {prepare();}

        @Override protected void onDraw(Canvas canvas) {
            if(base==null||night!=dark())prepare();
            if(base==null)return;
            float w=getWidth(),h=getHeight();
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(base);
            canvas.drawRect(0,0,w,h,paint);
            paint.setShader(glow);
            canvas.drawRect(0,0,w,h,paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(d(.65f));
            paint.setColor(night?0x42d2d3ff:0x3b5654a0);
            canvas.save();
            canvas.rotate(-23,w*.84f,h*.18f);
            for(int i=0;i<3;i++) {
                float width=w*(.20f+i*.060f);
                orbit.set(w*.84f-width,h*.18f-width*.44f,w*.84f+width,h*.18f+width*.44f);
                canvas.drawOval(orbit,paint);
            }
            canvas.restore();
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
