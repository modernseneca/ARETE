package org.arete.discipline;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Launcher help and the optional city shared by the Before sunset widgets. */
public final class WidgetWeatherActivity extends Activity {
    private final ExecutorService searcher = Executors.newSingleThreadExecutor();
    private int ink, muted, pane, edge, primary, onPrimary;
    private EditText city;
    private TextView current, message;
    private Button search, clear;
    private LinearLayout results;
    private final java.util.EnumMap<MistWidgets.Kind,LinearLayout> copies =
        new java.util.EnumMap<>(MistWidgets.Kind.class);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        int appearance = getSharedPreferences("arete_appearance", MODE_PRIVATE).getInt("mode", 0);
        boolean dark = appearance == 2 || appearance == 0 && DayTheme.current().dark;
        ink = dark ? 0xfff4f3ff : 0xff1b1d35;
        muted = dark ? 0xffbec1db : 0xff4c536e;
        pane = dark ? 0xff262b4b : 0xfffbfaff;
        edge = dark ? 0xff465076 : 0xffd0d4eb;
        primary = dark ? 0xffddd3ff : 0xff42347f;
        onPrimary = dark ? 0xff27203f : Color.WHITE;
        Window window = getWindow();
        WindowCompat.setDecorFitsSystemWindows(window, false);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightStatusBars(!dark);
        WindowCompat.getInsetsController(window, window.getDecorView()).setAppearanceLightNavigationBars(!dark);
        FrameLayout root = new FrameLayout(this);
        root.addView(new LifeArtwork.Background(this, dark), new FrameLayout.LayoutParams(-1, -1));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout body = column();
        body.setPadding(dp(20), dp(15), dp(20), dp(24));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, insets) -> {
            Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            int keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            view.setPadding(safe.left, safe.top, safe.right, Math.max(safe.bottom, keyboard));
            return insets;
        });

        Button back = action("Back", false, this::finish);
        body.addView(back, new LinearLayout.LayoutParams(-2, -2));
        TextView title = label("Home-screen widgets", 30, ink, true);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        add(body, title, 18);
        add(body, label("Touch and hold an empty spot on your Android home screen. Open Widgets, then choose Aretē.",
            15, muted, false), 7);

        LinearLayout setup = column();
        setup.setBackground(surface(pane));
        setup.setPadding(dp(16), dp(14), dp(16), dp(16));
        add(body, setup, 21);
        add(setup, label("Before sunset", 21, ink, true), 0);
        current = label("", 15, ink, true);
        add(setup, current, 9);
        add(setup, label("Search sends your city name to Open-Meteo. Your selected city sets the forecast and local daylight times. Tap the sky on the widget to switch views.", 14, muted, false), 8);

        city = new EditText(this);
        city.setTextColor(ink);
        city.setHintTextColor(muted);
        city.setHint("City name");
        city.setSingleLine(true);
        city.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        city.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        city.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        city.setTextSize(16);
        city.setPadding(dp(13), dp(9), dp(13), dp(9));
        city.setBackground(surface(dark ? 0xff1a203b : 0xfff1f1ff));
        city.setMinimumHeight(dp(50));
        city.setOnEditorActionListener((field, command, event) -> {
            if (command != EditorInfo.IME_ACTION_SEARCH) return false;
            findCity();
            return true;
        });
        add(setup, city, 13);
        if (state != null) city.setText(state.getString("query", ""));

        search = action("Find city", true, this::findCity);
        add(setup, search, 8);
        message = label("", 14, muted, false);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        message.setVisibility(View.GONE);
        add(setup, message, 8);
        results = column();
        add(setup, results, 2);
        clear = action("Remove city", false, () -> {
            LauncherOutdoors.select(this, null);
            updateCity();
            feedback("City removed.");
        });
        add(setup, clear, 10);
        add(body, label("Weather data by Open-Meteo", 12, muted, false), 12);
        add(body,label("Add to your home screen",21,ink,true),24);
        add(body,label("Anyone who sees your home screen may see your plans. Sleep and steps start hidden. Hold a placed widget and choose Settings, or customize its saved copy below.",14,muted,false),8);
        android.appwidget.AppWidgetManager manager=android.appwidget.AppWidgetManager.getInstance(this);
        for(MistWidgets.Kind kind:MistWidgets.Kind.values()) {
            LinearLayout card=column();
            card.setBackground(surface(pane));
            card.setPadding(dp(15),dp(12),dp(15),dp(12));
            add(body,card,12);
            String name=getString(kind.name);
            if(manager!=null&&manager.isRequestPinAppWidgetSupported()) {
                add(card,action("＋   "+name,false,()->{
                    boolean sent;
                    try {sent=manager.requestPinAppWidget(new android.content.ComponentName(this,kind.type),null,null);}
                    catch(IllegalStateException|SecurityException unavailable){sent=false;}
                    if(!sent)android.widget.Toast.makeText(this,"Open Widgets on your home screen and choose Aretē.",android.widget.Toast.LENGTH_LONG).show();
                }),0);
            } else add(card,label(name,17,ink,true),0);
            add(card,label(getString(kind.description),14,muted,false),6);
            LinearLayout rows=column();
            add(card,rows,0);
            copies.put(kind,rows);
        }
        body.setFocusableInTouchMode(true);
        body.requestFocus();
        updateCity();
        setContentView(root);
        ViewCompat.requestApplyInsets(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        // A launcher can add or remove a copy while its settings page is in the background.
        android.appwidget.AppWidgetManager manager=android.appwidget.AppWidgetManager.getInstance(this);
        if(manager==null)return;
        for(MistWidgets.Kind kind:copies.keySet()) {
                LinearLayout card=copies.get(kind);
                card.removeAllViews();
                String name=getString(kind.name);
                int[] ids=manager.getAppWidgetIds(new android.content.ComponentName(this,kind.type));
                for(int i=0;i<ids.length;i++){
                    int id=ids[i];
                    Button edit=action(ids.length==1?"Widget settings":"Customize copy "+(i+1),false,
                        ()->startActivity(new android.content.Intent(this,WidgetSettingsActivity.class)
                            .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID,id)));
                    edit.setContentDescription("Customize "+name+(ids.length>1?" "+(i+1):""));
                    add(card,edit,9);
                }
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("query", city.getText().toString());
        super.onSaveInstanceState(state);
    }

    @Override protected void onDestroy() {
        searcher.shutdownNow();
        super.onDestroy();
    }

    private void findCity() {
        if (!search.isEnabled()) return;
        String query = city.getText().toString().trim();
        if (query.length() < 2) {
            feedback("Enter at least two letters of a city name.");
            return;
        }
        InputMethodManager keyboard = getSystemService(InputMethodManager.class);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(city.getWindowToken(), 0);
        city.clearFocus();
        results.removeAllViews();
        search.setEnabled(false);
        feedback("Finding cities…");
        searcher.execute(() -> {
            List<LauncherOutdoors.City> matches;
            try { matches = LauncherOutdoors.search(query); }
            catch (IOException | RuntimeException unavailable) { matches = null; }
            List<LauncherOutdoors.City> found = matches;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                search.setEnabled(true);
                if (found == null) feedback("City search is unavailable. Try again when you’re online.");
                else if (found.isEmpty()) feedback("No cities found. Try adding a country name.");
                else {
                    feedback("Choose a city");
                    for (LauncherOutdoors.City item : found) {
                        add(results, action(item.description, false, () -> choose(item)), 6);
                    }
                }
            });
        });
    }

    private void choose(LauncherOutdoors.City selected) {
        LauncherOutdoors.select(this, selected);
        results.removeAllViews();
        city.setText("");
        updateCity();
        feedback("City saved.");
    }

    private void updateCity() {
        LauncherOutdoors.City saved = LauncherOutdoors.selected(this);
        current.setText(saved == null ? "Choose a city to get started." : saved.description);
        clear.setVisibility(saved == null ? View.GONE : View.VISIBLE);
    }

    private void feedback(String status) {
        message.setText(status);
        message.setVisibility(View.VISIBLE);
    }

    private Button action(String text, boolean filled, Runnable handler) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextColor(filled ? onPrimary : ink);
        button.setTextSize(15);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(7), dp(12), dp(7));
        button.setStateListAnimator(null);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x343c387d), surface(filled ? primary : pane), surface(Color.WHITE)));
        button.setOnClickListener(view -> handler.run());
        return button;
    }

    private GradientDrawable surface(int color) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(dp(17));
        result.setStroke(dp(1), edge);
        return result;
    }

    private TextView label(String words, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(words);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private LinearLayout column() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private void add(LinearLayout layout, View view, int margin) {
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(margin);
        layout.addView(view, size);
    }

    private int dp(int value) { return Visuals.dp(this, value); }
}
