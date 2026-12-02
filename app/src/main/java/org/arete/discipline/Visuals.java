package org.arete.discipline;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.os.Build;
final class Visuals {
    static final int INK=0xff253b43, MUTED=0xff60757b, PAPER=0xfff3f4f0, AEGEAN=0xff426c7c, MIST=0xffd9e8e6, WHITE=0xffffffff, LAVENDER=0xffdedfeb, CLAY=0xffebdfd0, SUCCESS=0xff336b62;
    static int dp(Context c,float n) {
        return Math.round(n*c.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable shape(Context c,int radius,int... colors) {
        GradientDrawable g=colors.length>1?new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors):new GradientDrawable();
        if(colors.length==1)g.setColor(colors[0]);
        g.setCornerRadius(dp(c,radius));
        return g;
    }
    static GradientDrawable glass(Context c,int radius,int... colors) {
        GradientDrawable g=shape(c,radius,colors);
        g.setStroke(dp(c,1),0xeaffffff);
        return g;
    }
    static Drawable ripple(Context c,Drawable base,int radius) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(0x24426c7c),base,shape(c,radius,0xffffffff));
    }
    static final class Backdrop extends View {
        final Paint p=new Paint(3);
        Backdrop(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            if(w<=0||h<=0)return;
            p.setShader(new LinearGradient(0,0,w,h,new int[] {
                0xfff1f3ed,0xffe1eae8,0xfff0eeea,0xffe8eaf2
            },new float[] {
                0,.4f,.72f,1
            },Shader.TileMode.CLAMP));
            c.drawRect(0,0,w,h,p);
            glow(c,w*.88f,h*.12f,w*.9f,0x80c7dadd);
            glow(c,w*.05f,h*.78f,w*.8f,0x65d0cce7);
            glow(c,w*.82f,h*.9f,w*.65f,0x56e9cdb4);
            p.setShader(null);
        }
        void glow(Canvas c,float x,float y,float r,int color) {
            p.setShader(new RadialGradient(x,y,Math.max(1,r),new int[] {
                color,color&0xffffff
            },null,Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r,p);
        }
    }
    /** A native bounded 2D atmospheric orbit. Animation changes only the paint, never layout. */
    static final class Orbit extends View {
        final Paint p=new Paint(3);
        float phase=0;
        int progress=0;
        boolean motion;
        ValueAnimator anim;
        Orbit(Context c,boolean reduced) {
            super(c);
            motion=!reduced;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void progress(int v) {
            progress=Math.max(0,Math.min(100,v));
            invalidate();
        }
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            update();
        }
        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }
        @Override protected void onWindowVisibilityChanged(int v) {
            super.onWindowVisibilityChanged(v);
            update();
        }
        @Override protected void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            if(visible)update();
            else stop();
        }
        void update() {
            if(!isAttachedToWindow()||getWindowVisibility()!=VISIBLE||!isShown()||!motion||!ValueAnimator.areAnimatorsEnabled()) {
                stop();
                return;
            }
            if(anim!=null)return;
            anim=ValueAnimator.ofFloat(0,1);
            anim.setDuration(14000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a-> {
                phase=(float)a.getAnimatedValue();invalidate();
            });
            anim.start();
        }
        void stop() {
            if(anim!=null) {
                anim.cancel();
                anim=null;
            }
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            if(w<=0||h<=0)return;
            float x=w/2,y=h/2,r=Math.min(w,h)*.30f;
            float wave=(float)Math.sin(phase*2*Math.PI);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(x,y,r*1.65f,new int[] {
                0x00ffffff,0x25ffffff,0x93bad0d9,0x5099b8c8,0x00ffffff
            },new float[] {
                0,.36f,.56f,.75f,1
            },Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r*1.65f,p);
            p.setShader(new RadialGradient(x-r*.30f,y-r*.48f,r*1.65f,new int[] {
                0xfaffffff,0xe5eef4f3,0xf0bed1d7,0xf09ab5c4
            },new float[] {
                0,.45f,.84f,1
            },Shader.TileMode.CLAMP));
            c.drawCircle(x,y,r*.87f,p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(getContext(),1));
            for(int j=0;j<3;j++) {
                p.setColor(0x65ffffff);
                c.drawCircle(x,y,r*(1.0f+j*.19f),p);
            }
            p.setColor(0x43426c7c);
            p.setPathEffect(new DashPathEffect(new float[] {
                dp(getContext(),1),dp(getContext(),6)
            },0));
            c.drawCircle(x,y,r*1.48f,p);
            p.setPathEffect(null);
            for(int j=0;j<3;j++) {
                Path path=new Path();
                float rr=r*(.97f+j*.045f);
                for(int a=0;a<=180;a++) {
                    double angle=2*Math.PI*a/180;
                    float d=rr+(float)(r*.045*Math.sin(angle*3+phase*2*Math.PI+j*1.8)+r*.018*Math.cos(angle*5-j));
                    float xx=x+d*(float)Math.cos(angle),yy=y+d*(float)Math.sin(angle);
                    if(a==0)path.moveTo(xx,yy);
                    else path.lineTo(xx,yy);
                }
                path.close();
                p.setColor(j==1?0xf5ffffff:0xbbffffff);
                p.setStrokeWidth(dp(getContext(),1.25f));
                c.drawPath(path,p);
            }
            p.setStrokeWidth(dp(getContext(),3));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x35426c7c);
            RectF ring=new RectF(x-r*.98f,y-r*.98f,x+r*.98f,y+r*.98f);
            c.drawArc(ring,-90,360,false,p);
            if(progress>0) {
                p.setColor(0xff427986);
                c.drawArc(ring,-90,progress*3.6f,false,p);
            }
            p.setStrokeCap(Paint.Cap.BUTT);
            p.setStyle(Paint.Style.FILL);
            for(int i=0;i<23;i++) {
                double a=i*2.39996;
                float rr=r*(1.12f+(i%4)*.095f);
                float alpha=(i%3==0?135:80)+wave*16;
                p.setColor(Color.argb(Math.max(20,(int)alpha),255,255,255));
                c.drawCircle(x+rr*(float)Math.cos(a),y+rr*(float)Math.sin(a),dp(getContext(),i%5==0?1.7f:1),p);
            }
            p.setShader(null);
        }
    }
    /** Original atmospheric Aegean scene, inspired by antique architecture rather than copied artwork. */
    static final class AegeanScene extends View {
        final Paint p=new Paint(3);
        AegeanScene(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void fill(Canvas c,int color,float... points) {
            p.setShader(null);
            p.setColor(color);
            p.setStyle(Paint.Style.FILL);
            Path a=new Path();
            a.moveTo(points[0],points[1]);
            for(int i=2;i<points.length;i+=2)a.lineTo(points[i],points[i+1]);
            a.close();
            c.drawPath(a,p);
        }
        @Override protected void onDraw(Canvas canvas) {
            float w=getWidth(),h=getHeight();
            if(w==0||h==0)return;
            canvas.save();
            canvas.scale(w/360f,h/130f);
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0,0,0,130,new int[] {
                0xffc4d7df,0xffe8ebe5,0xfff4e5d0
            },new float[] {
                0,.58f,1
            },Shader.TileMode.CLAMP));
            canvas.drawRect(0,0,360,130,p);
            p.setShader(null);
            p.setColor(0xfffbf3df);
            canvas.drawCircle(110,37,21,p);
            fill(canvas,0xffb0c4c8,0,70,50,51,78,57,104,68,139,58,166,72,190,66,224,58,269,75,360,68,360,130,0,130);
            fill(canvas,0xffa3b9bd,0,81,70,78,135,86,178,80,222,87,275,80,360,85,360,130,0,130);
            p.setColor(0xffb5cdd0);
            canvas.drawRect(0,84,360,130,p);
            for(int i=0;i<8;i++) {
                float y=88+i*5;
                float start=(i*43)%240;
                p.setColor(i%2==0?0x55ffffff:0x405a8c9a);
                canvas.drawRect(start,y,Math.min(360,start+95+i*11),y+1.5f,p);
            }
            // Foreground ruin: perspective floor, luminous column fluting and classical capitals.
            fill(canvas,0xffe1dbca,238,101,360,91,360,130,181,130);
            fill(canvas,0xffb5b7b0,231,108,360,98,360,103,221,114);
            fill(canvas,0xfff5efdf,221,114,360,103,360,110,207,121);
            fill(canvas,0xffc5c5bc,207,121,360,110,360,116,194,127);
            for(int i=0;i<3;i++) {
                float x=245+i*43,base=105-i*4,top=14-i*7,ww=22+i*3;
                p.setShader(new LinearGradient(x,0,x+ww,0,new int[] {
                    0xffc1c6c3,0xfffbf8ed,0xffd8d7cb,0xffa0b2b7
                },new float[] {
                    0,.27f,.66f,1
                },Shader.TileMode.CLAMP));
                canvas.drawRect(x+3,top+12,x+ww-3,base-8,p);
                p.setShader(null);
                for(int j=1;j<5;j++) {
                    p.setColor(0x4163787e);
                    float xx=x+3+(ww-6)*j/5f;
                    canvas.drawRect(xx,top+14,xx+.7f,base-9,p);
                }
                p.setColor(0xffe5e3d6);
                canvas.drawRect(x,top+7,x+ww,top+12,p);
                p.setColor(0xfffbf7eb);
                canvas.drawRect(x-2,top+3,x+ww+2,top+7,p);
                p.setColor(0xffc5c8bc);
                canvas.drawRect(x-1,base-8,x+ww+1,base-4,p);
                p.setColor(0xfff0eddf);
                canvas.drawRect(x-3,base-4,x+ww+3,base,p);
            }
            fill(canvas,0xfff2eee1,232,9,360,-10,360,6,232,22);
            fill(canvas,0xffb7c4c4,232,22,360,6,360,11,232,27);
            canvas.restore();
            p.setShader(null);
        }
    }
    /** Consistent single-weight, native vector icons, not emoji glyphs. */
    static final class Icon extends Drawable {
        final String name;
        final int color;
        final int size;
        final Paint p=new Paint(3);
        Icon(Context c,String n,int col,int dp) {
            name=n;
            color=col;
            size=Visuals.dp(c,dp);
            setBounds(0,0,size,size);
        }
        @Override public int getIntrinsicWidth() {
            return size;
        }
        @Override public int getIntrinsicHeight() {
            return size;
        }
        @Override public void setAlpha(int a) {
            p.setAlpha(a);
        }
        @Override public void setColorFilter(ColorFilter f) {
            p.setColorFilter(f);
        }
        @Override public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
        void line(Canvas c,float... xy) {
            Path a=new Path();
            a.moveTo(xy[0],xy[1]);
            for(int i=2;i<xy.length;i+=2)a.lineTo(xy[i],xy[i+1]);
            c.drawPath(a,p);
        }
        void circ(Canvas c,float x,float y,float r) {
            c.drawCircle(x,y,r,p);
        }
        void rect(Canvas c,float a,float b,float d,float e,float r) {
            c.drawRoundRect(a,b,d,e,r,r,p);
        }
        @Override public void draw(Canvas c) {
            Rect b=getBounds();
            c.save();
            c.translate(b.left,b.top);
            c.scale(b.width()/24f,b.height()/24f);
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.55f);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            switch(name) {
                case "home":circ(c,12,12,7);
                circ(c,12,12,2.4f);
                line(c,12,1.5f,12,4);
                line(c,12,20,12,22.5f);
                line(c,1.5f,12,4,12);
                line(c,20,12,22.5f,12);
                break;
                case "practice":rect(c,4,3,20,21,5);
                line(c,8,8,9.5f,9.5f,12,6.5f);
                line(c,14,8,17,8);
                line(c,8,14,9.5f,15.5f,12,12.5f);
                line(c,14,14,17,14);
                break;
                case "academy":line(c,2,8,12,3,22,8,2,8);
                line(c,4,20,20,20);
                line(c,2,22,22,22);
                for(int x=6;x<=18;x+=6)line(c,x,10,x,18);
                break;
                case "mind":circ(c,12,12,8);
                line(c,12,5,12,19);
                c.drawArc(new RectF(7,5,17,19),-90,180,false,p);
                c.drawArc(new RectF(7,5,17,19),90,180,false,p);
                line(c,5,12,19,12);
                break;
                case "plus":line(c,12,5,12,19);
                line(c,5,12,19,12);
                break;
                case "check":line(c,5,12,10,17,19,7);
                break;
                case "book":line(c,12,6,4,4,4,18,12,20,20,18,20,4,12,6,12,20);
                break;
                case "chart":line(c,4,19,4,5);
                line(c,4,19,20,19);
                line(c,7,15,11,10,15,13,20,6);
                break;
                case "activity":line(c,2,12,7,12,10,5,14,19,17,12,22,12);
                break;
                case "moon":c.drawArc(new RectF(4,4,20,20),35,280,false,p);
                c.drawArc(new RectF(12,2,24,14),95,133,false,p);
                break;
                case "arrow":line(c,4,12,20,12,14,6);
                line(c,20,12,14,18);
                break;
                case "back":line(c,20,12,4,12,10,6);
                line(c,4,12,10,18);
                break;
                case "settings":circ(c,12,12,3);
                circ(c,12,12,8);
                for(int i=0;i<8;i++) {
                    double a=i*Math.PI/4;
                    line(c,12+8*(float)Math.cos(a),12+8*(float)Math.sin(a),12+10*(float)Math.cos(a),12+10*(float)Math.sin(a));
                }
                break;
                case "bell":line(c,4,17,6,14,6,9);
                c.drawArc(new RectF(6,3,18,15),180,180,false,p);
                line(c,18,9,18,14,20,17,4,17);
                c.drawArc(new RectF(9,16,15,22),0,180,false,p);
                break;
                case "play":line(c,8,4,20,12,8,20,8,4);
                break;
                case "timer":circ(c,12,13,8);
                line(c,12,13,12,8);
                line(c,12,13,16,13);
                line(c,9,2,15,2);
                break;
                case "target":circ(c,12,12,9);
                circ(c,12,12,5);
                circ(c,12,12,1.5f);
                break;
                case "journal":rect(c,5,3,20,21,3);
                line(c,8,3,8,21);
                line(c,11,9,17,9);
                line(c,11,13,16,13);
                break;
                case "close":line(c,6,6,18,18);
                line(c,6,18,18,6);
                break;
                case "sparkle":line(c,12,2,14.5f,9.5f,22,12,14.5f,14.5f,12,22,9.5f,14.5f,2,12,9.5f,9.5f,12,2);
                break;
                default:circ(c,12,12,8);
                line(c,8,12,11,15,16,9);
            }
            c.restore();
        }
    }
}
