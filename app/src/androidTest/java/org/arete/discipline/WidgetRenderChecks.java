package org.arete.discipline;

import android.app.Instrumentation;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import java.io.FileOutputStream;
import java.time.ZonedDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.FutureTask;

/** Inflate the same RemoteViews that Android receives. No production sample records are installed. */
final class WidgetRenderChecks {
    static void run(Instrumentation test) throws Exception {
        Context c=test.getTargetContext();
        Set<ComponentName> registered=new HashSet<>();
        for(AppWidgetProviderInfo info:AppWidgetManager.getInstance(c).getInstalledProviders())
            if(info.provider.getPackageName().equals(c.getPackageName()))registered.add(info.provider);
        if(registered.size()!=8)throw new AssertionError("Unexpected widget count "+registered);
        for(MistWidgets.Kind k:MistWidgets.Kind.values()) {
            if(!registered.contains(new ComponentName(c,k.type)))throw new AssertionError("Missing "+k.key);
            for(int sample=0;sample<4;sample++) {
                boolean preview=sample<2,dark=sample%2==1;
                int w=preview?k.width:k==MistWidgets.Kind.HABIT?118:234;
                int h=preview?k.height:k.height>90?121:50;
                ZonedDateTime now=ZonedDateTime.now();
                if(preview)now=now.withHour(19).withMinute(0);
                RemoteViews rv=MistWidgets.render(c,-8000-k.ordinal(),k,now,dark,w,h,preview);
                FutureTask<Bitmap> draw=new FutureTask<>(()->{
                    View view=rv.apply(c,new FrameLayout(c));
                    float dp=c.getResources().getDisplayMetrics().density;
                    int x=Math.round(w*dp),y=Math.round(h*dp);
                    view.measure(View.MeasureSpec.makeMeasureSpec(x,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(y,View.MeasureSpec.EXACTLY));
                    view.layout(0,0,x,y);
                    Bitmap b=Bitmap.createBitmap(x,y,Bitmap.Config.ARGB_8888);
                    view.draw(new Canvas(b));
                    return b;
                });
                test.runOnMainSync(draw);
                Bitmap image=draw.get();
                if(image.getPixel(image.getWidth()/2,image.getHeight()/2)==0)throw new AssertionError("Empty "+k.key);
                try(FileOutputStream out=c.openFileOutput("widget_"+k.key+"_"+sample+".png",Context.MODE_PRIVATE)) {
                    image.compress(Bitmap.CompressFormat.PNG,100,out);
                }
                image.recycle();
            }
        }
    }
}
