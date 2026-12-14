package br.hssoftware.remotesound;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Log;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

public final class AlbumArtLoader {

    private static final String TAG = "AlbumArtLoader";
    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final int TARGET_IMAGE_SIZE_PX = 256;
    private static final Object DISK_CACHE_LOCK = new Object();
    private static final AtomicLong CACHE_GENERATION = new AtomicLong();

    private final File cacheDirectory;
    private final ExecutorService executor = Executors.newFixedThreadPool(3);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Map<String, Object> urlLocks = new ConcurrentHashMap<>();
    private final LruCache<String, Bitmap> memoryCache = new LruCache<String, Bitmap>(8 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap bitmap) {
            return bitmap.getByteCount() / 1024;
        }
    };

    public AlbumArtLoader(Context context) {
        cacheDirectory = new File(context.getApplicationContext().getFilesDir(), "artwork-cache");
    }

    public void load(String imageUrl, ImageView imageView) {
        imageView.setImageResource(R.drawable.empty_state_background);
        imageView.setTag(imageUrl);
        if (imageUrl.isEmpty()) {
            return;
        }

        Bitmap cachedBitmap = memoryCache.get(imageUrl);
        if (cachedBitmap != null) {
            imageView.setImageBitmap(cachedBitmap);
            return;
        }

        long cacheGeneration = CACHE_GENERATION.get();
        executor.execute(() -> {
            try {
                Object urlLock = urlLocks.computeIfAbsent(imageUrl, key -> new Object());
                Bitmap bitmap;
                synchronized (urlLock) {
                    bitmap = memoryCache.get(imageUrl);
                    if (bitmap == null) {
                        File cacheFile = getCacheFile(imageUrl);
                        synchronized (DISK_CACHE_LOCK) {
                            if (cacheGeneration == CACHE_GENERATION.get()) {
                                bitmap = loadCachedBitmap(cacheFile);
                                if (bitmap == null && cacheFile.exists() && !cacheFile.delete()) {
                                    throw new IOException(
                                            "Não foi possível remover a imagem em cache inválida.");
                                }
                            }
                        }
                        if (bitmap == null) {
                            bitmap = downloadBitmap(imageUrl, cacheFile, cacheGeneration);
                        }
                        memoryCache.put(imageUrl, bitmap);
                    }
                }

                Bitmap loadedBitmap = bitmap;
                mainHandler.post(() -> {
                    if (imageUrl.equals(imageView.getTag())) {
                        imageView.setImageBitmap(loadedBitmap);
                    }
                });
            } catch (IOException exception) {
                Log.w(TAG, "Não foi possível carregar uma imagem do catálogo.", exception);
            }
        });
    }

    public void clearMemoryCache() {
        memoryCache.evictAll();
    }

    public static void clearPersistentCache(Context context) throws IOException {
        CACHE_GENERATION.incrementAndGet();
        synchronized (DISK_CACHE_LOCK) {
            deleteRecursively(
                    new File(context.getApplicationContext().getFilesDir(), "artwork-cache"));
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }

    private File getCacheFile(String imageUrl) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(imageUrl.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder fileName = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                fileName.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
            }
            return new File(cacheDirectory, fileName + ".img");
        } catch (NoSuchAlgorithmException exception) {
            throw new IOException("Não foi possível identificar o arquivo de imagem.", exception);
        }
    }

    private Bitmap loadCachedBitmap(File cacheFile) throws IOException {
        if (!cacheFile.isFile()) {
            return null;
        }
        if (cacheFile.length() == 0 || cacheFile.length() > MAX_IMAGE_BYTES) {
            return null;
        }
        Bitmap bitmap = decodeBitmap(cacheFile.getAbsolutePath());
        return bitmap;
    }

    private Bitmap downloadBitmap(String imageUrl, File cacheFile, long cacheGeneration)
            throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(imageUrl).openConnection();
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(8_000);

        try {
            int responseCode = connection.getResponseCode();
            if (responseCode < HttpURLConnection.HTTP_OK
                    || responseCode >= HttpURLConnection.HTTP_MULT_CHOICE) {
                throw new IOException("O servidor retornou HTTP " + responseCode + ".");
            }

            byte[] imageBytes;
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8_192];
                int bytesRead;
                int totalBytes = 0;
                while ((bytesRead = input.read(buffer)) != -1) {
                    totalBytes += bytesRead;
                    if (totalBytes > MAX_IMAGE_BYTES) {
                        throw new IOException("A imagem excede o limite de tamanho.");
                    }
                    output.write(buffer, 0, bytesRead);
                }
                imageBytes = output.toByteArray();
            }

            Bitmap bitmap = decodeBitmap(imageBytes);
            if (bitmap == null) {
                throw new IOException("O arquivo recebido não é uma imagem válida.");
            }
            synchronized (DISK_CACHE_LOCK) {
                if (cacheGeneration == CACHE_GENERATION.get()) {
                    try {
                        saveImage(cacheFile, imageBytes);
                    } catch (IOException exception) {
                        Log.w(TAG, "A imagem foi carregada, mas não pôde ser armazenada em cache.", exception);
                    }
                }
            }
            return bitmap;
        } finally {
            connection.disconnect();
        }
    }

    private Bitmap decodeBitmap(String path) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight);
        return BitmapFactory.decodeFile(path, options);
    }

    private Bitmap decodeBitmap(byte[] imageBytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight);
        return BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.length, options);
    }

    private void saveImage(File cacheFile, byte[] imageBytes) throws IOException {
        if (!cacheDirectory.isDirectory()
                && !cacheDirectory.mkdirs()
                && !cacheDirectory.isDirectory()) {
            throw new IOException("Não foi possível criar o cache de imagens.");
        }

        File temporaryFile = new File(cacheFile.getAbsolutePath() + ".part");
        try (FileOutputStream output = new FileOutputStream(temporaryFile)) {
            output.write(imageBytes);
            output.flush();
            output.getFD().sync();
        } catch (IOException exception) {
            if (temporaryFile.exists() && !temporaryFile.delete()) {
                exception.addSuppressed(new IOException("Não foi possível remover a imagem temporária."));
            }
            throw exception;
        }

        if (!temporaryFile.renameTo(cacheFile)) {
            if (!temporaryFile.delete()) {
                throw new IOException("Não foi possível salvar nem remover a imagem temporária.");
            }
            throw new IOException("Não foi possível salvar a imagem no cache local.");
        }
    }

    private int calculateSampleSize(int width, int height) {
        int sampleSize = 1;
        while (width / sampleSize > TARGET_IMAGE_SIZE_PX * 2
                || height / sampleSize > TARGET_IMAGE_SIZE_PX * 2) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private static void deleteRecursively(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                throw new IOException("Não foi possível listar o cache de imagens.");
            }
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete()) {
            throw new IOException("Não foi possível apagar o cache de imagens.");
        }
    }
}
