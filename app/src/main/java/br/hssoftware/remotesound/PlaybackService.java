package br.hssoftware.remotesound;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor;
import androidx.media3.datasource.cache.SimpleCache;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.session.MediaSession;
import androidx.media3.session.MediaSessionService;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@UnstableApi
public class PlaybackService extends MediaSessionService {

    private static final long AUDIO_CACHE_SIZE_BYTES = 250L * 1024L * 1024L;
    private static volatile PlaybackService instance;

    private ExoPlayer player;
    private MediaSession mediaSession;
    private SimpleCache audioCache;
    private File audioCacheDirectory;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        audioCacheDirectory = new File(getCacheDir(), "remote-audio");
        initializePlayer();
        mediaSession = new MediaSession.Builder(this, player).build();
    }

    private void initializePlayer() {
        audioCache = new SimpleCache(
                audioCacheDirectory,
                new LeastRecentlyUsedCacheEvictor(AUDIO_CACHE_SIZE_BYTES),
                new StandaloneDatabaseProvider(this));

        CacheDataSource.Factory cacheDataSourceFactory = new CacheDataSource.Factory()
                .setCache(audioCache)
                .setUpstreamDataSourceFactory(new DefaultDataSource.Factory(
                        this,
                        new DefaultHttpDataSource.Factory()
                                .setAllowCrossProtocolRedirects(true)))
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR);

        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(cacheDataSourceFactory))
                .build();
        player.setAudioAttributes(AudioAttributes.DEFAULT, true);
        player.setWakeMode(C.WAKE_MODE_NETWORK);
    }

    public static void clearCachedAudio(Context context) throws IOException {
        PlaybackService service = instance;
        if (service == null) {
            deleteRecursively(new File(context.getCacheDir(), "remote-audio"));
            return;
        }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            service.clearAudioCache();
            return;
        }

        FutureTask<Void> task = new FutureTask<>(() -> {
            service.clearAudioCache();
            return null;
        });
        service.mainHandler.post(task);
        try {
            task.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("A limpeza do cache de reprodução foi interrompida.", exception);
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof IOException) {
                throw (IOException) cause;
            }
            throw new IOException("Não foi possível limpar o cache de reprodução.", cause);
        } catch (TimeoutException exception) {
            throw new IOException("A limpeza do cache de reprodução demorou demais.", exception);
        }
    }

    private void clearAudioCache() throws IOException {
        if (player != null) {
            player.stop();
            player.clearMediaItems();
            player.release();
            player = null;
        }
        if (audioCache != null) {
            audioCache.release();
            audioCache = null;
        }

        try {
            deleteRecursively(audioCacheDirectory);
        } catch (IOException exception) {
            initializePlayer();
            mediaSession.setPlayer(player);
            throw exception;
        }

        try {
            initializePlayer();
            mediaSession.setPlayer(player);
        } catch (RuntimeException exception) {
            throw new IOException("Não foi possível reiniciar o serviço de reprodução.", exception);
        }
    }

    @Override
    public MediaSession onGetSession(MediaSession.ControllerInfo controllerInfo) {
        return mediaSession;
    }

    @Override
    public void onDestroy() {
        if (player != null) {
            player.release();
            player = null;
        }
        if (mediaSession != null) {
            mediaSession.release();
            mediaSession = null;
        }
        if (audioCache != null) {
            audioCache.release();
            audioCache = null;
        }
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }

    private static void deleteRecursively(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                throw new IOException("Não foi possível listar o cache de reprodução.");
            }
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete()) {
            throw new IOException("Não foi possível apagar o cache de reprodução.");
        }
    }
}
