package org.arete.discipline;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.PathInterpolator;

/** Original ambient artwork and dot-matrix lettering for the plan card. */
final class LifeArtwork {
    private LifeArtwork() {}

    static final class Background extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
        private Shader[] scene,previous;
        private ValueAnimator transition;
        private int fade=255;
        private boolean night;

        Background(Context context,boolean night) {
            super(context);
            this.night=night;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setNight(boolean dark,boolean animate) {
            if(night==dark)return;
            if(transition!=null)transition.cancel();
            previous=animate?scene:null;
            night=dark;
            scene=scene(getWidth(),getHeight());
            if(previous!=null&&scene!=null) {
                transition=ValueAnimator.ofInt(0,255);
                transition.setDuration(320);
                transition.setInterpolator(new PathInterpolator(.22f,.76f,.19f,1));
                transition.addUpdateListener(value-> {
                    fade=(Integer)value.getAnimatedValue();
                    invalidate();
                });
                transition.addListener(new AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(Animator animation) {
                        previous=null;
                        transition=null;
                        invalidate();
                    }
                });
                transition.start();
            }
            invalidate();
        }

        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
            if(transition!=null)transition.cancel();
            scene=scene(w,h);
        }

        @Override protected void onDetachedFromWindow() {
            if(transition!=null)transition.cancel();
            super.onDetachedFromWindow();
        }

        private Shader[] scene(float width,float height) {
            if(width<=0||height<=0)return null;
            int[] colors=night?new int[]{0xff101326,0xff161d36,0xff20233f}:
                new int[]{0xfffafaff,0xfff3f4ff,0xffe9edfb};
            return new Shader[]{
                new LinearGradient(0,0,width*.55f,height,colors,new float[]{0,.57f,1},Shader.TileMode.CLAMP),
                halo(width*.98f,height*.22f,width*.98f,night?0x916140a0:0x99d7cbfa),
                halo(width*.05f,height*.55f,width*.95f,night?0x65275292:0x9abedffa),
                halo(width*.91f,height*.97f,width*1.2f,night?0x60394692:0xb8d8d3fa)
            };
        }

        private Shader halo(float x,float y,float size,int color) {
            int transparent=color&0x00ffffff;
            int feather=transparent|((color>>>25)<<24);
            return new RadialGradient(x,y,size,new int[]{color,feather,transparent},
                new float[]{0,.46f,1},Shader.TileMode.CLAMP);
        }

        @Override protected void onDraw(Canvas canvas) {
            if(scene==null)return;
            if(previous==null) {
                drawScene(canvas,scene);
            } else {
                drawScene(canvas,previous);
                int layer=canvas.saveLayerAlpha(0,0,getWidth(),getHeight(),fade);
                drawScene(canvas,scene);
                canvas.restoreToCount(layer);
            }
        }

        private void drawScene(Canvas canvas,Shader[] scene) {
            for(Shader layer:scene) {
                paint.setShader(layer);
                canvas.drawRect(0,0,getWidth(),getHeight(),paint);
            }
            paint.setShader(null);
        }
    }

    static final class PlanMark extends View {
        private static final String[][] GLYPHS={
            {"10001","11001","10101","10011","10001","10001","10001"},
            {"11111","10000","10000","11110","10000","10000","11111"},
            {"10001","10001","10001","10101","10101","11011","10001"},
            {"11110","10001","10001","11110","10000","10000","10000"},
            {"10000","10000","10000","10000","10000","10000","11111"},
            {"01110","10001","10001","11111","10001","10001","10001"}
        };
        private static final int[] NEW={0,1,2}, PLAN={3,4,5,0};
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);

        PlanMark(Context context,int color) {
            super(context);
            paint.setColor(color);
            setContentDescription("New Plan");
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        }

        @Override protected void onDraw(Canvas canvas) {
            float pitch=Math.min(getHeight()/18f,getWidth()/27f);
            float top=getHeight()/2f-7.5f*pitch;
            word(canvas,NEW,top,pitch);
            word(canvas,PLAN,top+9*pitch,pitch);
        }

        private void word(Canvas canvas,int[] letters,float top,float pitch) {
            float start=(getWidth()-(letters.length*6-2)*pitch)/2;
            for(int glyph=0;glyph<letters.length;glyph++) {
                float left=start+glyph*6*pitch;
                for(int row=0;row<7;row++) {
                    for(int col=0;col<5;col++) {
                        if(GLYPHS[letters[glyph]][row].charAt(col)=='1') {
                            canvas.drawCircle(left+col*pitch,top+row*pitch,pitch*.25f,paint);
                        }
                    }
                }
            }
        }
    }
}
