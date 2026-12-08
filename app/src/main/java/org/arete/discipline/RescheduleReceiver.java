package org.arete.discipline;
import android.content.*;
public class RescheduleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        new Store(c).sync();
        if(AlarmOptions.enabled(c,AlarmOptions.LINKED))LinkedAlarmJob.update(c);
        LauncherWidgets.refreshBroadcast(c,goAsync());
    }
}
