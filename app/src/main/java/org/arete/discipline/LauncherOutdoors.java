package org.arete.discipline;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

/** City-level weather and an on-device calculation of sunrise and sunset. */
final class LauncherOutdoors {
    private static final String FILE = "arete_widget_outdoors";
    private static final String SEARCH_HOST = "geocoding-api.open-meteo.com";
    private static final String FORECAST_HOST = "api.open-meteo.com";
    private static final long WEATHER_REFRESH = Duration.ofMinutes(90).toMillis();
    private static final long WEATHER_EXPIRES = Duration.ofHours(6).toMillis();
    private static final long RETRY_DELAY = Duration.ofMinutes(20).toMillis();
    private static final ExecutorService FORECAST = Executors.newSingleThreadExecutor();
    private static boolean inFlight;

    static final class City {
        final int id;
        final String name, description;
        final double latitude, longitude;
        final ZoneId zone;

        City(int id, String name, String description, double latitude, double longitude, ZoneId zone) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.latitude = latitude;
            this.longitude = longitude;
            this.zone = zone;
        }
    }

    private LauncherOutdoors() {}

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static City selected(Context context) {
        SharedPreferences saved = prefs(context);
        String name = saved.getString("name", "");
        if (name.isEmpty()) return null;
        try {
            return new City(saved.getInt("city", 0), name, saved.getString("description", name),
                Double.longBitsToDouble(saved.getLong("latitude", 0L)),
                Double.longBitsToDouble(saved.getLong("longitude", 0L)),
                ZoneId.of(saved.getString("zone", "UTC")));
        } catch (RuntimeException invalid) { return null; }
    }

    static void select(Context context, City city) {
        SharedPreferences.Editor edit = prefs(context).edit().clear();
        if (city != null) edit.putInt("city", city.id).putString("name", city.name)
            .putString("description", city.description).putLong("latitude", Double.doubleToLongBits(city.latitude))
            .putLong("longitude", Double.doubleToLongBits(city.longitude)).putString("zone", city.zone.getId());
        edit.apply();
        LauncherWidgets.refresh(context);
    }

    static List<City> search(String query) throws IOException {
        Uri uri = new Uri.Builder().scheme("https").authority(SEARCH_HOST).path("v1/search")
            .appendQueryParameter("name", query.trim()).appendQueryParameter("count", "6")
            .appendQueryParameter("language", "en").appendQueryParameter("format", "json").build();
        JSONArray matches = get(uri).optJSONArray("results");
        List<City> cities = new ArrayList<>();
        for (int i = 0; matches != null && i < Math.min(6, matches.length()); i++) {
            JSONObject item = matches.optJSONObject(i);
            if (item == null) continue;
            String name = item.optString("name").trim(), region = item.optString("admin1").trim();
            String country = item.optString("country").trim();
            double lat = item.optDouble("latitude"), lon = item.optDouble("longitude");
            int id = item.optInt("id");
            if (name.isEmpty() || id <= 0 || !Double.isFinite(lat) || !Double.isFinite(lon)
                    || Math.abs(lat) > 90 || Math.abs(lon) > 180) continue;
            try {
                ZoneId zone = ZoneId.of(item.getString("timezone"));
                String description = name;
                if (!region.isEmpty() && !region.equalsIgnoreCase(name) && !region.equalsIgnoreCase(country)) {
                    description += ", " + region;
                }
                if (!country.isEmpty() && !country.equalsIgnoreCase(name)) description += ", " + country;
                cities.add(new City(id, name, description, lat, lon, zone));
            } catch (JSONException | java.time.DateTimeException unavailable) { /* Skip incomplete results. */ }
        }
        return cities;
    }

    static String conditions(Context context, City city, ZonedDateTime now) {
        SharedPreferences saved = prefs(context);
        if (saved.getInt("city", 0) != city.id) return "Checking weather…";
        refreshForecast(context, city, saved);
        long elapsed = now.toInstant().toEpochMilli() - saved.getLong("observed", 0);
        if (elapsed < 0 || elapsed >= WEATHER_EXPIRES) {
            return saved.getBoolean("offline", false) ? "Weather unavailable" : "Checking weather…";
        }
        int degrees = saved.getInt("degrees", 0);
        String summary = elapsed < WEATHER_REFRESH ? description(saved.getInt("conditions", -1)) : "Last update";
        return degrees + "° · " + summary;
    }

    private static synchronized void refreshForecast(Context context, City city, SharedPreferences saved) {
        long now = System.currentTimeMillis();
        long previous = saved.getLong("observed", 0);
        long retry = saved.getLong("retry", 0);
        if (inFlight || saved.contains("hourly") && previous <= now && now - previous < WEATHER_REFRESH
                || retry > now && retry - now <= RETRY_DELAY) return;
        Context app = context.getApplicationContext();
        inFlight = true;
        saved.edit().putLong("retry", now + RETRY_DELAY).apply();
        FORECAST.execute(() -> {
            try {
                Uri uri = new Uri.Builder().scheme("https").authority(FORECAST_HOST).path("v1/forecast")
                    .appendQueryParameter("latitude", String.valueOf(Math.round(city.latitude * 100) / 100.0))
                    .appendQueryParameter("longitude", String.valueOf(Math.round(city.longitude * 100) / 100.0))
                    .appendQueryParameter("current", "temperature_2m,weather_code")
                    .appendQueryParameter("hourly", "temperature_2m")
                    .appendQueryParameter("forecast_hours", "12")
                    .appendQueryParameter("timeformat", "unixtime").build();
                JSONObject forecast = get(uri);
                JSONObject current = forecast.getJSONObject("current");
                double degrees = current.getDouble("temperature_2m");
                if (!Double.isFinite(degrees) || degrees < -100 || degrees > 80) throw new IOException("Missing temperature");
                if (saved.getInt("city", 0) == city.id) {
                    SharedPreferences.Editor result = saved.edit().putLong("observed", System.currentTimeMillis())
                        .putInt("degrees", (int)Math.round(degrees)).remove("humidity").remove("feels")
                        .putInt("conditions", current.optInt("weather_code", -1)).putBoolean("offline", false);
                    JSONObject hourly = forecast.optJSONObject("hourly");
                    result.putString("hourly", hourly == null ? "{}" : hourly.toString());
                    result.apply();
                }
            } catch (IOException | JSONException | RuntimeException failure) {
                if (saved.getInt("city", 0) == city.id) saved.edit().putBoolean("offline", true).apply();
            } finally {
                synchronized (LauncherOutdoors.class) { inFlight = false; }
                new Handler(Looper.getMainLooper()).post(() -> LauncherWidgets.refresh(app));
            }
        });
    }

    /** UTC instants keep these columns in chronological order through daylight-saving changes. */
    static String[][] hourly(Context context, City city, ZonedDateTime now) {
        SharedPreferences saved = prefs(context);
        long elapsed = now.toInstant().toEpochMilli() - saved.getLong("observed", 0);
        if (city.id != saved.getInt("city", 0) || elapsed < 0 || elapsed >= WEATHER_EXPIRES) return null;
        try {
            JSONObject hours = new JSONObject(saved.getString("hourly", "{}"));
            DateTimeFormatter clock = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a");
            return fourHours(hours, now.withZoneSameInstant(city.zone), clock);
        } catch (JSONException invalid) { return null; }
    }

    static String[][] fourHours(JSONObject hours, ZonedDateTime now, DateTimeFormatter clock) {
        JSONArray times = hours.optJSONArray("time"), temperatures = hours.optJSONArray("temperature_2m");
        if (times == null || temperatures == null) return null;
        String[][] rows = new String[4][2];
        long current = now.toEpochSecond(), previous = 0;
        int n = 0;
        for (int i = 0; i < times.length(); i++) {
            long time = times.optLong(i);
            if (time <= current) continue;
            if (n == 0 ? time > current + 3600 : time != previous + 3600) return null;
            double temp = temperatures.optDouble(i);
            if (!Double.isFinite(temp) || temp < -100 || temp > 80) return null;
            rows[n][0] = clock.format(Instant.ofEpochSecond(time).atZone(now.getZone()));
            rows[n][1] = Math.round(temp) + "°";
            previous = time;
            if (++n == 4) return rows;
        }
        return null;
    }

    private static JSONObject get(Uri uri) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(uri.toString()).openConnection();
        try {
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(6000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "ARETE/" + BuildConfig.VERSION_NAME + " (Android)");
            if (connection.getResponseCode() != 200) throw new IOException("Weather service unavailable");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] block = new byte[2048];
                int count;
                while ((count = input.read(block)) != -1) {
                    if (data.size() + count > 64_000) throw new IOException("Weather response exceeds limit");
                    data.write(block, 0, count);
                }
                return new JSONObject(new String(data.toByteArray(), StandardCharsets.UTF_8));
            } catch (JSONException invalid) { throw new IOException("Unreadable weather data", invalid); }
        } finally { connection.disconnect(); }
    }

    private static String description(int code) {
        return switch (code) {
            case 0 -> "Clear sky";
            case 1 -> "Mostly clear";
            case 2 -> "Partly cloudy";
            case 3 -> "Cloudy";
            case 45, 48 -> "Fog";
            case 51, 53, 55, 56, 57 -> "Drizzle";
            case 61, 63, 65, 66, 67 -> "Rain";
            case 71, 73, 75, 77, 85, 86 -> "Snow";
            case 80, 81, 82 -> "Showers";
            case 95, 96, 99 -> "Thunderstorms";
            default -> "Current forecast";
        };
    }

    static final class Window {
        final Instant start, end;
        Window(Instant start, Instant end) { this.start = start; this.end = end; }
    }

    // NOAA solar-position approximation with the standard horizon for atmospheric refraction.
    static Window daylight(LocalDate localDate, City city) {
        double phase = 2 * Math.PI * (localDate.getDayOfYear() - 1) / localDate.lengthOfYear();
        double equation = 229.18 * (.000075 + .001868 * Math.cos(phase) - .032077 * Math.sin(phase)
            - .014615 * Math.cos(2 * phase) - .040849 * Math.sin(2 * phase));
        double declination = .006918 - .399912 * Math.cos(phase) + .070257 * Math.sin(phase)
            - .006758 * Math.cos(2 * phase) + .000907 * Math.sin(2 * phase)
            - .002697 * Math.cos(3 * phase) + .001480 * Math.sin(3 * phase);
        double latitude = Math.toRadians(city.latitude);
        double angle = hourAngle(latitude, declination, -0.833);
        if (!Double.isFinite(angle)) return null;
        double noon = 720 - 4 * city.longitude - equation;
        Instant midnight = localDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant start = midnight.plusSeconds(Math.round(60 * (noon - 4 * angle)));
        Instant end = midnight.plusSeconds(Math.round(60 * (noon + 4 * angle)));
        int shift = Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(start.atZone(city.zone).toLocalDate(), localDate));
        if (shift != 0) { start = start.plusSeconds(shift * 86_400L); end = end.plusSeconds(shift * 86_400L); }
        return end.isAfter(start) ? new Window(start, end) : null;
    }

    private static double hourAngle(double latitude, double declination, double elevation) {
        double cosine = (Math.sin(Math.toRadians(elevation)) - Math.sin(latitude) * Math.sin(declination))
            / (Math.cos(latitude) * Math.cos(declination));
        return Math.toDegrees(Math.acos(cosine));
    }
}
