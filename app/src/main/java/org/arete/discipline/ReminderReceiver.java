package org.arete.discipline;
import android.content.*;
import android.widget.Toast;
public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c,Intent i) {
        if(ReminderScheduler.SNOOZE_ACTION.equals(i.getAction())) {
            boolean snoozed=ReminderScheduler.snooze(c,i.getStringExtra(ReminderAlertActivity.KEY),
                i.getLongExtra(ReminderScheduler.DELIVERY,0));
            Toast.makeText(c,snoozed?"Snoozed for 10 minutes":"This reminder is no longer available",
                Toast.LENGTH_SHORT).show();
        } else ReminderScheduler.fire(c);
    }
}
