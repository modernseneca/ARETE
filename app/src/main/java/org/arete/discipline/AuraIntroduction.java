package org.arete.discipline;

import android.app.Activity;
import android.app.Dialog;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.media.MediaPlayer;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A tap starts this fixed, local introduction. No account, microphone, or day data is used. */
final class AuraIntroduction {
    private static final String TEXT = "Hi, I’m Aura. Welcome to Aretē. It’s an ancient Greek word for excellence. "
        + "I’m here to help you make time for what matters, find your rhythm, and end each day feeling a little more accomplished.";
    private static final String UNAVAILABLE = "Audio isn’t available right now.";
    private final Activity owner;
    private final MistDialog mist;
    private final boolean motion;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioManager audio;
    private Dialog dialog;
    private Button toggle;
    private TextView status;
    private MediaPlayer player;
    private AudioFocusRequest focus;
    private int generation;

    AuraIntroduction(Activity owner, MistDialog mist, boolean motion) {
        this.owner = owner;
        this.mist = mist;
        this.motion = motion;
        audio = owner.getSystemService(AudioManager.class);
    }

    void show() {
        if (dialog != null || owner.isFinishing() || owner.isDestroyed()) return;
        Dialog panel = new Dialog(owner);
        dialog = panel;
        panel.requestWindowFeature(Window.FEATURE_NO_TITLE);
        panel.setTitle("Meet Aura");
        LinearLayout body = new LinearLayout(owner);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(22), dp(22), dp(18));
        body.setBackground(MistDialog.rounded(owner, mist.surface, 26));
        TextView heading = label("Meet Aura", 23, mist.ink, 690);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        body.addView(heading);
        TextView transcript = label(TEXT, 16, mist.ink, 470);
        transcript.setLineSpacing(dp(4), 1f);
        transcript.setPadding(0, dp(14), 0, dp(16));
        body.addView(transcript);
        status = label("", 13, mist.muted, 500);
        status.setPadding(0, 0, 0, dp(15));
        body.addView(status);
        LinearLayout controls = new LinearLayout(owner);
        toggle = button("Stop", false);
        toggle.setOnClickListener(view -> {
            if (player == null) play();
            else finish(generation, "Stopped");
        });
        Button done = button("Done", true);
        done.setOnClickListener(view -> close());
        controls.addView(toggle, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams next = new LinearLayout.LayoutParams(0, -2, 1);
        next.setMarginStart(dp(8));
        controls.addView(done, next);
        body.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        panel.setOnDismissListener(ignored -> {
            if (dialog == panel) close();
        });
        MistDialog.show(panel, body, 426, motion);
        play();
    }

    private void play() {
        int ticket = ++generation;
        try {
            AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            player = MediaPlayer.create(owner, R.raw.aura_welcome, attributes, AudioManager.AUDIO_SESSION_ID_GENERATE);
            if (player == null) {
                finish(ticket, UNAVAILABLE);
                return;
            }
            player.setOnCompletionListener(ignored -> finish(ticket, "Introduction complete"));
            player.setOnErrorListener((ignored, what, extra) -> {
                finish(ticket, UNAVAILABLE);
                return true;
            });
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes).setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change -> {
                    if (change < 0) finish(ticket, "Stopped");
                }, main).build();
            if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                finish(ticket, UNAVAILABLE);
                return;
            }
            player.start();
            status.setText(R.string.aura_playing);
            toggle.setText(R.string.aura_stop);
        } catch (RuntimeException unavailable) {
            finish(ticket, UNAVAILABLE);
        }
    }

    private void finish(int ticket, String message) {
        if (ticket != generation) return;
        release();
        if (dialog == null) return;
        status.setText(message);
        toggle.setText(message.equals("Introduction complete") ? "Replay" : "Listen");
    }

    private void release() {
        generation++;
        main.removeCallbacksAndMessages(null);
        if (player != null) {
            player.setOnCompletionListener(null);
            player.setOnErrorListener(null);
            player.release();
            player = null;
        }
        if (focus != null) {
            try {audio.abandonAudioFocusRequest(focus);} catch (RuntimeException ignored) {}
            focus = null;
        }
    }

    void close() {
        release();
        Dialog panel = dialog;
        dialog = null;
        if (panel != null && panel.isShowing()) panel.dismiss();
        toggle = null;
        status = null;
    }

    private TextView label(String value, int size, int color, int weight) {
        TextView view = new TextView(owner);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(size);
        view.setTypeface(WelcomeArt.font(owner, weight));
        return view;
    }

    private Button button(String value, boolean primary) {
        Button button = new Button(owner);
        button.setText(value);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(48));
        button.setStateListAnimator(null);
        button.setTypeface(WelcomeArt.font(owner, 630));
        mist.style(button, primary);
        return button;
    }

    private int dp(int value) {return Visuals.dp(owner, value);}
}
