package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A translucent glass surface composed directly over the live screen. */
final class FrostedDock extends View {
    private static final float[] TINT_STOPS={0f,.52f,1f};
    private final Paint surface=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds=new RectF();
    private final float density;
    private float radius;
    private boolean night;

    FrostedDock(Context context) {
        super(context);
        density=context.getResources().getDisplayMetrics().density;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void setNight(boolean night) {
        if(this.night==night)return;
        this.night=night;
        updateGlass();
        invalidate();
    }

    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        float inset=edge.getStrokeWidth()/2f;
        bounds.set(inset,inset,width-inset,height-inset);
        radius=Math.min(24*density,bounds.height()/2f);
        updateGlass();
    }

    private void updateGlass() {
        if(bounds.isEmpty())return;
        int[] tint=night
            ?new int[]{0xcc263447,0xae172334,0xc718243a}
            :new int[]{0xcaf8fcff,0xa9eaf3fa,0xc6f1f4fb};
        int[] rim=night
            ?new int[]{0x85d3e6fb,0x56acc4de,0x3785a0c4}
            :new int[]{0xf0ffffff,0x96ffffff,0xa6b7c9de};
        surface.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right*.4f,bounds.bottom,
            tint,TINT_STOPS,Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right,bounds.bottom,
            rim,TINT_STOPS,Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        if(bounds.isEmpty())return;
        canvas.drawRoundRect(bounds,radius,radius,surface);
        canvas.drawRoundRect(bounds,radius,radius,edge);
    }
}
