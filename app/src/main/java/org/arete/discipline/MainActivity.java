package org.arete.discipline;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static org.arete.discipline.Visuals.*;
import static org.arete.discipline.Store.*;
/** Native Views throughout: no WebView, browser canvas, JavaScript or remote services. */
public final class MainActivity extends Activity implements Visuals.ThemeHost, PageScroll.Navigation {
    private static final int IMPORT_EPUB=101, NOTIFY=102, EXPORT=103, RESTORE=104, IMPORT_STL=105;
    private static final int MATCH=-1, WRAP=-2, DOCK_HEIGHT=66;
    private static final List<String> MAIN_PAGES=Arrays.asList("Today","Practice","Academy","Mind");
    private static final Interpolator PAGE_EASE=new PathInterpolator(.22f,.75f,.18f,1f);
    private static final Typeface SANS=Typeface.create("sans-serif",Typeface.NORMAL), MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL), SERIF=Typeface.create("serif",Typeface.NORMAL);
    private Store store;
    private JSONObject corpus;
    private FrameLayout root,pageHost;
    private PageScroll scroll,outgoingPage;
    private HorizontalScrollView pageTabs;
    private LinearLayout page,dock;
    private FrameLayout dockShell;
    private FrostedDock frosted;
    private Visuals.Backdrop backdrop;
    private DayTheme appearance=DayTheme.current();
    private ZoneId deviceZone=ZoneId.systemDefault();
    private TextView localClock;
    private JSONObject profileGuide;
    private int profileTab;
    private final ArrayDeque<ReturnPoint> detailHistory=new ArrayDeque<>();
    private static final class ReturnPoint {
        final String screen;
        final int scrollY;

        ReturnPoint(String screen,int scrollY) {
            this.screen=screen;
            this.scrollY=scrollY;
        }
    }
    private boolean studioFromProfile;
    private TextView timerLabel;
    private Visuals.Orbit orbit;
    private final ArrayList<Runnable> checkBindings=new ArrayList<>();
    private String screen="Today", practiceTab="Habits", academyTab="Wisdom", day=Store.today();
    private JSONObject lesson,readerMeta,readerBook;
    private SculptureView sculpture;
    private boolean running;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final BroadcastReceiver timeChanges=new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            refreshAppearance();
        }
    };
    private final Runnable ticker=new Runnable() {
        @Override public void run() {
            if(!running)return;
            refreshAppearance();
            if(store.finishFocus(System.currentTimeMillis())) {
                toast("Focus session completed");
                render(true);
            }
            updateTimer();
            handler.postDelayed(this,1000);
        }
    };
    @Override public DayTheme theme() {
        return appearance;
    }
    private void refreshAppearance() {
        ZonedDateTime now=ZonedDateTime.now();
        String date=now.toLocalDate().toString();
        boolean changedZone=!deviceZone.equals(now.getZone());
        boolean changedDay=!day.equals(date);
        DayTheme next=DayTheme.at(now);
        if(changedDay||changedZone||appearance!=next) {
            day=date;
            deviceZone=now.getZone();
            appearance=next;
            applyAppearance();
            if(changedDay||changedZone)store.sync();
            render(true);
        }
        updateLocalClock(now);
    }
    private void updateLocalClock(ZonedDateTime now) {
        if(localClock==null)return;
        String time=android.text.format.DateFormat.getTimeFormat(this).format(Date.from(now.toInstant()));
        String zone=now.format(DateTimeFormatter.ofPattern("z",Locale.getDefault()));
        String clock=time+" · "+zone;
        if(!clock.contentEquals(localClock.getText()))localClock.setText(clock);
    }
    private Context dialogContext() {
        return appearance.dark?new ContextThemeWrapper(this,R.style.AppThemeNight):this;
    }
    private void applyAppearance() {
        root.setBackgroundColor(appearance.paper);
        backdrop.setTheme(appearance);
        frosted.setNight(appearance.dark);
        int lightBars=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        if(Build.VERSION.SDK_INT<30) {
            int layout=View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            getWindow().getDecorView().setSystemUiVisibility(layout|(appearance.dark?0:lightBars));
            getWindow().setNavigationBarColor(appearance.paper);
        } else {
            WindowInsetsController bars=getWindow().getInsetsController();
            if(bars!=null) {
                int mask=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                bars.setSystemBarsAppearance(appearance.dark?0:mask,mask);
            }
        }
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        store=new Store(this);
        try(InputStream in=getAssets().open("content.json")) {
            corpus=new JSONObject(new String(EpubBook.read(in,500000),StandardCharsets.UTF_8));
        }
        catch(Exception e) {
            corpus=obj("philosophers",new JSONArray(),"lessons",new JSONArray(),"tools",new JSONArray());
        }
        ReminderScheduler.ensureChannel(this);
        store.finishFocus(System.currentTimeMillis());
        store.sync();
        root=new FrameLayout(this);
        root.setClipChildren(false);
        root.setBackgroundColor(appearance.paper);
        backdrop=new Visuals.Backdrop(this,appearance);
        root.addView(backdrop,new FrameLayout.LayoutParams(MATCH,MATCH));
        FrameLayout content=new FrameLayout(this);
        content.setClipChildren(false);
        root.addView(content,new FrameLayout.LayoutParams(MATCH,MATCH));
        pageHost=new FrameLayout(this);
        content.addView(pageHost,new FrameLayout.LayoutParams(MATCH,MATCH));
        scroll=newPageScroll();
        dock=new LinearLayout(this);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(d(6),d(5),d(6),d(5));
        dock.setClipChildren(false);
        dockShell=new FrameLayout(this);
        frosted=new FrostedDock(this);
        dockShell.addView(frosted,new FrameLayout.LayoutParams(MATCH,MATCH));
        dockShell.addView(dock,new FrameLayout.LayoutParams(MATCH,MATCH));
        FrameLayout.LayoutParams dl=new FrameLayout.LayoutParams(dockWidth(),d(DOCK_HEIGHT),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        dl.bottomMargin=d(12);
        content.addView(dockShell,dl);
        configureSystemBars(content);
        setContentView(root);
        applyAppearance();
        root.requestApplyInsets();
        render(false);
    }
    private void configureSystemBars(FrameLayout content) {
        Window window=getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        if(Build.VERSION.SDK_INT>=29)window.setStatusBarContrastEnforced(false);
        if(Build.VERSION.SDK_INT>=30) {
            window.setDecorFitsSystemWindows(false);
            window.setNavigationBarColor(Color.TRANSPARENT);
            window.setNavigationBarContrastEnforced(false);
            // Only the interactive layer needs insets. The gradient spans the window.
            root.setOnApplyWindowInsetsListener((view,insets)-> {
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                android.graphics.Insets ime=insets.getInsets(WindowInsets.Type.ime());
                content.setPadding(bars.left,bars.top,bars.right,Math.max(bars.bottom,ime.bottom));
                return WindowInsets.CONSUMED;
            });
        } else {
            root.setOnApplyWindowInsetsListener((view,insets)-> {
                content.setPadding(0,insets.getSystemWindowInsetTop(),0,0);
                return insets.consumeSystemWindowInsets();
            });
        }
    }
    @Override protected void onStart() {
        super.onStart();
        running=true;
        IntentFilter filter=new IntentFilter(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_DATE_CHANGED);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(timeChanges,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(timeChanges,filter);
        if(sculpture!=null)sculpture.onResume();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }
    @Override protected void onStop() {
        running=false;
        unregisterReceiver(timeChanges);
        if(sculpture!=null)sculpture.onPause();
        handler.removeCallbacks(ticker);
        super.onStop();
    }
    @Override protected void onDestroy() {
        removeOutgoingPage();
        if(scroll!=null)scroll.animate().cancel();
        handler.removeCallbacksAndMessages(null);
        io.shutdownNow();
        super.onDestroy();
    }
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        ViewGroup.LayoutParams lp=dockShell.getLayoutParams();
        lp.width=dockWidth();
        dockShell.setLayoutParams(lp);
        render(true);
    }
    @Override public void onBackPressed() {
        ReturnPoint previous=detailHistory.poll();
        if(previous==null&&screen.equals("Today")) {
            super.onBackPressed();
            return;
        }
        if(screen.equals("Studio"))studioFromProfile=false;
        screen=previous==null?"Today":previous.screen;
        render(-1,false,false);
        if(previous!=null) {
            PageScroll restored=scroll;
            restored.post(()-> {
                if(restored==scroll)restored.scrollTo(0,previous.scrollY);
            });
        }
    }
    private int d(float n) {
        return Visuals.dp(this,n);
    }
    private int widthDp() {
        return getResources().getConfiguration().screenWidthDp;
    }
    private int dockWidth() {
        return d(Math.min(424,Math.max(1,widthDp()-36)));
    }
    private boolean reduced() {
        return store.data.optBoolean("reducedMotion")||!android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    private boolean lowPower() {
        return store.data.optBoolean("batterySaver")||getSystemService(PowerManager.class).isPowerSaveMode();
    }
    private LinearLayout col() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setClipChildren(false);
        return l;
    }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setClipChildren(false);
        return l;
    }
    private TextView text(String s,float sp,int color,Typeface type) {
        TextView t=new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(appearance.foreground(color));
        t.setTypeface(type);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(d(2),1.04f);
        return t;
    }
    private TextView label(String s) {
        TextView t=text(s.startsWith("Aretē")?s:s.toUpperCase(Locale.ROOT),11,AEGEAN,MEDIUM);
        t.setLetterSpacing(.13f);
        return t;
    }
    private TextView small(String s) {
        return text(s,13,MUTED,SANS);
    }
    private TextView title(String s) {
        return text(s,24,INK,MEDIUM);
    }
    private void add(LinearLayout parent,View view,int top) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(MATCH,WRAP);
        p.topMargin=d(top);
        parent.addView(view,p);
    }
    private void weighted(LinearLayout parent,View v,float weight,int height,int margin) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,height<0?height:d(height),weight);
        p.leftMargin=d(margin);
        parent.addView(v,p);
    }
    private void spacer(LinearLayout p,int h) {
        View v=new View(this);
        p.addView(v,new LinearLayout.LayoutParams(1,d(h)));
    }
    private void pad(View v,int x,int y) {
        v.setPadding(d(x),d(y),d(x),d(y));
    }
    private LinearLayout card(int radius,int... colors) {
        LinearLayout v=col();
        v.setBackground(glass(this,radius,colors));
        pad(v,17,17);
        return v;
    }
    private GradientDrawable outlinedGradient(int radius,int start,int end,int border) {
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});
        surface.setCornerRadius(d(radius));
        surface.setStroke(Math.max(1,d(.5f)),border);
        return surface;
    }
    private LinearLayout dashboardPanel(int radius,boolean iris) {
        LinearLayout panel=col();
        int high=appearance.dark?(iris?0xe82e2837:0xee22302e):(iris?0xeef2eafd:0xf0f5fffc);
        int low=appearance.dark?(iris?0xf0242128:0xef1c2122):(iris?0xe1e4edf7:0xe1ddebee);
        int border=appearance.dark?(iris?0x52c1baee:0x52ade9d4):(iris?0x84c5badb:0x91a0c8c6);
        panel.setBackground(outlinedGradient(radius,high,low,border));
        pad(panel,16,14);
        return panel;
    }
    private void tap(View v,Runnable r) {
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(x-> {
            x.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);r.run();
        });
    }
    private TextView button(String label,String icon,boolean primary,Runnable r) {
        TextView t=text(label,14,primary?WHITE:INK,MEDIUM);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(d(46));
        t.setPadding(d(12),d(10),d(12),d(10));
        t.setBackground(ripple(this,primary?shape(this,26,appearance.dark?0xff5f4832:0xff355c6d,appearance.dark?0xff725638:0xff477f8c):glass(this,26,0xcfffffff,0xa4e5edeb),26));
        if(!icon.isEmpty()) {
            t.setCompoundDrawablesRelativeWithIntrinsicBounds(new Icon(this,icon,primary?WHITE:AEGEAN,18),null,null,null);
            t.setCompoundDrawablePadding(d(7));
        }
        tap(t,r);
        return t;
    }
    private ImageView iconButton(String icon,String desc,Runnable r) {
        ImageView v=new ImageView(this);
        v.setImageDrawable(new Icon(this,icon,INK,22));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setBackground(ripple(this,glass(this,28,0xe9ffffff,0xbee1e9e9),28));
        v.setContentDescription(desc);
        tap(v,r);
        return v;
    }
    private void section(String name,String action,Runnable click) {
        LinearLayout bar=row();
        weighted(bar,title(name),1,WRAP,0);
        if(action!=null) {
            TextView b=text(action,13,AEGEAN,MEDIUM);
            b.setMinHeight(d(44));
            b.setGravity(Gravity.CENTER_VERTICAL);
            pad(b,8,0);
            tap(b,click);
            bar.addView(b,new LinearLayout.LayoutParams(WRAP,WRAP));
        }
        add(page,bar,21);
    }
    private void top(String headline) {
        LinearLayout head=row();
        LinearLayout words=col();
        TextView wordmark=label("Aretē");
        wordmark.setTextColor(signal(appearance));
        wordmark.setLetterSpacing(.24f);
        add(words,wordmark,0);
        TextView h=text(headline,38,INK,Typeface.create("sans-serif-light",Typeface.NORMAL));
        h.setLetterSpacing(-.047f);
        add(words,h,9);
        weighted(head,words,1,WRAP,0);
        ImageView settings=iconButton("settings","Settings",()->navigate("Settings"));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(d(48),d(48));
        p.leftMargin=d(8);
        head.addView(settings,p);
        add(page,head,4);
    }
    private PageScroll newPageScroll() {
        PageScroll view=new PageScroll(this,this);
        view.setOnScrollChangeListener((v,x,y,ox,oy)-> {
            if(v==scroll&&orbit!=null)orbit.refreshVisibility();
        });
        pageHost.addView(view,new FrameLayout.LayoutParams(MATCH,MATCH));
        return view;
    }
    private void removeOutgoingPage() {
        if(outgoingPage==null)return;
        PageScroll previous=outgoingPage;
        outgoingPage=null;
        previous.animate().cancel();
        pageHost.removeView(previous);
    }
    private int horizontalDirection(int direction) {
        return root.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL?-direction:direction;
    }
    @Override public boolean canStartSwipe(PageScroll source,float x,float y) {
        if(source!=scroll||!MAIN_PAGES.contains(screen))return false;
        if(pageTabs==null)return true;
        android.graphics.Rect bars=new android.graphics.Rect();
        if(!pageTabs.getLocalVisibleRect(bars))return true;
        int[] location=new int[2];
        pageTabs.getLocationOnScreen(location);
        bars.offset(location[0],location[1]);
        return !bars.contains((int)x,(int)y);
    }
    @Override public boolean hasPage(PageScroll source,int direction) {
        int current=MAIN_PAGES.indexOf(screen);
        int next=current+horizontalDirection(direction);
        return source==scroll&&current>=0&&next>=0&&next<MAIN_PAGES.size();
    }
    @Override public void previewSwipe(PageScroll source,float translation) {
        if(source!=scroll||!motionEnabled())return;
        source.animate().cancel();
        source.setTranslationX(translation);
    }
    @Override public void finishSwipe(PageScroll source,int direction) {
        if(source!=scroll)return;
        if(direction==0) {
            if(motionEnabled())source.animate().translationX(0).setInterpolator(PAGE_EASE).setDuration(200).start();
            else source.setTranslationX(0);
            return;
        }
        if(hasPage(source,direction)) {
            pageHost.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            navigate(MAIN_PAGES.get(MAIN_PAGES.indexOf(screen)+horizontalDirection(direction)));
        }
    }
    private boolean motionEnabled() {
        return !reduced()&&!lowPower();
    }
    private void navigate(String destination) {
        int from=MAIN_PAGES.indexOf(screen);
        int to=MAIN_PAGES.indexOf(destination);
        boolean paging=from>=0&&to>=0;
        if(destination.equals(screen)) {
            render(false);
            return;
        }
        if(to>=0)detailHistory.clear();
        else detailHistory.push(new ReturnPoint(screen,scroll.getScrollY()));
        if(destination.equals("Studio"))studioFromProfile=screen.equals("Profile");
        screen=destination;
        render(paging?Integer.compare(to,from):1,false,paging);
    }
    private void render(boolean preserve) {
        render(0,preserve,false);
    }
    private void render(int direction,boolean preserve,boolean paging) {
        if(root==null)return;
        int old=preserve?scroll.getScrollY():0;
        boolean animate=direction!=0&&motionEnabled()&&pageHost.getWidth()>0;
        PageScroll previous=scroll;
        removeOutgoingPage();
        previous.animate().cancel();
        previous.setAlpha(1);
        if(animate&&sculpture==null&&!screen.equals("Studio")) {
            outgoingPage=previous;
            previous.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            previous.setLeaving();
            scroll=newPageScroll();
        } else {
            previous.setTranslationX(0);
            previous.setTranslationY(0);
        }
        timerLabel=null;
        localClock=null;
        orbit=null;
        sculpture=null;
        pageTabs=null;
        checkBindings.clear();
        scroll.removeAllViews();
        FrameLayout wrapper=new FrameLayout(this);
        page=col();
        page.setPadding(d(20),d(16),d(20),d(118));
        int max=widthDp()>650?d(650):MATCH;
        wrapper.addView(page,new FrameLayout.LayoutParams(max,WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        scroll.addView(wrapper,new ScrollView.LayoutParams(MATCH,WRAP));
        boolean main=MAIN_PAGES.contains(screen);
        dockShell.setVisibility(main?View.VISIBLE:View.GONE);
        page.setPadding(d(20),d(16),d(20),d(main?100:32));
        if(main)buildDock();
        switch(screen) {
            case "Today":todayPage();
            break;
            case "Practice":practicePage();
            break;
            case "Academy":academyPage();
            break;
            case "Mind":mindPage();
            break;
            case "Customize":customizeToday();
            break;
            case "Profile":profilePage();
            break;
            case "Settings":settingsPage();
            break;
            case "Lesson":lessonPage();
            break;
            case "Reader":readerPage();
            break;
            case "Studio":studioPage();
            break;
            default:screen="Today";
            todayPage();
        }
        PageScroll displayed=scroll;
        displayed.post(()-> {
            if(displayed!=scroll)return;
            displayed.scrollTo(0,old);
            if(orbit!=null)orbit.refreshVisibility();
        });
        if(animate&&outgoingPage==previous)animatePage(displayed,previous,horizontalDirection(direction),paging);
        else if(animate&&!screen.equals("Studio")) {
            page.setAlpha(.65f);
            page.setTranslationX(d(28)*horizontalDirection(direction));
            page.animate().alpha(1).translationX(0).setInterpolator(PAGE_EASE).setDuration(240).start();
        }
        updateTimer();
    }
    private void animatePage(PageScroll incoming,PageScroll previous,int direction,boolean paging) {
        float width=pageHost.getWidth();
        int duration=paging?340:255;
        float offset=paging?width*direction:d(42)*direction;
        incoming.setTranslationX(offset+(paging?previous.getTranslationX():0));
        incoming.setAlpha(paging?.88f:.2f);
        incoming.animate().translationX(0).alpha(1).setDuration(duration).setInterpolator(PAGE_EASE).start();
        previous.animate().translationX(paging?-offset:-offset*.65f).alpha(0)
            .setDuration(duration).setInterpolator(PAGE_EASE).withEndAction(()-> {
                if(outgoingPage==previous)removeOutgoingPage();
            }).start();
    }
    private void buildDock() {
        dock.removeAllViews();
        String[] names={"Today","Practice","Create","Academy","Mind"};
        String[] icons={"home","practice","plus","academy","mind"};
        for(int i=0;i<names.length;i++) {
            String destination=names[i];
            boolean create=i==2;
            boolean active=screen.equals(destination);
            LinearLayout control=col();
            control.setGravity(Gravity.CENTER);
            control.setContentDescription(destination);
            control.setSelected(active);
            control.setBackground(ripple(this,shape(this,20,0x00ffffff),20));

            ImageView glyph=new ImageView(this);
            int color=create?0xff152a2c:active?signal(appearance):appearance.ink;
            glyph.setImageDrawable(new Icon(this,icons[i],color,create?24:20));
            glyph.setScaleType(ImageView.ScaleType.CENTER);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if(create) {
                glyph.setBackground(ripple(this,outlinedGradient(17,0xffd1faea,0xffbfb5ed,0xfff5fffa),17));
                control.addView(glyph,new LinearLayout.LayoutParams(d(47),d(46)));
            } else {
                int fill=appearance.dark?0x284adaae:0x24285b5d;
                if(active)glyph.setBackground(outlinedGradient(14,fill,fill,appearance.dark?0x42ade9d4:0x37285b5d));
                control.addView(glyph,new LinearLayout.LayoutParams(d(38),d(30)));
                TextView caption=text(destination,10,active?signal(appearance):appearance.ink,active?MEDIUM:SANS);
                caption.setGravity(Gravity.CENTER);
                caption.setMaxLines(1);
                caption.setAutoSizeTextTypeUniformWithConfiguration(8,10,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                control.addView(caption,new LinearLayout.LayoutParams(MATCH,d(16)));
            }
            tap(control,create?this::createSheet:()->navigate(destination));
            weighted(dock,control,1,52,0);
        }
    }
    private JSONObject philosopher() {
        for(JSONObject p:items(array(corpus,"philosophers")))if(p.optString("id").equals(store.data.optString("philosopher")))return p;
        return array(corpus,"philosophers").optJSONObject(0)==null?obj("name","The Stoa","readings",new JSONArray()):array(corpus,"philosophers").optJSONObject(0);
    }
    private JSONObject dailyReading(JSONObject p) {
        JSONArray a=array(p,"readings");
        return a.length()==0?obj("text","Choose a considered action.","practice","Reflect on your next action.","ref","Original reflection"):a.optJSONObject(Math.floorMod((int)LocalDate.now().toEpochDay(),a.length()));
    }
    private String dateLabel() {
        return LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMM",Locale.getDefault()));
    }
    private void todayPage() {
        top(appearance.greeting);
        LinearLayout tools=row();
        LinearLayout when=col();
        add(when,text(dateLabel(),14,INK,MEDIUM),0);
        localClock=small("");
        add(when,localClock,3);
        TextView customize=button("Customize Today","widgets",false,()->navigate("Customize"));
        if(widthDp()<365&&getResources().getConfiguration().fontScale>1.3f) {
            add(page,when,8);
            add(page,customize,10);
        } else {
            weighted(tools,when,1,WRAP,0);
            tools.addView(customize,new LinearLayout.LayoutParams(WRAP,WRAP));
            add(page,tools,11);
        }

        TodayBoard board=new TodayBoard(store.data);
        ArrayList<TodayBoard.Tile> shown=new ArrayList<>();
        for(TodayBoard.Tile tile:board.order)if(board.visible(tile))shown.add(tile);
        if(shown.isEmpty()) {
            LinearLayout empty=card(26,0xe7ffffff,0xa4dae7ea);
            add(empty,small("Choose the widgets you want on Today."),0);
            add(page,empty,18);
        }
        boolean columns=widthDp()>=340&&getResources().getConfiguration().fontScale<=1.3f;
        for(int i=0;i<shown.size();i++) {
            TodayBoard.Tile tile=shown.get(i);
            if(tile.compact&&columns&&i+1<shown.size()&&shown.get(i+1).compact) {
                LinearLayout pair=row();
                pair.setGravity(Gravity.TOP);
                weighted(pair,compactWidget(tile),1,WRAP,0);
                weighted(pair,compactWidget(shown.get(++i)),1,WRAP,12);
                add(page,pair,12);
                continue;
            }
            switch(tile) {
                case CHECK_IN: checkInWidget(); break;
                case FOCUS: case RHYTHM: add(page,compactWidget(tile),12); break;
                case REFLECTION: reflectionWidget(); break;
                case PLAN: todayPlan(); break;
                case HABITS: habitsWidget(); break;
                case TASKS: tasksWidget(); break;
            }
        }
        for(Runnable binding:checkBindings)binding.run();
        updateLocalClock(ZonedDateTime.now());
    }
    private void customizeToday() {
        detailBack("TODAY");
        add(page,text("Make Today yours",32,INK,SERIF),13);
        add(page,small("Show, hide or reorder the widgets on your Today screen."),6);
        TodayBoard board=new TodayBoard(store.data);
        for(TodayBoard.Tile tile:board.order) {
            LinearLayout entry=row();
            entry.setBackground(glass(this,21,0xf4ffffff,0xa8dbe5ed));
            pad(entry,8,3);
            Switch visible=new Switch(dialogContext());
            visible.setText(tile.title);
            visible.setTextColor(appearance.ink);
            visible.setShowText(false);
            visible.setMinHeight(d(48));
            visible.setChecked(board.visible(tile));
            visible.setOnCheckedChangeListener((button,enabled)-> {
                board.setVisible(tile,enabled);
                saveBoard(board);
            });
            weighted(entry,visible,1,WRAP,0);
            for(int direction:new int[]{-1,1}) {
                boolean canMove=board.canMove(tile,direction);
                ImageView arrow=iconButton(direction<0?"up":"down",
                    "Move "+tile.title+(direction<0?" up":" down"),()-> {
                        board.move(tile,direction);
                        saveBoard(board);
                        render(true);
                    });
                arrow.setEnabled(canMove);
                if(!canMove)arrow.setAlpha(.36f);
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(d(48),d(48));
                p.setMarginStart(d(4));
                entry.addView(arrow,p);
            }
            add(page,entry,8);
        }
        add(page,button("Restore default layout","",false,()-> {
            saveBoard(new TodayBoard(new JSONObject()));
            render(true);
        }),16);
    }
    private void saveBoard(TodayBoard board) {
        board.write(store.data);
        store.save();
    }
    private void checkInWidget() {
        LinearLayout dailyOrbit=dashboardPanel(29,false);
        LinearLayout heading=widgetHeading("Check-in","home");
        add(dailyOrbit,heading,0);
        TextView percent=text("",12,signal(appearance),MEDIUM);
        percent.setGravity(Gravity.CENTER);
        int tint=appearance.dark?0x362b9e84:0x18285b5d;
        int edge=appearance.dark?0x48ade9d4:0x32285b5d;
        percent.setBackground(outlinedGradient(12,tint,tint,edge));
        pad(percent,9,6);
        if(widthDp()<365&&getResources().getConfiguration().fontScale>1.3f) {
            add(dailyOrbit,percent,6);
        } else {
            heading.addView(percent,new LinearLayout.LayoutParams(WRAP,WRAP));
        }
        FrameLayout stage=new FrameLayout(this);
        stage.setClipChildren(false);
        orbit=new Visuals.Orbit(this,reduced()||lowPower(),appearance);
        stage.addView(orbit,new FrameLayout.LayoutParams(MATCH,MATCH));
        LinearLayout center=col();
        center.setGravity(Gravity.CENTER);
        TextView count=text("",35,INK,Typeface.create("sans-serif-light",Typeface.NORMAL));
        count.setFontFeatureSettings("tnum");
        count.setGravity(Gravity.CENTER);
        count.setMaxLines(1);
        count.setAutoSizeTextTypeUniformWithConfiguration(22,35,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        center.addView(count,new LinearLayout.LayoutParams(MATCH,d(45)));
        TextView cap=text("Checked in",12,signal(appearance),MEDIUM);
        cap.setGravity(Gravity.CENTER);
        center.addView(cap);
        stage.addView(center,new FrameLayout.LayoutParams(d(146),WRAP,Gravity.CENTER));
        checkBindings.add(()-> {
            int[] stats=store.stats(LocalDate.now());
            count.setText(stats[0]+" / "+stats[1]);
            int progress=DailyMath.percent(stats[0],stats[1]);
            percent.setText(progress+"% complete");
            orbit.progress(progress);
        });

        ArrayList<JSONObject> habits=store.active(LocalDate.now());
        boolean largeText=getResources().getConfiguration().fontScale>1.3f;
        dailyOrbit.addView(stage,new LinearLayout.LayoutParams(MATCH,d(largeText?175:158)));
        LinearLayout pair=null;
        for(int i=0;i<Math.min(4,habits.size());i++) {
            JSONObject habit=habits.get(i);
            String id=habit.optString("id");
            String name=habit.optString("name");
            String shortName=switch(id) {
                case "reading" -> name.equals("Read philosophy")?"Read":name;
                case "finance" -> name.equals("Trading / finance")?"Finance":name;
                case "exercise" -> name.equals("Movement")?"Move":name;
                case "reflection" -> name.equals("Evening reflection")?"Reflect":name;
                default -> name;
            };
            TextView chip=text(shortName,12,INK,MEDIUM);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(d(8),0,d(8),0);
            if(i%2==0) {
                pair=row();
                add(dailyOrbit,pair,i==0?1:7);
            }
            weighted(pair,chip,1,44,i%2==0?0:7);
            checkBindings.add(()-> {
                boolean done=store.done(id,today());
                int background=done?(appearance.dark?0x402f9d7b:0xffd9eee3)
                    :(appearance.dark?0x8e1b2426:0x89f6fcfb);
                int border=done?(appearance.dark?0x7cade9d4:0x70347e69)
                    :(appearance.dark?0x38aecad2:0x33466068);
                chip.setBackground(ripple(this,outlinedGradient(14,background,background,border),14));
                chip.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    ItemStyle.drawable(this,done?"check":habit.optString("icon","check"),done?SUCCESS:AEGEAN,15),
                    null,null,null);
                chip.setCompoundDrawablePadding(d(3));
                chip.setContentDescription(name+(done?", completed":", incomplete"));
                chip.setSelected(done);
            });
            tap(chip,()->toggleToday(id));
        }
        if(habits.isEmpty())add(dailyOrbit,button("Add a habit","plus",true,()->habitForm(null)),0);
        else if(habits.size()>4)add(dailyOrbit,button("All "+habits.size()+" habits","arrow",false,()-> {
            practiceTab="Habits";
            navigate("Practice");
        }),8);
        add(page,dailyOrbit,13);
    }
    private void reflectionWidget() {

        JSONObject guide=philosopher();
        JSONObject reading=dailyReading(guide);
        LinearLayout panel=dashboardPanel(26,true);
        add(panel,widgetHeading(reading.has("quote")?"Daily quotation":"Daily reflection","journal"),0);
        boolean sideBySide=widthDp()>=400&&getResources().getConfiguration().fontScale<=1.15f;
        FrameLayout image=sceneStrip(sideBySide?150:112);
        LinearLayout words=col();
        String passage=reading.has("quote")?"“"+reading.optString("quote")+"”":reading.optString("text");
        add(words,text(passage,22,INK,SERIF),0);
        add(words,small(guide.optString("name")+" · "+
            (reading.has("quote")?reading.optString("ref"):"Inspired by "+reading.optString("ref"))),8);
        add(words,button("Explore wisdom","arrow",false,()-> {
            academyTab="Wisdom";
            navigate("Academy");
        }),11);
        if(sideBySide) {
            LinearLayout composition=row();
            composition.setGravity(Gravity.CENTER_VERTICAL);
            weighted(composition,words,2,WRAP,0);
            weighted(composition,image,1,150,12);
            add(panel,composition,11);
        } else {
            add(panel,image,11);
            add(panel,words,10);
        }
        add(page,panel,12);
    }
    private LinearLayout widgetHeading(String title,String icon) {
        LinearLayout header=row();
        ImageView mark=new ImageView(this);
        mark.setImageDrawable(new Icon(this,icon,signal(appearance),17));
        mark.setScaleType(ImageView.ScaleType.CENTER);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int tint=appearance.dark?0x382b9e84:0x22285b5d;
        mark.setBackground(outlinedGradient(11,tint,tint,appearance.dark?0x48ade9d4:0x3a285b5d));
        header.addView(mark,new LinearLayout.LayoutParams(d(32),d(32)));
        weighted(header,text(title,15,INK,MEDIUM),1,WRAP,8);
        return header;
    }
    private LinearLayout compactWidget(TodayBoard.Tile tile) {
        if(tile==TodayBoard.Tile.FOCUS) {
            LinearLayout focus=dashboardPanel(24,false);
            add(focus,widgetHeading("Focus","timer"),0);
            timerLabel=text("25:00",29,INK,Typeface.create("sans-serif-light",Typeface.NORMAL));
            timerLabel.setFontFeatureSettings("tnum");
            add(focus,timerLabel,11);
            String action=store.data.optLong("focusEnd")>System.currentTimeMillis()?"End":"Start";
            TextView start=button(action,"play",false,this::focusDialog);
            start.setTextColor(signal(appearance));
            add(focus,start,11);
            return focus;
        }
        LinearLayout rhythm=dashboardPanel(24,true);
        add(rhythm,widgetHeading("Rhythm","chart"),0);
        TextView percentage=text("",29,INK,Typeface.create("sans-serif-light",Typeface.NORMAL));
        percentage.setFontFeatureSettings("tnum");
        add(rhythm,percentage,11);
        add(rhythm,small("Last seven days"),3);
        LinearLayout marks=row();
        LocalDate today=LocalDate.now();
        for(int i=6;i>=0;i--) {
            LocalDate date=today.minusDays(i);
            TextView dot=text(date.format(DateTimeFormatter.ofPattern("EE",Locale.getDefault())).substring(0,1),9,INK,MEDIUM);
            dot.setGravity(Gravity.CENTER);
            FrameLayout track=new FrameLayout(this);
            int tint=appearance.dark?0x4ac1baee:0x33a79ac8;
            track.setBackground(outlinedGradient(5,tint,tint,Color.TRANSPARENT));
            View progress=new View(this);
            progress.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int accent=secondarySignal(appearance);
            progress.setBackground(outlinedGradient(5,accent,accent,Color.TRANSPARENT));
            FrameLayout.LayoutParams level=new FrameLayout.LayoutParams(MATCH,d(3),Gravity.BOTTOM);
            track.addView(progress,level);
            LinearLayout.LayoutParams dayBar=new LinearLayout.LayoutParams(MATCH,d(19));
            LinearLayout day=col();
            day.addView(track,dayBar);
            day.addView(dot,new LinearLayout.LayoutParams(MATCH,d(14)));
            day.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            dot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            weighted(marks,day,1,WRAP,i==6?0:3);
            checkBindings.add(()-> {
                int[] stats=store.stats(date);
                int percent=DailyMath.percent(stats[0],stats[1]);
                progress.setVisibility(percent==0?View.INVISIBLE:View.VISIBLE);
                level.height=d(5+14*percent/100f);
                progress.setLayoutParams(level);
                day.setContentDescription(date+": "+stats[0]+" of "+stats[1]);
            });
        }
        add(rhythm,marks,8);
        tap(rhythm,()-> {
            practiceTab="Progress";
            navigate("Practice");
        });
        checkBindings.add(()-> {
            int completed=0,total=0;
            for(int i=0;i<7;i++) {
                int[] stats=store.stats(today.minusDays(i));
                completed+=stats[0];
                total+=stats[1];
            }
            percentage.setText(DailyMath.percent(completed,total)+"%");
        });
        return rhythm;
    }
    private void habitsWidget() {
        section("Commitments","Manage",()-> {
            practiceTab="Habits";
            navigate("Practice");
        });
        ArrayList<JSONObject> habits=store.active(LocalDate.now());
        for(JSONObject habit:habits)add(page,habitRow(habit,today(),true),9);
        if(habits.isEmpty())add(page,button("Add a habit","plus",true,()->habitForm(null)),10);
    }
    private void tasksWidget() {
        section("Today's tasks","+ Add",()->taskForm(null));
        int due=0;
        JSONObject upcoming=null;
        for(JSONObject task:items(store.get("tasks"))) {
            if(task.optBoolean("done"))continue;
            String date=task.optString("due",today());
            if(date.compareTo(today())<=0) {
                add(page,taskRow(task),9);
                due++;
            } else if(upcoming==null||date.compareTo(upcoming.optString("due"))<0) {
                upcoming=task;
            }
        }
        if(due==0)add(page,small("Nothing due today."),5);
        if(upcoming!=null) {
            section("Next task","All tasks",()-> {
                practiceTab="Tasks";
                navigate("Practice");
            });
            add(page,taskRow(upcoming),9);
        }
    }
    private void todayPlan() {
        section("Your plan",null,null);
        LinearLayout plan=card(26,0xeaffffff,0xa9e5eef2);
        pad(plan,12,6);
        JSONObject goal=null;
        for(JSONObject candidate:items(store.get("goals"))) {
            if(candidate.optInt("count")<candidate.optInt("target")) {
                goal=candidate;
                break;
            }
        }
        String goalDetail=goal==null?"Set a milestone":goal.optString("name")+" · "+
            DailyMath.percent(goal.optInt("count"),goal.optInt("target"))+"%";
        add(plan,planEntry("target","Goals",goalDetail,()-> {
            practiceTab="Goals";navigate("Practice");
        }),0);
        JSONObject book=store.get("books").optJSONObject(store.get("books").length()-1);
        String reading=book==null?"Open your offline library":book.optString("title")+" · Chapter "+
            (book.optInt("chapter")+1)+" of "+book.optInt("chapters");
        add(plan,planEntry("book","Reading",reading,()-> {
            academyTab="Library";
            if(book==null)navigate("Academy");
            else openBook(book);
        }),0);
        JSONObject reminder=null;
        for(JSONObject candidate:items(ReminderScheduler.read(this))) {
            long next=candidate.optLong("next");
            if(next>=System.currentTimeMillis()&&(reminder==null||next<reminder.optLong("next")))reminder=candidate;
        }
        String reminderDetail="Manage notification times";
        if(reminder!=null) {
            ZonedDateTime next=Instant.ofEpochMilli(reminder.optLong("next")).atZone(ZoneId.systemDefault());
            String time=next.format(DateTimeFormatter.ofPattern("EEE, HH:mm",Locale.ENGLISH));
            reminderDetail=reminder.optString("title")+" · "+time;
        }
        add(plan,planEntry("bell","Reminders",reminderDetail,()->navigate("Settings")),0);
        add(plan,planEntry("moon","Evening reflection","Open the guided journal",()-> {
            JSONObject evening=tool("evening");
            if(evening==null)journalForm(null);
            else toolForm(evening);
        }),0);
        add(page,plan,9);
    }
    private JSONObject tool(String id) {
        for(JSONObject entry:items(array(corpus,"tools")))if(id.equals(entry.optString("id")))return entry;
        return null;
    }
    private LinearLayout planEntry(String icon,String name,String detail,Runnable action) {
        LinearLayout line=row();
        line.setMinimumHeight(d(54));
        pad(line,8,6);
        line.setBackground(ripple(this,shape(this,18,0x00ffffff),18));
        ImageView marker=new ImageView(this);
        marker.setImageDrawable(new Icon(this,icon,AEGEAN,19));
        marker.setScaleType(ImageView.ScaleType.CENTER);
        marker.setBackground(shape(this,16,0xc7dae9ef));
        line.addView(marker,new LinearLayout.LayoutParams(d(34),d(34)));
        LinearLayout words=col();
        add(words,text(name,15,INK,MEDIUM),0);
        add(words,small(detail),2);
        weighted(line,words,1,WRAP,10);
        tap(line,action);
        return line;
    }
    private FrameLayout sceneStrip(int height) {
        FrameLayout box=new FrameLayout(this);
        box.setBackground(shape(this,23,0xffd7e4e4));
        box.setClipToOutline(true);
        ImageView photo=new ImageView(this);
        photo.setImageResource(R.drawable.cape_sounion);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(photo,new FrameLayout.LayoutParams(MATCH,d(height)));
        TextView badge=text("CAPE SOUNION  /  GREECE",10,INK,MEDIUM);
        badge.setLetterSpacing(.07f);
        badge.setBackground(glass(this,18,0xebffffff,0xe0e6eee9));
        pad(badge,10,7);
        FrameLayout.LayoutParams position=new FrameLayout.LayoutParams(WRAP,WRAP,Gravity.BOTTOM|Gravity.START);
        position.setMarginStart(d(9));
        position.bottomMargin=d(9);
        box.addView(badge,position);
        return box;
    }
    private void toggleToday(String id) {
        store.toggle(id,today());
        for(Runnable b:checkBindings)b.run();
    }
    private LinearLayout habitRow(JSONObject h,String date,boolean todayBinding) {
        LinearLayout line=row();
        line.setBackground(glass(this,25,0xdfffffff,0xbdedf1ed));
        pad(line,12,10);
        String id=h.optString("id");
        ImageView badge=new ImageView(this);
        badge.setScaleType(ImageView.ScaleType.CENTER);
        line.addView(badge,new LinearLayout.LayoutParams(d(44),d(44)));
        LinearLayout words=col();
        TextView n=text(h.optString("name"),15,INK,MEDIUM);
        add(words,n,0);
        String target=h.optString("target").trim();
        String reminder=h.optString("time");
        String detail=target.isEmpty()?reminder:reminder.isEmpty()?target:target+" · "+reminder;
        if(!detail.isEmpty())add(words,small(detail),4);
        weighted(line,words,1,WRAP,10);
        ImageView edit=iconButton("settings","Edit "+h.optString("name"),()->habitForm(h));
        line.addView(edit,new LinearLayout.LayoutParams(d(40),d(40)));
        Runnable update=()-> {
            boolean done=store.done(id,date);
            badge.setBackground(glass(this,23,done?0xffb4d6cb:0xffdfe9e8,done?0xffd0e6dc:0xfff7faf8));
            badge.setImageDrawable(ItemStyle.drawable(this,done?"check":h.optString("icon","check"),done?SUCCESS:AEGEAN,21));
            badge.setContentDescription(h.optString("name")+(done?", completed":", incomplete"));
        };
        update.run();
        if(todayBinding)checkBindings.add(update);
        tap(badge,()-> {
            if(todayBinding)toggleToday(id);else {
                store.toggle(id,date);render(true);
            }
        });
        tap(words,()-> {
            if(todayBinding)toggleToday(id);else {
                store.toggle(id,date);render(true);
            }
        });
        return line;
    }
    private LinearLayout taskRow(JSONObject t) {
        LinearLayout r=row();
        r.setBackground(glass(this,24,0xe7ffffff,0xcce8ece7));
        pad(r,12,10);
        boolean done=t.optBoolean("done");
        ImageView b=new ImageView(this);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setImageDrawable(new Icon(this,done?"check":"target",done?SUCCESS:AEGEAN,22));
        b.setBackground(glass(this,24,done?0xffc4dfd4:0xffe5eceb));
        b.setContentDescription(t.optString("name")+(done?", completed":", incomplete"));
        r.addView(b,new LinearLayout.LayoutParams(d(44),d(44)));
        tap(b,()-> {
            CalendarStore.updateTaskCompletion(t,!done);
            store.save();
            AuraMemory.completion(this,t.optString("id"),!done);
            render(true);
        });
        LinearLayout words=col();
        add(words,text(t.optString("name"),15,INK,MEDIUM),0);
        add(words,small(t.optString("priority","Normal")+" · "+t.optString("due")+(t.optString("reminder").isEmpty()?"":" · reminder")),4);
        weighted(r,words,1,WRAP,10);
        tap(words,()->taskForm(t));
        return r;
    }
    private void tabs(String[] names,String selected,java.util.function.Consumer<String> callback) {
        HorizontalScrollView h=new HorizontalScrollView(this);
        h.setHorizontalScrollBarEnabled(false);
        pageTabs=h;
        LinearLayout bar=row();
        bar.setBackground(glass(this,30,0xa0ffffff,0x80dce7e9));
        pad(bar,5,4);
        for(String n:names) {
            TextView b=text(n,13,n.equals(selected)?WHITE:INK,MEDIUM);
            b.setGravity(Gravity.CENTER);
            b.setMinHeight(d(43));
            pad(b,16,8);
            if(n.equals(selected))b.setTextColor(signal(appearance));
            int fill=appearance.dark?0x382b9e84:0x22285b5d;
            int border=appearance.dark?0x68ade9d4:0x50285b5d;
            b.setBackground(ripple(this,n.equals(selected)?outlinedGradient(22,fill,fill,border):shape(this,22,0x00ffffff),22));
            tap(b,()->callback.accept(n));
            bar.addView(b,new LinearLayout.LayoutParams(WRAP,WRAP));
        }
        h.addView(bar);
        add(page,h,18);
    }
    private void practicePage() {
        top("Practice");
        tabs(new String[] {
            "Habits","Tasks","Goals","Progress"
        },practiceTab,n-> {
            practiceTab=n;render(false);
        });
        switch(practiceTab) {
            case "Habits":section("Daily commitments","+ New",()->habitForm(null));
            for(JSONObject h:store.active(LocalDate.now()))add(page,habitRow(h,today(),false),10);
            add(page,button("Create a habit","plus",true,()->habitForm(null)),16);
            break;
            case "Tasks":section("Your tasks","+ New",()->taskForm(null));
            ArrayList<JSONObject> ts=items(store.get("tasks"));
            ts.sort(Comparator.comparing((JSONObject t)->t.optBoolean("done")).thenComparing(t->t.optString("due")));
            for(JSONObject t:ts)add(page,taskRow(t),10);
            if(ts.isEmpty())add(page,small("No tasks yet. Start with one."),10);
            break;
            case "Goals":section("Long-term goals","+ New",()->goalForm(null));
            for(JSONObject g:items(store.get("goals")))add(page,goalCard(g),12);
            add(page,button("Set a goal","target",true,()->goalForm(null)),16);
            break;
            case "Progress":progressPage();
            break;
        }
    }
    private LinearLayout goalCard(JSONObject g) {
        LinearLayout c=card(28,0xeaffffff,0xbfe1e9e5);
        add(c,label("PURPOSE"),0);
        add(c,text(g.optString("name"),23,INK,SERIF),9);
        if(!g.optString("why").isEmpty())add(c,small(g.optString("why")),7);
        int count=g.optInt("count"),target=Math.max(1,g.optInt("target",1));
        add(c,small(count+" / "+target+" "+g.optString("unit")+(g.optString("due").isEmpty()?"":"  ·  "+g.optString("due"))),12);
        ProgressBar bar=new ProgressBar(dialogContext(),null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(DailyMath.percent(count,target));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(appearance.accent));
        add(c,bar,7);
        LinearLayout controls=row();
        weighted(controls,button("− 1","",false,()-> {
            put(g,"count",Math.max(0,count-1));store.save();render(true);
        }),1,WRAP,0);
        weighted(controls,button("+ 1","",true,()-> {
            put(g,"count",Math.min(100000,count+1));store.save();render(true);
        }),1,WRAP,8);
        weighted(controls,button("Edit","",false,()->goalForm(g)),1,WRAP,8);
        add(c,controls,13);
        return c;
    }
    private void progressPage() {
        int done=0,total=0;
        for(int i=0;i<7;i++) {
            int[] st=store.stats(LocalDate.now().minusDays(i));
            done+=st[0];
            total+=st[1];
        }
        LinearLayout c=card(32,0xebffffff,0xbdd8e7e7);
        add(c,label("SEVEN-DAY RHYTHM"),0);
        add(c,text(DailyMath.percent(done,total)+"%",48,INK,SERIF),10);
        add(c,small(done+" completed commitments out of "+total),3);
        LinearLayout bars=row();
        bars.setGravity(Gravity.BOTTOM);
        for(int i=6;i>=0;i--) {
            LocalDate date=LocalDate.now().minusDays(i);
            int[] st=store.stats(date);
            LinearLayout block=col();
            block.setGravity(Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
            View v=new View(this);
            v.setBackground(shape(this,15,0xffb1d2d1,0xff508391));
            block.addView(v,new LinearLayout.LayoutParams(d(23),d(12+DailyMath.percent(st[0],st[1])*.80f)));
            TextView dt=small(date.format(DateTimeFormatter.ofPattern("EE",Locale.ENGLISH)).substring(0,1));
            block.addView(dt);
            weighted(bars,block,1,116,0);
            tap(block,()->dayDialog(date));
        }
        add(c,bars,16);
        add(c,small("Tap a day to correct its check-ins."),9);
        add(page,c,18);
        section("28-day history",null,null);
        LinearLayout calendar=card(26,0xdfffffff,0xc3e9eeee);
        for(int r=0;r<4;r++) {
            LinearLayout week=row();
            for(int j=0;j<7;j++) {
                LocalDate dt=LocalDate.now().minusDays(27-r*7-j);
                int[] s=store.stats(dt);
                TextView x=text(String.valueOf(dt.getDayOfMonth()),11,INK,MEDIUM);
                x.setGravity(Gravity.CENTER);
                x.setBackground(shape(this,13,s[1]>0&&s[0]==s[1]?0xffa9cec2:s[0]>0?0xffd1e5df:0x90ffffff));
                weighted(week,x,1,34,j==0?0:4);
                tap(x,()->dayDialog(dt));
            }
            add(calendar,week,5);
        }
        add(page,calendar,10);
        section("Personal milestones",null,null);
        add(page,small(store.focusMinutes()+" focus minutes · "+store.get("lessons").length()+" lessons complete"),8);
        for(JSONObject h:store.active(LocalDate.now()))add(page,small(h.optString("name")+"  ·  "+store.streak(h)+"-day streak"),10);
    }
    private void academyPage() {
        top("Academy");
        tabs(new String[] {
            "Wisdom","Lessons","Library","Gallery"
        },academyTab,n-> {
            academyTab=n;render(false);
        });
        switch(academyTab) {
            case "Wisdom":wisdomPage();
            break;
            case "Lessons":section("Your curriculum",null,null);
            for(JSONObject l:items(array(corpus,"lessons"))) {
                LinearLayout c=card(27,0xe9ffffff,0xcbe6e9e5);
                add(c,label(l.optString("level")+(store.hasLesson(l.optString("id"))?" · COMPLETE":"")),0);
                add(c,text(l.optString("title"),23,INK,SERIF),8);
                add(c,small(l.optString("ref")),6);
                tap(c,()-> {
                    lesson=l;navigate("Lesson");
                });
                add(page,c,11);
            }
            break;
            case "Library":libraryPage();
            break;
            case "Gallery":LinearLayout c=card(32,0xf0ffffff,0xc9d8e5e6);
            add(c,label("THE STOA"),0);
            add(c,text("Sculpture studio",28,INK,SERIF),10);
            add(c,small("Rotate the sculpture or import a binary STL to study."),8);
            add(c,button("Open 3D studio","academy",true,()->navigate("Studio")),15);
            add(page,c,16);
            break;
        }
    }
    private void wisdomPage() {
        JSONObject guide=philosopher();
        LinearLayout feature=card(31,0xe2f6f5f0,0xc0bccfdb,0xe0ded9ec);
        add(feature,widgetHeading("Your guide","academy"),0);
        add(feature,text(guide.optString("name"),32,INK,SERIF),10);
        add(feature,small(guide.optString("focus")),5);
        add(feature,button("View philosopher","arrow",true,()->showProfile(guide)),13);
        add(page,feature,16);
        section("Philosophers",null,null);
        for(JSONObject candidate:items(array(corpus,"philosophers"))) {
            if(candidate.optString("id").equals(guide.optString("id")))continue;
            LinearLayout entry=row();
            entry.setBackground(ripple(this,glass(this,23,0xe7ffffff,0xcde9edeb),23));
            pad(entry,13,12);
            ImageView mark=new ImageView(this);
            mark.setScaleType(ImageView.ScaleType.CENTER);
            mark.setImageDrawable(new Icon(this,"academy",AEGEAN,19));
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mark.setBackground(glass(this,17,0xbce6f0f4,0xa3cdd4ef));
            entry.addView(mark,new LinearLayout.LayoutParams(d(42),d(42)));
            LinearLayout words=col();
            add(words,text(candidate.optString("name"),19,INK,SERIF),0);
            add(words,small(candidate.optString("school")),4);
            weighted(entry,words,1,WRAP,10);
            tap(entry,()->showProfile(candidate));
            add(page,entry,8);
        }
    }
    private void showProfile(JSONObject guide) {
        profileGuide=guide;
        profileTab=0;
        navigate("Profile");
    }
    private void profilePage() {
        if(profileGuide==null)profileGuide=philosopher();
        JSONObject guide=profileGuide;
        JSONObject reading=dailyReading(guide);
        String id=guide.optString("id");
        boolean selected=id.equals(store.data.optString("philosopher"));
        String source=readingSource(guide);
        detailBack("ACADEMY  /  PHILOSOPHERS");
        add(page,new PhilosopherProfile(this,guide,reading,selected,appearance,profileTab,tab->profileTab=tab,()-> {
            put(store.data,"philosopher",id);
            store.save();
            render(true);
        },source.isEmpty()?null:()->openUrl(source),()->guideReflection(guide,reading),
            id.equals("marcus")?()->navigate("Studio"):null,this::openUrl),12);
    }
    private void detailBack(String name) {
        LinearLayout b=row();
        ImageView back=iconButton("back","Back",()->onBackPressed());
        b.addView(back,new LinearLayout.LayoutParams(d(45),d(45)));
        TextView l=label(name);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,WRAP);
        lp.leftMargin=d(12);
        b.addView(l,lp);
        add(page,b,0);
    }
    private void lessonPage() {
        if(lesson==null) {
            navigate("Academy");
            return;
        }
        detailBack("ACADEMY / "+lesson.optString("level"));
        add(page,text(lesson.optString("title"),36,INK,SERIF),20);
        add(page,small(lesson.optString("ref")),10);
        LinearLayout c=card(30,0xe8ffffff,0xbce5ebe8);
        add(c,text(lesson.optString("body"),19,INK,SERIF),0);
        add(c,label("YOUR EXERCISE"),22);
        add(c,text(lesson.optString("exercise"),16,INK,SANS),9);
        add(page,c,18);
        add(page,button(store.hasLesson(lesson.optString("id"))?"Completed":"Mark lesson complete","check",true,()-> {
            store.finishLesson(lesson.optString("id"));
            onBackPressed();
        }),20);
    }
    private void libraryPage() {
        LinearLayout c=card(31,0xe8e6e7f0,0xd7e0ebe7);
        add(c,label("YOUR PRIVATE LIBRARY"),0);
        add(c,text("A shelf for wisdom.",28,INK,SERIF),9);
        add(c,small("Read DRM-free text EPUB books, offline. Your reading position stays on this device."),9);
        add(c,button("Import an EPUB","book",true,()->pick(IMPORT_EPUB,"application/epub+zip")),15);
        add(page,c,18);
        section("Your books",null,null);
        for(JSONObject b:items(store.get("books"))) {
            LinearLayout book=card(26,0xeaffffff,0xc9e1e8e7);
            add(book,label("EPUB   /   "+(b.optInt("chapter")+1)+" OF "+b.optInt("chapters")),0);
            add(book,text(b.optString("title"),23,INK,SERIF),8);
            add(book,small(b.optString("author")),4);
            LinearLayout controls=row();
            weighted(controls,button("Read","book",true,()->openBook(b)),1,WRAP,0);
            weighted(controls,button("Remove","close",false,()->confirm("Remove this book?",()-> {
                new File(getFilesDir(),"book-"+b.optString("id")+".json").delete();store.remove("books",b.optString("id"));render(true);
            })),1,WRAP,9);
            add(book,controls,12);
            add(page,book,10);
        }
        section("Source texts",null,null);
        for(JSONObject p:items(array(corpus,"philosophers"))) {
            String source=readingSource(p);
            if(source.isEmpty())continue;
            LinearLayout r=card(24,0xdfffffff,0xafe5ebe9);
            add(r,text(p.optString("book"),20,INK,SERIF),0);
            add(r,small(p.optString("name")+" · "+p.optString("sourceLabel","Project Gutenberg")),5);
            tap(r,()->openUrl(source));
            add(page,r,10);
        }
    }
    private String readingSource(JSONObject guide) {
        String url=guide.optString("sourceUrl");
        if(url.startsWith("https://"))return url;
        int source=guide.optInt("source");
        return source>0?"https://www.gutenberg.org/ebooks/"+source:"";
    }
    private void openBook(JSONObject b) {
        try(InputStream in=new FileInputStream(new File(getFilesDir(),"book-"+b.optString("id")+".json"))) {
            readerBook=new JSONObject(new String(EpubBook.read(in,16*1024*1024),StandardCharsets.UTF_8));
            readerMeta=b;
            navigate("Reader");
        }
        catch(Exception e) {
            toast("Book file is unavailable. Import the EPUB again.");
        }
    }
    private static final int READER_PAGE=10000;
    private void readerPage() {
        if(readerBook==null||readerMeta==null) {
            navigate("Academy");
            return;
        }
        detailBack("LIBRARY  /  READING");
        JSONArray chapters=array(readerBook,"chapters");
        int chapter=Math.max(0,Math.min(chapters.length()-1,readerMeta.optInt("chapter")));
        String body=chapters.optJSONObject(chapter).optString("text");
        int pages=Math.max(1,(body.length()+READER_PAGE-1)/READER_PAGE),part=Math.max(0,Math.min(pages-1,readerMeta.optInt("page")));
        add(page,text(readerMeta.optString("title"),28,INK,SERIF),18);
        add(page,small("Section "+(chapter+1)+" / "+chapters.length()+" · Page "+(part+1)+" / "+pages),7);
        LinearLayout sizes=row();
        weighted(sizes,button("A−","",false,()-> {
            put(store.data,"font",Math.max(15,store.data.optInt("font",20)-1));store.save();render(true);
        }),1,WRAP,0);
        weighted(sizes,button("A+","",false,()-> {
            put(store.data,"font",Math.min(28,store.data.optInt("font",20)+1));store.save();render(true);
        }),1,WRAP,8);
        add(page,sizes,14);
        LinearLayout book=card(29,0xf9fffdf4,0xf0f7f5ed);
        TextView passage=text(body.substring(part*READER_PAGE,Math.min(body.length(),(part+1)*READER_PAGE)),store.data.optInt("font",20),INK,SERIF);
        passage.setLineSpacing(d(6),1.2f);
        passage.setTextIsSelectable(true);
        add(book,passage,0);
        add(page,book,16);
        LinearLayout nav=row();
        weighted(nav,button("Previous","back",false,()-> {
            if(part>0) {
                put(readerMeta,"page",part-1);
            }
            else if(chapter>0) {
                put(readerMeta,"chapter",chapter-1);String prev=chapters.optJSONObject(chapter-1).optString("text");put(readerMeta,"page",Math.max(0,(prev.length()-1)/READER_PAGE));
            }
            else return;store.save();render(false);
        }),1,WRAP,0);
        weighted(nav,button("Next","arrow",true,()-> {
            if(part+1<pages)put(readerMeta,"page",part+1);else if(chapter+1<chapters.length()) {
                put(readerMeta,"chapter",chapter+1);put(readerMeta,"page",0);
            }
            else {
                toast("End of book");return;
            }
            store.save();render(false);
        }),1,WRAP,8);
        add(page,nav,18);
    }
    private void mindPage() {
        top("A clearer mind.");
        LinearLayout hero=card(34,0xe5dfe3ef,0xcbd9e9e4);
        add(hero,label("THE INNER CITADEL"),0);
        add(hero,text("Between impulse and action, create space.",28,INK,SERIF),10);
        add(hero,small("Private exercises for reflection, not diagnosis or treatment."),10);
        add(hero,button("Write a reflection","journal",true,()->journalForm(null)),14);
        add(page,hero,19);
        section("Guided practices",null,null);
        String[] icons= {
            "target","mind","chart","moon","activity"
        };
        int i=0;
        for(JSONObject tool:items(array(corpus,"tools"))) {
            LinearLayout c=row();
            c.setBackground(glass(this,26,0xe9ffffff,0xc5e0e9e6));
            pad(c,14,14);
            ImageView icon=new ImageView(this);
            icon.setImageDrawable(new Icon(this,icons[i++%icons.length],AEGEAN,23));
            icon.setScaleType(ImageView.ScaleType.CENTER);
            icon.setBackground(glass(this,24,0xffd9e7e5,0xffedf1ef));
            c.addView(icon,new LinearLayout.LayoutParams(d(50),d(50)));
            LinearLayout words=col();
            add(words,text(tool.optString("title"),17,INK,MEDIUM),0);
            add(words,small(tool.optString("desc")),5);
            weighted(c,words,1,WRAP,12);
            tap(c,()->toolForm(tool));
            add(page,c,10);
        }
        section("Your journal","+ New",()->journalForm(null));
        ArrayList<JSONObject> js=items(store.get("journal"));
        Collections.reverse(js);
        for(JSONObject j:js) {
            LinearLayout c=card(26,0xe7ffffff,0xbfe7e9ed);
            add(c,label(j.optString("date")),0);
            add(c,text(j.optString("title","Reflection"),21,INK,SERIF),7);
            TextView excerpt=small(j.optString("text"));
            excerpt.setMaxLines(3);
            excerpt.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(c,excerpt,5);
            tap(c,()->journalForm(j));
            add(page,c,9);
        }
    }
    private void settingsPage() {
        detailBack("Aretē / SETTINGS");
        add(page,text("Make it yours.",34,INK,SERIF),20);
        LinearLayout c=card(30,0xe7ffffff,0xc8e0e9e7);
        add(c,label("APPEARANCE"),0);
        add(c,small("Follows the time on your device · "+deviceZone.getId()),8);
        add(c,button("Customize Today","settings",false,()->navigate("Customize")),10);
        add(c,label("ACCESSIBILITY & REMINDERS"),14);
        Switch motion=new Switch(dialogContext());
        motion.setText("Reduce motion");
        motion.setTextColor(appearance.ink);
        motion.setChecked(store.data.optBoolean("reducedMotion"));
        motion.setOnCheckedChangeListener((b,v)-> {
            put(store.data,"reducedMotion",v);store.save();
        });
        add(c,motion,16);
        Switch battery=new Switch(dialogContext());
        battery.setText("Battery saver");
        battery.setTextColor(appearance.ink);
        battery.setChecked(store.data.optBoolean("batterySaver"));
        battery.setOnCheckedChangeListener((b,v)-> {
            put(store.data,"batterySaver",v);store.save();
        });
        add(c,battery,14);
        add(c,small("Pause the orbit and screen transitions."),5);
        add(c,button("Notification permissions","bell",false,this::requestNotifications),14);
        TextView time=button(store.data.optString("reviewTime").isEmpty()?"Set evening reminder":"Evening: "+store.data.optString("reviewTime"),"moon",false,()->timePicker(store.data.optString("reviewTime"),v-> {
            put(store.data,"reviewTime",v);store.save();render(true);
        }));
        add(c,time,10);
        add(c,button("Clear evening reminder","close",false,()-> {
            put(store.data,"reviewTime","");store.save();render(true);
        }),8);
        add(page,c,18);
        LinearLayout backup=card(30,0xe7ffffff,0xc7e5e8ee);
        add(backup,label("LOCAL DATA"),0);
        add(backup,small("No account, cloud service or analytics. JSON backups contain private tracking and journal data; EPUB books and imported models are separate."),10);
        add(backup,button("Export tracking backup","journal",true,this::exportBackup),14);
        add(backup,button("Restore tracking backup","book",false,()->pick(RESTORE,"application/json")),10);
        add(page,backup,14);
        add(page,small("Aretē "+BuildConfig.VERSION_NAME+" · MIT"),20);
    }
    private void studioPage() {
        detailBack("ACADEMY / SCULPTURE");
        add(page,text(studioFromProfile?"Marcus Aurelius":"The marble study.",33,INK,SERIF),18);
        add(page,small("Drag the sculpture to rotate it."),8);
        TextView source=small(sculptureSource());
        sculpture=new SculptureView(this,studioFromProfile,()->source.setText("Museum scan unavailable"));
        LinearLayout card=card(32,0xeaffffff,0xc5cbdde2);
        card.addView(sculpture,new LinearLayout.LayoutParams(MATCH,d(260)));
        add(card,source,9);
        add(page,card,18);
        if(!studioFromProfile)add(page,button("Import binary STL","plus",true,()->pick(IMPORT_STL,"*/*")),13);
        LinearLayout controls=row();
        weighted(controls,button("Reset view","target",false,()->sculpture.reset()),1,WRAP,0);
        if(!studioFromProfile)weighted(controls,button("Change axis","activity",false,()->sculpture.axis()),1,WRAP,8);
        add(page,controls,9);
        File imported=new File(getFilesDir(),"sculpture.stl");
        if(!studioFromProfile&&imported.isFile()) {
            add(page,button("Remove imported model","close",false,()->confirm("Remove the imported model from Aretē?",()-> {
                if(imported.delete()||!imported.exists())render(false);
                else toast("Could not remove the imported model");
            })),10);
        }
        add(page,button("CC0 museum scan source","arrow",false,()->openUrl("https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl")),10);
    }
    private String sculptureSource() {
        if(!studioFromProfile&&new File(getFilesDir(),"sculpture.stl").exists())return "Imported sculpture";
        try(InputStream ignored=getAssets().open("marcus.stl")) {
            return "Marcus Aurelius · Musée Saint-Raymond";
        } catch(IOException unavailable) {
            return studioFromProfile?"Museum scan unavailable":"Doric portico study";
        }
    }
    private void updateTimer() {
        if(timerLabel==null)return;
        long end=store.data.optLong("focusEnd"),seconds=end>0?DailyMath.secondsRemaining(end,System.currentTimeMillis()):25*60;
        timerLabel.setText(String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60));
    }
    private void focusDialog() {
        long end=store.data.optLong("focusEnd");
        if(end>System.currentTimeMillis()) {
            confirm("End this focus session?",()-> {
                store.data.remove("focusEnd");store.data.remove("focusMinutes");store.save();render(true);
            });
            return;
        }
        new AlertDialog.Builder(dialogContext()).setTitle("Protect your attention").setItems(new String[] {
            "25 minutes","50 minutes"
        },(a,i)-> {
            int m=i==0?25:50;put(store.data,"focusEnd",System.currentTimeMillis()+m*60000L);put(store.data,"focusMinutes",m);store.save();render(true);toast("Focus session started");
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                requestNotifications();
            else if(!AlarmOptions.notifications(this)||!AlarmOptions.channelEnabled(this,ReminderScheduler.alertChannelId(this)))
                toast("Enable timed notifications in Android settings for the finish alert.");
            else if(!AlarmOptions.exact(this))toast("Allow exact alarms for an on-time finish alert.");
        }).setNegativeButton("Cancel",null).show();
    }
    private void dayDialog(LocalDate date) {
        LinearLayout l=col();
        for(JSONObject h:store.active(date)) {
            CheckBox c=new CheckBox(dialogContext());
            c.setTextColor(appearance.ink);
            c.setText(h.optString("name"));
            c.setChecked(store.done(h.optString("id"),date.toString()));
            c.setOnCheckedChangeListener((b,v)-> {
                if(store.done(h.optString("id"),date.toString())!=v)store.toggle(h.optString("id"),date.toString());
            });
            add(l,c,7);
        }
        if(l.getChildCount()==0)add(l,small("No habits active on this date."),5);
        ScrollView list=new ScrollView(this);
        list.addView(l,new ScrollView.LayoutParams(MATCH,WRAP));
        new AlertDialog.Builder(dialogContext()).setTitle(date.toString()).setView(list).setPositiveButton("Done",(a,b)->render(true)).setOnCancelListener(a->render(true)).show();
    }
    private interface FormSave {
        boolean save();
    }
    private EditText field(LinearLayout l,String name,String value,int lines,int input) {
        MistDialog mist=MistDialog.of(appearance.dark);
        TextView caption=label(name);
        caption.setTextColor(mist.muted);
        add(l,caption,13);
        EditText e=new EditText(dialogContext());
        e.setId(View.generateViewId());
        caption.setLabelFor(e.getId());
        e.setText(value);
        e.setTextColor(mist.ink);
        e.setHintTextColor(mist.muted);
        e.setTextSize(16);
        e.setTypeface(SANS);
        e.setInputType(input|(lines>1?InputType.TYPE_TEXT_FLAG_MULTI_LINE:0));
        e.setSingleLine(lines==1);
        if(lines>1) {
            e.setMinLines(lines);
            e.setMaxLines(10);
            e.setGravity(Gravity.TOP|Gravity.START);
        }
        e.setBackground(MistDialog.rounded(this,mist.soft,16));
        pad(e,13,12);
        add(l,e,6);
        return e;
    }
    private String val(EditText e) {
        return e.getText().toString().trim();
    }
    private Dialog form(String name,LinearLayout body,FormSave save) {
        Dialog dialog=new Dialog(dialogContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle(name);
        MistDialog mist=MistDialog.of(appearance.dark);
        LinearLayout shell=col();
        shell.setBackground(MistDialog.rounded(this,mist.surface,26));
        shell.setPadding(d(20),d(20),d(20),d(18));
        TextView heading=text(name,23,mist.ink,MEDIUM);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(shell,heading,0);
        add(shell,body,0);
        LinearLayout buttons=row();
        TextView cancel=button("Cancel","",false,dialog::dismiss);
        TextView confirm=button("Save","",true,()-> {
            if(save.save()) {
                dialog.dismiss();render(true);
            }
        });
        mist.style(cancel,false);
        mist.style(confirm,true);
        weighted(buttons,cancel,1,WRAP,0);
        weighted(buttons,confirm,1,WRAP,8);
        add(shell,buttons,18);
        MistDialog.show(dialog,shell,500,motionEnabled());
        return dialog;
    }
    private TextView pickDate(LinearLayout l,String title,String value,boolean optional) {
        add(l,label(title),13);
        TextView b=button(value.isEmpty()?"Choose date":value,"target",false,()-> {
        });
        tap(b,()-> {
            LocalDate a;try {
                a=LocalDate.parse(b.getText().toString());
            }
            catch(Exception e) {
                a=LocalDate.now();
            }
            DatePickerDialog picker=new DatePickerDialog(dialogContext(),(v,y,m,d)->b.setText(LocalDate.of(y,m+1,d).toString()),a.getYear(),a.getMonthValue()-1,a.getDayOfMonth());
            if(optional&&DailyMath.validDate(b.getText().toString())) {
                picker.setButton(DialogInterface.BUTTON_NEUTRAL,"Clear date",(dialog,which)->b.setText("Choose date"));
            }
            picker.show();
        });
        add(l,b,6);
        return b;
    }
    private TextView pickTime(LinearLayout l,String name,String value) {
        add(l,label(name),13);
        TextView b=button(value.isEmpty()?"No reminder":value,"bell",false,()-> {
        });
        tap(b,()->new AlertDialog.Builder(dialogContext()).setTitle(name).setItems(new String[] {
            "Choose time","No reminder"
        },(a,i)-> {
            if(i==1)b.setText("No reminder");else timePicker(b.getText().toString(),b::setText);
        }).show());
        add(l,b,6);
        return b;
    }
    private void timePicker(String old,java.util.function.Consumer<String> cb) {
        LocalTime t;
        try {
            t=LocalTime.parse(old);
        }
        catch(Exception e) {
            t=LocalTime.of(20,0);
        }
        new TimePickerDialog(dialogContext(),(v,h,m)->cb.accept(String.format(Locale.ROOT,"%02d:%02d",h,m)),t.getHour(),t.getMinute(),true).show();
    }
    private void habitForm(JSONObject existing) {
        LinearLayout l=col();
        EditText name=field(l,"Habit name",existing==null?"":existing.optString("name"),1,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        EditText target=field(l,"Daily intention",existing==null?"":existing.optString("target"),1,InputType.TYPE_CLASS_TEXT);
        TextView reminder=pickTime(l,"Daily reminder",existing==null?"":existing.optString("time"));
        if(existing!=null)add(l,button("Archive habit","close",false,()-> {
            confirm("Archive this habit? History will remain.",()-> {
                put(existing,"end",LocalDate.now().plusDays(1).toString());store.save();toast("Archived from tomorrow");
            });
        }),18);
        Dialog formDialog=form(existing==null?"A new commitment":"Edit commitment",l,()-> {
            if(val(name).isEmpty()) {
                name.setError("Required");return false;
            }
            JSONObject h=existing==null?obj("id",id(),"start",today(),"icon","check"):existing;put(h,"name",clip(val(name),100));put(h,"target",clip(val(target),120));String time=reminder.getText().toString();put(h,"time",DailyMath.validTime(time)?time:"");if(existing==null)store.get("habits").put(h);store.save();return true;
        });
        if(existing!=null)add(l,button("Delete habit","close",false,()->new AlertDialog.Builder(dialogContext())
            .setTitle("Delete habit?")
            .setMessage(existing.optString("name")+" and its check-in history will be permanently deleted.")
            .setNegativeButton("Cancel",null).setPositiveButton("Delete",(dialog,which)-> {
                store=new Store(this);
                if(store.deleteHabit(existing.optString("id")))toast("Habit deleted");
                formDialog.dismiss();
                render(true);
            }).show()),8);
    }
    private void taskForm(JSONObject existing) {
        LinearLayout l=col();
        EditText name=field(l,"Task name",existing==null?"":existing.optString("name"),1,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        TextView due=pickDate(l,"Due date",existing==null?today():existing.optString("due",today()),false);
        String old=existing==null?"":existing.optString("reminder");
        TextView time=pickTime(l,"Reminder on due date",old.contains("T")?old.substring(old.indexOf('T')+1):"");
        add(l,label("Priority"),13);
        Spinner priority=new Spinner(dialogContext());
        ArrayAdapter<String> adapter=new ArrayAdapter<>(dialogContext(),android.R.layout.simple_spinner_dropdown_item,new String[] {
            "Normal","High","Low"
        });
        priority.setAdapter(adapter);
        priority.setSelection(existing!=null&&existing.optString("priority").equals("High")?1:existing!=null&&existing.optString("priority").equals("Low")?2:0);
        add(l,priority,6);
        form(existing==null?"A deliberate task":"Edit task",l,()-> {
            if(val(name).isEmpty()) {
                name.setError("Required");return false;
            }
            JSONObject t=existing==null?obj("id",id(),"done",false):existing;String date=due.getText().toString(),tm=time.getText().toString();put(t,"name",clip(val(name),180));put(t,"due",DailyMath.validDate(date)?date:today());put(t,"priority",priority.getSelectedItem().toString());put(t,"reminder",DailyMath.validTime(tm)?date+"T"+tm:"");if(existing==null)store.get("tasks").put(t);store.save();return true;
        });
    }
    private void goalForm(JSONObject existing) {
        LinearLayout l=col();
        EditText name=field(l,"Goal",existing==null?"":existing.optString("name"),1,InputType.TYPE_CLASS_TEXT);
        EditText why=field(l,"Why it matters",existing==null?"":existing.optString("why"),3,InputType.TYPE_CLASS_TEXT);
        EditText target=field(l,"Target number",existing==null?"10":existing.optString("target"),1,InputType.TYPE_CLASS_NUMBER);
        EditText unit=field(l,"Unit",existing==null?"sessions":existing.optString("unit"),1,InputType.TYPE_CLASS_TEXT);
        TextView date=pickDate(l,"Target date (optional)",existing==null?"":existing.optString("due"),true);
        form(existing==null?"A meaningful goal":"Edit goal",l,()-> {
            if(val(name).isEmpty()) {
                name.setError("Required");return false;
            }
            int n;try {
                n=Integer.parseInt(val(target));if(n<1||n>100000)throw new Exception();
            }
            catch(Exception e) {
                target.setError("1 to 100000");return false;
            }
            JSONObject g=existing==null?obj("id",id(),"count",0):existing;put(g,"name",clip(val(name),200));put(g,"why",clip(val(why),500));put(g,"target",n);put(g,"unit",clip(val(unit),40));put(g,"due",DailyMath.validDate(date.getText().toString())?date.getText().toString():"");if(existing==null)store.get("goals").put(g);store.save();return true;
        });
    }
    private void guideReflection(JSONObject guide,JSONObject reading) {
        journalForm(null,guide.optString("name")+" practice",reading.optString("practice"));
    }
    private void journalForm(JSONObject existing) {
        journalForm(existing,"Reflection","");
    }
    private void journalForm(JSONObject existing,String defaultTitle,String prompt) {
        LinearLayout l=col();
        if(!prompt.isEmpty())add(l,small(prompt),0);
        EditText title=field(l,"Title",existing==null?defaultTitle:existing.optString("title"),1,InputType.TYPE_CLASS_TEXT);
        EditText entry=field(l,"Your thoughts",existing==null?"":existing.optString("text"),7,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        form("Private reflection",l,()-> {
            if(val(entry).isEmpty()) {
                entry.setError("Write a reflection");return false;
            }
            JSONObject j=existing==null?obj("id",id(),"date",today()):existing;
            String heading=val(title);
            put(j,"title",clip(heading.isEmpty()?defaultTitle:heading,200));
            put(j,"text",clip(val(entry),10000));
            if(existing==null)store.get("journal").put(j);
            store.save();
            return true;
        });
    }
    private void toolForm(JSONObject tool) {
        LinearLayout l=col();
        ArrayList<EditText> fields=new ArrayList<>();
        JSONArray f=array(tool,"fields");
        for(int i=0;i<f.length();i++) {
            JSONArray pair=f.optJSONArray(i);
            if(pair==null)continue;
            EditText e=field(l,pair.optString(0),"",3,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setHint(pair.optString(1));
            fields.add(e);
        }
        form(tool.optString("title"),l,()-> {
            StringBuilder b=new StringBuilder();boolean any=false;for(int i=0;i<fields.size();i++) {
                String value=val(fields.get(i));if(!value.isEmpty())any=true;b.append(f.optJSONArray(i).optString(0)).append(":\n").append(value).append("\n\n");
            }
            if(!any) {
                toast("Write at least one response");return false;
            }
            store.get("journal").put(obj("id",id(),"date",today(),"title",tool.optString("title"),"text",clip(b.toString(),10000)));store.save();return true;
        });
    }
    private void createSheet() {
        QuickActionsSheet.show(this,appearance,motionEnabled(),
            ()->habitForm(null),()->taskForm(null),()->goalForm(null),()->journalForm(null),
            ()->pick(IMPORT_EPUB,"application/epub+zip"));
    }
    private void confirm(String prompt,Runnable yes) {
        new AlertDialog.Builder(dialogContext()).setTitle(prompt).setNegativeButton("Cancel",null).setPositiveButton("Confirm",(a,b)->yes.run()).show();
    }
    private void toast(String t) {
        Toast.makeText(this,t,Toast.LENGTH_SHORT).show();
    }
    private void pick(int request,String type) {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type);
        if(request==IMPORT_EPUB||request==RESTORE)i.setType("*/*");
        try {
            startActivityForResult(i,request);
        }
        catch(Exception e) {
            toast("File picker unavailable");
        }
    }
    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
        }
        catch(Exception e) {
            toast("No browser available");
        }
    }
    private void requestNotifications() {
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[] {
            Manifest.permission.POST_NOTIFICATIONS
        },NOTIFY);
        else startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
    }
    private byte[] trackingBackup() throws IOException {
        byte[] bytes=store.data.toString().getBytes(StandardCharsets.UTF_8);
        if(bytes.length>Store.MAX_BACKUP_BYTES)throw new IOException("Backup exceeds the 5 MiB limit");
        return bytes;
    }
    private void exportBackup() {
        try {
            trackingBackup();
            Intent picker=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE,"arete-backup.json");
            startActivityForResult(picker,EXPORT);
        }
        catch(IOException e) {
            toast(e.getMessage());
        }
        catch(ActivityNotFoundException e) {
            toast("No file picker available");
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(request==EXPORT) {
            try(OutputStream out=getContentResolver().openOutputStream(uri)) {
                if(out==null)throw new IOException();
                out.write(trackingBackup());
                toast("Backup saved");
            }
            catch(Exception e) {
                toast("Export failed");
            }
            return;
        }
        if(request==RESTORE) {
            try(InputStream in=getContentResolver().openInputStream(uri)) {
                if(in==null)throw new IOException();
                JSONObject backup=new JSONObject(new String(EpubBook.read(in,Store.MAX_BACKUP_BYTES),StandardCharsets.UTF_8));
                confirm("Replace your tracking and journal data?",()-> {
                    try {
                        Set<String> guides=new HashSet<>();
                        for(JSONObject guide:items(array(corpus,"philosophers")))guides.add(guide.optString("id"));
                        store.restore(backup,guides);render(false);toast("Backup restored. Books remain separate.");
                    }
                    catch(Exception e) {
                        toast("Invalid Aretē backup");
                    }
                });
            }
            catch(Exception e) {
                toast("Cannot read backup");
            }
            return;
        }
        if(request==IMPORT_EPUB||request==IMPORT_STL) {
            toast(request==IMPORT_EPUB?"Reading EPUB…":"Reading 3D model…");
            io.execute(()-> {
                try(InputStream in=getContentResolver().openInputStream(uri)) {
                    if(in==null)throw new IOException("Cannot open file");if(request==IMPORT_EPUB) {
                        JSONObject book=EpubBook.parse(in);String id=id();File f=new File(getFilesDir(),"book-"+id+".json");try(FileOutputStream o=new FileOutputStream(f)) {
                            o.write(book.toString().getBytes(StandardCharsets.UTF_8));
                        }
                        runOnUiThread(()-> {
                            if(isDestroyed()) {
                                f.delete();return;
                            }
                            store.get("books").put(obj("id",id,"title",book.optString("title"),"author",book.optString("author"),"chapters",array(book,"chapters").length(),"chapter",0,"page",0));store.save();academyTab="Library";navigate("Academy");toast("Book imported");
                        });
                    }
                    else {
                        byte[] bytes=EpubBook.read(in,30*1024*1024);SculptureView.validate(bytes);File temp=new File(getFilesDir(),"sculpture.tmp");try(FileOutputStream o=new FileOutputStream(temp)) {
                            o.write(bytes);
                        }
                        File dest=new File(getFilesDir(),"sculpture.stl");if(!temp.renameTo(dest)) {
                            temp.delete();throw new IOException("Could not save model");
                        }
                        runOnUiThread(()-> {
                            if(!isDestroyed()) {
                                navigate("Studio");toast("Model imported");
                            }
                        });
                    }
                }
                catch(Exception e) {
                    runOnUiThread(()-> {
                        if(!isDestroyed())toast(e.getMessage()==null?"Import failed":clip(e.getMessage(),180));
                    });
                }
            });
        }
    }
}
