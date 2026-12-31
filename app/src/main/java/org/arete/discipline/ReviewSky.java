package org.arete.discipline;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Random;

/** A little horizon inside the review control, animated only while visible. */
final class ReviewSky extends AmbientArtView {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Path ridge = new Path(), triangle = new Path();
    private final int[] sky;
    private final boolean evening;
    private final float unit;
    private final float[] specks = new float[48];
    private Shader wash, horizon, glow;
    private float x, y, radius;

    ReviewSky(CalendarActivity host, DailyReviewData.Period period) {
        super(host, host.motion());
        unit = getResources().getDisplayMetrics().density;
        evening = period == DailyReviewData.Period.EVENING;
        sky = switch (period) {
            case MORNING -> new int[]{0xff184c55,0xff578f94,0xfff3b690,0xff395665,0xff1b394a};
            case AFTERNOON -> new int[]{0xff213e75,0xff709be5,0xffefd4c1,0xff495eab,0xff253467};
            case EVENING -> new int[]{0xff26244e,0xff857bd4,0xffffb79f,0xff675a9f,0xff292449};
        };
        Random random = new Random(218);
        for (int i=0;i<specks.length;i++) specks[i]=random.nextFloat();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        if (w==0 || h==0) return;
        x=w-49*unit;
        y=.5f*h;
        radius=Math.min(24*unit,h*.23f);
        horizon=new LinearGradient(0,0,0,h, new int[]{sky[1],sky[2],sky[3]},new float[]{0f,.73f,1f}, Shader.TileMode.CLAMP);
        wash=new LinearGradient(0,0,w,0,new int[]{sky[0],sky[0]&0xd5ffffff,sky[0]&0x00ffffff},new float[]{0,.48f,.84f},Shader.TileMode.CLAMP);
        glow=new RadialGradient(x,y,2.2f*radius,0xedfffffa,0x00fff9ee,Shader.TileMode.CLAMP);
        triangle.rewind();
        triangle.moveTo(x-radius*.2f,y-radius*.31f);
        triangle.lineTo(x+radius*.32f,y);
        triangle.lineTo(x-radius*.2f,y+radius*.31f);
        triangle.close();
    }

    @Override void drawArt(Canvas c,double t) {
        if(wash==null)return;
        int w=getWidth(),h=getHeight();
        c.save();
        if(getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)c.scale(-1,1,w/2f,h/2f);
        p.setStyle(Paint.Style.FILL);
        p.setShader(horizon);
        p.setAlpha(255);
        c.drawRect(0,0,w,h,p);
        p.setShader(null);
        for(int i=0;i<4;i++) {
            float shift=(float)Math.sin(t*.37+i*.8)*.033f;
            float level=.64f+i*.078f;
            ridge.rewind();
            ridge.moveTo(0,h);
            ridge.lineTo(0,h*level);
            ridge.cubicTo(w*.26f,h*(level-.23f+shift),w*.5f,h*(level+.26f),w*.72f,h*(level+shift));
            ridge.quadTo(w*.92f,h*(level-.13f),w,h*(level-.06f+shift));
            ridge.lineTo(w,h);ridge.close();
            p.setColor(i<2?sky[3]:sky[4]);
            p.setAlpha(90+30*i);
            c.drawPath(ridge,p);
        }
        p.setShader(wash);
        p.setAlpha(255);
        c.drawRect(0,0,w,h,p);
        p.setShader(null);
        p.setColor(Color.WHITE);
        if(evening)for(int i=0;i<specks.length;i+=3) {
            p.setAlpha((int)(125+95*Math.cos(t*1.4+i)));
            c.drawCircle((.43f+specks[i]*.56f)*w,(.045f+.52f*specks[i+1])*h,unit*(.45f+.65f*specks[i+2]),p);
        }
        float pulse=(float)(.5-.5*Math.cos(t*1.82));
        p.setShader(glow);
        p.setAlpha((int)(145+75*pulse));
        c.drawCircle(x,y,radius*2.2f,p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(unit);
        p.setColor(0xddffffff);
        c.drawCircle(x,y,radius+unit*(4+2*pulse),p);
        p.setAlpha((int)(126-78*pulse));
        c.drawCircle(x,y,radius+unit*(9+5*pulse),p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xf4ffffff);
        c.drawCircle(x,y,radius,p);
        if(getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)c.scale(-1,1,x,y);
        p.setColor(sky[0]);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(1.6f*unit);
        p.setStyle(Paint.Style.FILL_AND_STROKE);
        c.drawPath(triangle,p);
        c.restore();
    }
}
