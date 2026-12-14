package br.hssoftware.remotesound;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class CatalogParserTest {

    @Test
    public void parsesUtf8CatalogAndResolvesRelativePaths() throws Exception {
        String contents = "\uFEFFartista|Waguinho|./waguinho/perfil.jpg\n"
                + "album|Meu Coração é Teu|Gravadora|2004|./waguinho/capa.jpg\n"
                + "faixa|1|Um Coração|Pagode|./waguinho/01.mp3\n";

        MusicCatalog catalog = CatalogParser.parse(
                new StringReader(contents), "http://10.2.25.218/rs/lista.txt");

        assertEquals(1, catalog.getArtists().size());
        assertEquals("Waguinho", catalog.getArtists().get(0).getName());
        assertEquals("http://10.2.25.218/rs/waguinho/perfil.jpg",
                catalog.getArtists().get(0).getImageUrl());
        assertEquals("http://10.2.25.218/rs/waguinho/capa.jpg",
                catalog.getTracks().get(0).getCoverUrl());
        assertEquals("http://10.2.25.218/rs/waguinho/01.mp3",
                catalog.getTracks().get(0).getAudioUrl());
        assertEquals("Um Coração", catalog.getTracks().get(0).getName());
    }

    @Test
    public void resolvesRootRelativeAndAbsoluteMediaUrls() throws Exception {
        String contents = "artista|Artista|\n"
                + "album|Álbum||2024|/capas/capa.jpg\n"
                + "faixa|1|Música||https://cdn.example.test/audio.mp3\n";

        MusicCatalog catalog = CatalogParser.parse(
                new StringReader(contents), "http://10.2.25.218/rs/lista.txt");

        assertEquals("http://10.2.25.218/capas/capa.jpg",
                catalog.getTracks().get(0).getCoverUrl());
        assertEquals("https://cdn.example.test/audio.mp3",
                catalog.getTracks().get(0).getAudioUrl());
    }

    @Test
    public void reportsMalformedRecordWithItsLineNumber() throws Exception {
        String contents = "artista|Artista|./perfil.jpg\nfaixa|1|Faixa|Gênero|./01.mp3\n";

        try {
            CatalogParser.parse(new StringReader(contents), "http://example.test/rs/lista.txt");
            fail("Expected malformed record to be rejected");
        } catch (IOException exception) {
            assertTrue(exception.getMessage().contains("Linha 2"));
            assertTrue(exception.getMessage().contains("depois de um álbum"));
        }
    }
}
