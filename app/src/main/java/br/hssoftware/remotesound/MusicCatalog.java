package br.hssoftware.remotesound;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

public final class MusicCatalog {

    private final List<Artist> artists;

    MusicCatalog(List<Artist> artists) {
        this.artists = Collections.unmodifiableList(new ArrayList<>(artists));
    }

    public List<Artist> getArtists() {
        return artists;
    }

    public List<Track> getTracks() {
        List<Track> tracks = new ArrayList<>();
        for (Artist artist : artists) {
            for (Album album : artist.getAlbums()) {
                tracks.addAll(album.getTracks());
            }
        }
        return Collections.unmodifiableList(tracks);
    }

    static String stableId(String type, String... values) {
        StringBuilder key = new StringBuilder(type);
        for (String value : values) {
            String safeValue = value == null ? "" : value;
            key.append(safeValue.length()).append(':').append(safeValue);
        }
        return UUID.nameUUIDFromBytes(key.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    public static final class Artist {
        private final String id;
        private final String name;
        private final String imageUrl;
        private final List<Album> albums = new ArrayList<>();

        Artist(String id, String name, String imageUrl) {
            this.id = id;
            this.name = name;
            this.imageUrl = imageUrl;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getImageUrl() {
            return imageUrl;
        }

        public List<Album> getAlbums() {
            return Collections.unmodifiableList(albums);
        }

        void addAlbum(Album album) {
            albums.add(album);
        }
    }

    public static final class Album {
        private final String id;
        private final String artistId;
        private final String name;
        private final String label;
        private final String year;
        private final String coverUrl;
        private final List<Track> tracks = new ArrayList<>();

        Album(String id, String artistId, String name, String label, String year, String coverUrl) {
            this.id = id;
            this.artistId = artistId;
            this.name = name;
            this.label = label;
            this.year = year;
            this.coverUrl = coverUrl;
        }

        public String getId() {
            return id;
        }

        public String getArtistId() {
            return artistId;
        }

        public String getName() {
            return name;
        }

        public String getLabel() {
            return label;
        }

        public String getYear() {
            return year;
        }

        public String getCoverUrl() {
            return coverUrl;
        }

        public List<Track> getTracks() {
            return Collections.unmodifiableList(tracks);
        }

        void addTrack(Track track) {
            tracks.add(track);
        }
    }

    public static final class Track {
        private final String id;
        private final int number;
        private final String name;
        private final String genre;
        private final String audioUrl;
        private final String artistName;
        private final String albumName;
        private final String coverUrl;
        private String localPath;

        Track(String id, int number, String name, String genre, String audioUrl,
              String artistName, String albumName, String coverUrl, String localPath) {
            this.id = id;
            this.number = number;
            this.name = name;
            this.genre = genre;
            this.audioUrl = audioUrl;
            this.artistName = artistName;
            this.albumName = albumName;
            this.coverUrl = coverUrl;
            this.localPath = localPath == null ? "" : localPath;
        }

        public String getId() {
            return id;
        }

        public int getNumber() {
            return number;
        }

        public String getName() {
            return name;
        }

        public String getGenre() {
            return genre;
        }

        public String getAudioUrl() {
            return audioUrl;
        }

        public String getArtistName() {
            return artistName;
        }

        public String getAlbumName() {
            return albumName;
        }

        public String getCoverUrl() {
            return coverUrl;
        }

        public String getLocalPath() {
            return localPath;
        }

        public boolean isDownloaded() {
            return !localPath.isEmpty() && new File(localPath).isFile();
        }

        void setLocalPath(String localPath) {
            this.localPath = localPath == null ? "" : localPath;
        }
    }
}
