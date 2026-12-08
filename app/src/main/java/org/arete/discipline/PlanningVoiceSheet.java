package org.arete.discipline;

import android.Manifest;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.Consumer;

/** The in-app microphone UI for a single voice command. All callbacks run on the main thread. */
final class PlanningVoiceSheet {
    static final int MICROPHONE_REQUEST = 210;
    private static final int START_TIMEOUT = 10_000;
    private static final int LISTEN_TIMEOUT = 25_000;
    private static final int RESULT_TIMEOUT = 8_000;

    private final CalendarActivity host;
    private final Dialog dialog;
    private final Consumer<String> transcribed;
    private final Consumer<String> typed;
    private final TextView status, transcript, action;
    private final Microphone meter;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::timedOut;
    private SpeechRecognizer recognizer;
    private boolean usingLocalService, requestingPermission, active, receivingSpeech, serviceReady, closed;
    private int generation;
    private String hypothesis = "";

    PlanningVoiceSheet(CalendarActivity host, LinearLayout body, Dialog dialog, Consumer<String> transcribed,
                       Consumer<String> typed, Runnable dismissed) {
        this.host = host;
        this.dialog = dialog;
        this.transcribed = transcribed;
        this.typed = typed;
        dialog.setOnDismissListener(ignored -> {
            closed = true;
            release();
            dismissed.run();
        });

        TextView heading = host.text("Voice planner", 24, host.ink(), Typeface.DEFAULT_BOLD);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        host.add(body, heading, 0);
        host.add(body, host.text(CalendarAi.configured(host)
            ? "Say what you’d like to plan. ARETĒ AI can turn your transcript into a draft."
            : "Say what you’d like to plan. You can edit the draft before adding it.",
            14, host.muted(), Typeface.DEFAULT), 5);

        meter = new Microphone(host);
        meter.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams meterSize = new LinearLayout.LayoutParams(-1, host.d(123));
        meterSize.topMargin = host.d(8);
        body.addView(meter, meterSize);

        status = host.text("Starting microphone…", 16, host.ink(), Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        host.add(body, status, 0);
        transcript = host.text("", 15, host.muted(), Typeface.DEFAULT);
        transcript.setGravity(Gravity.CENTER);
        transcript.setMaxLines(4);
        transcript.setEllipsize(TextUtils.TruncateAt.END);
        transcript.setVisibility(View.GONE);
        host.add(body, transcript, 7);

        action = host.button("Done speaking", true, this::performAction);
        configureAction("Done speaking", false);
        host.add(body, action, 14);
        LinearLayout alternatives = host.row();
        host.pair(alternatives, host.button("Cancel", false, dialog::dismiss),
            host.button("Type instead", false, () -> deliver(hypothesis, typed)));
        host.add(body, alternatives, 7);
    }

    void begin() {
        if (closed || active || requestingPermission) return;
        boolean available = localServiceAvailable() || SpeechRecognizer.isRecognitionAvailable(host);
        if (!available) {
            fail("Speech recognition is unavailable on this phone.", false);
            return;
        }
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestingPermission = true;
            status.setText("Allow microphone access to speak.");
            configureAction("Allow microphone", false);
            host.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, MICROPHONE_REQUEST);
            return;
        }
        start(localServiceAvailable());
    }

    void permissionChanged() {
        if (closed || !requestingPermission) return;
        requestingPermission = false;
        if (host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            begin();
        } else {
            boolean promptAgain = host.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO);
            fail(promptAgain ? "Microphone access is off." : "Allow microphone access in your phone’s settings.", promptAgain);
        }
    }

    void background() {
        if (!requestingPermission) close();
    }

    void close() {
        closed = true;
        release();
        dialog.dismiss();
    }

    private boolean localServiceAvailable() {
        return Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(host);
    }

    private void start(boolean preferLocal) {
        release();
        usingLocalService = preferLocal;
        hypothesis = "";
        transcript.setVisibility(View.GONE);
        status.setText(preferLocal ? "Starting microphone…" : "Connecting to your phone’s speech service…");
        configureAction("Done speaking", false);
        int attempt = generation;
        try {
            recognizer = preferLocal && Build.VERSION.SDK_INT >= 31
                ? SpeechRecognizer.createOnDeviceSpeechRecognizer(host)
                : SpeechRecognizer.createSpeechRecognizer(host);
            recognizer.setRecognitionListener(new Listener(attempt));
            Locale locale = host.getResources().getConfiguration().getLocales().get(0);
            Intent audio = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferLocal)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            active = true;
            deadline(START_TIMEOUT);
            recognizer.startListening(audio);
        } catch (RuntimeException unavailable) {
            recognitionError(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    private void ready() {
        if (serviceReady) return;
        serviceReady = true;
        receivingSpeech = true;
        status.setText("Listening…");
        meter.listening(true);
        configureAction("Done speaking", true);
        deadline(LISTEN_TIMEOUT);
    }

    private void finishing() {
        receivingSpeech = false;
        meter.listening(false);
        status.setText("Transcribing…");
        configureAction("Done speaking", false);
        deadline(RESULT_TIMEOUT);
    }

    private void performAction() {
        if (!active) {
            begin();
            return;
        }
        if (!receivingSpeech || recognizer == null) return;
        finishing();
        try {
            recognizer.stopListening();
        } catch (RuntimeException error) {
            fail("Couldn’t finish listening.", true);
        }
    }

    private void recognitionError(int reason) {
        if ((reason == SpeechRecognizer.ERROR_NO_MATCH || reason == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                && !hypothesis.isEmpty()) {
            deliver(hypothesis, transcribed);
            return;
        }
        if (usingLocalService && (reason == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                || reason == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE || reason == SpeechRecognizer.ERROR_CLIENT
                || reason == SpeechRecognizer.ERROR_SERVER || reason == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
                && SpeechRecognizer.isRecognitionAvailable(host)) {
            start(false);
            return;
        }
        String message = switch (reason) {
            case SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech was recognized.";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access is off.";
            case SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Your speech service couldn’t connect.";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Your speech language is unavailable.";
            case SpeechRecognizer.ERROR_AUDIO -> "Your microphone is unavailable.";
            default -> "Couldn’t start speech recognition.";
        };
        fail(message, true);
    }

    private void timedOut() {
        if (receivingSpeech) performAction();
        else if (!serviceReady && usingLocalService && SpeechRecognizer.isRecognitionAvailable(host)) start(false);
        else if (!hypothesis.isEmpty()) deliver(hypothesis, transcribed);
        else fail("The speech service took too long to respond.", true);
    }

    private void deadline(long millis) {
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, millis);
    }

    private void fail(String message, boolean retry) {
        release();
        status.setText(message);
        configureAction("Try again", retry);
    }

    private void configureAction(String label, boolean enabled) {
        action.setText(label);
        action.setEnabled(enabled);
        action.setAlpha(enabled ? 1f : .68f);
    }

    private void deliver(String text, Consumer<String> target) {
        close();
        main.post(() -> {
            if (!host.isFinishing() && !host.isDestroyed()) target.accept(text);
        });
    }

    private void release() {
        generation++;
        main.removeCallbacks(timeout);
        active = false;
        receivingSpeech = false;
        serviceReady = false;
        meter.listening(false);
        if (recognizer == null) return;
        SpeechRecognizer capture = recognizer;
        recognizer = null;
        try {
            capture.cancel();
        } catch (RuntimeException ignored) {
        } finally {
            try {
                capture.destroy();
            } catch (RuntimeException ignored) {}
        }
    }

    private String words(Bundle data) {
        ArrayList<String> candidates = data.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return candidates == null || candidates.isEmpty() || candidates.get(0) == null ? "" : candidates.get(0).trim();
    }

    private final class Listener implements RecognitionListener {
        private final int attempt;

        Listener(int attempt) {this.attempt = attempt;}

        private boolean current() {return !closed && active && generation == attempt;}

        @Override public void onReadyForSpeech(Bundle params) {if (current()) ready();}
        @Override public void onBeginningOfSpeech() {if (current()) ready();}
        @Override public void onEndOfSpeech() {if (current() && receivingSpeech) finishing();}
        @Override public void onRmsChanged(float db) {if (current()) meter.level(db);}
        @Override public void onBufferReceived(byte[] bytes) {}
        @Override public void onEvent(int event, Bundle params) {}
        @Override public void onError(int error) {if (current()) recognitionError(error);}

        @Override public void onResults(Bundle results) {
            if (!current()) return;
            String finalWords = words(results);
            if (finalWords.isEmpty()) fail("No speech was recognized.", true);
            else deliver(finalWords, transcribed);
        }

        @Override public void onPartialResults(Bundle results) {
            if (!current()) return;
            String currentWords = words(results);
            if (currentWords.isEmpty()) return;
            hypothesis = currentWords;
            transcript.setText(hypothesis);
            transcript.setVisibility(View.VISIBLE);
        }
    }

    private static final class Microphone extends View {
        private final CalendarActivity host;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Visuals.Icon glyph;
        private boolean live;
        private float level;
        private RadialGradient halo;

        Microphone(CalendarActivity host) {
            super(host);
            this.host = host;
            glyph = new Visuals.Icon(host, "mic", host.primary(), 27);
        }

        void listening(boolean live) {
            this.live = live;
            level = 0;
            invalidate();
        }

        void level(float db) {
            if (!live || !host.motion() || !Float.isFinite(db)) return;
            level = level * .56f + Math.max(0f, Math.min(1f, (db + 4f) / 14f)) * .44f;
            postInvalidateOnAnimation();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            int glow = host.dark() ? 0x66b098ff : 0x54a391ee;
            halo = new RadialGradient(w / 2f, h / 2f, host.d(60),
                new int[] {glow, 0x221487ae, 0x001487ae}, new float[] {.29f, .64f, 1f}, Shader.TileMode.CLAMP);
            int size = host.d(14);
            glyph.setBounds(w / 2 - size, h / 2 - size, w / 2 + size, h / 2 + size);
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(halo);
            canvas.drawCircle(x, y, host.d(60), paint);
            paint.setShader(null);
            paint.setColor(host.soft());
            canvas.drawCircle(x, y, host.d(33), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(host.d(1.2f));
            paint.setColor(host.primary());
            paint.setAlpha(live ? 171 : 112);
            canvas.drawCircle(x, y, host.d(35), paint);
            paint.setAlpha(live ? 96 : 49);
            canvas.drawCircle(x, y, host.d(41) + level * host.d(9), paint);
            paint.setAlpha(live ? 48 : 20);
            canvas.drawCircle(x, y, host.d(48) + level * host.d(12), paint);
            glyph.draw(canvas);
        }
    }
}
