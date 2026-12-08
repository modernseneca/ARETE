package org.arete.discipline;

import android.content.Context;
import android.media.MediaDataSource;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

/** Requests a full narrated review from the bundled ARETĒ Worker. Audio stays in memory. */
final class ReviewVoice {
    private static final String VOICE_PATH = "/review/voice";
    private static final int MAX_AUDIO_BYTES = 2 * 1024 * 1024;

    enum Option {
        HELIOS("helios", "Helios", "Bright and clear", 1, 1.06f, 1.17f),
        DRACO("draco", "Draco", "Warm and deep", 2, .92f, .85f),
        PANDORA("pandora", "Pandora", "Gentle and calm", 3, .88f, 1.08f),
        PHONE("phone", "Phone voice", "Reads on this phone", 0, .99f, 1.03f);

        final String id, label, description;
        final int phoneVoiceOrder;
        final float phoneRate, phonePitch;

        Option(String id, String label, String description, int phoneVoiceOrder, float phoneRate, float phonePitch) {
            this.id = id;
            this.label = label;
            this.description = description;
            this.phoneVoiceOrder = phoneVoiceOrder;
            this.phoneRate = phoneRate;
            this.phonePitch = phonePitch;
        }

        static Option fromId(String id) {
            for (Option option : values()) {
                if (option.id.equals(id)) return option;
            }
            return PHONE;
        }

        boolean isCloud() { return this != PHONE; }
    }

    private ReviewVoice() {}

    static boolean available(Context context) {
        return endpoint(context) != null && AreteAccounts.verifiedUser(context) != null;
    }

    private static URI endpoint(Context context) {
        try {
            URI planner = CalendarAi.httpsUri(CalendarAi.accountEndpoint(context));
            return "/plan".equals(planner.getRawPath()) ? planner.resolve(VOICE_PATH) : null;
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    static byte[] request(Context context, JSONObject stats, Option requested) throws IOException {
        URI target = endpoint(context);
        if (target == null) throw new IOException("The ARETĒ AI voice is unavailable.");
        String token = CalendarAi.accountToken(context);
        ensureActive();
        byte[] payload = stats.toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection connection = (HttpsURLConnection) target.toURL().openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(8_000);
            connection.setReadTimeout(25_000);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "audio/mpeg");
            connection.setRequestProperty("User-Agent", "ARETE/" + BuildConfig.VERSION_NAME + " (Android)");
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setFixedLengthStreamingMode(payload.length);
            connection.setDoOutput(true);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            int status = connection.getResponseCode();
            if (status == 401 || status == 403) {
                throw new IOException("Your ARETĒ session could not be verified. Sign in again to use the AI voice.");
            }
            if (status == 429) throw new IOException("The AI voice is busy. Try again in a minute.");
            if (status != 200) throw new IOException("The AI voice is unavailable right now.");
            if (!requested.id.equals(connection.getHeaderField("X-Arete-Voice"))) {
                throw new IOException("The AI voice service returned a different voice.");
            }
            String mime = connection.getContentType();
            if (mime == null || !mime.toLowerCase(Locale.ROOT).split(";", 2)[0].trim().equals("audio/mpeg")
                || connection.getContentLengthLong() > MAX_AUDIO_BYTES) {
                throw new IOException("The AI voice returned unreadable audio.");
            }
            try (InputStream input = connection.getInputStream()) {
                return readAudio(input);
            }
        } catch (SocketTimeoutException timeout) {
            throw new IOException("The AI voice is taking longer than usual. Try again.", timeout);
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] readAudio(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            ensureActive();
            if (output.size() + count > MAX_AUDIO_BYTES) throw new IOException("The AI voice returned unreadable audio.");
            output.write(buffer, 0, count);
        }
        byte[] audio = output.toByteArray();
        if (audio.length < 4 || !isMpeg(audio)) throw new IOException("The AI voice returned unreadable audio.");
        return audio;
    }

    private static boolean isMpeg(byte[] audio) {
        return (audio[0] == 'I' && audio[1] == 'D' && audio[2] == '3')
            || ((audio[0] & 0xff) == 0xff && (audio[1] & 0xe0) == 0xe0);
    }

    private static void ensureActive() throws IOException {
        if (Thread.currentThread().isInterrupted()) throw new IOException("AI voice request stopped.");
    }

    static MediaDataSource source(byte[] audio) {
        return new MemoryAudio(audio);
    }

    private static final class MemoryAudio extends MediaDataSource {
        private byte[] audio;

        MemoryAudio(byte[] audio) {
            this.audio = audio;
        }

        @Override public synchronized int readAt(long position, byte[] buffer, int offset, int size) throws IOException {
            if (audio == null) throw new IOException("Audio is closed.");
            if (size == 0) return 0;
            if (position < 0 || position >= audio.length) return -1;
            int start = (int) position;
            int count = Math.min(size, audio.length - start);
            System.arraycopy(audio, start, buffer, offset, count);
            return count;
        }

        @Override public synchronized long getSize() {
            return audio == null ? -1 : audio.length;
        }

        @Override public synchronized void close() {
            audio = null;
        }
    }
}
