package org.arete.discipline;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import org.json.JSONObject;

import java.io.IOException;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

/** Plays one complete review in the voice selected for that playback. */
final class EveningReview {
    private static final long VOICE_WAIT_MS = 8_000;
    private static final long NETWORK_WAIT_MS = 35_000;

    enum Playback {
        IDLE, PREPARING, SPEAKING, FINISHED, UNAVAILABLE, ERROR;

        boolean active() { return this == PREPARING || this == SPEAKING; }
    }

    interface Listener { void update(Playback state, String message); }

    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AudioAttributes attributes = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    private final AudioManager audio;
    private TextToSpeech voice;
    private MediaPlayer player;
    private AudioFocusRequest audioFocus;
    private ExecutorService network;
    private Future<?> connection;
    private Runnable timeout;
    private Playback state = Playback.IDLE;
    private List<Voice> phoneVoices = Collections.emptyList();
    private boolean ready, closed, cloud;
    private ReviewVoice.Option narrator = ReviewVoice.Option.PHONE;
    private int request, engineGeneration;
    private String phoneScript, utterance, cachedRequest;
    private byte[] cachedAudio;
    private record Bookmark(String text, ReviewVoice.Option voice, boolean hosted, int position) {}
    private Bookmark bookmark;
    private boolean briefing;
    private int phonePosition, mediaPosition, sentenceStart;

    EveningReview(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        audio = this.context.getSystemService(AudioManager.class);
    }

    static String quantity(long count, String noun) { return count + " " + noun + (count == 1 ? "" : "s"); }

    boolean active() { return state.active(); }
    boolean usingHostedVoice() { return cloud; }

    void listen(DailyReviewData day, ReviewVoice.Option choice, boolean allowHosted, String localScript, boolean resume) {
        if (closed || active()) return;
        narrator = choice;
        cloud = allowHosted && choice.isCloud();
        briefing = true;
        phoneScript = localScript;
        // Continue only when the narrator and the current briefing still match.
        if (resume && bookmark != null && bookmark.voice() == choice && bookmark.hosted() == cloud
                && bookmark.text().equals(localScript)) {
            if (cloud) mediaPosition = bookmark.position();
            else phonePosition = bookmark.position();
        }
        bookmark = null;
        int ticket = ++request;
        update(Playback.PREPARING, cloud ? "Preparing " + choice.label + " online…" : "Preparing " + phoneLabel() + "…");
        if (cloud) prepareCloud(ticket, day.hostedVoicePayload(choice), choice);
        else preparePhone(ticket);
    }

    /** Private briefings use the installed voice and the same sentence bookmarks as reviews. */
    void listenLocal(String text, ReviewVoice.Option choice, boolean resume) {
        listen(null, choice, false, text, resume);
    }

    /** Names and free-form replies are always spoken locally. */
    void reply(String text, ReviewVoice.Option choice) {
        if (closed || active()) return;
        briefing = false;
        narrator = choice;
        cloud = false;
        phoneScript = text;
        int ticket = ++request;
        update(Playback.PREPARING, "Preparing reply…");
        preparePhone(ticket);
    }

    private String phoneLabel() {
        return narrator == ReviewVoice.Option.PHONE ? "the phone voice" : narrator.label + "’s phone style";
    }

    private void preparePhone(int ticket) {
        if (ready) {
            speak(ticket);
            return;
        }
        arm(() -> voiceUnavailable("Install an English voice in your phone settings to listen."), VOICE_WAIT_MS);
        if (voice == null) {
            int generation = ++engineGeneration;
            try {
                voice = new TextToSpeech(context, result -> main.post(() -> onVoiceReady(generation, result)));
            } catch (RuntimeException unavailable) {
                voiceUnavailable("English speech is unavailable on this device.");
            }
        }
    }

    private void prepareCloud(int ticket, JSONObject payload, ReviewVoice.Option choice) {
        String key = payload.toString();
        if (key.equals(cachedRequest) && cachedAudio != null) {
            playCloud(ticket, cachedAudio);
            return;
        }
        if (network == null) network = Executors.newSingleThreadExecutor();
        arm(this::cloudFailed, NETWORK_WAIT_MS);
        connection = network.submit(() -> {
            byte[] audioBytes = null;
            try { audioBytes = ReviewVoice.request(context, payload, choice); }
            catch (IOException | RuntimeException unavailable) { /* Keep the phone voice available. */ }
            byte[] result = audioBytes;
            main.post(() -> {
                if (!current(ticket)) return;
                connection = null;
                if (result == null) cloudFailed();
                else {
                    cachedRequest = key;
                    cachedAudio = result;
                    playCloud(ticket, result);
                }
            });
        });
    }

    private void playCloud(int ticket, byte[] bytes) {
        if (!focus(ticket)) return;
        MediaPlayer media = new MediaPlayer();
        player = media;
        try {
            media.setAudioAttributes(attributes);
            media.setDataSource(ReviewVoice.source(bytes));
            media.setOnPreparedListener(prepared -> {
                if (!current(ticket) || player != prepared) return;
                try {
                    if (mediaPosition > 0) prepared.seekTo(mediaPosition);
                    prepared.start();
                    cancelTimeout();
                    update(Playback.SPEAKING, narrator.label + " is speaking · Online voice");
                } catch (IllegalStateException failed) { cloudFailed(); }
            });
            media.setOnCompletionListener(finished -> {
                if (current(ticket) && player == finished) finish(true);
            });
            media.setOnErrorListener((failed, what, extra) -> {
                if (current(ticket) && player == failed) cloudFailed();
                return true;
            });
            arm(this::cloudFailed, VOICE_WAIT_MS);
            media.prepareAsync();
        } catch (RuntimeException invalidAudio) { cloudFailed(); }
    }

    private void onVoiceReady(int generation, int status) {
        if (closed || generation != engineGeneration) return;
        phoneVoices = status == TextToSpeech.SUCCESS ? installedEnglishVoices(voice.getVoices()) : Collections.emptyList();
        if (phoneVoices.isEmpty()) {
            if (active() && !cloud) voiceUnavailable("Install an English voice in your phone settings to listen.");
            else shutdownVoice();
            return;
        }
        ready = true;
        voice.setAudioAttributes(attributes);
        voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {
                main.post(() -> {
                    if (id.equals(utterance)) {
                        cancelTimeout();
                        update(Playback.SPEAKING, narrator == ReviewVoice.Option.PHONE
                            ? "Phone voice is speaking…" : narrator.label + " is speaking · Phone style");
                    }
                });
            }
            @Override public void onDone(String id) { main.post(() -> finishSpeech(id, true)); }
            @Override public void onRangeStart(String id, int start, int end, int frame) {
                main.post(() -> {
                    if (!id.equals(utterance) || !briefing || start < 0) return;
                    int cursor = Math.min(phoneScript.length() - 1, phonePosition + start);
                    int offset = Math.max(phoneScript.lastIndexOf(". ", cursor),
                        Math.max(phoneScript.lastIndexOf("! ", cursor), phoneScript.lastIndexOf("? ", cursor)));
                    sentenceStart = offset < 0 ? 0 : offset + 2;
                });
            }
            @Override public void onError(String id) { main.post(() -> finishSpeech(id, false)); }
        });
        if (active() && !cloud) speak(request);
    }

    static List<Voice> installedEnglishVoices(Set<Voice> voices) {
        if (voices == null) return Collections.emptyList();
        Comparator<Voice> preference = Comparator.comparing((Voice voice) -> "GB".equals(voice.getLocale().getCountry()))
            .thenComparingInt(Voice::getQuality).thenComparingInt(voice -> -voice.getLatency())
            .thenComparing(Voice::getName);
        return voices.stream().filter(voice -> !voice.isNetworkConnectionRequired()
                && "en".equals(voice.getLocale().getLanguage())
                && (voice.getFeatures() == null || !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))
            .sorted(preference.reversed()).collect(Collectors.toList());
    }

    static boolean configurePhoneVoice(TextToSpeech engine, List<Voice> installed, ReviewVoice.Option choice) {
        for (int attempt = 0; attempt < installed.size(); attempt++) {
            Voice candidate = installed.get((choice.phoneVoiceOrder + attempt) % installed.size());
            if (engine.setVoice(candidate) == TextToSpeech.SUCCESS) {
                engine.setSpeechRate(choice.phoneRate);
                engine.setPitch(choice.phonePitch);
                return true;
            }
        }
        return false;
    }

    private void speak(int ticket) {
        cancelTimeout();
        if (!configurePhoneVoice(voice, phoneVoices, narrator)) {
            voiceUnavailable("Install an English voice in your phone settings to listen.");
            return;
        }
        if (!focus(ticket)) return;
        String id = "arete-review-" + ticket;
        utterance = id;
        sentenceStart = phonePosition;
        if (voice.speak(phoneScript.substring(phonePosition), TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            finishSpeech(id, false);
            return;
        }
        arm(() -> {
            if (!id.equals(utterance)) return;
            voice.stop();
            finishSpeech(id, false);
        }, VOICE_WAIT_MS);
    }

    private void finishSpeech(String id, boolean success) {
        if (id.equals(utterance)) finish(success);
    }

    private boolean focus(int ticket) {
        if (audio == null) return true;
        AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener(change -> {
                if (change < 0 && current(ticket)) stop();
            }, main).build();
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            resetPlayback();
            update(Playback.ERROR, "Audio is unavailable. Try again in a moment.");
            return false;
        }
        audioFocus = focus;
        return true;
    }

    private boolean current(int ticket) { return !closed && ticket == request && active(); }

    private void finish(boolean success) {
        resetPlayback();
        update(success ? Playback.FINISHED : Playback.ERROR,
            success ? "Review complete." : "The voice couldn't finish. Try listening again.");
    }

    private void cloudFailed() {
        cachedRequest = null;
        cachedAudio = null;
        String summary = phoneScript;
        resetPlayback();
        phoneScript = summary;
        cloud = false;
        update(Playback.PREPARING, narrator.label + " is unavailable online. Using its phone style…");
        preparePhone(request);
    }

    private void voiceUnavailable(String message) {
        resetPlayback();
        shutdownVoice();
        update(Playback.UNAVAILABLE, message);
    }

    private void update(Playback next, String message) {
        state = next;
        if (!closed) listener.update(next, message);
    }

    private void arm(Runnable action, long wait) {
        cancelTimeout();
        timeout = action;
        main.postDelayed(action, wait);
    }

    private void cancelTimeout() {
        if (timeout != null) main.removeCallbacks(timeout);
        timeout = null;
    }

    private void resetPlayback() {
        ++request;
        cancelTimeout();
        if (connection != null) connection.cancel(true);
        connection = null;
        if (player != null) player.release();
        player = null;
        utterance = null;
        phoneScript = null;
        phonePosition = mediaPosition = sentenceStart = 0;
        if (audioFocus != null) audio.abandonAudioFocusRequest(audioFocus);
        audioFocus = null;
    }

    boolean canResume() { return bookmark != null; }

    void pauseBriefing() {
        if (!briefing || state != Playback.SPEAKING) return;
        int position = sentenceStart;
        if (cloud && player != null) {
            try { position = Math.max(0, player.getCurrentPosition() - 350); }
            catch (IllegalStateException unavailable) { position = 0; }
        }
        bookmark = new Bookmark(phoneScript, narrator, cloud, position);
    }

    void stop() {
        if (!active()) return;
        resetPlayback();
        if (voice != null) voice.stop();
        update(Playback.IDLE, "Audio stopped.");
    }

    private void shutdownVoice() {
        ++engineGeneration;
        ready = false;
        phoneVoices = Collections.emptyList();
        if (voice != null) voice.shutdown();
        voice = null;
    }

    void close() {
        closed = true;
        stop();
        shutdownVoice();
        if (network != null) network.shutdownNow();
        cachedRequest = null;
        cachedAudio = null;
        bookmark = null;
    }
}
