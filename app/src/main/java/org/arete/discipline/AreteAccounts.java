package org.arete.discipline;

import android.content.Context;
import android.content.res.Resources;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** The ARETĒ project owns this session. Firebase manages its credentials. */
final class AreteAccounts {
    private static final String FIREBASE_NAME="arete-accounts";

    private AreteAccounts() {}

    static synchronized FirebaseAuth auth(Context context) {
        Context appContext=context.getApplicationContext();
        for(FirebaseApp app:FirebaseApp.getApps(appContext)) {
            if(FIREBASE_NAME.equals(app.getName()))return FirebaseAuth.getInstance(app);
        }
        String appId=config(context,"arete_auth_app_id");
        String apiKey=config(context,"arete_auth_api_key");
        String projectId=config(context,"arete_auth_project_id");
        if(appId.isEmpty()||apiKey.isEmpty()||projectId.isEmpty())return null;
        FirebaseOptions options=new FirebaseOptions.Builder()
            .setApplicationId(appId).setApiKey(apiKey).setProjectId(projectId).build();
        return FirebaseAuth.getInstance(FirebaseApp.initializeApp(appContext,options,FIREBASE_NAME));
    }

    static String googleClient(Context context) {
        return config(context,"arete_auth_google_client_id");
    }

    private static String config(Context context,String key) {
        Resources resources=context.getResources();
        int id=resources.getIdentifier(key,"string",context.getPackageName());
        return id==0?"":resources.getString(id).trim();
    }

    static FirebaseUser verifiedUser(Context context) {
        FirebaseAuth auth=auth(context);
        FirebaseUser user=auth==null?null:auth.getCurrentUser();
        return user!=null&&user.isEmailVerified()?user:null;
    }

    static String displayName(Context context) {
        FirebaseUser user=verifiedUser(context);
        if(user==null)return "";
        String name=user.getDisplayName();
        return name==null?"":name.trim();
    }
}
