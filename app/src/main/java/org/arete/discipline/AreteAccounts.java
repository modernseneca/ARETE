package org.arete.discipline;

import android.content.Context;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.TaskCompletionSource;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/** The ARETĒ project owns this session. Firebase manages its credentials. */
final class AreteAccounts {
    private static final String FIREBASE_NAME="arete-accounts";
    private static Task<Boolean> pendingDeletion;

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

    static boolean isCurrent(FirebaseAuth auth, FirebaseUser expected) {
        FirebaseUser current=auth==null?null:auth.getCurrentUser();
        return current!=null&&expected!=null&&current.getUid().equals(expected.getUid());
    }

    static synchronized Task<Boolean> pendingDeletion() {
        if(pendingDeletion!=null&&pendingDeletion.isComplete())pendingDeletion=null;
        return pendingDeletion;
    }

    /** Completes after Firebase deletes the account and its private avatar is removed. */
    static synchronized Task<Boolean> delete(Context context, FirebaseUser expected) {
        Context app=context.getApplicationContext();
        FirebaseAuth auth=auth(app);
        if(!isCurrent(auth,expected))return Tasks.forException(new IllegalStateException("Aretē account changed"));
        if(pendingDeletion()!=null)return Tasks.forException(new IllegalStateException("Deletion already in progress"));
        String owner=ProfileUi.identity(expected);
        TaskCompletionSource<Boolean> result=new TaskCompletionSource<>();
        pendingDeletion=result.getTask();
        expected.delete().addOnCompleteListener(remote->{
            if(!remote.isSuccessful()) {
                Exception error=remote.getException();
                result.setException(error==null?new IllegalStateException("Account deletion was interrupted"):error);
                return;
            }
            // Clear private suggestions and the unfinished draft only after confirmed deletion.
            if(auth.getCurrentUser()==null||isCurrent(auth,expected)) {
                AuraMemory.clear(app);
                PlannerDraft.clear(app);
            }
            ProfileUi.removePhoto(app,owner,removed->{
                // A different account may have signed in while the server request was pending.
                if(auth.getCurrentUser()==null)clearCredentialState(app,()->{});
                result.setResult(removed);
            });
        });
        return result.getTask();
    }

    static void clearCredentialState(Context context,Runnable completed) {
        Handler main=new Handler(Looper.getMainLooper());
        try {
            CredentialManager.create(context.getApplicationContext()).clearCredentialStateAsync(
                new ClearCredentialStateRequest(),null,main::post,
                new CredentialManagerCallback<Void,ClearCredentialException>() {
                    @Override public void onResult(Void unused) {completed.run();}
                    @Override public void onError(ClearCredentialException error) {completed.run();}
                });
        } catch(RuntimeException unavailable) {
            completed.run();
        }
    }
}
