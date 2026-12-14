package br.hssoftware.remotesound;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "tracks",
        foreignKeys = @ForeignKey(
                entity = AlbumEntity.class,
                parentColumns = "id",
                childColumns = "albumId",
                onDelete = ForeignKey.CASCADE),
        indices = @Index("albumId"))
public class TrackEntity {

    @PrimaryKey
    @NonNull
    public String id = "";

    @NonNull
    public String albumId = "";

    public int number;
    public int position;

    @NonNull
    public String name = "";

    @NonNull
    public String genre = "";

    @NonNull
    public String audioUrl = "";

    @NonNull
    public String localPath = "";

    public TrackEntity() {
    }

    @Ignore
    TrackEntity(String id, String albumId, int number, int position, String name,
                String genre, String audioUrl, String localPath) {
        this.id = id;
        this.albumId = albumId;
        this.number = number;
        this.position = position;
        this.name = name;
        this.genre = genre;
        this.audioUrl = audioUrl;
        this.localPath = localPath;
    }
}
