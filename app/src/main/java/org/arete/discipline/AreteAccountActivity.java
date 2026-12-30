package org.arete.discipline;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Patterns;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.CustomCredential;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.android.gms.tasks.Task;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.firebase.auth.UserInfo;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

public final class AreteAccountActivity extends Activity {
    private static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    private static final String EXTRA_ONBOARDING="org.arete.discipline.extra.ONBOARDING";
    private static final long VERIFY_EMAIL_INTERVAL_MS=60_000;
    private static final String RESET_STATUS="If an account uses this email, you’ll receive a reset link.";
    private static final String DELETION_URL="https://modernseneca.github.io/ARETE/delete-account/";
    private static final String CLEAR_DEVICE_DATA="To erase device data, open Android Settings → Apps → Areté → Storage → Clear data.";
    private final Executor main=command->new Handler(Looper.getMainLooper()).post(command);
    private final FirebaseAuth.AuthStateListener authChanged=unused->renderIfSessionChanged();
    private FirebaseAuth auth;
    private CancellationSignal googleRequest;
    private LinearLayout page;
    private EditText email,password;
    private TextView notice,signIn,signUp,reset,checkEmail,resend,signOut,deleteAccount,loginTab,createTab,continueButton;
    private View google;
    private String emailDraft="",status="",renderedSession="";
    private boolean busy,creating,dark,onboarding;
    private long lastVerificationSent;
    private int ink,muted,accent,panel,outline;

    static void open(Context context) {
        context.startActivity(new Intent(context,AreteAccountActivity.class));
    }

    static Intent onboarding(Context context) {
        return new Intent(context,AreteAccountActivity.class).putExtra(EXTRA_ONBOARDING,true);
    }

    static String displayName(Context context) {return AreteAccounts.displayName(context);}

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        onboarding=getIntent().getBooleanExtra(EXTRA_ONBOARDING,false);
        if(saved!=null) {
            emailDraft=saved.getString("email","");
            creating=saved.getBoolean("creating");
            lastVerificationSent=saved.getLong("verificationSent");
            if(onboarding)status=saved.getString("notice","");
        }
        auth=AreteAccounts.auth(this);
        if(auth!=null)auth.useAppLanguage();
        render(onboarding&&saved==null);
        Task<Boolean> deletion=AreteAccounts.pendingDeletion();
        if(deletion!=null)observeDeletion(deletion,user(),true);
    }

    @Override protected void onStart() {
        super.onStart();
        if(auth!=null)auth.addAuthStateListener(authChanged);
    }

    @Override protected void onResume() {
        super.onResume();
        FirebaseUser signedIn=user();
        if(signedIn!=null&&!signedIn.isEmailVerified()&&!busy) {
            signedIn.reload().addOnSuccessListener(main,unused->renderIfSessionChanged());
        }
    }

    @Override protected void onStop() {
        if(auth!=null)auth.removeAuthStateListener(authChanged);
        super.onStop();
    }

    @Override protected void onDestroy() {
        if(googleRequest!=null)googleRequest.cancel();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("email",email==null?emailDraft:email.getText().toString().trim());
        state.putBoolean("creating",creating);
        state.putLong("verificationSent",lastVerificationSent);
        if(onboarding&&!busy)state.putString("notice",status);
        super.onSaveInstanceState(state);
    }

    private FirebaseUser user() {return auth==null?null:auth.getCurrentUser();}

    private String session() {
        FirebaseUser user=user();
        return user==null?"":user.getUid()+":"+user.isEmailVerified();
    }

    private boolean active() {return !isFinishing()&&!isDestroyed();}

    private void renderIfSessionChanged() {
        if(active()&&!busy&&!session().equals(renderedSession))render(true);
    }

    private void render(boolean animate) {
        renderedSession=session();
        int mode=getSharedPreferences("arete_appearance",MODE_PRIVATE).getInt("mode",0);
        dark=mode==2||mode==0&&DayTheme.current().dark;
        ink=dark?0xfff4f3ff:0xff1b1d35;
        muted=dark?0xffb2bbd7:0xff4d5673;
        accent=dark?0xffddd3ff:0xff42347f;
        panel=dark?0xff1a203b:0xfffcfcff;
        outline=dark?0xff3b456b:0xffced4eb;
        int start=dark?0xff11162c:0xfff8f9ff;
        int end=dark?0xff24243d:0xffe2e9ff;
        if(onboarding) {
            dark=true;
            ink=0xfffff7f2;
            muted=0xffe1dcef;
            accent=0xffdaebff;
            panel=0xaa18243e;
            outline=0xff8796b8;
            start=end=0xff181f38;
        }
        boolean edgeToEdgeWelcome=onboarding&&Build.VERSION.SDK_INT>=30;
        getWindow().setStatusBarColor(edgeToEdgeWelcome?Color.TRANSPARENT:start);
        getWindow().setNavigationBarColor(edgeToEdgeWelcome?Color.TRANSPARENT:end);
        if(edgeToEdgeWelcome)getWindow().setNavigationBarContrastEnforced(false);

        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        if(Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((view,insets)->{
                Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|
                    WindowInsets.Type.ime());
                view.setPadding(safe.left,safe.top,safe.right,safe.bottom);
                return insets;
            });
        }
        if(!onboarding)scroll.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end}));
        FrameLayout center=new FrameLayout(this);
        page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22),dp(22),dp(22),dp(30));
        page.setFocusableInTouchMode(true);
        int width=Math.min(getResources().getDisplayMetrics().widthPixels,dp(460));
        center.addView(page,new FrameLayout.LayoutParams(width,FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.TOP|Gravity.CENTER_HORIZONTAL));
        scroll.addView(center);

        email=password=null;
        signIn=signUp=reset=checkEmail=resend=signOut=deleteAccount=loginTab=createTab=continueButton=null;
        google=null;
        if(onboarding)add(actionLink("Back to name",this::finish,Gravity.START),0);
        else add(button("Back to ARETĒ",false,this::finish),0);
        FirebaseUser user=user();
        String title=user!=null?"Your account":onboarding?"Make it yours":creating?"Create an account":"Sign in to ARETĒ";
        TextView heading=label(title,onboarding?36:32,ink,true);
        if(Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);
        add(heading,onboarding?16:26);
        notice=label("",14,muted,false);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        showStatus(status);
        add(notice,9);
        if(auth==null) {
            add(label("Account sign-in is unavailable in this build. You can still use ARETĒ on this device.",16,muted,false),12);
        } else if(user==null) {
            signInForm();
        } else {
            profile(user);
        }
        if(onboarding&&user==null) {
            continueButton=actionLink("Continue on this device",this::completeOnboarding,Gravity.CENTER);
            add(continueButton,10);
        }
        if(!onboarding)add(actionLink("Account deletion help",this::openDeletionHelp,Gravity.CENTER),8);
        if(onboarding) {
            FrameLayout surface=new FrameLayout(this);
            setFullScreenLayer(surface,new WelcomeArt(this,true));
            setFullScreenLayer(surface,scroll);
            setContentView(surface);
        } else {
            setContentView(scroll);
        }
        updateSystemBars();
        page.requestFocus();
        setControlsEnabled(!busy);
        if(animate&&motionEnabled()) {
            page.setAlpha(.5f);
            page.setTranslationY(dp(10));
            page.animate().alpha(1).translationY(0).setDuration(220).start();
        }
    }

    private void setFullScreenLayer(FrameLayout surface,View child) {
        surface.addView(child,new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private boolean motionEnabled() {
        if(!ValueAnimator.areAnimatorsEnabled())return false;
        if(!onboarding)return true;
        Store store=new Store(this);
        return !store.data.optBoolean("reducedMotion")&&!store.data.optBoolean("batterySaver");
    }

    private void updateSystemBars() {
        if(Build.VERSION.SDK_INT>=30) {
            WindowInsetsController window=getWindow().getInsetsController();
            int light=WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS|
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            if(window!=null)window.setSystemBarsAppearance(dark?0:light,light);
        } else {
            getWindow().getDecorView().setSystemUiVisibility(dark?0:
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }
    }

    private void signInForm() {
        if(onboarding)add(accountModeSwitch(),18);
        if((onboarding||!creating)&&!AreteAccounts.googleClient(this).isEmpty()) {
            google=onboarding?onboardingGoogleButton():googleButton();
            LinearLayout.LayoutParams googleSize=onboarding
                ?new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT)
                :new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,dp(50));
            googleSize.topMargin=dp(onboarding?18:4);
            googleSize.gravity=Gravity.CENTER_HORIZONTAL;
            page.addView(google,googleSize);
            add(label(onboarding?"Or continue with email":"Or sign in with email",13,muted,true),18);
        }
        email=field("Email address",emailDraft,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        password=field("Password","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);
        password.setAutofillHints(creating?"newPassword":View.AUTOFILL_HINT_PASSWORD);
        password.setSaveEnabled(false);
        if(creating) {
            add(label("Use at least 8 characters. We’ll send a link to verify your email.",13,muted,false),8);
            signIn=button(onboarding?"Create account with email":"Create account",true,()->emailSignIn(true));
            if(!onboarding)signUp=button("Back to sign in",false,()->switchMode(false));
        } else {
            signIn=button("Sign in with email",true,()->emailSignIn(false));
            if(!onboarding)signUp=button("Create an account",false,()->switchMode(true));
            reset=onboarding?actionLink("Forgot password?",this::resetPassword,Gravity.CENTER)
                :button("Forgot password?",false,this::resetPassword);
        }
        add(signIn,16);
        if(signUp!=null)add(signUp,9);
        if(reset!=null)add(reset,9);
    }

    private LinearLayout accountModeSwitch() {
        LinearLayout group=new LinearLayout(this);
        group.setPadding(dp(4),dp(4),dp(4),dp(4));
        group.setBackground(fill(0x8d131d35,outline));
        loginTab=button("Sign in",!creating,()->switchMode(false));
        createTab=button("Create account",creating,()->switchMode(true));
        loginTab.setSelected(!creating);
        createTab.setSelected(creating);
        group.addView(loginTab,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
        LinearLayout.LayoutParams next=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1);
        next.setMarginStart(dp(5));
        group.addView(createTab,next);
        return group;
    }

    private View onboardingGoogleButton() {
        LinearLayout button=new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(12),dp(8),dp(12),dp(8));
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(Color.WHITE);
        shape.setStroke(dp(1),0xff747775);
        shape.setCornerRadius(dp(30));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x14000000),shape,null));
        button.setContentDescription("Continue with Google");
        button.setFocusable(true);
        button.setOnClickListener(view->googleSignIn());
        button.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View view,AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(view,info);
                info.setClassName("android.widget.Button");
            }
        });
        ImageView mark=new ImageView(this);
        mark.setImageResource(R.drawable.arete_google_mark);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        button.addView(mark,new LinearLayout.LayoutParams(dp(18),dp(18)));
        TextView title=label("Continue with Google",14,0xff1f1f1f,true);
        title.setTypeface(getResources().getFont(R.font.arete_google_sans));
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams titleSize=new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        titleSize.setMarginStart(dp(10));
        button.addView(title,titleSize);
        return button;
    }

    private ImageButton googleButton() {
        ImageButton view=new ImageButton(this);
        view.setContentDescription("Sign in with Google");
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImageResource(dark?R.drawable.arete_google_dark:R.drawable.arete_google_light);
        view.setBackgroundColor(Color.TRANSPARENT);
        view.setPadding(0,0,0,0);
        view.setOnClickListener(v->googleSignIn());
        view.setFocusable(true);
        return view;
    }

    private void profile(FirebaseUser user) {
        String name=user.getDisplayName();
        if(name!=null&&!name.trim().isEmpty())add(label(name,22,ink,true),8);
        String address=user.getEmail();
        if(address!=null)add(label(address,16,ink,false),5);
        if(user.isEmailVerified()) {
            add(label("Email verified",14,accent,true),14);
        } else {
            add(label("Open the verification link sent to your email, then return here.",16,muted,false),14);
            checkEmail=button("I verified my email",!onboarding,()->checkVerification(user));
            resend=button("Send verification email again",false,()->sendVerification(user));
            add(checkEmail,16);
            add(resend,8);
        }
        if(onboarding) {
            continueButton=button("Continue to ARETĒ",true,this::completeOnboarding);
            add(continueButton,16);
        }
        signOut=button("Sign out",false,this::signOut);
        add(signOut,16);
        if(!onboarding) {
            deleteAccount=button("Delete account",false,()->confirmDeletion(user));
            deleteAccount.setTextColor(dark?0xffffafb6:0xff9d2938);
            add(deleteAccount,10);
        }
    }

    private void openDeletionHelp() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(DELETION_URL)));
        } catch(ActivityNotFoundException unavailable) {
            showStatus("Open "+DELETION_URL+" in a web browser for account deletion help.");
        }
    }

    private void confirmDeletion(FirebaseUser expected) {
        if(!sameUser(expected)) {deletionAccountChanged();return;}
        String email=expected.getEmail();
        String identity=email==null||email.isEmpty()?"your signed-in account":email;
        accountDialog("Delete your ARETĒ account?")
            .setMessage("This permanently deletes the ARETĒ account for "+identity+" and removes its profile photo from this device. "
                +"Your device-only planner, calendar links, journals, and settings stay on this phone.\n\n"+CLEAR_DEVICE_DATA)
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Delete account",(dialog,which)->beginDeletion(expected,true))
            .show();
    }

    private AlertDialog.Builder accountDialog(String title) {
        int theme=dark?android.R.style.Theme_Material_Dialog_Alert:android.R.style.Theme_Material_Light_Dialog_Alert;
        return new AlertDialog.Builder(this,theme).setTitle(title);
    }

    private void beginDeletion(FirebaseUser expected,boolean allowReauthentication) {
        if(!sameUser(expected)) {deletionAccountChanged();return;}
        observeDeletion(AreteAccounts.delete(this,expected),expected,allowReauthentication);
    }

    private void observeDeletion(Task<Boolean> deletion,FirebaseUser expected,boolean allowReauthentication) {
        setBusy(true,"Deleting your ARETĒ account…");
        deletion.addOnCompleteListener(main,result->{
            if(!active())return;
            if(result.isSuccessful()) {
                emailDraft="";
                creating=false;
                lastVerificationSent=0;
                setBusy(false,Boolean.TRUE.equals(result.getResult())?"Your ARETĒ account was deleted.":
                    "Your account was deleted. To remove the photo from this device, clear ARETĒ’s app data in Android Settings.");
                render(true);
                return;
            }
            Exception error=result.getException();
            if(error instanceof FirebaseAuthRecentLoginRequiredException&&sameUser(expected)) {
                setBusy(false,"");
                if(allowReauthentication)confirmDeletionSignIn(expected);
                else showStatus("Sign out and sign in to this account again before deleting it.");
                return;
            }
            setBusy(false,message(error,"Couldn’t delete your ARETĒ account. Open the intended account and try again."));
            renderIfSessionChanged();
        });
    }

    private void confirmDeletionSignIn(FirebaseUser expected) {
        boolean withPassword=expected.getEmail()!=null&&hasProvider(expected,EmailAuthProvider.PROVIDER_ID);
        boolean withGoogle=!AreteAccounts.googleClient(this).isEmpty()&&hasProvider(expected,GoogleAuthProvider.PROVIDER_ID);
        if(withPassword&&withGoogle) {
            accountDialog("Confirm the account to delete")
                .setItems(new String[]{"Verify with password","Verify with Google"},(dialog,choice)->{
                    if(choice==0)passwordForDeletion(expected);
                    else googleForDeletion(expected);
                }).setNegativeButton("Cancel",null).show();
        } else if(withPassword) {
            passwordForDeletion(expected);
        } else if(withGoogle) {
            accountDialog("Confirm with Google")
                .setMessage("Choose the same Google account you used to sign in to ARETĒ.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Continue",(dialog,which)->googleForDeletion(expected)).show();
        } else {
            showStatus("Sign out and sign in to this account again before deleting it.");
        }
    }

    private boolean hasProvider(FirebaseUser user,String providerId) {
        for(UserInfo provider:user.getProviderData())if(providerId.equals(provider.getProviderId()))return true;
        return false;
    }

    private void passwordForDeletion(FirebaseUser expected) {
        if(!sameUser(expected)) {deletionAccountChanged();return;}
        EditText entered=new EditText(this);
        entered.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        entered.setSingleLine(true);
        entered.setHint("Password");
        entered.setSaveEnabled(false);
        LinearLayout body=new LinearLayout(this);
        body.setPadding(dp(24),0,dp(24),0);
        body.addView(entered,new LinearLayout.LayoutParams(-1,-2));
        AlertDialog dialog=accountDialog("Confirm your password")
            .setMessage("Enter the ARETĒ password for "+expected.getEmail()+" to continue deleting this account.")
            .setView(body).setNegativeButton("Cancel",null).setPositiveButton("Verify and delete",null).create();
        dialog.setOnDismissListener(unused->entered.getText().clear());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view->{
            if(entered.length()==0) {entered.setError("Enter your password");return;}
            AuthCredential credential=EmailAuthProvider.getCredential(expected.getEmail(),entered.getText().toString());
            dialog.dismiss();
            reauthenticateForDeletion(expected,credential);
        });
    }

    private void googleForDeletion(FirebaseUser expected) {
        if(!sameUser(expected)) {deletionAccountChanged();return;}
        requestGoogleCredential(credential->reauthenticateForDeletion(expected,credential));
    }

    private void reauthenticateForDeletion(FirebaseUser expected,AuthCredential credential) {
        if(!sameUser(expected)) {deletionAccountChanged();return;}
        setBusy(true,"Verifying your sign-in…");
        expected.reauthenticate(credential).addOnCompleteListener(main,result->{
            if(!active())return;
            if(!sameUser(expected)) {deletionAccountChanged();return;}
            if(result.isSuccessful())beginDeletion(expected,false);
            else setBusy(false,message(result.getException(),"Couldn’t verify this account. Check your credentials and try again."));
        });
    }

    private void deletionAccountChanged() {
        setBusy(false,"The signed-in account changed. Open the account you want to delete and try again.");
        renderIfSessionChanged();
    }

    private void completeOnboarding() {
        if(!onboarding||busy)return;
        hideKeyboard();
        setResult(RESULT_OK);
        finish();
    }

    private void switchMode(boolean create) {
        if(creating==create)return;
        emailDraft=email.getText().toString().trim();
        if(onboarding)hideKeyboard();
        creating=create;
        status="";
        render(true);
    }

    private void emailSignIn(boolean create) {
        String address=readEmail();
        if(address==null)return;
        String pass=password.getText().toString();
        if(pass.isEmpty()||create&&pass.length()<8) {
            password.setError(create?"Use at least 8 characters":"Enter your password");
            return;
        }
        hideKeyboard();
        setBusy(true,create?"Creating your account…":"Signing in…");
        Task<?> request=create?auth.createUserWithEmailAndPassword(address,pass):
            auth.signInWithEmailAndPassword(address,pass);
        request.addOnCompleteListener(main,result->{
            if(!active())return;
            if(!result.isSuccessful()) {
                setBusy(false,message(result.getException(),create?"Couldn’t create the account. Try again or sign in.":
                    "Check your email and password, or reset your password."));
                return;
            }
            password.getText().clear();
            setBusy(false,"");
            creating=false;
            render(true);
            FirebaseUser signedIn=user();
            if(create&&signedIn!=null&&!signedIn.isEmailVerified())sendVerification(signedIn);
        });
    }

    private String readEmail() {
        emailDraft=email.getText().toString().trim();
        if(!Patterns.EMAIL_ADDRESS.matcher(emailDraft).matches()) {
            email.setError("Enter a valid email address");
            return null;
        }
        return emailDraft;
    }

    private void resetPassword() {
        String address=readEmail();
        if(address==null)return;
        hideKeyboard();
        setBusy(true,"Requesting a reset link…");
        auth.sendPasswordResetEmail(address).addOnCompleteListener(main,result->{
            if(!active())return;
            Exception error=result.getException();
            setBusy(false,result.isSuccessful()||error instanceof FirebaseAuthInvalidUserException?RESET_STATUS:
                message(error,"Couldn’t request a reset link. Try again."));
        });
    }

    private void sendVerification(FirebaseUser user) {
        long now=System.currentTimeMillis();
        if(now>=lastVerificationSent&&now-lastVerificationSent<VERIFY_EMAIL_INTERVAL_MS) {
            showStatus("Check your inbox or wait a minute before requesting another link.");
            return;
        }
        setBusy(true,"Sending the verification email…");
        user.sendEmailVerification().addOnCompleteListener(main,result->{
            if(!active())return;
            if(!sameUser(user)) {
                setBusy(false,"");
                render(true);
                return;
            }
            if(result.isSuccessful())lastVerificationSent=System.currentTimeMillis();
            setBusy(false,result.isSuccessful()?"Verification email sent. Check your inbox.":message(result.getException(),
                "Couldn’t send a verification email. Try again."));
        });
    }

    private void checkVerification(FirebaseUser user) {
        setBusy(true,"Checking your email verification…");
        user.reload().addOnCompleteListener(main,result->{
            if(!active())return;
            FirebaseUser refreshed=user();
            if(refreshed==null) {
                setBusy(false,"Sign in to check your email verification.");
                render(true);
                return;
            }
            if(!sameUser(user)) {
                setBusy(false,"");
                render(true);
                return;
            }
            if(result.isSuccessful()&&refreshed.isEmailVerified()) {
                setBusy(false,"");
                render(true);
                return;
            }
            setBusy(false,result.isSuccessful()?"Open the link in your email first.":message(result.getException(),
                "Couldn’t check verification. Try again."));
        });
    }

    private boolean sameUser(FirebaseUser expected) {
        return AreteAccounts.isCurrent(auth,expected);
    }

    private void googleSignIn() {
        requestGoogleCredential(this::signInWithGoogle);
    }

    private void requestGoogleCredential(Consumer<AuthCredential> completed) {
        String client=AreteAccounts.googleClient(this);
        if(client.isEmpty())return;
        hideKeyboard();
        setBusy(true,"Opening Google sign-in…");
        GetCredentialRequest request=new GetCredentialRequest.Builder()
            .addCredentialOption(new GetSignInWithGoogleOption.Builder(client).build())
            .build();
        googleRequest=new CancellationSignal();
        CredentialManager.create(this).getCredentialAsync(this,request,googleRequest,main,
            new CredentialManagerCallback<GetCredentialResponse,GetCredentialException>() {
                @Override public void onResult(GetCredentialResponse response) {
                    googleRequest=null;
                    if(active())completeGoogle(response.getCredential(),completed);
                }

                @Override public void onError(GetCredentialException error) {
                    googleRequest=null;
                    if(!active())return;
                    setBusy(false,error instanceof GetCredentialCancellationException?"":
                        "Google sign-in is unavailable. Check Google Play services or use email.");
                }
            });
    }

    private void completeGoogle(Credential credential,Consumer<AuthCredential> completed) {
        if(!(credential instanceof CustomCredential custom)||
            !GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(custom.getType())) {
            setBusy(false,"Google didn’t return an account credential.");
            return;
        }
        String token;
        try {
            token=GoogleIdTokenCredential.createFrom(custom.getData()).getIdToken();
        } catch(Exception error) {
            setBusy(false,"Google returned an unreadable credential. Try again.");
            return;
        }
        completed.accept(GoogleAuthProvider.getCredential(token,null));
    }

    private void signInWithGoogle(AuthCredential credential) {
        showStatus("Signing in with Google…");
        auth.signInWithCredential(credential).addOnCompleteListener(main,result->{
            if(!active())return;
            if(!result.isSuccessful()) {
                setBusy(false,message(result.getException(),"Couldn’t complete Google sign-in. Try again."));
                return;
            }
            creating=false;
            setBusy(false,"");
            render(true);
        });
    }

    private void signOut() {
        busy=true;
        auth.signOut();
        emailDraft="";
        creating=false;
        lastVerificationSent=0;
        status="Signed out.";
        render(true);
        AreteAccounts.clearCredentialState(this,()->{if(active())setBusy(false,"Signed out.");});
    }

    private String message(Exception error,String fallback) {
        if(error instanceof FirebaseNetworkException)return "Check your internet connection and try again.";
        if(error instanceof FirebaseTooManyRequestsException)return "Too many attempts. Wait a little and try again.";
        if(error instanceof FirebaseAuthException authError) {
            return switch(authError.getErrorCode()) {
                case "ERROR_OPERATION_NOT_ALLOWED" -> "This sign-in method is currently unavailable.";
                case "ERROR_WEAK_PASSWORD" -> "Choose a stronger password and try again.";
                case "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" -> "Use the sign-in method you originally chose.";
                case "ERROR_USER_MISMATCH" -> "Choose the same account to verify this request.";
                default -> fallback;
            };
        }
        return fallback;
    }

    private void setBusy(boolean busy,String status) {
        this.busy=busy;
        showStatus(status);
        setControlsEnabled(!busy);
    }

    private void setControlsEnabled(boolean enabled) {
        for(View control:new View[]{email,password,signIn,signUp,reset,google,checkEmail,resend,signOut,deleteAccount,loginTab,createTab,continueButton}) {
            if(control!=null)control.setEnabled(enabled);
        }
    }

    private void showStatus(String line) {
        status=line;
        notice.setText(line);
        notice.setVisibility(line.isEmpty()?View.GONE:View.VISIBLE);
    }

    private void hideKeyboard() {
        View focus=getCurrentFocus();
        if(focus!=null)getSystemService(InputMethodManager.class).hideSoftInputFromWindow(focus.getWindowToken(),0);
        page.requestFocus();
    }

    private int dp(float value) {
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    private void add(View child,int margin) {
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        size.topMargin=dp(margin);
        page.addView(child,size);
    }

    private TextView label(String value,int size,int color,boolean medium) {
        TextView label=new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        if(onboarding)label.setTypeface(WelcomeArt.font(this,medium?600:400));
        else if(medium)label.setTypeface(MEDIUM);
        return label;
    }

    private TextView actionLink(String title,Runnable action,int gravity) {
        TextView link=label(title,14,ink,true);
        link.setGravity(gravity|Gravity.CENTER_VERTICAL);
        link.setMinHeight(dp(48));
        link.setOnClickListener(view->action.run());
        link.setFocusable(true);
        link.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),null,fill(Color.WHITE,Color.TRANSPARENT)));
        return link;
    }

    private EditText field(String title,String value,int inputType) {
        EditText input=new EditText(this);
        input.setId(View.generateViewId());
        input.setSingleLine();
        input.setInputType(inputType);
        input.setText(value);
        input.setTextColor(ink);
        input.setTextSize(16);
        input.setMinHeight(dp(52));
        input.setPadding(dp(15),dp(10),dp(15),dp(10));
        input.setBackground(fill(panel,outline));
        TextView label=label(title,13,muted,true);
        label.setLabelFor(input.getId());
        add(label,13);
        add(input,5);
        return input;
    }

    private GradientDrawable fill(int color,int border) {
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(17));
        if(border!=Color.TRANSPARENT)shape.setStroke(dp(1),border);
        return shape;
    }

    private TextView button(String title,boolean primary,Runnable action) {
        TextView button=label(title,15,primary?(dark?0xff27203f:0xfffbf9ff):ink,true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(50));
        button.setPadding(dp(12),dp(9),dp(12),dp(9));
        int color=primary?accent:panel;
        int border=primary?Color.TRANSPARENT:outline;
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(dark?0x4095aaff:0x330f1f60),
            fill(color,border),fill(Color.WHITE,Color.TRANSPARENT)));
        button.setOnClickListener(v->action.run());
        button.setFocusable(true);
        return button;
    }
}
