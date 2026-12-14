package br.hssoftware.remotesound;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class CatalogParser {

    private CatalogParser() {
    }

    public static MusicCatalog parse(Reader source, String catalogUrl) throws IOException {
        URI baseUri;
        try {
            baseUri = new URI(catalogUrl);
        } catch (URISyntaxException exception) {
            throw new IOException("A URL do catálogo é inválida.", exception);
        }

        List<MusicCatalog.Artist> artists = new ArrayList<>();
        MusicCatalog.Artist currentArtist = null;
        MusicCatalog.Album currentAlbum = null;
        int trackCount = 0;
        int lineNumber = 0;

        BufferedReader reader = source instanceof BufferedReader
                ? (BufferedReader) source
                : new BufferedReader(source);
        String line;
        while ((line = reader.readLine()) != null) {
            lineNumber++;
            if (lineNumber == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }

            String trimmedLine = line.trim();
            if (trimmedLine.isEmpty() || trimmedLine.startsWith("#")) {
                continue;
            }

            String[] fields = line.split("\\|", -1);
            String recordType = fields[0].trim().toLowerCase(Locale.ROOT);
            switch (recordType) {
                case "artista":
                    requireFieldCount(fields, 3, lineNumber);
                    String artistName = requiredValue(fields[1], "artista", lineNumber);
                    String artistImage = resolveUrl(fields[2].trim(), baseUri, lineNumber);
                    currentArtist = new MusicCatalog.Artist(
                            MusicCatalog.stableId("artist", artistName),
                            artistName,
                            artistImage);
                    artists.add(currentArtist);
                    currentAlbum = null;
                    break;
                case "album":
                    requireFieldCount(fields, 5, lineNumber);
                    if (currentArtist == null) {
                        throw invalidLine(lineNumber, "o álbum precisa vir depois de um artista");
                    }
                    String albumName = requiredValue(fields[1], "álbum", lineNumber);
                    String albumYear = fields[3].trim();
                    MusicCatalog.Album album = new MusicCatalog.Album(
                            MusicCatalog.stableId(
                                    "album", currentArtist.getId(), albumName, albumYear),
                            currentArtist.getId(),
                            albumName,
                            fields[2].trim(),
                            albumYear,
                            resolveUrl(fields[4].trim(), baseUri, lineNumber));
                    currentArtist.addAlbum(album);
                    currentAlbum = album;
                    break;
                case "faixa":
                    requireFieldCount(fields, 5, lineNumber);
                    if (currentArtist == null || currentAlbum == null) {
                        throw invalidLine(lineNumber, "a faixa precisa vir depois de um álbum");
                    }
                    int trackNumber;
                    try {
                        trackNumber = Integer.parseInt(fields[1].trim());
                    } catch (NumberFormatException exception) {
                        throw invalidLine(lineNumber, "o número da faixa não é válido");
                    }
                    if (trackNumber < 1) {
                        throw invalidLine(lineNumber, "o número da faixa deve ser maior que zero");
                    }
                    String trackName = requiredValue(fields[2], "faixa", lineNumber);
                    String audioUrl = resolveUrl(fields[4].trim(), baseUri, lineNumber);
                    if (audioUrl.isEmpty()) {
                        throw invalidLine(lineNumber, "o endereço do áudio está vazio");
                    }
                    currentAlbum.addTrack(new MusicCatalog.Track(
                            MusicCatalog.stableId(
                                    "track",
                                    currentAlbum.getId(),
                                    Integer.toString(trackNumber),
                                    trackName),
                            trackNumber,
                            trackName,
                            fields[3].trim(),
                            audioUrl,
                            currentArtist.getName(),
                            currentAlbum.getName(),
                            currentAlbum.getCoverUrl(),
                            ""));
                    trackCount++;
                    break;
                default:
                    throw invalidLine(lineNumber, "tipo de registro desconhecido: " + recordType);
            }
        }

        if (trackCount == 0) {
            throw new IOException("O catálogo não contém nenhuma faixa válida.");
        }
        return new MusicCatalog(artists);
    }

    private static void requireFieldCount(String[] fields, int expected, int lineNumber)
            throws IOException {
        if (fields.length != expected) {
            throw invalidLine(lineNumber, "quantidade de campos incorreta");
        }
    }

    private static String requiredValue(String value, String fieldName, int lineNumber)
            throws IOException {
        String trimmedValue = value.trim();
        if (trimmedValue.isEmpty()) {
            throw invalidLine(lineNumber, "o nome de " + fieldName + " está vazio");
        }
        return trimmedValue;
    }

    private static String resolveUrl(String path, URI baseUri, int lineNumber) throws IOException {
        if (path.isEmpty()) {
            return "";
        }

        try {
            URI resolved = baseUri.resolve(new URI(path));
            String scheme = resolved.getScheme();
            if (resolved.getHost() == null
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw invalidLine(lineNumber, "o caminho precisa apontar para uma URL HTTP ou HTTPS");
            }
            return resolved.toASCIIString();
        } catch (URISyntaxException exception) {
            throw invalidLine(lineNumber, "o caminho do arquivo contém caracteres inválidos");
        }
    }

    private static IOException invalidLine(int lineNumber, String message) {
        return new IOException("Linha " + lineNumber + ": " + message + ".");
    }
}
