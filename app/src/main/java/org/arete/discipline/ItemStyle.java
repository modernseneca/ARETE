package org.arete.discipline;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.function.Consumer;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static org.arete.discipline.Visuals.dp;

/** Validated icon and tint identifiers. The picker only changes the editor's pending selection. */
final class ItemStyle {
    private static final String[] ICONS = {
        "todo","calendar","repeat","target","check",
        "briefcase","people","phone","cart","chart",
        "walk","workout","health","drop","moon",
        "book","pen","coffee","music","sparkle"
    };
    private static final String[] EMOJI = {
        "🏃","🏋️","🧘","💧","🌙",
        "☕","📚","🎧","🎯","💻",
        "🌱","❤️","💡","📞","🛒"
    };
    private static final String[] EMOJI_LABELS = {
        "Running","Training","Meditating","Water","Moon",
        "Coffee","Books","Headphones","Target","Laptop",
        "Seedling","Heart","Idea","Phone","Cart"
    };
    private static final String[] LABELS = {
        "Task","Calendar","Routine","Goal","Check",
        "Work","People","Phone","Shopping","Progress",
        "Walk","Workout","Health","Water","Sleep",
        "Reading","Writing","Coffee","Music","Sparkle"
    };
    // Keep the original habit symbols selectable through older backups and editors.
    private static final String[] LEGACY = {
        "activity","academy","journal","home","practice","timer","star","mind","shoe","bell","person"
    };
    private static final String[] TINTS = {"iris","blue","jade","olive","amber","rose"};
    private static final String[] NAMES = {"Iris","Blue","Jade","Olive","Amber","Rose"};
    private static final int[] LIGHT = {0xff5c49b8,0xff2d619d,0xff146b65,0xff516721,0xff99501e,0xffa03d66};
    private static final int[] DARK = {0xffc4b8ff,0xff9dcaff,0xff8bdfca,0xffcada8c,0xffffc68d,0xffffafd2};
    private static final int[] PALE = {0xffebe7fd,0xffe1efff,0xffdaf3ea,0xffebf1d6,0xffffebd9,0xffffe5ef};
    private static final int[] DEEP = {0xff383056,0xff243959,0xff203f3e,0xff383f26,0xff4c3224,0xff4d293f};

    final String icon, tint;
    private final int tone;

    private ItemStyle(String icon, int tone) {
        this.icon = icon;
        this.tone = tone;
        tint = TINTS[tone];
    }

    static ItemStyle task() { return new ItemStyle("todo", 0); }
    static ItemStyle event() { return new ItemStyle("calendar", 1); }
    static ItemStyle habit(JSONObject row) { return read(row, new ItemStyle("repeat", 2)); }
    static ItemStyle of(CalendarStore.Entry entry) {
        if (entry == null) return task();
        return entry.style != null ? entry.style : entry.event ? event() : task();
    }

    private static int index(String[] values, String key) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(key)) return i;
        return -1;
    }

    private static boolean known(String key) {
        return index(ICONS,key) >= 0 || index(LEGACY,key) >= 0 || ItemEmoji.valid(key);
    }

    private static ItemStyle read(JSONObject row, ItemStyle fallback) {
        if (row == null) return fallback;
        String icon = row.optString("icon");
        int tone = index(TINTS, row.optString("itemTint"));
        return new ItemStyle(known(icon) ? icon : fallback.icon, tone >= 0 ? tone : fallback.tone);
    }

    static ItemStyle saved(JSONObject row, boolean event) {
        if (!row.has("icon") && !row.has("itemTint")) return null;
        return read(row, event ? event() : task());
    }

    void write(JSONObject row) {
        Store.put(row,"icon",icon);
        Store.put(row,"itemTint",tint);
    }

    static void restore(JSONObject from, JSONObject to) {
        String icon = from.optString("icon"), tint = from.optString("itemTint");
        if (known(icon)) Store.put(to,"icon",icon);
        if (index(TINTS,tint) >= 0) Store.put(to,"itemTint",tint);
    }

    @Override public boolean equals(Object other) {
        return other instanceof ItemStyle style && style.tone == tone && style.icon.equals(icon);
    }
    @Override public int hashCode() { return 31 * icon.hashCode() + tone; }

    int color(boolean dark) { return dark ? DARK[tone] : LIGHT[tone]; }
    int background(boolean dark) { return dark ? DEEP[tone] : PALE[tone]; }

    private String name() {
        if (ItemEmoji.valid(icon)) return icon;
        int position = index(ICONS, icon);
        return position >= 0 ? LABELS[position] : Character.toUpperCase(icon.charAt(0)) + icon.substring(1);
    }

    private static boolean dark(Context c) {
        if (c instanceof CalendarActivity activity) return activity.dark();
        int mode = c.getSharedPreferences("arete_appearance",0).getInt("mode",0);
        return mode == 2 || mode == 0 && DayTheme.current().dark;
    }

    static ImageView tile(Context c, ItemStyle style, int sizeDp) {
        ImageView view = new ImageView(c);
        int side = dp(c, sizeDp);
        view.setLayoutParams(new LinearLayout.LayoutParams(side,side));
        bind(view,style,sizeDp);
        return view;
    }

    static android.graphics.drawable.Drawable drawable(Context c, String icon, int color, int sizeDp) {
        return ItemEmoji.valid(icon) ? ItemEmoji.drawable(c,icon,sizeDp) : new Visuals.Icon(c,icon,color,sizeDp);
    }

    static void bind(ImageView view, ItemStyle style, int sizeDp) {
        Context c = view.getContext();
        boolean dark = dark(c);
        int radius = Math.max(3,Math.round(sizeDp * .32f));
        int fill = style.background(dark);
        GradientDrawable tile = MistDialog.rounded(c,fill,radius);
        tile.setStroke(dp(c,.7f), (style.color(dark) & 0xffffff) | 0x16000000);
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(MistDialog.of(dark).ripple),tile,null));
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImageDrawable(drawable(c,style.icon,style.color(dark),Math.round(sizeDp*.55f)));
        view.setContentDescription(style.name() + " icon, " + NAMES[style.tone]);
    }

    static ImageView bookmark(Context c, boolean selected, Consumer<Boolean> changed) {
        return bookmark(c,selected,dark(c),changed);
    }

    static ImageView bookmark(Context c, boolean selected, boolean dark, Consumer<Boolean> changed) {
        MistDialog colors = MistDialog.of(dark);
        ImageView action = new ImageView(c) {
            @Override public void setSelected(boolean value) {
                super.setSelected(value);
                setContentDescription(value ? "Remove from Important" : "Mark as important");
                setImageDrawable(new Visuals.Icon(c,value ? "bookmark-on" : "bookmark",
                        value ? colors.accent : colors.muted,23));
                setBackground(new RippleDrawable(ColorStateList.valueOf(colors.ripple),
                        MistDialog.rounded(c,value ? colors.soft : colors.surface,24),null));
            }
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName("android.widget.ToggleButton");
                info.setCheckable(true);
                info.setChecked(isSelected());
            }
        };
        action.setLayoutParams(new LinearLayout.LayoutParams(dp(c,48),dp(c,48)));
        action.setScaleType(ImageView.ScaleType.CENTER);
        action.setFocusable(true);
        action.setSelected(selected);
        action.setOnClickListener(v -> {
            v.setSelected(!v.isSelected());
            changed.accept(v.isSelected());
        });
        return action;
    }

    static void pick(Activity host, ItemStyle current, Consumer<ItemStyle> changed) {
        if (!host.isFinishing() && !host.isDestroyed()) new Picker(host,current,changed).show();
    }

    private static final class Picker {
        private final Activity host;
        private final MistDialog palette;
        private final boolean dark, motion;
        private final Dialog dialog;
        private final LinearLayout body;
        private final ImageView preview;
        private final TextView caption;
        private final ImageView[] tones = new ImageView[TINTS.length], symbols = new ImageView[ICONS.length];
        private final ImageView[] emoji = new ImageView[EMOJI.length];
        private final LinearLayout iconPage, emojiPage;
        private final TextView iconTab, emojiTab;
        private final android.widget.EditText input;
        private boolean clearing;
        private ItemStyle choice;

        Picker(Activity host, ItemStyle initial, Consumer<ItemStyle> changed) {
            this.host = host;
            choice = initial;
            dark = dark(host);
            palette = MistDialog.of(dark);
            motion = ValueAnimator.areAnimatorsEnabled() && (host instanceof CalendarActivity activity
                    ? activity.motion() : !new Store(host).data.optBoolean("reducedMotion"));
            dialog = new Dialog(host);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            body = new LinearLayout(host);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setBackground(MistDialog.rounded(host,palette.surface,26));
            int width = Math.min(408,host.getResources().getConfiguration().screenWidthDp-32);
            int side = width < 308 ? 12 : 18;
            body.setPadding(dp(host,side),dp(host,20),dp(host,side),dp(host,18));

            LinearLayout header = row();
            preview = tile(host,choice,60);
            preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            header.addView(preview);
            LinearLayout heading = new LinearLayout(host);
            heading.setOrientation(LinearLayout.VERTICAL);
            heading.setPaddingRelative(dp(host,14),0,0,0);
            heading.addView(label("Icon and color",22,palette.ink));
            caption = label("",14,palette.muted);
            caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            heading.addView(caption);
            header.addView(heading,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));

            int columns = Math.max(1,(width-side*2)/48);
            TextView colors = label("Color",14,palette.muted);
            colors.setPadding(0,dp(host,16),0,dp(host,4));
            body.addView(colors);
            group(body,tones,columns>=6 ? 6 : Math.min(columns,3));
            LinearLayout tabs = row();
            tabs.setBackground(MistDialog.rounded(host,palette.soft,18));
            int inset=dp(host,4);
            tabs.setPadding(inset,inset,inset,inset);
            ((LinearLayout.LayoutParams) tabs.getLayoutParams()).setMargins(0,dp(host,10),0,dp(host,9));
            iconTab=tab(tabs,"Icons",false);
            emojiTab=tab(tabs,"Emoji",true);
            iconPage=page();
            group(iconPage,symbols,Math.min(5,columns));
            emojiPage=page();
            group(emojiPage,emoji,Math.min(5,columns));
            input=new android.widget.EditText(host);
            input.setSingleLine(true);
            input.setGravity(Gravity.CENTER);
            input.setTextSize(16);
            input.setTextColor(palette.ink);
            input.setHintTextColor(palette.muted);
            input.setHint("Type or paste one emoji");
            input.setContentDescription("Custom emoji");
            input.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            input.setMinHeight(dp(host,50));
            input.setPadding(dp(host,10),dp(host,6),dp(host,10),dp(host,6));
            input.setBackground(MistDialog.rounded(host,palette.soft,15));
            input.setSaveEnabled(false);
            emojiPage.addView(input,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
            if (ItemEmoji.valid(choice.icon) && index(EMOJI,choice.icon)<0) {
                input.setText(choice.icon);
                input.setSelectAllOnFocus(true);
            }
            input.addTextChangedListener(new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
                public void onTextChanged(CharSequence s,int start,int before,int count) {}
                public void afterTextChanged(android.text.Editable e) {
                    if(clearing)return;
                    input.setError(null);
                    String value=e.toString().trim();
                    if(ItemEmoji.valid(value)) {
                        choice=new ItemStyle(value,choice.tone);
                        render(true);
                    }
                }
            });
            showPage(ItemEmoji.valid(choice.icon));
            LinearLayout actions = row();
            actions.setPadding(0,dp(host,17),0,0);
            actions.addView(button("Cancel",false,dialog::dismiss),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
            right.setMarginStart(dp(host,10));
            actions.addView(button("Done",true,() -> {
                if(emojiPage.getVisibility()==View.VISIBLE) {
                    String value=input.getText().toString().trim();
                    if(!value.isEmpty()&&!ItemEmoji.valid(value)) {
                        input.requestFocus();
                        input.setError("Choose one emoji, such as 🌱");
                        return;
                    }
                }
                dialog.dismiss();
                changed.accept(choice);
            }),right);
        }

        private LinearLayout page() {
            LinearLayout page=new LinearLayout(host);
            page.setOrientation(LinearLayout.VERTICAL);
            body.addView(page,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
            return page;
        }

        private TextView tab(LinearLayout tabs,String title,boolean isEmoji) {
            TextView value=label(title,15,palette.ink);
            value.setGravity(Gravity.CENTER);
            value.setFocusable(true);
            value.setOnClickListener(v->showPage(isEmoji));
            tabs.addView(value,new LinearLayout.LayoutParams(0,dp(host,46),1));
            return value;
        }

        private void showPage(boolean isEmoji) {
            if(!isEmoji)hideKeyboard();
            iconPage.setVisibility(isEmoji ? View.GONE : View.VISIBLE);
            emojiPage.setVisibility(isEmoji ? View.VISIBLE : View.GONE);
            for(TextView tab:new TextView[]{iconTab,emojiTab}) {
                boolean active=(tab==emojiTab)==isEmoji;
                tab.setSelected(active);
                tab.setTextColor(active?palette.accent:palette.muted);
                tab.setBackground(active?MistDialog.rounded(host,palette.surface,15):null);
            }
        }

        private void hideKeyboard() {
            if(input.hasFocus()) {
                android.view.inputmethod.InputMethodManager manager=host.getSystemService(android.view.inputmethod.InputMethodManager.class);
                if(manager!=null)manager.hideSoftInputFromWindow(input.getWindowToken(),0);
                input.clearFocus();
            }
        }

        private LinearLayout row() {return row(body);}
        private LinearLayout row(LinearLayout parent) {
            LinearLayout row = new LinearLayout(host);
            row.setGravity(Gravity.CENTER_VERTICAL);
            parent.addView(row,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
            return row;
        }

        private TextView label(String text,int size,int color) {
            TextView label = new TextView(host);
            label.setText(text);
            label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            label.setTextSize(size);
            label.setTextColor(color);
            label.setLetterSpacing(-.018f);
            return label;
        }

        private TextView button(String name, boolean primary, Runnable action) {
            TextView button = label(name,16,palette.ink);
            palette.style(button,primary);
            button.setMinHeight(dp(host,49));
            button.setGravity(Gravity.CENTER);
            button.setFocusable(true);
            button.setOnClickListener(v -> action.run());
            return button;
        }

        private void group(LinearLayout page, ImageView[] cells, int columns) {
            boolean tint = cells == tones, isEmoji = cells == emoji;
            int side = dp(host,tint ? 33 : 42);
            for (int first=0; first<cells.length; first+=columns) {
                LinearLayout row = row(page);
                for (int j=0; j<columns; j++) {
                    int i = first+j;
                    FrameLayout hit = new FrameLayout(host);
                    row.addView(hit,new LinearLayout.LayoutParams(0,dp(host,tint ? 48 : 52),1));
                    if (i >= cells.length) continue;
                    ImageView mark = cells[i] = new ImageView(host);
                    mark.setScaleType(ImageView.ScaleType.CENTER);
                    mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    hit.addView(mark,new FrameLayout.LayoutParams(side,side,Gravity.CENTER));
                    hit.setContentDescription(tint ? NAMES[i] + " color" : isEmoji ? EMOJI_LABELS[i] + " emoji" : LABELS[i] + " icon");
                    hit.setFocusable(true);
                    hit.setOnClickListener(v -> {
                        if(!tint) {
                            hideKeyboard();
                            clearing=true;
                            input.setText("");
                            input.setError(null);
                            clearing=false;
                        }
                        choice = tint ? new ItemStyle(choice.icon,i) : new ItemStyle(isEmoji ? EMOJI[i] : ICONS[i],choice.tone);
                        render(true);
                    });
                }
            }
        }

        void show() {
            render(false);
            MistDialog.show(dialog,body,408,motion);
        }

        private void render(boolean tapped) {
            bind(preview,choice,60);
            caption.setText(host.getString(R.string.item_style_preview,choice.name(),NAMES[choice.tone]));
            if (motion && tapped) {
                preview.animate().cancel();
                preview.setScaleX(.90f);
                preview.setScaleY(.90f);
                preview.animate().scaleX(1f).scaleY(1f).setDuration(165)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }
            for (int i=0; i<tones.length; i++) {
                ImageView dot = tones[i];
                boolean selected = i == choice.tone;
                ((View)dot.getParent()).setSelected(selected);
                dot.setBackground(MistDialog.rounded(host,dark ? DARK[i] : LIGHT[i],24));
                dot.setImageDrawable(selected ? new Visuals.Icon(host,"check",palette.surface,20) : null);
            }
            for(int i=0;i<emoji.length;i++) {
                ImageView mark=emoji[i];
                boolean selected=choice.icon.equals(EMOJI[i]);
                ((View)mark.getParent()).setSelected(selected);
                GradientDrawable tile=MistDialog.rounded(host,selected?choice.background(dark):palette.soft,14);
                if(selected)tile.setStroke(dp(host,1.6f),choice.color(dark));
                mark.setBackground(tile);
                if(mark.getDrawable()==null)mark.setImageDrawable(ItemEmoji.drawable(host,EMOJI[i],26));
            }
            for (int i=0; i<symbols.length; i++) {
                ImageView mark = symbols[i];
                boolean selected = choice.icon.equals(ICONS[i]);
                ((View)mark.getParent()).setSelected(selected);
                GradientDrawable tile = MistDialog.rounded(host, selected ? choice.background(dark) : palette.soft,14);
                if (selected) tile.setStroke(dp(host,1.6f),choice.color(dark));
                mark.setBackground(tile);
                mark.setImageDrawable(new Visuals.Icon(host,ICONS[i],selected ? choice.color(dark) : palette.ink,23));
            }
        }
    }
}
