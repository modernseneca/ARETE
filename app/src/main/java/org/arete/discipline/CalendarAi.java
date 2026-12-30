package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseUser;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

import javax.net.ssl.HttpsURLConnection;

/** Outbound requests run only when the user asks for Cloudflare help. */
final class CalendarAi {
    private static final int MAX_REPLY_BYTES = 24 * 1024;
    private static final int MAX_PROMPT_CHARS = 1600;
    static final int MAX_REPORT_DETAILS_CHARS = 800;
    private static final String PREFS = "arete_calendar_connection";

    static final class Result {
        final String answer;
        final JSONObject draft;

        Result(String answer, JSONObject draft) {
            this.answer = answer;
            this.draft = draft;
        }
    }

    private CalendarAi() {}

    static String endpoint(Context context) {
        return preferences(context).getString("endpoint", "");
    }

    static boolean configured(Context context) {
        return manualConfigured(context) || (accountServiceAvailable(context) && AreteAccounts.verifiedUser(context)!=null);
    }

    static boolean manualConfigured(Context context) {
        return !endpoint(context).isEmpty() && !preferences(context).getString("access_token", "").isEmpty();
    }

    static boolean accountServiceAvailable(Context context) {return !accountEndpoint(context).isEmpty();}

    static String accountEndpoint(Context context) {
        int id=context.getResources().getIdentifier("arete_ai_url","string",context.getPackageName());
        return id==0?"":context.getString(id).trim();
    }

    static String accountToken(Context context) throws IOException {
        return accountToken(context,10);
    }

    private static String accountToken(Context context,int timeoutSeconds) throws IOException {
        FirebaseUser user=AreteAccounts.verifiedUser(context);
        if(user==null)throw new RequestFailure("Sign in to ARETĒ with a verified account to use AI.");
        try {
            String token=Tasks.await(user.getIdToken(false),timeoutSeconds,TimeUnit.SECONDS).getToken();
            if(token==null||token.isEmpty())throw new RequestFailure("Sign in again to use ARETĒ AI.");
            return token;
        } catch(InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new RequestFailure("Request cancelled.");
        } catch(ExecutionException|TimeoutException error) {
            throw new RequestFailure("Could not verify your ARETĒ account. Try again.");
        }
    }

    static void configure(Context context, String url, String accessToken) {
        SharedPreferences settings = preferences(context);
        String input = url == null ? "" : url.trim();
        String token = accessToken == null ? "" : accessToken.trim();
        if (input.isEmpty()) {
            settings.edit().clear().apply();
            return;
        }
        String target = httpsUri(input).toASCIIString();
        if (token.isEmpty() && target.equals(settings.getString("endpoint", ""))) {
            token = settings.getString("access_token", "");
        }
        if (!token.matches("[A-Za-z0-9._~-]{24,192}")) {
            throw new IllegalArgumentException("Enter the access code for your ARETĒ Worker.");
        }
        settings.edit().putString("endpoint", target).putString("access_token", token).apply();
    }

    static String ask(Context context, String prompt, LocalDate date, ZoneId zone) throws IOException {
        return plan(context, prompt, date, zone).answer;
    }

    static Result plan(Context context, String prompt, LocalDate date, ZoneId zone) throws IOException {
        return plan(context,prompt,date,zone,8_000,40_000,10);
    }

    static Result planVoice(Context context,String prompt,LocalDate date,ZoneId zone) throws IOException {
        return plan(context,prompt,date,zone,2_500,5_000,3);
    }

    static void report(Context context, String reportId, String reason, String surface, String details) throws IOException {
        HttpsURLConnection connection = null;
        try {
            URI planner = httpsUri(accountEndpoint(context));
            if (!"/plan".equals(planner.getRawPath())) throw new RequestFailure("AI reporting is unavailable in this build.");
            JSONObject report = new JSONObject().put("reportId", reportId).put("reason", reason)
                .put("surface", surface).put("appVersion", BuildConfig.VERSION_NAME);
            if (!details.isEmpty()) report.put("details", details);
            String token = accountToken(context);
            connection = (HttpsURLConnection) planner.resolve("/report/ai").toURL().openConnection();
            writeJson(connection, token, report.toString().getBytes(StandardCharsets.UTF_8), 8_000, 12_000);
            int status = connection.getResponseCode();
            if (status == 401 || status == 403) {
                throw new RequestFailure("Sign in again to send the report.");
            }
            if (status == 429) throw new RequestFailure("Too many reports. Wait a minute and try again.");
            if (status == 400) throw new RequestFailure("Check your report and try again.");
            if (status != 200 && status != 201) throw new RequestFailure("Reporting is unavailable right now. Try again later.");
            try (InputStream input = connection.getInputStream()) {
                if (!Boolean.TRUE.equals(new JSONObject(read(input)).opt("ok"))) {
                    throw new RequestFailure("ARETĒ could not confirm delivery. Try again.");
                }
            }
        } catch (RequestFailure error) {
            throw error;
        } catch (IllegalArgumentException error) {
            throw new RequestFailure("AI reporting is unavailable in this build.");
        } catch (IOException | JSONException error) {
            throw new RequestFailure("Could not confirm delivery. Check your connection and try again.");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static Result plan(Context context,String prompt,LocalDate date,ZoneId zone,
                               int connectTimeout,int readTimeout,int authTimeoutSeconds) throws IOException {
        SharedPreferences settings = preferences(context);
        boolean manual=manualConfigured(context);
        String target=manual?endpoint(context):accountEndpoint(context);
        if(target.isEmpty())throw new RequestFailure("Connect Cloudflare in Settings to use AI.");
        String token=manual?settings.getString("access_token",""):accountToken(context,authTimeoutSeconds);
        String question = prompt == null ? "" : prompt.trim();
        if (question.isEmpty() || question.length() > MAX_PROMPT_CHARS) {
            throw new IOException("Enter a request of 1–1,600 characters.");
        }
        HttpsURLConnection connection = null;
        try {
            byte[] payload = new JSONObject()
                .put("prompt", question)
                .put("date", date.toString())
                .put("timezone", zone.getId())
                .toString().getBytes(StandardCharsets.UTF_8);
            connection = (HttpsURLConnection) httpsUri(target).toURL().openConnection();
            writeJson(connection, token, payload, connectTimeout, readTimeout);
            int status = connection.getResponseCode();
            if (status == 401 || status == 403) {
                throw new RequestFailure(manual?"Check the access code in Settings.":"Your ARETĒ session could not be verified. Sign in again.");
            }
            if (status == 404 || status == 405) {
                throw new RequestFailure("Check the full Worker URL in Settings.");
            }
            if (status == 429) {
                throw new RequestFailure("Too many requests. Try again in a minute.");
            }
            if (status != 200) {
                throw new RequestFailure("Your Cloudflare Worker could not plan this request.");
            }
            try (InputStream input = connection.getInputStream()) {
                return parse(read(input));
            }
        } catch (RequestFailure error) {
            throw error;
        } catch (SocketTimeoutException error) {
            throw new IOException("Cloudflare did not reply in time. Try again.");
        } catch (JSONException error) {
            throw new IOException("The Worker returned an unreadable plan.");
        } catch (IOException | IllegalArgumentException error) {
            throw new IOException("Could not connect to your Cloudflare Worker.");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void writeJson(HttpsURLConnection connection, String token, byte[] payload,
                                  int connectTimeout, int readTimeout) throws IOException {
        connection.setInstanceFollowRedirects(false);
        connection.setUseCaches(false);
        connection.setConnectTimeout(connectTimeout);
        connection.setReadTimeout(readTimeout);
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "ARETE/" + BuildConfig.VERSION_NAME + " (Android)");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("Cache-Control", "no-store");
        connection.setFixedLengthStreamingMode(payload.length);
        connection.setDoOutput(true);
        try (OutputStream output = connection.getOutputStream()) {
            output.write(payload);
        }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static URI httpsUri(String value) {
        try {
            URI uri = URI.create(value);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && (uri.getPort() == -1 || uri.getPort() == 443) && uri.getRawUserInfo() == null
                && uri.getRawQuery() == null && uri.getRawFragment() == null && value.length() <= 600) {
                return uri;
            }
        } catch (IllegalArgumentException ignored) {
        }
        throw new IllegalArgumentException("Enter the full HTTPS URL of your Worker.");
    }

    private static String read(InputStream input) throws IOException {
        ByteArrayOutputStream reply = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int length;
        while ((length = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new RequestFailure("Request cancelled.");
            if (reply.size() + length > MAX_REPLY_BYTES) {
                throw new RequestFailure("The Worker returned an unreadable plan.");
            }
            reply.write(buffer, 0, length);
        }
        return new String(reply.toByteArray(), StandardCharsets.UTF_8);
    }

    private static Result parse(String text) throws JSONException, RequestFailure {
        JSONTokener input = new JSONTokener(text);
        Object value = input.nextValue();
        if (!(value instanceof JSONObject) || input.nextClean() != 0) {
            throw new RequestFailure("The Worker returned an unreadable plan.");
        }
        JSONObject response = (JSONObject) value;
        Object candidate = response.opt("answer");
        String answer = candidate instanceof String ? ((String) candidate).trim() : "";
        if (answer.isEmpty() || answer.length() > 4000) {
            throw new RequestFailure("The Worker returned an unreadable plan.");
        }
        return new Result(answer, validateDraft(response.optJSONObject("draft")));
    }

    private static JSONObject validateDraft(JSONObject supplied) throws JSONException {
        if (supplied == null) return null;
        String title = supplied.optString("title").trim();
        String date = supplied.optString("date");
        String start = supplied.optString("time");
        String end = supplied.optString("endTime");
        String kind = supplied.optString("kind");
        if (title.isEmpty() || title.length() > 160 || title.matches("(?s).*\\p{Cntrl}.*")
            || !("task".equals(kind) || "event".equals(kind))) return null;
        try {
            if (!LocalDate.parse(date).toString().equals(date)) return null;
            if (!start.isEmpty()) LocalTime.parse(start);
            if (!end.isEmpty() && (start.isEmpty() || !LocalTime.parse(end).isAfter(LocalTime.parse(start)))) return null;
            if (!(start.isEmpty() || start.matches("\\d{2}:\\d{2}"))
                || !(end.isEmpty() || end.matches("\\d{2}:\\d{2}"))) return null;
        } catch (DateTimeParseException error) {
            return null;
        }
        return new JSONObject().put("title", title).put("date", date).put("time", start)
            .put("endTime", end).put("kind", kind);
    }

    private static final class RequestFailure extends IOException {
        RequestFailure(String message) {
            super(message);
        }
    }
}
