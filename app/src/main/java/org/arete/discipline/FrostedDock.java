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
    private Canvas sampleCanvas;
    private final int[] dockLocation=new int[2],viewLocation=new int[2];
    private final Rect destination=new Rect();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private boolean queued;
    FrostedDock(Context c,View backdrop,View content) {
        super(c);
        this.backdrop=backdrop;
        this.content=content;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // The dock surface remains light even when the captured content is dark.
        paint.setAlpha(112);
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
        destination.set(0,0,w,h);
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
            if(sample==null||sample.getWidth()!=w||sample.getHeight()!=h) {
                sample=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
                sampleCanvas=new Canvas(sample);
            }
            sample.eraseColor(Visuals.PAPER);
            int state=sampleCanvas.save();
            try {
                sampleCanvas.scale(w/(float)getWidth(),h/(float)getHeight());
                getLocationInWindow(dockLocation);
                sampleView(backdrop);
                sampleView(content);
            } finally {
                sampleCanvas.restoreToCount(state);
            }
        } catch(RuntimeException error) {
            sample=null;
            sampleCanvas=null;
        }
        invalidate();
    }
    private void sampleView(View view) {
        view.getLocationInWindow(viewLocation);
        int state=sampleCanvas.save();
        try {
            sampleCanvas.translate(viewLocation[0]-dockLocation[0],viewLocation[1]-dockLocation[1]);
            view.draw(sampleCanvas);
        } finally {
            sampleCanvas.restoreToCount(state);
        }
    }
    @Override protected void onDraw(Canvas canvas) {
        if(sample!=null)canvas.drawBitmap(sample,null,destination,paint);
    }
    @Override protected void onDetachedFromWindow() {
        sample=null;
        sampleCanvas=null;
        super.onDetachedFromWindow();
    }
}
