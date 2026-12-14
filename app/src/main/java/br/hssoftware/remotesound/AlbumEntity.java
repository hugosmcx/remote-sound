package br.hssoftware.remotesound;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "albums",
        foreignKeys = @ForeignKey(
                entity = ArtistEntity.class,
                parentColumns = "id",
                childColumns = "artistId",
                onDelete = ForeignKey.CASCADE),
        indices = @Index("artistId"))
public class AlbumEntity {

    @PrimaryKey
    @NonNull
    public String id = "";

    @NonNull
    public String artistId = "";

    @NonNull
    public String name = "";

    @NonNull
    public String label = "";

    @NonNull
    public String year = "";

    @NonNull
    public String coverUrl = "";

    public int position;

    public AlbumEntity() {
    }

    @Ignore
    AlbumEntity(String id, String artistId, String name, String label, String year,
                String coverUrl, int position) {
        this.id = id;
        this.artistId = artistId;
        this.name = name;
        this.label = label;
        this.year = year;
        this.coverUrl = coverUrl;
        this.position = position;
    }
}
