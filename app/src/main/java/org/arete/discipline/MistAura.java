package org.arete.discipline;

import android.content.Context;
import android.graphics.*;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Random;
import org.json.JSONObject;

/** The two voice entrances, the review landscape and a compact, three-position summary. */
final class MistAura {
    private MistAura() {}

    static RemoteViews render(Context c,int id,MistWidgets.Kind kind,ZonedDateTime now,
                              boolean dark,int w,int h,boolean preview) {
        if(kind==MistWidgets.Kind.REVIEW)return review(c,id,now,dark,w,h,preview);
        boolean aura=kind==MistWidgets.Kind.AURA;
        RemoteViews v=new RemoteViews(c.getPackageName(),aura?R.layout.mist_aura:R.layout.mist_glance);
        v.setInt(R.id.mist_bar,"setBackgroundResource",dark?R.drawable.mist_frame_pill_night:R.drawable.mist_frame_pill_day);
        v.setTextColor(R.id.mist_headline,MistWidgets.ink(dark));
        v.setTextColor(R.id.mist_subhead,MistWidgets.muted(dark));
        float scale=c.getResources().getConfiguration().fontScale;
        boolean tight=w<278*scale||h<56*scale;
        v.setTextViewTextSize(R.id.mist_headline,TypedValue.COMPLEX_UNIT_SP,tight?15:18);
        v.setViewVisibility(R.id.mist_subhead,h<46*scale?View.GONE:View.VISIBLE);
        if(aura) {
            v.setImageViewBitmap(R.id.mist_orb,icon(0,dark));
            v.setImageViewBitmap(R.id.mist_mic,icon(1,dark));
            v.setContentDescription(R.id.mist_mic,"Dictate a task");
            v.setOnClickPendingIntent(R.id.mist_mic,MistWidgets.open(c,id,"dictate",""));
            headline(c,id,v,"Call Aura","Plan out loud","callAura","");
        } else {
            String metric=summary(c,id,v,now,preview);
            v.setInt(R.id.mist_cycle,"setBackgroundResource",dark?R.drawable.mist_frame_step_night:R.drawable.mist_frame_step_day);
            v.setTextColor(R.id.mist_cycle,dark?0xfff5eeff:0xff42346a);
            v.setTextViewTextSize(R.id.mist_cycle,TypedValue.COMPLEX_UNIT_SP,tight?12:15);
            v.setTextViewText(R.id.mist_cycle,metric+"  ›");
            v.setContentDescription(R.id.mist_cycle,metric+". Next summary");
            v.setOnClickPendingIntent(R.id.mist_cycle,MistWidgets.action(c,id,"cycle",""));
        }
        return v;
    }

    private static void headline(Context c,int id,RemoteViews v,String title,String detail,String action,String value) {
        v.setTextViewText(R.id.mist_headline,title);
        v.setTextViewText(R.id.mist_subhead,detail);
        v.setContentDescription(R.id.mist_primary,title+". "+detail);
        v.setOnClickPendingIntent(R.id.mist_primary,MistWidgets.open(c,id,action,value));
    }

    private static String summary(Context c,int id,RemoteViews v,ZonedDateTime now,boolean preview) {
        if(preview) {
            headline(c,id,v,"Call the studio","Up next  ·  15:30","today","");
            return "2 left";
        }
        int page=MistWidgets.prefs(c,id).getInt("cycle",0);
        if(page==2) {
            Store tracker=new Store(c);
            int done=0,total=0;
            String next="";
            for(JSONObject habit:tracker.active(now.toLocalDate())) {
                total++;
                if(tracker.done(habit.optString("id"),now.toLocalDate().toString()))done++;
                else if(next.isEmpty())next=habit.optString("name");
            }
            headline(c,id,v,total==0?"Start a habit":total==done?"Habits complete":next,
                total==0?"Add a daily ritual":"Today’s habits",total==0?"addHabit":"habits","");
            return done+" of "+total;
        }
        LivingPlan plan=new LivingPlan(c,new CalendarStore(c),now);
        if(page==1) {
            String steps=MistWidgets.showSteps(c)?MistWellness.visibleSteps(c,now):null;
            if(steps!=null) {
                headline(c,id,v,"Movement","Steps today","health","");
                return steps;
            }
            headline(c,id,v,plan.completed==1?"1 task done":plan.completed+" tasks done","Today’s progress","todo","");
            return plan.open.size()+" left";
        }
        MistPlanner.Appointment next=MistPlanner.appointment(c,now,now.toLocalDate());
        CalendarStore.Entry task=plan.focus;
        if(next!=null&&next.rank(now.toInstant().toEpochMilli())!=2 &&
            (task==null||!plan.chosen&&!task.important&&(!next.allDay&&
                (task.start==null||next.start<=task.date.atTime(task.start).atZone(now.getZone()).toInstant().toEpochMilli())))) {
            headline(c,id,v,next.title,next.detail,next.id.isEmpty()?"agenda":"reminder",next.id);
        } else if(task!=null) {
            String when=task.date.isBefore(now.toLocalDate())?"Overdue":
                task.start!=null?task.start.format(DateTimeFormatter.ofPattern(android.text.format.DateFormat.is24HourFormat(c)?"HH:mm":"h:mm a")):"Today";
            headline(c,id,v,task.title,"Up next  ·  "+when,"reminder",task.id);
        } else headline(c,id,v,"All caught up","Plan something new","addTask","");
        return plan.open.size()+" left";
    }

    private static RemoteViews review(Context c,int id,ZonedDateTime now,boolean dark,int w,int h,boolean preview) {
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.mist_review);
        DailyReviewData.Period period=preview?DailyReviewData.Period.EVENING:DailyReviewData.Period.at(now);
        String recap="3 tasks done  ·  1 left";
        if(!preview) {
            LivingPlan p=new LivingPlan(c,new CalendarStore(c),now);
            recap=p.completed==0&&p.open.isEmpty()?"Take a moment with Aura":
                p.completed+(p.completed==1?" task done":" tasks done")+"  ·  "+p.open.size()+" left";
        }
        v.setImageViewBitmap(R.id.mist_sky,landscape(period,dark,w,h));
        v.setImageViewBitmap(R.id.mist_play_icon,icon(2,dark));
        v.setTextViewText(R.id.mist_headline,period.title);
        v.setTextViewTextSize(R.id.mist_headline,TypedValue.COMPLEX_UNIT_SP,
            Math.max(13,Math.min(23,(w-95)/(8.2f*c.getResources().getConfiguration().fontScale))));
        v.setTextViewText(R.id.mist_subhead,"Aura  ·  1 minute");
        v.setTextViewText(R.id.mist_recap,recap);
        v.setContentDescription(R.id.mist_play,"Play "+period.title+". "+recap);
        v.setOnClickPendingIntent(R.id.mist_play,MistWidgets.open(c,id,"review",""));
        return v;
    }

    private static Bitmap icon(int type,boolean dark) {
        Bitmap b=Bitmap.createBitmap(180,180,Bitmap.Config.ARGB_8888);
        Canvas g=new Canvas(b);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        g.translate(90,90);
        if(type==0) {
            p.setShader(new SweepGradient(0,0,new int[]{0xff86e6f5,0xff595dce,0xff937dcf,0xfff090a0,0xffffd0ac,0xffadcbff,0xff86e6f5},null));
            g.rotate(-22);
            g.drawCircle(0,0,88,p);
            p.setShader(new RadialGradient(-32,-56,127,0xeeffffff,0x00ffffff,Shader.TileMode.CLAMP));
            g.drawCircle(0,0,88,p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setColor(0xbaffffff);
            p.setStrokeWidth(2.2f);
            g.rotate(58);g.drawOval(-60,-82,60,82,p);
            g.rotate(-72);g.drawOval(-48,-86,48,86,p);
        } else if(type==1) {
            p.setColor(dark?0xffe2dcff:0xff28253b);g.drawCircle(0,0,87,p);
            p.setColor(dark?0xff211938:Color.WHITE);p.setStrokeWidth(6);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
            g.drawRoundRect(-13,-33,13,9,14,14,p);
            g.drawArc(-27,-28,27,24,0,180,false,p);
            g.drawLine(0,24,0,37,p);g.drawLine(-11,37,11,37,p);
        } else {
            p.setColor(0x38ffffff);g.drawCircle(0,0,87,p);
            p.setColor(0x99ffffff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);g.drawCircle(0,0,76,p);
            p.setStyle(Paint.Style.FILL);p.setColor(0xfffffcff);g.drawCircle(0,0,63,p);
            Path path=new Path();path.moveTo(-13,-24);path.lineTo(24,0);path.lineTo(-13,24);path.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(5);
            p.setColor(0xff30264b);g.drawPath(path,p);
        }
        return b;
    }

    private static Bitmap landscape(DailyReviewData.Period period,boolean dark,int width,int height) {
        int w=Math.max(390,Math.min(850,width*2)),h=Math.max(210,Math.min(415,height*2));
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        Path frame=new Path();
        frame.addRoundRect(0,0,w,h,56,56,Path.Direction.CW);
        c.clipPath(frame);
        int[] colors=switch(period) {
            case MORNING -> new int[]{0xff193949,0xff468c99,0xffffc598,0xff2d5467};
            case AFTERNOON -> new int[]{0xff233f7d,0xff5a91e3,0xfff9c6cd,0xff364c90};
            case EVENING -> new int[]{0xff242342,0xff7667c8,0xffffb991,0xff382e59};
        };
        p.setShader(new LinearGradient(0,0,0,h,new int[]{colors[1],colors[2],colors[3]},new float[]{0,.62f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        p.setShader(null);
        for(int i=0;i<4;i++) {
            float y=h*(.56f+.089f*i);
            Path slope=new Path();slope.moveTo(0,h);slope.lineTo(0,y);
            slope.cubicTo(w*.29f,y-.22f*h,w*.43f,y+.35f*h,w*.79f,y);
            slope.quadTo(w*.92f,y-.14f*h,w,y-.05f*h);
            slope.lineTo(w,h);slope.close();
            p.setColor(colors[3]);p.setAlpha(108+i*43);c.drawPath(slope,p);
        }
        p.setAlpha(255);
        p.setShader(new RadialGradient(.84f*w,.4f*h,.4f*h,0xb3ffe3dc,0x00ffdcdc,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        p.setShader(new LinearGradient(0,0,w,0,new int[]{colors[0],colors[0]&0xc5ffffff,colors[0]&0x09ffffff},new float[]{0,.49f,.88f},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);p.setShader(null);
        if(dark)c.drawColor(0x2b06041b);
        if(period==DailyReviewData.Period.EVENING){
            Random stars=new Random(101);
            for(int i=0;i<31;i++){
                p.setColor(Color.WHITE);p.setAlpha(100+stars.nextInt(140));
                c.drawCircle(w*(.39f+.59f*stars.nextFloat()),h*(.02f+.47f*stars.nextFloat()),.7f+stars.nextFloat()*1.4f,p);
            }
        }
        return b;
    }
}
