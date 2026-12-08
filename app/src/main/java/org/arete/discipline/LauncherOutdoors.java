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

/** City-level weather and an on-device photographically useful daylight window. */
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

    static LauncherWidgets.Tile tile(Context context, LauncherWidgets.Kind kind, ZonedDateTime now, boolean dark) {
        City city = selected(context);
        boolean summaryCard = kind == LauncherWidgets.Kind.WEATHER_BRIEF;
        boolean weather = summaryCard || kind == LauncherWidgets.Kind.WEATHER;
        String name = summaryCard ? "Weather brief" : weather ? "Weather" : "Golden hour";
        if (city == null) return new LauncherWidgets.Tile(name, "Choose a city", "Tap to set up", "", "", "", -1, dark);
        if (!weather) return goldenHour(context, city, now, dark);
        SharedPreferences saved = prefs(context);
        refreshForecast(context, city, saved);
        long elapsed = System.currentTimeMillis() - saved.getLong("observed", 0);
        if (elapsed < 0 || elapsed >= WEATHER_EXPIRES) {
            String status = saved.getBoolean("offline", false) ? "Weather unavailable" : "Checking weather…";
            return new LauncherWidgets.Tile(name, "—", city.name, status, "", "", -1, dark);
        }
        int humidity = saved.getInt("humidity", -1);
        String temperature = saved.getInt("degrees", 0) + "°";
        String summary = elapsed < WEATHER_REFRESH ? description(saved.getInt("conditions", -1)) : "Last update";
        if (summaryCard) {
            String feelsLike = saved.contains("feels") ? "Feels like " + saved.getInt("feels", 0) + "° · " : "";
            String details = feelsLike + summary;
            return new LauncherWidgets.Tile(name, temperature + " in " + city.name, details,
                humidity < 0 ? "" : humidity + "% humidity", "", "", -1, dark);
        }
        return new LauncherWidgets.Tile(name, temperature, city.name, summary,
            humidity < 0 ? "" : humidity + "%", "", humidity, dark);
    }

    private static synchronized void refreshForecast(Context context, City city, SharedPreferences saved) {
        long now = System.currentTimeMillis();
        long previous = saved.getLong("observed", 0);
        long retry = saved.getLong("retry", 0);
        if (inFlight || previous <= now && now - previous < WEATHER_REFRESH || retry > now && retry - now <= RETRY_DELAY) return;
        Context app = context.getApplicationContext();
        inFlight = true;
        saved.edit().putLong("retry", now + RETRY_DELAY).apply();
        FORECAST.execute(() -> {
            try {
                Uri uri = new Uri.Builder().scheme("https").authority(FORECAST_HOST).path("v1/forecast")
                    .appendQueryParameter("latitude", String.valueOf(Math.round(city.latitude * 100) / 100.0))
                    .appendQueryParameter("longitude", String.valueOf(Math.round(city.longitude * 100) / 100.0))
                    .appendQueryParameter("current", "temperature_2m,apparent_temperature,relative_humidity_2m,weather_code").build();
                JSONObject current = get(uri).getJSONObject("current");
                double degrees = current.getDouble("temperature_2m");
                double apparent = current.optDouble("apparent_temperature");
                int humidity = current.optInt("relative_humidity_2m", -1);
                if (!Double.isFinite(degrees) || degrees < -100 || degrees > 80) throw new IOException("Missing temperature");
                if (saved.getInt("city", 0) == city.id) {
                    SharedPreferences.Editor result = saved.edit().putLong("observed", System.currentTimeMillis())
                        .putInt("degrees", (int)Math.round(degrees)).putInt("humidity", humidity >= 0 && humidity <= 100 ? humidity : -1)
                        .putInt("conditions", current.optInt("weather_code", -1)).putBoolean("offline", false);
                    if (Double.isFinite(apparent)) result.putInt("feels", (int)Math.round(apparent));
                    else result.remove("feels");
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

    private static LauncherWidgets.Tile goldenHour(Context context, City city, ZonedDateTime now, boolean dark) {
        ZonedDateTime here = now.withZoneSameInstant(city.zone);
        Instant time = here.toInstant();
        Window morning = solarWindow(here.toLocalDate(), city, true);
        Window evening = solarWindow(here.toLocalDate(), city, false);
        Window next = morning != null && time.isBefore(morning.end) ? morning
            : evening != null && time.isBefore(evening.end) ? evening : solarWindow(here.toLocalDate().plusDays(1), city, true);
        if (next == null) return new LauncherWidgets.Tile("Golden hour", "—", city.name, "No calculated window", "", "", -1, dark);
        DateTimeFormatter format = DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a");
        String start = format.format(next.start.atZone(city.zone));
        String end = format.format(next.end.atZone(city.zone));
        boolean active = !time.isBefore(next.start);
        boolean tomorrow = !next.start.atZone(city.zone).toLocalDate().equals(here.toLocalDate());
        int progress = active ? (int) (100 * Duration.between(next.start, time).getSeconds()
            / Duration.between(next.start, next.end).getSeconds()) : 0;
        String caption = active ? "Ends in " + remaining(Duration.between(time, next.end))
            : (tomorrow ? "Tomorrow morning" : "Starts in " + remaining(Duration.between(time, next.start)));
        return new LauncherWidgets.Tile("Golden hour", active ? "Now" : start, caption, city.name, start, end, progress, dark);
    }

    private static String remaining(Duration duration) {
        long minutes = Math.max(1, (duration.getSeconds() + 59) / 60);
        if (minutes < 60) return minutes + " min";
        long remainder = minutes % 60;
        return minutes / 60 + "h" + (remainder == 0 ? "" : " " + remainder + "m");
    }

    static final class Window {
        final Instant start, end;
        Window(Instant start, Instant end) { this.start = start; this.end = end; }
    }

    // NOAA solar-position approximation. The golden band here runs from –4° to +6° elevation.
    static Window solarWindow(LocalDate localDate, City city, boolean sunrise) {
        double phase = 2 * Math.PI * (localDate.getDayOfYear() - 1) / localDate.lengthOfYear();
        double equation = 229.18 * (.000075 + .001868 * Math.cos(phase) - .032077 * Math.sin(phase)
            - .014615 * Math.cos(2 * phase) - .040849 * Math.sin(2 * phase));
        double declination = .006918 - .399912 * Math.cos(phase) + .070257 * Math.sin(phase)
            - .006758 * Math.cos(2 * phase) + .000907 * Math.sin(2 * phase)
            - .002697 * Math.cos(3 * phase) + .001480 * Math.sin(3 * phase);
        double latitude = Math.toRadians(city.latitude);
        double low = hourAngle(latitude, declination, -4), high = hourAngle(latitude, declination, 6);
        if (!Double.isFinite(low) || !Double.isFinite(high)) return null;
        double noon = 720 - 4 * city.longitude - equation;
        Instant midnight = localDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant start = midnight.plusSeconds(Math.round(60 * (noon + (sunrise ? -4 * low : 4 * high))));
        Instant end = midnight.plusSeconds(Math.round(60 * (noon + (sunrise ? -4 * high : 4 * low))));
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
