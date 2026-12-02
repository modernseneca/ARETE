package org.arete.discipline;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.animation.LinearInterpolator;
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
    /** The orbit draws inside fixed bounds. Time and progress only change paint. */
    static final class Orbit extends View {
        private static final int SAMPLES=96;
        private static final double FULL_TURN=2*Math.PI;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path trace=new Path();
        private final RectF progressRing=new RectF(), outerTrack=new RectF(), innerTrack=new RectF();
        private final Rect visibleBounds=new Rect();
        private final float[] cosine=new float[SAMPLES], sine=new float[SAMPLES];
        private final float[] detail=new float[2*SAMPLES];
        private final boolean motion;
        private final float density;
        private final DashPathEffect dotted;
        private Shader atmosphere,orbFace,orbRim,progressTint;
        private float x,y,radius,phase,displayedProgress;
        private int goal;
        private boolean inViewport=true;
        private ValueAnimator ambience,progressAnimation;

        Orbit(Context context,boolean reduced) {
            super(context);
            motion=!reduced;
            density=context.getResources().getDisplayMetrics().density;
            dotted=new DashPathEffect(new float[]{density,5*density},0);
            for(int i=0;i<SAMPLES;i++) {
                double angle=FULL_TURN*i/SAMPLES;
                cosine[i]=(float)Math.cos(angle);
                sine[i]=(float)Math.sin(angle);
                detail[i]=(float)Math.cos(angle*5);
                detail[i+SAMPLES]=(float)Math.cos(angle*5-1);
            }
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        void progress(int value) {
            int next=Math.max(0,Math.min(100,value));
            if(next==goal)return;
            goal=next;
            stopProgress();
            if(motion&&inViewport&&isShown()&&ValueAnimator.areAnimatorsEnabled()) {
                progressAnimation=ValueAnimator.ofFloat(displayedProgress,goal);
                progressAnimation.setDuration(260);
                progressAnimation.addUpdateListener(animation->{
                    displayedProgress=(float)animation.getAnimatedValue();
                    invalidate();
                });
                progressAnimation.start();
            } else {
                displayedProgress=goal;
                invalidate();
            }
        }
        void refreshVisibility() {
            boolean visible=getLocalVisibleRect(visibleBounds)&&visibleBounds.height()>0;
            if(inViewport==visible)return;
            inViewport=visible;
            update();
        }
        @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight) {
            super.onSizeChanged(width,height,oldWidth,oldHeight);
            x=width/2f;
            y=height/2f;
            radius=Math.min(height*.272f,width*.29f);
            if(radius<=0)return;
            atmosphere=new RadialGradient(x,y,radius*1.79f,new int[]{
                0x0bffffff,0x687ab0ce,0x7087b9d5,0x277fa6ce,0x00ffffff
            },new float[]{0,.38f,.61f,.82f,1},Shader.TileMode.CLAMP);
            orbFace=new RadialGradient(x-radius*.37f,y-radius*.48f,radius*1.66f,new int[]{
                0xffffffff,0xfff3fafb,0xffcee6ed,0xff93b6ca
            },new float[]{0,.46f,.81f,1},Shader.TileMode.CLAMP);
            orbRim=new RadialGradient(x,y,radius,new int[]{
                0x00ffffff,0x00ffffff,0x72ffffff,0xfcf5fcff
            },new float[]{0,.77f,.94f,1},Shader.TileMode.CLAMP);
            progressTint=new LinearGradient(x-radius,y+radius,x+radius,y-radius,
                0xff316c87,0xff5495a8,Shader.TileMode.CLAMP);
            setTrack(progressRing,1.01f,1.01f);
            setTrack(innerTrack,1.28f,1.18f);
            setTrack(outerTrack,1.57f,1.40f);
        }
        private void setTrack(RectF track,float horizontal,float vertical) {
            track.set(x-radius*horizontal,y-radius*vertical,x+radius*horizontal,y+radius*vertical);
        }
        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            update();
        }
        @Override protected void onDetachedFromWindow() {
            stop();
            super.onDetachedFromWindow();
        }
        @Override protected void onWindowVisibilityChanged(int visibility) {
            super.onWindowVisibilityChanged(visibility);
            update();
        }
        @Override public void onVisibilityAggregated(boolean visible) {
            super.onVisibilityAggregated(visible);
            if(visible)update();
            else stop();
        }
        private void update() {
            if(!isAttachedToWindow()||getWindowVisibility()!=VISIBLE||!isShown()||
                !motion||!inViewport||!ValueAnimator.areAnimatorsEnabled()) {
                stop();
                return;
            }
            if(ambience!=null)return;
            ambience=ValueAnimator.ofFloat(0,1);
            ambience.setDuration(16000);
            ambience.setRepeatCount(ValueAnimator.INFINITE);
            ambience.setInterpolator(new LinearInterpolator());
            ambience.addUpdateListener(animation->{
                phase=(float)animation.getAnimatedValue();
                invalidate();
            });
            ambience.start();
        }
        private void stopProgress() {
            if(progressAnimation!=null) {
                progressAnimation.cancel();
                progressAnimation=null;
            }
        }
        private void stop() {
            if(ambience!=null) {
                ambience.cancel();
                ambience=null;
            }
            stopProgress();
            displayedProgress=goal;
        }
        @Override protected void onDraw(Canvas canvas) {
            if(radius<=0)return;
            paint.setStyle(Paint.Style.FILL);
            paint.setAlpha(255);
            paint.setShader(atmosphere);
            canvas.drawCircle(x,y,radius*1.79f,paint);
            paint.setShader(orbFace);
            canvas.drawCircle(x,y,radius,paint);
            paint.setShader(orbRim);
            canvas.drawCircle(x,y,radius,paint);

            paint.setShader(null);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(density);
            paint.setColor(0x9fffffff);
            canvas.drawOval(innerTrack,paint);
            paint.setColor(0x52608ea4);
            paint.setPathEffect(dotted);
            canvas.drawOval(outerTrack,paint);
            paint.setPathEffect(null);
            for(int line=0;line<2;line++)drawTrace(canvas,line);
            paint.setStrokeWidth(2.6f*density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0x49478095);
            canvas.drawOval(progressRing,paint);
            if(displayedProgress>0) {
                paint.setAlpha(255);
                paint.setShader(progressTint);
                canvas.drawArc(progressRing,-90,displayedProgress*3.6f,false,paint);
                paint.setShader(null);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
            double drift=phase*FULL_TURN;
            for(int i=0;i<18;i++) {
                double angle=i*2.39996+drift*(i%2==0?1:-1);
                float distance=radius*(1.15f+(i%4)*.093f);
                paint.setColor(i%5==0?0xa35c91aa:0xcaffffff);
                canvas.drawCircle(x+distance*(float)Math.cos(angle),y+distance*(float)Math.sin(angle),
                    density*(i%4==0?1.55f:.85f),paint);
            }
        }
        private void drawTrace(Canvas canvas,int line) {
            trace.rewind();
            for(int i=0;i<SAMPLES;i++) {
                double angle=FULL_TURN*i/SAMPLES;
                float offset=(float)Math.sin(angle*3+phase*FULL_TURN+line*1.7);
                float distance=radius*(1.035f+line*.085f+.032f*offset+.012f*detail[i+line*SAMPLES]);
                float px=x+distance*cosine[i],py=y+distance*sine[i];
                if(i==0)trace.moveTo(px,py);
                else trace.lineTo(px,py);
            }
            trace.close();
            paint.setColor(line==0?0xe8ffffff:0xb2ffffff);
            canvas.drawPath(trace,paint);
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
