package org.arete.discipline;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.Locale;

/** Bounded foreground turns. Only the on-device recognizer may listen during playback. */
final class AuraMicrophone {
    interface Listener {
        void onStatus(String status);
        void onInterrupt();
        void onCommand(String command);
        void onLevel(float rms);
    }

    private final Activity owner;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::timedOut;
    private SpeechRecognizer recognizer;
    private boolean local, duringSpeech, interrupted, explicit;
    private String speaking = "", partial = "";
    private int retries;

    AuraMicrophone(Activity owner, Listener listener) {
        this.owner = owner;
        this.listener = listener;
    }

    boolean granted() {
        return owner.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    boolean onDevice() {
        if (Build.VERSION.SDK_INT < 31) return false;
        try { return SpeechRecognizer.isOnDeviceRecognitionAvailable(owner); }
        catch (RuntimeException unavailable) { return false; }
    }

    boolean active() { return recognizer != null; }
    boolean monitoring() { return active() && duringSpeech && !interrupted; }

    void listen(String speech, boolean tapped) {
        cancel();
        boolean useLocal = onDevice();
        if (!granted() || !tapped && !useLocal) return;
        explicit = tapped;
        speaking = speech;
        duringSpeech = !speech.isEmpty();
        retries = duringSpeech ? 3 : 0;
        start(useLocal);
    }

    private void start(boolean useLocal) {
        if (!granted() || owner.isFinishing() || owner.isDestroyed() || !owner.hasWindowFocus()) {
            listener.onStatus("Tap Talk to speak.");
            return;
        }
        local = useLocal;
        try {
            if (!useLocal && !SpeechRecognizer.isRecognitionAvailable(owner)) {
                listener.onStatus("Speech unavailable · Type instead");
                return;
            }
            recognizer = useLocal && Build.VERSION.SDK_INT >= 31
                ? SpeechRecognizer.createOnDeviceSpeechRecognizer(owner)
                : SpeechRecognizer.createSpeechRecognizer(owner);
            Intent input = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, englishLocale().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, local)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            recognizer.setRecognitionListener(new Turn(recognizer));
            listener.onStatus(duringSpeech ? "Speaking · Say “Wait” to interrupt" : "Listening…");
            limit(12000);
            recognizer.startListening(input);
        } catch (RuntimeException unavailable) {
            failed(SpeechRecognizer.ERROR_CLIENT);
        }
    }

    private static Locale englishLocale() {
        Locale device = Locale.getDefault();
        return device.getLanguage().equals("en") ? device : Locale.US;
    }

    void cancel() {
        main.removeCallbacksAndMessages(null);
        SpeechRecognizer previous = recognizer;
        recognizer = null;
        partial = "";
        interrupted = false;
        if (previous != null) {
            try { previous.cancel(); } catch (RuntimeException ignored) {}
            try { previous.destroy(); } catch (RuntimeException ignored) {}
        }
    }

    private void limit(long millis) {
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, millis);
    }

    private void timedOut() {
        failed(SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
    }

    private void failed(int error) {
        boolean noMatch = error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
        if (noMatch && !partial.isEmpty()) {
            // "Confirm move … actually, wait" may have been cut short. Never write from partial results.
            if (AuraCommand.parse(partial, false).action() == AuraCommand.Action.CONFIRM) {
                cancel();
                listener.onStatus("Please tap Confirm move or say it again");
            } else deliver(partial);
            return;
        }
        boolean wasMonitoring = monitoring();
        cancel();
        if (noMatch && wasMonitoring && retries-- > 0) {
            main.postDelayed(() -> start(true), 260);
            return;
        }
        if (explicit && local && (error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                || error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || error == SpeechRecognizer.ERROR_CLIENT
                || error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) {
            start(false);
            return;
        }
        listener.onStatus(wasMonitoring ? "Speaking · Tap Talk to interrupt" :
            noMatch ? "Tap Talk to speak again" : "Mic unavailable · Try typing");
    }

    private void deliver(String command) {
        cancel();
        listener.onCommand(command);
    }

    private final class Turn implements RecognitionListener {
        private final SpeechRecognizer source;
        Turn(SpeechRecognizer source) { this.source = source; }
        private boolean current() { return recognizer == source; }

        @Override public void onReadyForSpeech(Bundle params) { if (current()) limit(14000); }
        @Override public void onBeginningOfSpeech() { if (current()) limit(24000); }
        @Override public void onEndOfSpeech() { if (current()) limit(5000); }
        @Override public void onRmsChanged(float rms) { if (current() && !monitoring()) listener.onLevel(rms); }
        @Override public void onBufferReceived(byte[] bytes) {}
        @Override public void onEvent(int type, Bundle params) {}
        @Override public void onError(int error) { if (current()) failed(error); }
        @Override public void onResults(Bundle results) { receive(results, true); }
        @Override public void onPartialResults(Bundle results) { receive(results, false); }

        private void receive(Bundle results, boolean last) {
            if (!current()) return;
            ArrayList<String> guesses = results == null ? null :
                results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String words = guesses == null || guesses.isEmpty() || guesses.get(0) == null ? "" : guesses.get(0).trim();
            if (duringSpeech && !words.isEmpty()) {
                String cue = AuraCommand.interruption(words, speaking);
                if (cue.isEmpty() && !interrupted) words = "";
                else if (!cue.isEmpty()) words = cue;
            }
            if (!words.isEmpty()) {
                partial = words;
                if (duringSpeech && !interrupted) {
                    interrupted = true;
                    listener.onInterrupt();
                }
                listener.onStatus(words);
            }
            if (!last) return;
            if (!words.isEmpty()) deliver(words);
            else failed(SpeechRecognizer.ERROR_NO_MATCH);
        }
    }
}
