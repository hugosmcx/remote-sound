package br.hssoftware.remotesound;

import android.content.Context;
import android.database.sqlite.SQLiteException;

import androidx.annotation.Nullable;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class MusicLibraryRepository {

    private static final int CONNECT_TIMEOUT_MILLIS = 15_000;
    private static final int READ_TIMEOUT_MILLIS = 30_000;
    private static final int BUFFER_SIZE = 32 * 1024;
    private static final long PROGRESS_INTERVAL_BYTES = 256 * 1024;
    private static final Object LIBRARY_LOCK = new Object();
    private static long libraryGeneration;

    private final AppDatabase database;
    private final File audioDirectory;

    public MusicLibraryRepository(Context context) {
        this(context, AppDatabase.getInstance(context));
    }

    MusicLibraryRepository(Context context, AppDatabase database) {
        Context appContext = context.getApplicationContext();
        this.database = database;
        audioDirectory = new File(appContext.getFilesDir(), "offline-audio");
    }

    public long getLibraryGeneration() {
        synchronized (LIBRARY_LOCK) {
            return libraryGeneration;
        }
    }

    public MusicCatalog loadCatalog() throws IOException {
        synchronized (LIBRARY_LOCK) {
            try {
                MusicCatalogDao dao = database.musicCatalogDao();
                List<MusicCatalog.Artist> artists = new ArrayList<>();
                Map<String, List<AlbumEntity>> albumsByArtist = new HashMap<>();
                for (AlbumEntity album : dao.getAllAlbums()) {
                    albumsByArtist.computeIfAbsent(album.artistId, key -> new ArrayList<>()).add(album);
                }
                Map<String, List<TrackEntity>> tracksByAlbum = new HashMap<>();
                for (TrackEntity track : dao.getAllTracks()) {
                    tracksByAlbum.computeIfAbsent(track.albumId, key -> new ArrayList<>()).add(track);
                }
                for (ArtistEntity artistEntity : dao.getArtists()) {
                    MusicCatalog.Artist artist = new MusicCatalog.Artist(
                            artistEntity.id, artistEntity.name, artistEntity.imageUrl);
                    for (AlbumEntity albumEntity : albumsByArtist.getOrDefault(
                            artistEntity.id, new ArrayList<>())) {
                        MusicCatalog.Album album = new MusicCatalog.Album(
                                albumEntity.id,
                                albumEntity.artistId,
                                albumEntity.name,
                                albumEntity.label,
                                albumEntity.year,
                                albumEntity.coverUrl);
                        for (TrackEntity trackEntity : tracksByAlbum.getOrDefault(
                                albumEntity.id, new ArrayList<>())) {
                            String localPath = isValidAudioFile(trackEntity.localPath)
                                    ? trackEntity.localPath
                                    : "";
                            album.addTrack(new MusicCatalog.Track(
                                    trackEntity.id,
                                    trackEntity.number,
                                    trackEntity.name,
                                    trackEntity.genre,
                                    trackEntity.audioUrl,
                                    artistEntity.name,
                                    albumEntity.name,
                                    albumEntity.coverUrl,
                                    localPath));
                        }
                        artist.addAlbum(album);
                    }
                    artists.add(artist);
                }
                return artists.isEmpty() ? null : new MusicCatalog(artists);
            } catch (SQLiteException exception) {
                throw new IOException("Não foi possível ler a biblioteca salva no dispositivo.", exception);
            }
        }
    }

    public void saveCatalog(MusicCatalog catalog) throws IOException {
        saveCatalog(catalog, getLibraryGeneration());
    }

    public void saveCatalog(MusicCatalog catalog, long expectedGeneration) throws IOException {
        synchronized (LIBRARY_LOCK) {
            if (expectedGeneration != libraryGeneration) {
                throw new IOException("A atualização foi cancelada porque os dados locais foram apagados.");
            }

            MusicCatalogDao dao = database.musicCatalogDao();
            try {
                database.runInTransaction(() -> {
                    Map<String, TrackEntity> previousTracks = new HashMap<>();
                    for (TrackEntity track : dao.getAllTracks()) {
                        previousTracks.put(track.id, track);
                    }

                    dao.deleteTracks();
                    dao.deleteAlbums();
                    dao.deleteArtists();

                    int artistPosition = 0;
                    for (MusicCatalog.Artist artist : catalog.getArtists()) {
                        dao.insertArtist(new ArtistEntity(
                                artist.getId(),
                                artist.getName(),
                                artist.getImageUrl(),
                                artistPosition++));

                        int albumPosition = 0;
                        for (MusicCatalog.Album album : artist.getAlbums()) {
                            dao.insertAlbum(new AlbumEntity(
                                    album.getId(),
                                    artist.getId(),
                                    album.getName(),
                                    album.getLabel(),
                                    album.getYear(),
                                    album.getCoverUrl(),
                                    albumPosition++));

                            int trackPosition = 0;
                            for (MusicCatalog.Track track : album.getTracks()) {
                                TrackEntity previous = previousTracks.get(track.getId());
                                String localPath = previous != null
                                        && previous.audioUrl.equals(track.getAudioUrl())
                                        && isValidAudioFile(previous.localPath)
                                        ? previous.localPath
                                        : "";
                                dao.insertTrack(new TrackEntity(
                                        track.getId(),
                                        album.getId(),
                                        track.getNumber(),
                                        trackPosition++,
                                        track.getName(),
                                        track.getGenre(),
                                        track.getAudioUrl(),
                                        localPath));
                            }
                        }
                    }
                });
            } catch (SQLiteException exception) {
                throw new IOException("Não foi possível salvar o catálogo no dispositivo.", exception);
            }
        }
    }

    public void clearLocalLibrary() throws IOException {
        synchronized (LIBRARY_LOCK) {
            libraryGeneration++;
            try {
                database.clearAllTables();
            } catch (SQLiteException exception) {
                throw new IOException("Não foi possível apagar os dados do catálogo.", exception);
            }
            deleteRecursively(audioDirectory);
        }
    }

    public String downloadTrack(String trackId, @Nullable ProgressListener progressListener)
            throws IOException {
        TrackEntity track;
        long operationGeneration;
        synchronized (LIBRARY_LOCK) {
            operationGeneration = libraryGeneration;
            try {
                track = database.musicCatalogDao().getTrack(trackId);
            } catch (SQLiteException exception) {
                throw new IOException("Não foi possível acessar a faixa na biblioteca local.", exception);
            }
        }
        if (track == null) {
            throw new IOException("A faixa não está mais disponível no catálogo salvo.");
        }
        if (isValidAudioFile(track.localPath)) {
            return track.localPath;
        }

        if (!audioDirectory.isDirectory()
                && !audioDirectory.mkdirs()
                && !audioDirectory.isDirectory()) {
            throw new IOException("Não foi possível criar a pasta de músicas offline.");
        }

        String extension = getFileExtension(track.audioUrl);
        File destination = new File(audioDirectory, track.id + extension);
        File temporaryFile = new File(audioDirectory, track.id + extension + ".part");
        HttpURLConnection connection = (HttpURLConnection) new URL(track.audioUrl).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(READ_TIMEOUT_MILLIS);
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "audio/*, application/octet-stream");

        try {
            int responseCode = connection.getResponseCode();
            if (responseCode < HttpURLConnection.HTTP_OK
                    || responseCode >= HttpURLConnection.HTTP_MULT_CHOICE) {
                throw new IOException("O servidor retornou HTTP " + responseCode + ".");
            }

            String contentType = connection.getContentType();
            if (!isAudioContentType(contentType)) {
                throw new IOException("O endereço não retornou um arquivo de áudio.");
            }

            long totalBytes = connection.getContentLengthLong();
            long downloadedBytes = 0;
            long lastProgressBytes = 0;
            try (InputStream input = new BufferedInputStream(connection.getInputStream());
                 FileOutputStream output = new FileOutputStream(temporaryFile)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int bytesRead;
                while ((bytesRead = input.read(buffer)) != -1) {
                    output.write(buffer, 0, bytesRead);
                    downloadedBytes += bytesRead;
                    if (progressListener != null
                            && downloadedBytes - lastProgressBytes >= PROGRESS_INTERVAL_BYTES) {
                        progressListener.onProgress(downloadedBytes, totalBytes);
                        lastProgressBytes = downloadedBytes;
                    }
                }
                output.flush();
                output.getFD().sync();
            }

            if (downloadedBytes == 0) {
                throw new IOException("O servidor retornou uma faixa vazia.");
            }
            if (totalBytes > 0 && downloadedBytes != totalBytes) {
                throw new IOException("O download da faixa foi interrompido.");
            }
            if (destination.exists() && !destination.delete()) {
                throw new IOException("Não foi possível substituir o arquivo offline anterior.");
            }
            if (!temporaryFile.renameTo(destination)) {
                throw new IOException("Não foi possível salvar a faixa na pasta do app.");
            }

            IOException[] registrationError = new IOException[1];
            synchronized (LIBRARY_LOCK) {
                if (operationGeneration != libraryGeneration) {
                    IOException exception = new IOException(
                            "O download foi cancelado porque os dados locais foram apagados.");
                    if (destination.exists() && !destination.delete()) {
                        exception.addSuppressed(new IOException(
                                "Não foi possível remover o arquivo de áudio baixado."));
                    }
                    throw exception;
                }
                try {
                    database.runInTransaction(() -> {
                        TrackEntity currentTrack = database.musicCatalogDao().getTrack(trackId);
                        if (currentTrack == null || !currentTrack.audioUrl.equals(track.audioUrl)) {
                            registrationError[0] = new IOException(
                                    "A faixa mudou no catálogo durante o download.");
                            return;
                        }
                        currentTrack.localPath = destination.getAbsolutePath();
                        if (database.musicCatalogDao().updateTrack(currentTrack) == 0) {
                            registrationError[0] = new IOException(
                                    "A faixa foi removida do catálogo durante o download.");
                        }
                    });
                } catch (SQLiteException exception) {
                    if (destination.exists() && !destination.delete()) {
                        exception.addSuppressed(new IOException(
                                "Não foi possível remover o arquivo de áudio baixado."));
                    }
                    throw new IOException("A faixa foi baixada, mas não pôde ser registrada no banco.", exception);
                }
                if (registrationError[0] != null) {
                    if (destination.exists() && !destination.delete()) {
                        registrationError[0].addSuppressed(new IOException(
                                "Não foi possível remover o arquivo de áudio baixado."));
                    }
                    throw registrationError[0];
                }
            }
            track.localPath = destination.getAbsolutePath();
            if (progressListener != null) {
                progressListener.onProgress(downloadedBytes, totalBytes);
            }
            return track.localPath;
        } catch (IOException exception) {
            if (temporaryFile.exists() && !temporaryFile.delete()) {
                exception.addSuppressed(new IOException(
                        "Não foi possível remover o arquivo de download incompleto."));
            }
            throw exception;
        } finally {
            connection.disconnect();
        }
    }

    private boolean isValidAudioFile(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        File file = new File(path);
        return file.isFile() && file.length() > 0;
    }

    private void deleteRecursively(File file) throws IOException {
        if (!file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children == null) {
                throw new IOException("Não foi possível listar os arquivos de áudio baixados.");
            }
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        if (!file.delete()) {
            throw new IOException("Não foi possível apagar os arquivos de áudio baixados.");
        }
    }

    private String getFileExtension(String audioUrl) throws IOException {
        String path = new URL(audioUrl).getPath();
        int dotIndex = path.lastIndexOf('.');
        if (dotIndex < 0) {
            return ".audio";
        }
        String extension = path.substring(dotIndex).toLowerCase(Locale.ROOT);
        return extension.matches("\\.[a-z0-9]{1,8}") ? extension : ".audio";
    }

    private boolean isAudioContentType(String contentType) {
        if (contentType == null) {
            return true;
        }
        String normalized = contentType.toLowerCase(Locale.ROOT);
        return normalized.startsWith("audio/")
                || normalized.startsWith("application/octet-stream")
                || normalized.startsWith("application/mp3")
                || normalized.startsWith("application/x-mp3");
    }

    public interface ProgressListener {
        void onProgress(long downloadedBytes, long totalBytes);
    }
}
