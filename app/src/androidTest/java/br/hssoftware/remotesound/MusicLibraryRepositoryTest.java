package br.hssoftware.remotesound;

import android.content.Context;

import androidx.room.Room;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.StringReader;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class MusicLibraryRepositoryTest {

    @Test
    public void savesCatalogAndPreservesDownloadedTrackAcrossRefresh() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AppDatabase database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .build();
        File downloadedFile = File.createTempFile("remote-sound", ".mp3", context.getCacheDir());

        try {
            try (FileOutputStream output = new FileOutputStream(downloadedFile)) {
                output.write(1);
            }

            MusicCatalog catalog = CatalogParser.parse(
                    new StringReader("artista|Waguinho|./perfil.jpg\n"
                            + "album|Meu Álbum|Gravadora|2004|./capa.jpg\n"
                            + "faixa|1|Minha Faixa|Pagode|./01.mp3\n"),
                    "http://example.test/rs/lista.txt");
            MusicLibraryRepository repository = new MusicLibraryRepository(context, database);

            repository.saveCatalog(catalog);
            String trackId = catalog.getTracks().get(0).getId();
            TrackEntity savedTrack = database.musicCatalogDao().getTrack(trackId);
            savedTrack.localPath = downloadedFile.getAbsolutePath();
            database.musicCatalogDao().updateTrack(savedTrack);

            repository.saveCatalog(catalog);
            MusicCatalog restoredCatalog = repository.loadCatalog();

            assertEquals(1, restoredCatalog.getArtists().size());
            assertEquals("Waguinho", restoredCatalog.getArtists().get(0).getName());
            assertEquals(1, restoredCatalog.getTracks().size());
            assertEquals(trackId, restoredCatalog.getTracks().get(0).getId());
            assertTrue(restoredCatalog.getTracks().get(0).isDownloaded());
            assertEquals(downloadedFile.getAbsolutePath(),
                    restoredCatalog.getTracks().get(0).getLocalPath());
        } finally {
            database.close();
            if (downloadedFile.exists() && !downloadedFile.delete()) {
                throw new AssertionError("Could not remove temporary audio test file");
            }
        }
    }
}
