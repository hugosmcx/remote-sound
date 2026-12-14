package br.hssoftware.remotesound;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

@Database(
        entities = {ArtistEntity.class, AlbumEntity.class, TrackEntity.class},
        version = 1,
        exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase instance;

    public abstract MusicCatalogDao musicCatalogDao();

    public static AppDatabase getInstance(Context context) {
        AppDatabase current = instance;
        if (current == null) {
            synchronized (AppDatabase.class) {
                current = instance;
                if (current == null) {
                    current = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            "remote-sound.db")
                            .build();
                    instance = current;
                }
            }
        }
        return current;
    }
}
