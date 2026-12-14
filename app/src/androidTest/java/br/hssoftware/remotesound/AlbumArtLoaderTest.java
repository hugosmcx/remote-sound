package br.hssoftware.remotesound;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.widget.ImageView;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class AlbumArtLoaderTest {

    @Test
    public void reusesPersistentImageCacheAcrossLoaderInstances() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AlbumArtLoader.clearPersistentCache(context);
        byte[] imageBytes = createPng();
        AtomicInteger requestCount = new AtomicInteger();
        ServerSocket server = new ServerSocket(0);
        ExecutorService serverExecutor = Executors.newSingleThreadExecutor();
        Future<?> serverTask = serverExecutor.submit(() -> serveImages(server, imageBytes, requestCount));
        AlbumArtLoader firstLoader = new AlbumArtLoader(context);
        AlbumArtLoader secondLoader = new AlbumArtLoader(context);
        String imageUrl = "http://127.0.0.1:" + server.getLocalPort() + "/cover.png";

        try {
            loadAndWait(context, firstLoader, imageUrl);
            firstLoader.shutdown();

            loadAndWait(context, secondLoader, imageUrl);
            Thread.sleep(200);

            assertEquals(1, requestCount.get());
            File[] cachedImages = new File(context.getFilesDir(), "artwork-cache").listFiles();
            assertTrue(cachedImages != null && cachedImages.length > 0);
        } finally {
            firstLoader.shutdown();
            secondLoader.shutdown();
            server.close();
            serverExecutor.shutdownNow();
            serverTask.get(2, TimeUnit.SECONDS);
            AlbumArtLoader.clearPersistentCache(context);
        }
    }

    private byte[] createPng() throws IOException {
        Bitmap bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
        bitmap.recycle();
        return output.toByteArray();
    }

    private Void serveImages(
            ServerSocket server, byte[] imageBytes, AtomicInteger requestCount) throws IOException {
        try {
            while (true) {
                try (Socket socket = server.accept()) {
                    requestCount.incrementAndGet();
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            socket.getInputStream(), StandardCharsets.US_ASCII));
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                    }

                    OutputStream output = socket.getOutputStream();
                    output.write(("HTTP/1.1 200 OK\r\n"
                            + "Content-Type: image/png\r\n"
                            + "Content-Length: " + imageBytes.length + "\r\n"
                            + "Connection: close\r\n\r\n")
                            .getBytes(StandardCharsets.US_ASCII));
                    output.write(imageBytes);
                    output.flush();
                }
            }
        } catch (SocketException exception) {
            if (!server.isClosed()) {
                throw exception;
            }
        }
        return null;
    }

    private void loadAndWait(Context context, AlbumArtLoader loader, String imageUrl)
            throws InterruptedException {
        AtomicReference<ImageView> imageView = new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(
                () -> imageView.set(new ImageView(context)));
        loader.load(imageUrl, imageView.get());

        long deadline = System.currentTimeMillis() + 5_000;
        AtomicBoolean loaded = new AtomicBoolean();
        while (System.currentTimeMillis() < deadline) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    loaded.set(imageView.get().getDrawable() instanceof BitmapDrawable));
            if (loaded.get()) {
                return;
            }
            Thread.sleep(25);
        }
        assertTrue("The image was not loaded.", loaded.get());
    }
}
