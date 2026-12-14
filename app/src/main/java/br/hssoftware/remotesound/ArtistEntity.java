package br.hssoftware.remotesound;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(tableName = "artists")
public class ArtistEntity {

    @PrimaryKey
    @NonNull
    public String id = "";

    @NonNull
    public String name = "";

    @NonNull
    public String imageUrl = "";

    public int position;

    public ArtistEntity() {
    }

    @Ignore
    ArtistEntity(String id, String name, String imageUrl, int position) {
        this.id = id;
        this.name = name;
        this.imageUrl = imageUrl;
        this.position = position;
    }
}
