package org.arete.discipline;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
import android.view.animation.LinearInterpolator;
final class Visuals {
    static final int INK=0xff253b43, MUTED=0xff60757b, PAPER=0xfff3f4f0, AEGEAN=0xff426c7c, MIST=0xffd9e8e6, WHITE=0xffffffff, LAVENDER=0xffdedfeb, CLAY=0xffebdfd0, SUCCESS=0xff336b62;
    static int dp(Context c,float n) {
        return Math.round(n*c.getResources().getDisplayMetrics().density);
    }
    interface ThemeHost {
        DayTheme theme();
    }

    static DayTheme themeOf(Context context) {
        while(context!=null) {
            if(context instanceof ThemeHost host)return host.theme();
            if(!(context instanceof ContextWrapper wrapper))break;
            Context base=wrapper.getBaseContext();
            if(base==context)break;
            context=base;
        }
        return DayTheme.DAY;
    }

    static GradientDrawable shape(Context c,int radius,int... colors) {
        return gradient(c,radius,themeOf(c).surfaceColors(colors));
    }

    private static GradientDrawable gradient(Context c,int radius,int[] colors) {
        GradientDrawable drawable=colors.length>1?
            new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors):new GradientDrawable();
        if(colors.length==1)drawable.setColor(colors[0]);
        drawable.setCornerRadius(dp(c,radius));
        return drawable;
    }

    static GradientDrawable glass(Context c,int radius,int... colors) {
        GradientDrawable drawable=shape(c,radius,colors);
        drawable.setStroke(dp(c,1),themeOf(c).glassStroke);
        return drawable;
    }

    static Drawable ripple(Context c,Drawable base,int radius) {
        return new RippleDrawable(android.content.res.ColorStateList.valueOf(themeOf(c).ripple),
            base,gradient(c,radius,new int[]{WHITE}));
    }

    /** Soft, original gradient artwork. Its shaders only rebuild when bounds or phase change. */
    static final class Backdrop extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        private DayTheme theme;
        private Shader sky,highLight,leftLight,lowLight;

        Backdrop(Context context) {
            this(context,themeOf(context));
        }

        Backdrop(Context context,DayTheme theme) {
            super(context);
            this.theme=theme;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setTheme(DayTheme newTheme) {
            if(theme==newTheme)return;
            theme=newTheme;
            updateShaders(getWidth(),getHeight());
            invalidate();
        }

        @Override protected void onSizeChanged(int w,int h,int oldWidth,int oldHeight) {
            super.onSizeChanged(w,h,oldWidth,oldHeight);
            updateShaders(w,h);
        }

        private void updateShaders(float width,float height) {
            if(width<=0||height<=0)return;
            sky=new LinearGradient(0,0,width*.77f,height,new int[]{
                theme.skyTop,theme.skyMiddle,theme.skyBase
            },new float[]{0,.48f,1},Shader.TileMode.CLAMP);
            highLight=glow(width*.83f,height*.07f,width*1.06f,theme.highGlow);
            leftLight=glow(-width*.16f,height*.63f,width*1.27f,theme.sideGlow);
            lowLight=glow(width*.91f,height*.92f,width*1.02f,theme.lowGlow);
        }

        @Override protected void onDraw(Canvas canvas) {
            if(sky==null)return;
            drawLayer(canvas,sky);
            drawLayer(canvas,highLight);
            drawLayer(canvas,leftLight);
            drawLayer(canvas,lowLight);
            paint.setShader(null);
        }

        private void drawLayer(Canvas canvas,Shader shader) {
            paint.setShader(shader);
            canvas.drawRect(0,0,getWidth(),getHeight(),paint);
        }

        private static Shader glow(float x,float y,float radius,int color) {
            return new RadialGradient(x,y,Math.max(1,radius),new int[]{
                color,(color&0xffffff)|((color>>>24)/2<<24),color&0xffffff
            },new float[]{0,.41f,1},Shader.TileMode.CLAMP);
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
        private final DayTheme theme;
        private final float density;
        private final DashPathEffect dotted;
        private Shader atmosphere,orbFace,orbRim,progressTint;
        private float x,y,radius,phase,displayedProgress;
        private int goal;
        private boolean inViewport=true;
        private ValueAnimator ambience,progressAnimation;

        Orbit(Context context,boolean reduced) {
            this(context,reduced,themeOf(context));
        }

        Orbit(Context context,boolean reduced,DayTheme theme) {
            super(context);
            this.theme=theme;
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
            int luminousEdge=theme.dark?0x9cc2cdfd:0xfcf5fcff;
            int nebula=theme.highGlow&0x00ffffff;
            atmosphere=new RadialGradient(x,y,radius*1.79f,new int[]{
                nebula,nebula|0x30000000,nebula|0x64000000,nebula|0x26000000,nebula
            },new float[]{0,.36f,.61f,.81f,1},Shader.TileMode.CLAMP);
            orbFace=new RadialGradient(x-radius*.37f,y-radius*.48f,radius*1.66f,new int[]{
                theme.dark?0xff424c71:WHITE,theme.surface,theme.surfaceAlt,theme.dark?0xff151b2f:0xffb2c4d6
            },new float[]{0,.46f,.81f,1},Shader.TileMode.CLAMP);
            orbRim=new RadialGradient(x,y,radius,new int[]{
                0x00ffffff,0x00ffffff,0x72ffffff,luminousEdge
            },new float[]{0,.77f,.94f,1},Shader.TileMode.CLAMP);
            progressTint=new LinearGradient(x-radius,y+radius,x+radius,y-radius,
                theme.accent,theme.dark?0xff8acdc5:0xff5495a8,Shader.TileMode.CLAMP);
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
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private int drawableAlpha=255;

        Icon(Context c,String n,int col,int dp) {
            name=n;
            color=themeOf(c).foreground(col);
            size=Visuals.dp(c,dp);
            setBounds(0,0,size,size);
        }
        @Override public int getIntrinsicWidth() {
            return size;
        }
        @Override public int getIntrinsicHeight() {
            return size;
        }
        @Override public void setAlpha(int alpha) {
            if(drawableAlpha==alpha)return;
            drawableAlpha=alpha;
            invalidateSelf();
        }
        @Override public int getAlpha() {
            return drawableAlpha;
        }
        @Override public void setColorFilter(ColorFilter filter) {
            p.setColorFilter(filter);
            invalidateSelf();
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
            float side=Math.min(b.width(),b.height());
            c.translate(b.exactCenterX()-side/2,b.exactCenterY()-side/2);
            c.scale(side/24f,side/24f);
            p.setColor(color);
            p.setAlpha((color>>>24)*drawableAlpha/255);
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
                case "mind": {
                    Path eye=new Path();
                    eye.moveTo(2.5f,12);
                    eye.cubicTo(5.5f,7.7f,8.4f,6.5f,12,6.5f);
                    eye.cubicTo(15.6f,6.5f,18.5f,7.7f,21.5f,12);
                    eye.cubicTo(18.5f,16.3f,15.6f,17.5f,12,17.5f);
                    eye.cubicTo(8.4f,17.5f,5.5f,16.3f,2.5f,12);
                    eye.close();
                    c.drawPath(eye,p);
                    circ(c,12,12,2.35f);
                    break;
                }
                case "widgets":
                    rect(c,3.5f,3.5f,10.2f,10.2f,1.75f);
                    rect(c,13.8f,3.5f,20.5f,10.2f,1.75f);
                    rect(c,3.5f,13.8f,10.2f,20.5f,1.75f);
                    rect(c,13.8f,13.8f,20.5f,20.5f,1.75f);
                    break;
                case "up":line(c,6,15,12,9,18,15);
                break;
                case "down":line(c,6,9,12,15,18,9);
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
                case "moon": {
                    Path crescent=new Path();
                    crescent.moveTo(13.6f,3.6f);
                    crescent.cubicTo(10,6,9.7f,11.5f,12.9f,14.6f);
                    crescent.cubicTo(14.9f,16.5f,17.6f,17,20.1f,16.1f);
                    crescent.cubicTo(18.1f,19.9f,13.2f,21.7f,9.1f,19.6f);
                    crescent.cubicTo(4.9f,17.7f,3.2f,12.7f,5.2f,8.5f);
                    crescent.cubicTo(6.7f,5.5f,9.8f,3.5f,13.6f,3.6f);
                    crescent.close();
                    c.drawPath(crescent,p);
                    break;
                }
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
