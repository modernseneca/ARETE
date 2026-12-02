package org.arete.discipline;
import android.content.*;
public class RescheduleReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        ReminderScheduler.refresh(c);
    }
}
