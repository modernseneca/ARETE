package org.arete.discipline;

import android.annotation.TargetApi;
import android.content.Context;
import android.content.pm.PackageManager;
import android.health.connect.AggregateRecordsRequest;
import android.health.connect.AggregateRecordsResponse;
import android.health.connect.HealthConnectException;
import android.health.connect.HealthConnectManager;
import android.health.connect.TimeInstantRangeFilter;
import android.health.connect.datatypes.AggregationType;
import android.health.connect.datatypes.ExerciseSessionRecord;
import android.health.connect.datatypes.SleepSessionRecord;
import android.health.connect.datatypes.StepsRecord;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.OutcomeReceiver;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Optional foreground-only reads from Android's on-device Health Connect service. */
final class HealthTilesData {
    static final String READ_STEPS = "android.permission.health.READ_STEPS";
    static final String READ_SLEEP = "android.permission.health.READ_SLEEP";
    static final String READ_EXERCISE = "android.permission.health.READ_EXERCISE";

    private static final String[] READ_PERMISSIONS = {READ_STEPS, READ_SLEEP, READ_EXERCISE};
    private static final Snapshot UNAVAILABLE = new Snapshot(null, null, null);

    private HealthTilesData() {}

    static final class Snapshot {
        final Long steps;
        final Long sleepMinutes;
        final Long exerciseMinutes;

        Snapshot(Long steps, Long sleepMinutes, Long exerciseMinutes) {
            this.steps = steps;
            this.sleepMinutes = sleepMinutes;
            this.exerciseMinutes = exerciseMinutes;
        }
    }

    static boolean isAvailable(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                && Api34.manager(context) != null;
    }

    static String[] missingPermissions(Context context) {
        if (!isAvailable(context)) return new String[0];

        ArrayList<String> missing = new ArrayList<>();
        for (String permission : READ_PERMISSIONS) {
            if (!granted(context, permission)) missing.add(permission);
        }
        return missing.toArray(new String[0]);
    }

    /** Calls back once on the main thread. Null fields represent inaccessible or absent data. */
    static void read(Context context, Consumer<Snapshot> callback) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Api34.read(context, callback);
        } else {
            new Handler(Looper.getMainLooper()).post(() -> callback.accept(UNAVAILABLE));
        }
    }

    static boolean granted(Context context, String permission) {
        return context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    /** One optional history bucket. A missing sample is distinct from a failed read. */
    static CompletableFuture<Long> historyTotal(Context context, boolean sleep, Instant start, Instant end) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || !start.isBefore(end))
            return CompletableFuture.completedFuture(null);
        return Api34.historyTotal(context, sleep, start, end);
    }

    private static Long minutes(Long milliseconds) {
        return milliseconds == null ? null : TimeUnit.MILLISECONDS.toMinutes(milliseconds);
    }

    @TargetApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private static final class Api34 {
        static HealthConnectManager manager(Context context) {
            return context.getSystemService(HealthConnectManager.class);
        }

        static void read(Context context, Consumer<Snapshot> callback) {
            Executor main = context.getMainExecutor();
            HealthConnectManager manager = manager(context);
            if (manager == null) {
                main.execute(() -> callback.accept(UNAVAILABLE));
                return;
            }

            ZonedDateTime now = ZonedDateTime.now();
            LocalDate date = now.toLocalDate();
            Instant current = now.toInstant();
            Instant morning = date.atStartOfDay(now.getZone()).toInstant();
            // Keep previous evening's sleep together after midnight and omit later daytime naps.
            Instant evening = date.minusDays(1).atTime(18, 0).atZone(now.getZone()).toInstant();
            Instant noon = date.atTime(12, 0).atZone(now.getZone()).toInstant();
            Instant nightEnd = current.isBefore(noon) ? current : noon;

            CompletableFuture<Long> steps = total(context, manager, main, READ_STEPS,
                    StepsRecord.STEPS_COUNT_TOTAL, morning, current);
            CompletableFuture<Long> sleep = total(context, manager, main, READ_SLEEP,
                    SleepSessionRecord.SLEEP_DURATION_TOTAL, evening, nightEnd);
            CompletableFuture<Long> exercise = total(context, manager, main, READ_EXERCISE,
                    ExerciseSessionRecord.EXERCISE_DURATION_TOTAL, morning, current);

            CompletableFuture.allOf(steps, sleep, exercise).thenRunAsync(() -> {
                callback.accept(new Snapshot(steps.join(), minutes(sleep.join()), minutes(exercise.join())));
            }, main);
        }

        static CompletableFuture<Long> historyTotal(Context context, boolean sleep, Instant start, Instant end) {
            HealthConnectManager manager = manager(context);
            if (manager == null) throw new IllegalStateException("Health Connect unavailable");
            if (sleep) return aggregate(manager, context.getMainExecutor(), SleepSessionRecord.SLEEP_DURATION_TOTAL,
                    start, end).thenApply(HealthTilesData::minutes);
            return aggregate(manager, context.getMainExecutor(), StepsRecord.STEPS_COUNT_TOTAL, start, end);
        }

        private static CompletableFuture<Long> total(
                Context context, HealthConnectManager manager, Executor main, String permission,
                AggregationType<Long> metric, Instant start, Instant end) {
            if (!start.isBefore(end) || !granted(context, permission)) {
                return CompletableFuture.completedFuture(null);
            }

            return aggregate(manager, main, metric, start, end).exceptionally(error -> null);
        }

        private static CompletableFuture<Long> aggregate(HealthConnectManager manager, Executor main,
                AggregationType<Long> metric, Instant start, Instant end) {
            TimeInstantRangeFilter range = new TimeInstantRangeFilter.Builder()
                    .setStartTime(start)
                    .setEndTime(end)
                    .build();
            AggregateRecordsRequest<Long> request = new AggregateRecordsRequest.Builder<Long>(range)
                    .addAggregationType(metric)
                    .build();
            CompletableFuture<Long> result = new CompletableFuture<>();
            try {
                manager.aggregate(request, main,
                        new OutcomeReceiver<AggregateRecordsResponse<Long>, HealthConnectException>() {
                            @Override
                            public void onResult(AggregateRecordsResponse<Long> response) {
                                result.complete(response.get(metric));
                            }

                            @Override
                            public void onError(HealthConnectException error) {
                                result.completeExceptionally(error);
                            }
                        });
            } catch (IllegalStateException | SecurityException error) {
                // The provider or the permission can change between the check and the read.
                result.completeExceptionally(error);
            }
            return result;
        }
    }
}
