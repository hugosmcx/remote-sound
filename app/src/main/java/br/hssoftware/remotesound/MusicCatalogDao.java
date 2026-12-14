package br.hssoftware.remotesound;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface MusicCatalogDao {

    @Query("SELECT * FROM artists ORDER BY position")
    List<ArtistEntity> getArtists();

    @Query("SELECT * FROM albums WHERE artistId = :artistId ORDER BY position")
    List<AlbumEntity> getAlbumsForArtist(String artistId);

    @Query("SELECT * FROM albums ORDER BY artistId, position")
    List<AlbumEntity> getAllAlbums();

    @Query("SELECT * FROM tracks WHERE albumId = :albumId ORDER BY position")
    List<TrackEntity> getTracksForAlbum(String albumId);

    @Query("SELECT * FROM tracks ORDER BY albumId, position")
    List<TrackEntity> getAllTracks();

    @Query("SELECT * FROM tracks WHERE id = :trackId LIMIT 1")
    TrackEntity getTrack(String trackId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertArtist(ArtistEntity artist);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAlbum(AlbumEntity album);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertTrack(TrackEntity track);

    @Update
    int updateTrack(TrackEntity track);

    @Query("DELETE FROM tracks")
    void deleteTracks();

    @Query("DELETE FROM albums")
    void deleteAlbums();

    @Query("DELETE FROM artists")
    void deleteArtists();
}
