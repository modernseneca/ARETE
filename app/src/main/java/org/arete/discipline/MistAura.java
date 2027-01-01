package org.arete.discipline;

import android.content.Context;
import android.graphics.*;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.time.ZonedDateTime;

/** Call, glanceable daily briefing and the spoken review share the phone's local day period. */
final class MistAura {
    private MistAura() {}

    static RemoteViews render(Context c,int id,MistWidgets.Kind kind,ZonedDateTime now,
                              boolean dark,int w,int h,boolean preview) {
        boolean details=WidgetLook.flag(c,id,"details",true);
        if(kind==MistWidgets.Kind.REVIEW)return review(c,id,now,dark,w,h,preview,details);
        if(kind==MistWidgets.Kind.BRIEF)return brief(c,id,now,dark,w,h,preview,details);
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.mist_aura);
        v.setImageViewResource(R.id.mist_surface,dark?R.drawable.mist_frame_pill_night:R.drawable.mist_frame_pill_day);
        v.setTextColor(R.id.mist_headline,MistWidgets.ink(dark));
        v.setTextColor(R.id.mist_subhead,MistWidgets.muted(dark));
        float scale=c.getResources().getConfiguration().fontScale;
        int inset=Math.max(0,Math.min(10,(h-48)/2));
        int px=dp(c,inset);
        v.setViewPadding(R.id.mist_bar,px,px,px,px);
        boolean showOrb=w>=128+72*scale;
        text(v,R.id.mist_headline,"Call Aura",w-2*inset-(showOrb?108:60),18,scale);
        boolean subtitle=details && scale<=1.25f && h>=44 && w>=128+78*scale;
        v.setTextViewText(R.id.mist_subhead,"Plan out loud");
        v.setViewVisibility(R.id.mist_subhead,subtitle?View.VISIBLE:View.GONE);
        v.setViewVisibility(R.id.mist_orb,showOrb?View.VISIBLE:View.GONE);
        v.setImageViewBitmap(R.id.mist_orb,icon(0,dark));
        v.setImageViewBitmap(R.id.mist_mic,icon(1,dark));
        for (int target:new int[]{R.id.mist_primary,R.id.mist_mic}) {
            v.setContentDescription(target,"Call Aura");
            if(!preview)v.setOnClickPendingIntent(target,MistWidgets.open(c,id,"callAura",""));
        }
        return v;
    }

    private static int dp(Context c,int n) {
        return Math.round(n*c.getResources().getDisplayMetrics().density);
    }

    private static void text(RemoteViews v,int view,String label,int width,float size,float scale) {
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        p.setTextSize(100f);
        float fit=100f*width/(Math.max(1f,scale)*Math.max(1f,p.measureText(label)));
        v.setTextViewText(view,label);
        v.setTextViewTextSize(view,TypedValue.COMPLEX_UNIT_SP,Math.max(10f,Math.min(size,fit)));
    }

    private static String recap(Context c,ZonedDateTime now,boolean preview,boolean shortForm) {
        LivingPlan plan=preview?null:new LivingPlan(c,new CalendarStore(c),now);
        int left=preview?3:plan.open.size();
        int done=preview?1:plan.completed;
        if(left==0)return done==0?"Your day with Aura":shortForm?"All done":"All tasks complete";
        String tasks=left+(left==1?" task":" tasks");
        if(shortForm || done==0)return tasks+" left";
        return done+" done  ·  "+tasks+" left";
    }

    private static RemoteViews brief(Context c,int id,ZonedDateTime now,boolean dark,int w,int h,
                                     boolean preview,boolean details) {
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.mist_brief);
        DailyReviewData.Period period=DailyReviewData.Period.at(now);
        String title=switch(period) {
            case MORNING -> "Morning brief";
            case AFTERNOON -> "Afternoon brief";
            case EVENING -> "Evening brief";
        };
        boolean tile=h>=112;
        float scale=c.getResources().getConfiguration().fontScale;
        int inset=tile?(w<185?12:16):Math.max(5,Math.min(16,(h-40)/2));
        boolean subtitle=details && (tile?h>=92+26*scale:w>=235*scale&&h>=49*scale);
        int labelStart=tile?inset:inset+48;
        int space=w-labelStart-inset;
        String displayed=space>=110*scale?title:space>=69*scale?"Aura brief":"Brief";
        String line=subtitle?recap(c,now,preview,space<194*scale):"";
        v.setImageViewResource(R.id.mist_surface,tile
            ?(dark?R.drawable.mist_brief_night:R.drawable.mist_brief_day)
            :(dark?R.drawable.mist_frame_pill_night:R.drawable.mist_frame_pill_day));
        v.setImageViewBitmap(R.id.mist_brief_mark,sunrise(period));
        v.setViewPadding(R.id.mist_brief_mark_inset,dp(c,inset),dp(c,tile?inset:(h-40)/2),0,0);
        int textTop=tile?Math.max(54,h-(subtitle?78:61)):0;
        v.setViewPadding(R.id.mist_brief_text,dp(c,labelStart),dp(c,textTop),dp(c,inset),0);
        text(v,R.id.mist_headline,displayed,space,tile&&w>=210?23:17,scale);
        v.setTextColor(R.id.mist_headline,MistWidgets.ink(dark));
        v.setViewVisibility(R.id.mist_subhead,subtitle?View.VISIBLE:View.GONE);
        v.setTextColor(R.id.mist_subhead,MistWidgets.muted(dark));
        if(subtitle)text(v,R.id.mist_subhead,line,space,w>=210?14:13,scale);
        v.setContentDescription(R.id.mist_brief_open,"Play "+title+(subtitle?". "+line:""));
        if(!preview)v.setOnClickPendingIntent(R.id.mist_brief_open,MistWidgets.open(c,id,"dailyBrief",""));
        return v;
    }

    private static RemoteViews review(Context c,int id,ZonedDateTime now,boolean dark,int w,int h,
                                      boolean preview,boolean details) {
        RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.mist_review);
        DailyReviewData.Period period=DailyReviewData.Period.at(now);
        int height=Math.min(h,122);
        if(android.os.Build.VERSION.SDK_INT>=31) {
            v.setViewLayoutHeight(R.id.mist_play,h>height?height:android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                h>height?TypedValue.COMPLEX_UNIT_DIP:TypedValue.COMPLEX_UNIT_PX);
        } else {
            int space=dp(c,(h-height)/2);
            v.setViewPadding(R.id.mist_review_slot,0,space,0,space);
        }
        float scale=c.getResources().getConfiguration().fontScale;
        int available=Math.max(1,w-90);
        boolean byline=height>=58*scale;
        boolean detail=details && byline && height>=91*scale;
        String line=detail?recap(c,now,preview,available<185*scale):"";
        v.setImageViewBitmap(R.id.mist_sky,landscape(period,dark,w,height));
        v.setImageViewBitmap(R.id.mist_play_icon,icon(2,dark));
        text(v,R.id.mist_headline,period.title,available,height<68?19:23,scale);
        v.setTextColor(R.id.mist_headline,dark?Color.WHITE:0xff211f3e);
        v.setTextColor(R.id.mist_subhead,dark?0xffe4e2ff:0xff514874);
        v.setTextViewText(R.id.mist_subhead,"AURA  ·  1 MIN");
        v.setViewVisibility(R.id.mist_subhead,byline?View.VISIBLE:View.GONE);
        v.setViewVisibility(R.id.mist_recap,detail?View.VISIBLE:View.GONE);
        v.setTextColor(R.id.mist_recap,dark?0xffe9e6ff:0xff4e4868);
        if(detail)text(v,R.id.mist_recap,line,available,13,scale);
        v.setContentDescription(R.id.mist_play,"Play "+period.title+(detail?". "+line:""));
        if(!preview)v.setOnClickPendingIntent(R.id.mist_play,MistWidgets.open(c,id,"review",""));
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
            p.setColor(0x44ffffff);g.drawCircle(0,0,89,p);
            p.setColor(0xccffffff);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);g.drawCircle(0,0,87,p);
            p.setStyle(Paint.Style.FILL);p.setColor(dark?0xfffaf8ff:0xff262440);g.drawCircle(0,0,73,p);
            Path path=new Path();path.moveTo(-13,-24);path.lineTo(24,0);path.lineTo(-13,24);path.close();
            p.setStyle(Paint.Style.FILL_AND_STROKE);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(5);
            p.setColor(dark?0xff292445:Color.WHITE);g.drawPath(path,p);
        }
        return b;
    }

    /** The same horizon mark moves from dawn to midday to twilight. */
    private static Bitmap sunrise(DailyReviewData.Period period) {
        Bitmap b=Bitmap.createBitmap(160,160,Bitmap.Config.ARGB_8888);
        Canvas g=new Canvas(b);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        int[] stops=switch(period) {
            case MORNING -> new int[]{0xff565fc4,0xff938bf8,0xffffb66c};
            case AFTERNOON -> new int[]{0xff1c4566,0xff297c98,0xff75e8bd};
            case EVENING -> new int[]{0xff201952,0xff6251a7,0xffe080ab};
        };
        p.setShader(new LinearGradient(48,0,112,160,stops,null,Shader.TileMode.CLAMP));
        g.drawCircle(80,80,79,p);
        p.setShader(new RadialGradient(72,96,66,0xa0fff5d9,0x00fff5d9,Shader.TileMode.CLAMP));
        g.drawCircle(80,80,79,p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeWidth(7);
        int top=period==DailyReviewData.Period.AFTERNOON?32:period==DailyReviewData.Period.EVENING?64:50;
        g.save();
        g.clipRect(0,0,160,83);
        g.drawCircle(80,top+29,29,p);
        g.restore();
        g.drawLine(34,92,126,92,p);
        p.setAlpha(190);
        g.drawLine(52,106,108,106,p);
        p.setAlpha(150);
        g.drawLine(67,120,93,120,p);
        return b;
    }

    /** Concentric ripples keep a clear reading area while catching the light around Play. */
    private static Bitmap landscape(DailyReviewData.Period period,boolean dark,int width,int height) {
        float factor=Math.min(2f,850f/Math.max(1,Math.max(width,height)));
        int w=Math.max(1,Math.round(width*factor)),h=Math.max(1,Math.round(height*factor));
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas c=new Canvas(b);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        Path frame=new Path();
        frame.addRoundRect(0,0,w,h,26f*factor,26f*factor,Path.Direction.CW);
        c.clipPath(frame);
        int[] colors=switch(period) {
            case MORNING -> dark?new int[]{0xff242448,0xff6961a3,0xfff6bb7a}
                :new int[]{0xffeeefff,0xffaab8fc,0xffffca73};
            case AFTERNOON -> dark?new int[]{0xff18263e,0xff2c7288,0xff7edabe}
                :new int[]{0xffe8f6fa,0xff92c6ef,0xff7be0c5};
            case EVENING -> dark?new int[]{0xff251e40,0xff59459a,0xfffa9b89}
                :new int[]{0xfff4ecff,0xffb6a1ec,0xffff9c93};
        };
        float x=w-40*factor,y=h*.5f;
        float radius=Math.min(w*.56f,Math.max(h*1.65f,119*factor));
        p.setShader(new LinearGradient(w*.15f,0,w,h*.35f,new int[]{colors[0],colors[0],colors[1]},
            new float[]{0,.32f,1},Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        p.setShader(new RadialGradient(x,y+h*.39f,radius*.65f,colors[2],
            colors[2]&0x00ffffff,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,p);
        for(int i=0;i<5;i++) {
            float r=(.87f-.146f*i)*radius;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(x,y,r,new int[]{0x00ffffff,0x00ffffff,0x25ffffff},
                new float[]{0,.72f,1},Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r,p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(.8f*factor);
            p.setShader(new LinearGradient(0,0,0,h,new int[]{0x26ffffff,0x87ffffff,0x0dffffff},
                null,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r,p);
        }
        return b;
    }
}
