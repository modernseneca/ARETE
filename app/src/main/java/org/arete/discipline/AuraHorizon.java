package org.arete.discipline;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** An Aretē sunrise in the Mist palette. Only the light changes, never the layout. */
final class AuraHorizon extends AmbientArtView {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.DITHER_FLAG);
    private final Path disk=new Path();
    private final Shader sky=new LinearGradient(8,0,35,45,
        new int[]{0xff939ffd,0xff7461cf,0xff4c407e},null,Shader.TileMode.CLAMP);
    private final Shader light=new RadialGradient(22,21,21,
        new int[]{0xfffee0bc,0xb1ffaccb,0x00cb8eff},null,Shader.TileMode.CLAMP);
    private final Shader sun=new LinearGradient(0,12,0,24,0xffffffff,0xfff9e6e1,Shader.TileMode.CLAMP);
    AuraHorizon(CalendarActivity host) {
        super(host,host.motion());
        disk.addArc(12,12,32,32,180,180);
        disk.close();
        p.setStrokeCap(Paint.Cap.ROUND);
    }
    @Override void drawArt(Canvas c,double seconds) {
        int saved=c.save();
        float scale=Math.min(getWidth(),getHeight())/44f;
        c.translate((getWidth()-scale*44)/2,(getHeight()-scale*44)/2);
        c.scale(scale,scale);
        p.setShader(sky);
        p.setAlpha(255);
        c.drawCircle(22,22,22,p);
        p.setShader(light);
        p.setAlpha((int)(181+34*Math.sin(seconds*.82)));
        c.drawCircle(22,22,22,p);
        p.setShader(sun);
        p.setAlpha(255);
        c.drawPath(disk,p);
        p.setShader(null);
        p.setColor(0xfff8f6ff);
        p.setStrokeWidth(2);
        c.drawLine(9,24.5f,35,24.5f,p);
        p.setAlpha(196);
        c.drawLine(15,28.5f,30,28.5f,p);
        p.setAlpha(133);
        c.drawLine(19,32.5f,24,32.5f,p);
        c.restoreToCount(saved);
    }
}