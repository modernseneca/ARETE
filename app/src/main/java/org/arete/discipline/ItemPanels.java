package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.function.Consumer;
import org.json.JSONObject;

/** Shared visual hierarchy for the centered task, event and habit panels. */
final class ItemPanels {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final Typeface BOLD=Typeface.create("sans-serif",Typeface.BOLD);
    private static LinearLayout.LayoutParams weight(){return new LinearLayout.LayoutParams(0,-2,1);}
    private static LinearLayout.LayoutParams square(CalendarActivity a,int size){return new LinearLayout.LayoutParams(a.d(size),a.d(size));}

    private static final class Sky extends LinearLayout {
        final CalendarActivity owner;
        final Paint arcs=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path contour=new Path();
        ItemStyle style;
        Sky(CalendarActivity a,ItemStyle style) {
            super(a);
            owner=a;
            setOrientation(VERTICAL);
            setWillNotDraw(false);
            setClipToOutline(true);
            arcs.setStyle(Paint.Style.STROKE);
            arcs.setStrokeWidth(Math.max(1f,a.d(1)*.65f));
            tint(style);
        }
        void tint(ItemStyle next) {
            style=next;
            int pale=next.background(owner.dark());
            GradientDrawable wash=new GradientDrawable(GradientDrawable.Orientation.BL_TR,
                new int[]{owner.dark()?0xff222432:0xfff7f8fd,pale,owner.dark()?0xff253547:0xffe4f2ff});
            wash.setCornerRadius(owner.d(21));
            setBackground(wash);
            arcs.setColor(next.color(owner.dark()));
            arcs.setAlpha(owner.dark()?35:30);
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            float w=getWidth(),h=getHeight();
            for(int i=0;i<8;i++) {
                float offset=owner.d(i*6);
                contour.rewind();
                contour.moveTo(w*.44f+offset,-2);
                contour.cubicTo(w*.59f+offset,h*.66f,w*.70f+offset,-h*.14f,w+4,h*.62f-offset);
                c.drawPath(contour,arcs);
            }
        }
    }

    static void heading(CalendarActivity a,LinearLayout body,ItemStyle style,String kind,String title,String schedule,
                        Runnable close,Runnable edit,boolean important,Consumer<Boolean> mark) {
        Sky sky=new Sky(a,style);
        a.pad(sky,14,10,11,17);
        LinearLayout top=a.row();
        top.addView(ItemStyle.tile(a,style,41));
        TextView type=a.text(label(kind,important),13,style.color(a.dark()),MEDIUM);
        a.pad(type,9,0,2,0);
        top.addView(type,weight());
        if(mark!=null)top.addView(ItemStyle.bookmark(a,important,state->{
            type.setText(label(kind,state));
            mark.accept(state);
        }),square(a,44));
        top.addView(clearIcon(a,"pen","Edit",edit),square(a,44));
        top.addView(clearIcon(a,"close","Close details",close),square(a,44));
        a.add(sky,top,0);
        TextView name=a.text(title,title.length()>36?23:28,a.ink(),BOLD);
        name.setLetterSpacing(-.034f);
        if(android.os.Build.VERSION.SDK_INT>=28)name.setAccessibilityHeading(true);
        a.add(sky,name,15);
        if(!schedule.isEmpty()) {
            LinearLayout stamp=a.row();
            stamp.addView(glyph(a,"calendar",style.color(a.dark()),17),square(a,19));
            TextView day=a.text(schedule,14,a.ink(),MEDIUM);
            a.pad(day,7,0,0,0);
            stamp.addView(day,weight());
            a.add(sky,stamp,8);
        }
        a.add(body,sky,0);
    }

    private static String label(String kind,boolean important) {return important?kind+" · Important":kind;}

    private static ImageView clearIcon(CalendarActivity a,String icon,String description,Runnable action) {
        ImageView view=a.iconControl(icon,description,action);
        view.setBackground(a.touch(a.d(23),Color.TRANSPARENT,Color.TRANSPARENT));
        return view;
    }

    private static ImageView glyph(CalendarActivity a,String icon,int color,int size) {
        ImageView view=new ImageView(a);
        view.setImageDrawable(new Visuals.Icon(a,icon,color,size));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setScaleType(ImageView.ScaleType.CENTER);
        return view;
    }

    static final class Editor {
        ItemStyle style;
        boolean custom,important;
        final CalendarActivity a;
        final Sky sky;
        final ImageView tile;
        final TextView caption;
        Editor(CalendarActivity owner,LinearLayout panel,String label,ItemStyle initial,boolean chosen,
               boolean priority,boolean canMark,Runnable close) {
            a=owner;
            style=initial;
            custom=chosen;
            important=priority;
            sky=new Sky(a,style);
            a.pad(sky,12,12,8,12);
            LinearLayout row=a.row();
            tile=ItemStyle.tile(a,style,50);
            LinearLayout appearance=a.row();
            appearance.addView(tile);
            LinearLayout words=a.column();
            a.pad(words,10,0,2,0);
            TextView title=a.text(label,21,a.ink(),BOLD);
            title.setLetterSpacing(-.028f);
            a.add(words,title,0);
            caption=a.text("Icon, emoji & color",13,style.color(a.dark()),MEDIUM);
            a.add(words,caption,4);
            appearance.addView(words,weight());
            appearance.setContentDescription("Change icon and color");
            a.click(appearance,()->ItemStyle.pick(a,style,value->{
                custom=true;
                update(value);
            }));
            row.addView(appearance,weight());
            if(canMark)row.addView(ItemStyle.bookmark(a,priority,on->important=on),square(a,44));
            row.addView(clearIcon(a,"close","Cancel",close),square(a,44));
            a.add(sky,row,0);
            a.add(panel,sky,0);
        }
        void update(ItemStyle value) {
            style=value;
            ItemStyle.bind(tile,value,50);
            sky.tint(value);
            caption.setTextColor(value.color(a.dark()));
        }
    }

    static void week(CalendarActivity a,LinearLayout panel,JSONObject habit,Store store,LocalDate selected,ItemStyle style) {
        String id=habit.optString("id");
        LocalDate today=LocalDate.now();
        LocalDate last=selected.isAfter(today)?today:selected;
        LocalDate first=last.minusDays(6);
        LinearLayout days=a.row();
        int total=0;
        for(int i=0;i<7;i++) {
            LocalDate day=first.plusDays(i);
            boolean done=store.done(id,day.toString());
            if(done)total++;
            LinearLayout column=a.column();
            column.setGravity(Gravity.CENTER_HORIZONTAL);
            String dayName=day.getDayOfWeek().getDisplayName(TextStyle.NARROW,Locale.getDefault());
            TextView label=a.text(dayName,12,a.muted(),MEDIUM);
            label.setGravity(Gravity.CENTER);
            a.add(column,label,0);
            int accent=style.color(a.dark());
            int diameter=a.getResources().getConfiguration().screenWidthDp<355?26:31;
            View cell;
            if(done)cell=glyph(a,"check",a.dark()?0xff161721:Color.WHITE,16);
            else {
                TextView number=a.text(Integer.toString(day.getDayOfMonth()),12,day.equals(selected)?accent:a.ink(),MEDIUM);
                number.setGravity(Gravity.CENTER);
                cell=number;
            }
            cell.setBackground(a.fill(a.d(20),done?accent:a.soft(),day.equals(selected)?accent:Color.TRANSPARENT));
            LinearLayout.LayoutParams bounds=square(a,diameter);
            bounds.topMargin=a.d(6);
            column.addView(cell,bounds);
            column.setContentDescription(day.toString()+(done?", checked in":", no check-in"));
            column.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            days.addView(column,weight());
        }
        LinearLayout headline=a.row();
        headline.addView(a.text("Last 7 days",15,a.ink(),MEDIUM),weight());
        headline.addView(a.text(total+(total==1?" check-in":" check-ins"),14,style.color(a.dark()),MEDIUM));
        a.add(panel,headline,18);
        a.add(panel,days,12);
    }

    static void action(CalendarActivity a,LinearLayout panel,ItemStyle style,String symbol,String label,String detail,Runnable action) {
        LinearLayout row=a.row();
        row.setMinimumHeight(a.d(56));
        row.setBackground(a.touch(a.d(16),Color.TRANSPARENT,Color.TRANSPARENT));
        a.pad(row,2,6,4,6);
        ImageView glyph=glyph(a,symbol,style.color(a.dark()),18);
        glyph.setBackground(a.fill(a.d(12),style.background(a.dark()),Color.TRANSPARENT));
        row.addView(glyph,square(a,34));
        LinearLayout words=a.column();
        a.pad(words,12,0,5,0);
        a.add(words,a.text(label,15,a.ink(),MEDIUM),0);
        if(detail!=null&&!detail.isEmpty())a.add(words,a.text(detail,13,a.muted(),Typeface.DEFAULT),3);
        row.addView(words,weight());
        row.addView(glyph(a,"next",a.muted(),17),square(a,22));
        a.click(row,action);
        a.add(panel,row,3);
    }

    static boolean fits(android.widget.EditText input,int limit,String field) {
        String text=input.getText().toString().trim();
        if(text.length()<=limit)return true;
        input.setError(field+" can have up to "+limit+" characters. Shorten it to save.");
        input.requestFocus();
        return false;
    }
}
