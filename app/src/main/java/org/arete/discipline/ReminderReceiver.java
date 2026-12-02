package org.arete.discipline;
import android.content.*;
public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        ReminderScheduler.fire(c);
    }
}
