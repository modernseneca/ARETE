package org.arete.discipline;

import android.app.Activity;
import android.os.Bundle;

public final class HealthPermissionsRationaleActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        AreteAboutActivity.openPrivacyPolicy(this);
        finish();
    }
}
