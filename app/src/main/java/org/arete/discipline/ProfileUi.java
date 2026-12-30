package org.arete.discipline;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.LruCache;
import android.view.View;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.UserInfo;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

/** Loads a selected image, a Google profile photo, or initials in that order. */
final class ProfileUi {
    private static final int EDGE = 384;
    private static final int MAX_DECODE_EDGE = 1024;
    private static final int MAX_LOCAL_BYTES = 24 * 1024 * 1024;
    private static final int MAX_REMOTE_BYTES = 2 * 1024 * 1024;
    private static final long PHOTO_CACHE_MS = 15 * 60_000L;
    private static final long FAILED_CACHE_MS = 45_000L;
    private static final ExecutorService READS = Executors.newFixedThreadPool(2);
    private static final ExecutorService WRITES = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // Only the main thread accesses these caches and view registrations.
    private static final LruCache<String, CachedPhoto> PHOTOS = new LruCache<>(8);
    private static final Map<String, List<WeakReference<Avatar>>> WAITERS = new HashMap<>();
    private static final Set<Avatar> ATTACHED = Collections.newSetFromMap(new WeakHashMap<>());

    private ProfileUi() {}

    static View avatar(Context context, String name, int foreground, int surface) {
        return new Avatar(context, initials(name), foreground, surface);
    }

    static String identity(Context context) {
        return identity(account(context));
    }

    static String identity(FirebaseUser user) {
        return user == null ? "local" : digest(user.getUid());
    }

    static FirebaseUser account(Context context) {
        FirebaseAuth auth = AreteAccounts.auth(context);
        return auth == null ? null : auth.getCurrentUser();
    }

    static boolean hasCustomPhoto(Context context) {
        return photoFile(context, identity(context)).isFile();
    }

    static void savePhoto(Context context, Uri selection, String owner, Consumer<Boolean> completed) {
        Context app = context.getApplicationContext();
        WRITES.execute(() -> {
            boolean saved = false;
            try (InputStream input = app.getContentResolver().openInputStream(selection)) {
                Bitmap photo = readPhoto(app, input, MAX_LOCAL_BYTES);
                saved = photo != null && saveCustomPhoto(app, owner, photo);
            } catch (IOException | RuntimeException ignored) {
            }
            boolean result = saved;
            MAIN.post(() -> {
                if (result) photoChanged();
                completed.accept(result);
            });
        });
    }

    static void removePhoto(Context context, String owner, Consumer<Boolean> completed) {
        Context app = context.getApplicationContext();
        WRITES.execute(() -> {
            File target = photoFile(app, owner);
            boolean removed;
            try {
                new AtomicFile(target).delete();
                removed = !target.exists() && !new File(target.getPath()+".bak").exists()
                    && !new File(target.getPath()+".new").exists();
            } catch (SecurityException inaccessible) {
                removed = false;
            }
            boolean cleared = removed;
            MAIN.post(() -> {
                if (cleared) photoChanged();
                completed.accept(cleared);
            });
        });
    }

    private static boolean saveCustomPhoto(Context app, String owner, Bitmap photo) {
        File target = photoFile(app, owner);
        File directory = target.getParentFile();
        if (directory == null || !directory.isDirectory() && !directory.mkdirs()) return false;
        AtomicFile data = new AtomicFile(target);
        FileOutputStream output = null;
        try {
            output = data.startWrite();
            if (!photo.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                data.failWrite(output);
                return false;
            }
            data.finishWrite(output);
            return true;
        } catch (IOException | RuntimeException error) {
            if (output != null) data.failWrite(output);
            return false;
        }
    }

    private static File photoFile(Context context, String owner) {
        return new File(new File(context.getFilesDir(), "profile"), owner + ".png");
    }

    private static void photoChanged() {
        PHOTOS.evictAll();
        for (Avatar view : new ArrayList<>(ATTACHED)) view.reload();
    }

    private static void load(Avatar avatar) {
        Context app = avatar.getContext().getApplicationContext();
        String owner = identity(app);
        File local = photoFile(app, owner);
        URI remote = googlePhoto(app);
        boolean custom = local.isFile();
        if (!custom && remote == null) return;
        String key = owner + "/" + (custom ? local.lastModified() + ":" + local.length() : "") + "/" + remote;
        avatar.photoKey = key;
        CachedPhoto cached = PHOTOS.get(key);
        if (cached != null && SystemClock.uptimeMillis() < cached.until) {
            avatar.showPhoto(cached.bitmap);
            return;
        }
        List<WeakReference<Avatar>> waiting = WAITERS.get(key);
        if (waiting != null) {
            waiting.removeIf(reference -> reference.get() == null);
            waiting.add(new WeakReference<>(avatar));
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(new WeakReference<>(avatar));
        WAITERS.put(key, waiting);
        READS.execute(() -> {
            Bitmap bitmap = custom ? BitmapFactory.decodeFile(local.getPath()) : null;
            if (bitmap == null && remote != null) bitmap = fetchPhoto(app, remote);
            Bitmap photo = bitmap;
            MAIN.post(() -> {
                List<WeakReference<Avatar>> views = WAITERS.remove(key);
                if (!owner.equals(identity(app))) return;
                long lifetime = photo == null ? FAILED_CACHE_MS : PHOTO_CACHE_MS;
                PHOTOS.put(key, new CachedPhoto(photo, SystemClock.uptimeMillis() + lifetime));
                if (views == null) return;
                for (WeakReference<Avatar> reference : views) {
                    Avatar view = reference.get();
                    if (view != null && view.isAttachedToWindow() && key.equals(view.photoKey)) view.showPhoto(photo);
                }
            });
        });
    }

    private static URI googlePhoto(Context app) {
        FirebaseUser user = AreteAccounts.verifiedUser(app);
        if (user == null) return null;
        for (UserInfo info : user.getProviderData()) {
            if (!"google.com".equals(info.getProviderId())) continue;
            URI photo = trustedGooglePhoto(info.getPhotoUrl());
            return photo != null ? photo : trustedGooglePhoto(user.getPhotoUrl());
        }
        return null;
    }

    private static URI trustedGooglePhoto(Uri photo) {
        if (photo == null) return null;
        try {
            URI url = URI.create(photo.toString());
            String host = url.getHost();
            if ("https".equalsIgnoreCase(url.getScheme()) && host != null
                    && host.toLowerCase(Locale.ROOT).matches("lh[1-6]\\.googleusercontent\\.com")
                    && url.getUserInfo() == null && (url.getPort() == -1 || url.getPort() == 443)) return url;
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    private static Bitmap fetchPhoto(Context app, URI photo) {
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) photo.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(4_000);
            connection.setReadTimeout(4_000);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept", "image/*");
            if (connection.getResponseCode() != 200 || connection.getContentLengthLong() > MAX_REMOTE_BYTES) return null;
            try (InputStream input = connection.getInputStream()) {
                return readPhoto(app, input, MAX_REMOTE_BYTES);
            }
        } catch (IOException | RuntimeException ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static Bitmap readPhoto(Context context, InputStream input, int maxBytes) throws IOException {
        if (input == null) return null;
        File staged = File.createTempFile("profile-photo-", ".image", context.getCacheDir());
        try {
            try (FileOutputStream output = new FileOutputStream(staged)) {
                byte[] buffer = new byte[16 * 1024];
                int total = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > maxBytes) return null;
                    output.write(buffer, 0, count);
                }
            }
            Bitmap source = decode(staged);
            if (source == null) return null;
            try {
                Bitmap result = Bitmap.createBitmap(EDGE, EDGE, Bitmap.Config.ARGB_8888);
                float scale = (float) EDGE / Math.min(source.getWidth(), source.getHeight());
                float width = source.getWidth() * scale;
                float height = source.getHeight() * scale;
                float left = (EDGE - width) / 2f;
                float top = (EDGE - height) / 2f;
                new Canvas(result).drawBitmap(source, null, new RectF(left, top, left + width, top + height),
                    new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                return result;
            } finally {
                source.recycle();
            }
        } finally {
            staged.delete();
        }
    }

    private static Bitmap decode(File source) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(source), (decoder, info, ignored) -> {
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                int longest = Math.max(width, height);
                if (longest > MAX_DECODE_EDGE) {
                    decoder.setTargetSize(Math.max(1, (int) ((long) width * MAX_DECODE_EDGE / longest)),
                        Math.max(1, (int) ((long) height * MAX_DECODE_EDGE / longest)));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(source.getPath(), options);
        if (options.outWidth < 1 || options.outHeight < 1) return null;
        int largest = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (largest / options.inSampleSize > MAX_DECODE_EDGE) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        Bitmap bitmap = BitmapFactory.decodeFile(source.getPath(), options);
        if (bitmap == null) return null;
        int orientation;
        try {
            orientation = new ExifInterface(source.getPath()).getAttributeInt(ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL);
        } catch (IOException ignored) {
            return bitmap;
        }
        Matrix matrix = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: matrix.setScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_180: matrix.setRotate(180); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: matrix.setScale(1, -1); break;
            case ExifInterface.ORIENTATION_TRANSPOSE: matrix.setRotate(90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_90: matrix.setRotate(90); break;
            case ExifInterface.ORIENTATION_TRANSVERSE: matrix.setRotate(-90); matrix.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_ROTATE_270: matrix.setRotate(-90); break;
            default: return bitmap;
        }
        Bitmap corrected = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        if (corrected != bitmap) bitmap.recycle();
        return corrected;
    }

    private static String digest(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(32);
            for (int i = 0; i < 16; i++) {
                result.append(Character.forDigit((bytes[i] >>> 4) & 15, 16));
                result.append(Character.forDigit(bytes[i] & 15, 16));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static String initials(String value) {
        String name = value == null ? "" : value.trim();
        if (name.isEmpty()) return "A";
        String[] parts = name.split("\\s+");
        String first = new String(Character.toChars(parts[0].codePointAt(0)));
        if (parts.length > 1) first += new String(Character.toChars(parts[parts.length - 1].codePointAt(0)));
        return first.toUpperCase(Locale.getDefault());
    }

    private static final class CachedPhoto {
        final Bitmap bitmap;
        final long until;

        CachedPhoto(Bitmap bitmap, long until) {
            this.bitmap = bitmap;
            this.until = until;
        }
    }

    private static final class Avatar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Path circle = new Path();
        private final RectF bounds = new RectF();
        private final String initials;
        private final int foreground, surface;
        private Bitmap photo;
        private String photoKey;

        Avatar(Context context, String initials, int foreground, int surface) {
            super(context);
            this.initials = initials;
            this.foreground = foreground;
            this.surface = surface;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            ATTACHED.add(this);
            reload();
        }

        @Override protected void onDetachedFromWindow() {
            ATTACHED.remove(this);
            super.onDetachedFromWindow();
        }

        private void reload() {
            photoKey = null;
            showPhoto(null);
            load(this);
        }

        @Override protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
            float radius = Math.min(width, height) / 2f;
            float x = width / 2f;
            float y = height / 2f;
            circle.reset();
            circle.addCircle(x, y, radius, Path.Direction.CW);
            bounds.set(x - radius, y - radius, x + radius, y + radius);
        }

        void showPhoto(Bitmap image) {
            photo = image;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = bounds.centerX();
            float y = bounds.centerY();
            paint.setColor(surface);
            if (surface == android.graphics.Color.TRANSPARENT && photo == null) {
                paint.setAlpha(255);
                paint.setShader(new android.graphics.LinearGradient(0, 0, getWidth()*.6f, getHeight(),
                    new int[]{0xff699eea,0xff8665c2,0xffcf806a},null,android.graphics.Shader.TileMode.CLAMP));
            }
            canvas.drawPath(circle, paint);
            paint.setShader(null);
            if (photo != null) {
                int layer = canvas.save();
                canvas.clipPath(circle);
                paint.setColor(0xffffffff);
                canvas.drawBitmap(photo, null, bounds, paint);
                canvas.restoreToCount(layer);
            } else {
                paint.setColor(foreground);
                paint.setTextSize(bounds.width() * .36f);
                canvas.drawText(initials, x, y - (paint.ascent() + paint.descent()) / 2f, paint);
            }
        }
    }
}
