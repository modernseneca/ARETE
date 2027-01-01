package org.arete.discipline;

import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A quiet reading shortcut. Voice controls belong inside the brief. */
final class AuraBriefButton extends LinearLayout {
    AuraBriefButton(CalendarActivity a,String detail,Runnable open) {
        super(a);
        setTag("today-daily-brief");
        setGravity(Gravity.CENTER_VERTICAL);
        setMinimumHeight(a.d(74));
        a.pad(this,14,12,14,12);
        setBackground(a.touch(a.d(23),a.dark()?0xff252432:0xfff0eff9,Color.TRANSPARENT));
        addView(new AuraHorizon(a),new LayoutParams(a.d(44),a.d(44)));
        LinearLayout words=a.column();
        a.pad(words,12,0,6,0);
        TextView title=a.text("Daily brief",17,a.ink(),Typeface.create("sans-serif-medium",Typeface.NORMAL));
        title.setLetterSpacing(-.025f);
        a.add(words,title,0);
        a.add(words,a.text(detail,13,a.dark()?0xffc3c0d5:0xff605e72,Typeface.DEFAULT),4);
        addView(words,new LayoutParams(0,-2,1));
        ImageView arrow=new ImageView(a);
        arrow.setImageDrawable(new Visuals.Icon(a,"next",a.muted(),17));
        addView(arrow,new LayoutParams(a.d(19),a.d(19)));
        setContentDescription("Read daily brief. "+detail);
        a.click(this,open);
    }
}