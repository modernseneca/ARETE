package org.arete.discipline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** A translucent surface with a milled rim, drawn over the live page. */
final class FrostedDock extends View {
    private static final float[] TINT_STOPS={0f,.44f,1f};
    private static final float[] SHEEN_STOPS={0f,.28f,.75f,1f};
    private final Paint surface=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint reflection=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds=new RectF(),innerRim=new RectF();
    private final float density;
    private float radius;
    private boolean night;

    FrostedDock(Context context) {
        super(context);
        density=context.getResources().getDisplayMetrics().density;
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(.95f*density);
        reflection.setStyle(Paint.Style.STROKE);
        reflection.setStrokeWidth(.66f*density);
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
        innerRim.set(bounds);
        innerRim.inset(1.65f*density,1.65f*density);
        radius=Math.min(26*density,bounds.height()/2f);
        updateGlass();
    }

    private void updateGlass() {
        if(bounds.isEmpty())return;
        int[] tint=night
            ?new int[]{0xba2a292e,0xb11d2425,0xce1c1d1d}
            :new int[]{0xe5f8fbfc,0xb8eaf5f7,0xd3eef0fc};
        int[] rim=night
            ?new int[]{0x93d6f5ed,0x71a4c6c2,0x6ac2b7df}
            :new int[]{0xffffffff,0xc9f7ffff,0x9d9099b6};
        int[] glints=night
            ?new int[]{0x12eeffff,0x5bb8e4d7,0x00b7cfe0,0x29c1baee}
            :new int[]{0x34ffffff,0xe0ffffff,0x18ffffff,0x5eafa5cd};
        surface.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right*.62f,bounds.bottom,
            tint,TINT_STOPS,Shader.TileMode.CLAMP));
        edge.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right*.72f,bounds.bottom,
            rim,TINT_STOPS,Shader.TileMode.CLAMP));
        reflection.setShader(new LinearGradient(bounds.left,bounds.top,bounds.right,bounds.bottom*.64f,
            glints,SHEEN_STOPS,Shader.TileMode.CLAMP));
        sheen.setShader(new LinearGradient(0,bounds.top,0,bounds.top+bounds.height()*.53f,
            night?0x11e4f5f9:0x59ffffff,0x00ffffff,Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas canvas) {
        if(bounds.isEmpty())return;
        canvas.drawRoundRect(bounds,radius,radius,surface);
        canvas.drawRoundRect(bounds,radius,radius,sheen);
        canvas.drawRoundRect(bounds,radius,radius,edge);
        float innerRadius=Math.max(0,radius-1.65f*density);
        canvas.drawRoundRect(innerRim,innerRadius,innerRadius,reflection);
    }
}
