package org.arete.discipline;
import android.content.Context;
import android.graphics.*;
import android.os.Build;
import android.view.View;
/** A downsampled live sample of the underlying scroll content, clipped by the parent pill.
* No recursive capture: only the independent background and scroll views are drawn. */
final class FrostedDock extends View {
    private final View backdrop,content;
    private Bitmap sample;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private boolean queued;
    FrostedDock(Context c,View backdrop,View content) {
        super(c);
        this.backdrop=backdrop;
        this.content=content;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        if(Build.VERSION.SDK_INT>=31)setRenderEffect(RenderEffect.createBlurEffect(Visuals.dp(c,11),Visuals.dp(c,11),Shader.TileMode.CLAMP));
    }
    void refresh() {
        if(queued)return;
        queued=true;
        postOnAnimation(()-> {
            queued=false;capture();
        });
    }
    @Override protected void onSizeChanged(int w,int h,int oldw,int oldh) {
        super.onSizeChanged(w,h,oldw,oldh);
        refresh();
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        refresh();
    }
    private void capture() {
        if(!isAttachedToWindow()||!isShown()||getWidth()<1||getHeight()<1)return;
        int w=Math.max(1,getWidth()/5),h=Math.max(1,getHeight()/5);
        try {
            Bitmap next=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            next.eraseColor(Visuals.PAPER);
            Canvas c=new Canvas(next);
            c.scale(w/(float)getWidth(),h/(float)getHeight());
            int[] self=new int[2],other=new int[2];
            getLocationInWindow(self);
            for(View v:new View[] {
                backdrop,content
            }) {
                v.getLocationInWindow(other);
                c.save();
                c.translate(other[0]-self[0],other[1]-self[1]);
                v.draw(c);
                c.restore();
            }
            sample=next;
            invalidate();
        }
        catch(RuntimeException e) {
            sample=null;
            invalidate();
        }
    }
    @Override protected void onDraw(Canvas c) {
        if(sample!=null&&!sample.isRecycled())c.drawBitmap(sample,null,new Rect(0,0,getWidth(),getHeight()),paint);
    }
    @Override protected void onDetachedFromWindow() {
        sample=null;
        super.onDetachedFromWindow();
    }
}
