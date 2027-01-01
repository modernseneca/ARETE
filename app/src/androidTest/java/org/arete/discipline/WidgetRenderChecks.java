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
        if(registered.size()!=9)throw new AssertionError("Unexpected widget count "+registered);
        for(MistWidgets.Kind k:MistWidgets.Kind.values()) {
            if(!registered.contains(new ComponentName(c,k.type)))throw new AssertionError("Missing "+k.key);
            for(int sample=0;sample<10;sample++) {
                boolean preview=sample<2||sample>=4,dark=sample%2==1;
                int w=sample>=6?350:sample<2?k.width:k==MistWidgets.Kind.HABIT?118:k==MistWidgets.Kind.BRIEF?114:234;
                int h=sample>=8?222:sample>=6?330:sample<2?k.height:k.height>100?121:52;
                ZonedDateTime now=ZonedDateTime.now();
                if(preview)now=now.withHour(dark ? 19 : 9).withMinute(0);
                RemoteViews rv=MistWidgets.render(c,-8000-k.ordinal(),k,now,dark,w,h,preview);
                FutureTask<Bitmap> draw=new FutureTask<>(()->{
                    View view=rv.apply(c,new FrameLayout(c));
                    float dp=c.getResources().getDisplayMetrics().density;
                    int x=Math.round(w*dp),y=Math.round(h*dp);
                    view.measure(View.MeasureSpec.makeMeasureSpec(x,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(y,View.MeasureSpec.EXACTLY));
                    view.layout(0,0,x,y);
                    if(k==MistWidgets.Kind.WEEK||k==MistWidgets.Kind.TASKS) {
                        for(int button : new int[]{R.id.mist_action_add,R.id.mist_action_call}) {
                            View v=view.findViewById(button);
                            android.graphics.Rect area=new android.graphics.Rect();
                            if(!v.getLocalVisibleRect(area)||area.height()<Math.round(42*dp)||area.width()<Math.round(85*dp))
                                throw new AssertionError(k.key+" action clipped at "+w+" x "+h+" "+area);
                        }
                    }
                    if(k==MistWidgets.Kind.WEEK) {
                        android.widget.LinearLayout list=view.findViewById(R.id.mist_week_rows);
                        if(preview&&list.getChildCount()!=(h>=310?5:h>=222?3:1))
                            throw new AssertionError("Agenda did not adapt at "+h);
                        View day=view.findViewById(R.id.mist_date_2);
                        if(day.getWidth()!=day.getHeight() || day.getWidth()<dp*27)
                            throw new AssertionError("Distorted date");
                        if(list.getChildAt(0).getHeight()<dp*26)throw new AssertionError("Empty agenda row");
                    }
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
