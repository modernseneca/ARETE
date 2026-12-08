package org.arete.discipline;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class HealthPermissionsRationaleActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int space=Visuals.dp(this,24);
        body.setPadding(space,space,space,space);
        TextView title=new TextView(this);
        title.setText("Health data in ARETĒ");
        title.setTextSize(24);
        body.addView(title);
        TextView explanation=new TextView(this);
        explanation.setText("ARETĒ reads the steps, sleep and exercise totals you allow in Health Connect so it can show them on your daily dashboard. Samsung Health can provide these records through Health Connect.\n\nARETĒ uses the totals on this device, keeps them out of Cloudflare requests, and never writes health records. You can change or revoke these permissions in Health Connect.");
        explanation.setTextSize(16);
        explanation.setPadding(0,space/2,0,space/2);
        body.addView(explanation);
        Button done=new Button(this);
        done.setText("Done");
        done.setOnClickListener(view->finish());
        body.addView(done);
        ScrollView page=new ScrollView(this);
        page.addView(body);
        setContentView(page);
    }
}
