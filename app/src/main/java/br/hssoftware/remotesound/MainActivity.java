package br.hssoftware.remotesound;

import android.Manifest;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.IOException;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class MainActivity extends AppCompatActivity {

    private final ExecutorService catalogExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService downloadExecutor = Executors.newFixedThreadPool(2);
    private final Set<String> downloadingTrackIds =
            Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<String, TextView> trackStatusViews = new HashMap<>();
    private final Player.Listener playerListener = new Player.Listener() {
        @Override
        public void onMediaItemTransition(MediaItem mediaItem, int reason) {
            updateMiniPlayer();
            int trackIndex = getTrackIndex(mediaItem.mediaId);
            if (trackIndex >= 0 && !playableTracks.get(trackIndex).isDownloaded()) {
                if (mediaController != null) {
                    mediaController.pause();
                }
                requestTrackPlayback(playableTracks.get(trackIndex));
            }
        }

        @Override
        public void onIsPlayingChanged(boolean isPlaying) {
            updateMiniPlayer();
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            updateMiniPlayer();
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            updateMiniPlayer();
            Snackbar.make(findViewById(R.id.main), R.string.playback_error, Snackbar.LENGTH_LONG)
                    .show();
        }
    };

    private SharedPreferences preferences;
    private TextView catalogStatus;
    private TextView emptyCatalogMessage;
    private TextView screenCaption;
    private TextView screenSubtitle;
    private TextView sectionTitle;
    private MaterialButton backButton;
    private ProgressBar catalogProgress;
    private View appLogo;
    private LinearLayout catalogItemsContainer;
    private View miniPlayer;
    private ImageView nowPlayingArt;
    private TextView nowPlayingTitle;
    private TextView nowPlayingArtist;
    private MaterialButton playPauseButton;
    private MaterialButton previousTrackButton;
    private MaterialButton nextTrackButton;
    private AlbumArtLoader albumArtLoader;
    private MusicLibraryRepository libraryRepository;
    private ActivityResultLauncher<Intent> settingsLauncher;
    private ActivityResultLauncher<String> notificationPermissionLauncher;
    private ListenableFuture<MediaController> controllerFuture;
    private MediaController mediaController;
    private MusicCatalog currentCatalog;
    private MusicCatalog.Artist selectedArtist;
    private MusicCatalog.Album selectedAlbum;
    private List<MusicCatalog.Track> playableTracks = Collections.emptyList();
    private int pendingTrackIndex = -1;
    private int catalogRequestId;
    private String displayedArtUrl;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_main);

        preferences = getSharedPreferences(AppPreferences.NAME, MODE_PRIVATE);
        libraryRepository = new MusicLibraryRepository(this);
        catalogStatus = findViewById(R.id.catalog_status);
        emptyCatalogMessage = findViewById(R.id.empty_catalog_message);
        emptyCatalogMessage.setText(R.string.empty_artist_list);
        emptyCatalogMessage.setVisibility(View.VISIBLE);
        screenCaption = findViewById(R.id.screen_caption);
        screenSubtitle = findViewById(R.id.screen_subtitle);
        sectionTitle = findViewById(R.id.catalog_section_title);
        backButton = findViewById(R.id.back_button);
        catalogProgress = findViewById(R.id.catalog_progress);
        appLogo = findViewById(R.id.app_logo);
        catalogItemsContainer = findViewById(R.id.catalog_items_container);
        miniPlayer = findViewById(R.id.mini_player);
        nowPlayingArt = findViewById(R.id.now_playing_art);
        nowPlayingTitle = findViewById(R.id.now_playing_title);
        nowPlayingArtist = findViewById(R.id.now_playing_artist);
        playPauseButton = findViewById(R.id.play_pause_button);
        previousTrackButton = findViewById(R.id.previous_track_button);
        nextTrackButton = findViewById(R.id.next_track_button);
        albumArtLoader = new AlbumArtLoader(this);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        notificationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(),
                permissionGranted -> playPendingTrack());

        settingsLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK) {
                        albumArtLoader.clearMemoryCache();
                        loadStoredCatalog();
                    }
                });
        findViewById(R.id.catalog_settings_button).setOnClickListener(view ->
                settingsLauncher.launch(new Intent(this, SettingsActivity.class)));
        backButton.setOnClickListener(view -> navigateBack());
        playPauseButton.setOnClickListener(view -> togglePlayback());
        previousTrackButton.setOnClickListener(view -> playPreviousTrack());
        nextTrackButton.setOnClickListener(view -> playNextTrack());
        getOnBackPressedDispatcher().addCallback(this,
                new androidx.activity.OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        if (selectedArtist != null || selectedAlbum != null) {
                            navigateBack();
                        } else {
                            finish();
                        }
                    }
                });

        connectPlaybackController();

        String catalogUrl = preferences.getString(AppPreferences.KEY_CATALOG_URL, "");
        if (catalogUrl.isEmpty()) {
            loadStoredCatalog();
        } else {
            if (isLoopbackUrl(catalogUrl)) {
                catalogStatus.setText(R.string.catalog_localhost_status);
                loadStoredCatalog();
                Snackbar.make(
                        findViewById(R.id.main),
                        R.string.catalog_localhost_notice,
                        Snackbar.LENGTH_LONG)
                        .setAction(R.string.update_catalog, view -> openSettings())
                        .show();
            } else {
                loadCatalog(catalogUrl);
            }
        }
    }

    private void connectPlaybackController() {
        SessionToken sessionToken = new SessionToken(
                this, new ComponentName(this, PlaybackService.class));
        controllerFuture = new MediaController.Builder(this, sessionToken).buildAsync();
        controllerFuture.addListener(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            try {
                mediaController = controllerFuture.get();
                mediaController.addListener(playerListener);
                updateMiniPlayer();
                if (pendingTrackIndex >= 0) {
                    playPendingTrack();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                showPlaybackControllerError();
            } catch (ExecutionException exception) {
                showPlaybackControllerError();
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void showPlaybackControllerError() {
        Snackbar.make(
                findViewById(R.id.main),
                R.string.playback_controller_error,
                Snackbar.LENGTH_LONG).show();
    }

    private void openSettings() {
        settingsLauncher.launch(new Intent(this, SettingsActivity.class));
    }

    private boolean isLoopbackUrl(String catalogUrl) {
        String host = Uri.parse(catalogUrl).getHost();
        return "localhost".equalsIgnoreCase(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host);
    }

    private void loadCatalog(String catalogUrl) {
        int requestId = ++catalogRequestId;
        long libraryGeneration = libraryRepository.getLibraryGeneration();
        setCatalogLoading(true);
        catalogStatus.setText(R.string.catalog_loading);

        catalogExecutor.execute(() -> {
            try {
                MusicCatalog savedCatalog = libraryRepository.loadCatalog();
                if (savedCatalog != null) {
                    runOnUiThread(() -> {
                        if (requestId == catalogRequestId && !isFinishing() && !isDestroyed()) {
                            displayCatalog(savedCatalog, true);
                            catalogStatus.setText(R.string.catalog_updating);
                        }
                    });
                }

                MusicCatalog downloadedCatalog = CatalogRepository.fetch(catalogUrl);
                libraryRepository.saveCatalog(downloadedCatalog, libraryGeneration);
                MusicCatalog catalog = libraryRepository.loadCatalog();
                if (catalog == null) {
                    throw new IOException("O catálogo baixado não contém faixas.");
                }
                runOnUiThread(() -> {
                    if (requestId == catalogRequestId && !isFinishing() && !isDestroyed()) {
                        displayCatalog(catalog, false);
                        setCatalogLoading(false);
                    }
                });
            } catch (IOException exception) {
                runOnUiThread(() -> {
                    if (requestId == catalogRequestId && !isFinishing() && !isDestroyed()) {
                        setCatalogLoading(false);
                        if (currentCatalog == null) {
                            catalogStatus.setText(R.string.catalog_load_error);
                        } else {
                            setOfflineCatalogStatus();
                        }
                        Snackbar.make(
                                findViewById(R.id.main),
                                getString(R.string.catalog_load_error_detail, exception.getMessage()),
                                Snackbar.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void loadStoredCatalog() {
        int requestId = ++catalogRequestId;
        setCatalogLoading(true);
        catalogStatus.setText(R.string.catalog_loading);

        catalogExecutor.execute(() -> {
            try {
                MusicCatalog catalog = libraryRepository.loadCatalog();
                runOnUiThread(() -> {
                    if (requestId != catalogRequestId || isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (catalog == null) {
                        currentCatalog = null;
                        playableTracks = Collections.emptyList();
                        selectedArtist = null;
                        selectedAlbum = null;
                        showArtistList();
                        setCatalogLoading(false);
                        String catalogUrl = preferences.getString(AppPreferences.KEY_CATALOG_URL, "");
                        catalogStatus.setText(catalogUrl.isEmpty()
                                ? R.string.catalog_not_configured
                                : R.string.catalog_url_saved);
                        if (isLoopbackUrl(catalogUrl)) {
                            catalogStatus.setText(R.string.catalog_localhost_status);
                        }
                        return;
                    }
                    displayCatalog(catalog, true);
                    setCatalogLoading(false);
                });
            } catch (IOException exception) {
                runOnUiThread(() -> {
                    if (requestId == catalogRequestId && !isFinishing() && !isDestroyed()) {
                        setCatalogLoading(false);
                        catalogStatus.setText(R.string.catalog_load_error);
                        Snackbar.make(
                                findViewById(R.id.main),
                                getString(R.string.catalog_load_error_detail, exception.getMessage()),
                                Snackbar.LENGTH_LONG).show();
                    }
                });
            }
        });
    }

    private void setCatalogLoading(boolean loading) {
        catalogProgress.setVisibility(loading ? View.VISIBLE : View.GONE);
    }

    private void displayCatalog(MusicCatalog catalog, boolean offline) {
        currentCatalog = catalog;
        playableTracks = catalog.getTracks();
        selectedArtist = null;
        selectedAlbum = null;
        showArtistList();
        if (offline) {
            setOfflineCatalogStatus();
        } else {
            catalogStatus.setText(getResources().getQuantityString(
                    R.plurals.catalog_artist_count,
                    catalog.getArtists().size(),
                    catalog.getArtists().size()));
        }
    }

    private void setOfflineCatalogStatus() {
        int artistCount = currentCatalog == null ? 0 : currentCatalog.getArtists().size();
        catalogStatus.setText(getResources().getQuantityString(
                R.plurals.catalog_offline, artistCount, artistCount));
    }

    private void showArtistList() {
        selectedArtist = null;
        selectedAlbum = null;
        setScreenMode(true);
        sectionTitle.setText(R.string.artists_section);
        catalogItemsContainer.removeAllViews();
        trackStatusViews.clear();
        boolean hasArtists = currentCatalog != null && !currentCatalog.getArtists().isEmpty();
        setEmptyState(hasArtists, R.string.empty_artist_list);

        if (!hasArtists) {
            catalogStatus.setText(R.string.catalog_not_configured);
            return;
        }
        for (MusicCatalog.Artist artist : currentCatalog.getArtists()) {
            addArtistCard(artist);
        }
    }

    private void showArtistAlbums(MusicCatalog.Artist artist) {
        selectedArtist = artist;
        selectedAlbum = null;
        setScreenMode(false);
        screenCaption.setText(artist.getName());
        screenSubtitle.setText(R.string.albums_section);
        sectionTitle.setText(R.string.albums_section);
        catalogStatus.setText(getResources().getQuantityString(
                R.plurals.artist_album_count, artist.getAlbums().size(), artist.getAlbums().size()));
        catalogItemsContainer.removeAllViews();
        trackStatusViews.clear();
        setEmptyState(!artist.getAlbums().isEmpty(), R.string.empty_albums_title);
        for (MusicCatalog.Album album : artist.getAlbums()) {
            addAlbumCard(album);
        }
    }

    private void showAlbumTracks(MusicCatalog.Album album) {
        selectedAlbum = album;
        setScreenMode(false);
        screenCaption.setText(album.getName());
        screenSubtitle.setText(R.string.tracks_section);
        sectionTitle.setText(R.string.tracks_section);
        catalogStatus.setText(getResources().getQuantityString(
                R.plurals.album_track_count, album.getTracks().size(), album.getTracks().size()));
        catalogItemsContainer.removeAllViews();
        trackStatusViews.clear();
        setEmptyState(!album.getTracks().isEmpty(), R.string.empty_tracks_title);
        addAlbumDetails(album);
        for (MusicCatalog.Track track : album.getTracks()) {
            addTrackRow(track);
        }
    }

    private void setScreenMode(boolean home) {
        appLogo.setVisibility(home ? View.VISIBLE : View.GONE);
        backButton.setVisibility(home ? View.GONE : View.VISIBLE);
        if (home) {
            screenCaption.setText(R.string.app_name);
            screenSubtitle.setText(R.string.header_caption);
        }
        screenCaption.setMaxLines(1);
        screenCaption.setEllipsize(TextUtils.TruncateAt.END);
        findViewById(R.id.content_scroll).scrollTo(0, 0);
    }

    private void setEmptyState(boolean hasItems, int message) {
        emptyCatalogMessage.setVisibility(hasItems ? View.GONE : View.VISIBLE);
        emptyCatalogMessage.setText(message);
    }

    private void addArtistCard(MusicCatalog.Artist artist) {
        MaterialCardView card = createLibraryCard();
        catalogItemsContainer.addView(card, getLibraryCardParams());

        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.addView(content);

        ImageView artistImage = new ImageView(this);
        artistImage.setContentDescription(artist.getName());
        artistImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        content.addView(artistImage, new LinearLayout.LayoutParams(dp(58), dp(58)));
        albumArtLoader.load(artist.getImageUrl(), artistImage);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        labelParams.leftMargin = dp(14);
        content.addView(labels, labelParams);

        TextView artistName = createPrimaryLabel(artist.getName(), 16);
        labels.addView(artistName);
        TextView albumCount = createSecondaryLabel(getResources().getQuantityString(
                R.plurals.artist_album_count, artist.getAlbums().size(), artist.getAlbums().size()));
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        countParams.topMargin = dp(4);
        labels.addView(albumCount, countParams);
        addChevron(content);
        card.setContentDescription(artist.getName());
        card.setOnClickListener(view -> showArtistAlbums(artist));
    }

    private void addAlbumCard(MusicCatalog.Album album) {
        MaterialCardView card = createLibraryCard();
        catalogItemsContainer.addView(card, getLibraryCardParams());

        LinearLayout content = new LinearLayout(this);
        content.setGravity(Gravity.CENTER_VERTICAL);
        content.setOrientation(LinearLayout.HORIZONTAL);
        content.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.addView(content);

        ImageView cover = new ImageView(this);
        cover.setContentDescription(getString(R.string.album_art));
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        content.addView(cover, new LinearLayout.LayoutParams(dp(68), dp(68)));
        albumArtLoader.load(album.getCoverUrl(), cover);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        labelParams.leftMargin = dp(12);
        content.addView(labels, labelParams);

        TextView albumName = createPrimaryLabel(album.getName(), 16);
        labels.addView(albumName);
        TextView albumInfo = createSecondaryLabel(buildAlbumDetails(album));
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoParams.topMargin = dp(4);
        labels.addView(albumInfo, infoParams);
        addChevron(content);
        card.setContentDescription(album.getName());
        card.setOnClickListener(view -> showAlbumTracks(album));
    }

    private MaterialCardView createLibraryCard() {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.surface_container));
        card.setStrokeColor(ContextCompat.getColor(this, R.color.outline));
        card.setStrokeWidth(dp(1));
        card.setRadius(dp(20));
        card.setClickable(true);
        card.setFocusable(true);
        return card;
    }

    private LinearLayout.LayoutParams getLibraryCardParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(12);
        return params;
    }

    private TextView createPrimaryLabel(String text, int textSize) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(ContextCompat.getColor(this, R.color.on_surface));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private TextView createSecondaryLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(ContextCompat.getColor(this, R.color.on_surface_variant));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        label.setMaxLines(2);
        label.setEllipsize(TextUtils.TruncateAt.END);
        return label;
    }

    private void addChevron(LinearLayout parent) {
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextColor(ContextCompat.getColor(this, R.color.on_surface_variant));
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        chevron.setGravity(Gravity.CENTER);
        parent.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(48)));
    }

    private void addAlbumDetails(MusicCatalog.Album album) {
        LinearLayout details = new LinearLayout(this);
        details.setGravity(Gravity.CENTER_VERTICAL);
        details.setOrientation(LinearLayout.HORIZONTAL);
        details.setPadding(dp(14), dp(14), dp(14), dp(14));
        catalogItemsContainer.addView(details, getLibraryCardParams());

        ImageView cover = new ImageView(this);
        cover.setContentDescription(getString(R.string.album_art));
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        details.addView(cover, new LinearLayout.LayoutParams(dp(72), dp(72)));
        albumArtLoader.load(album.getCoverUrl(), cover);

        TextView info = createSecondaryLabel(buildAlbumDetails(album));
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        infoParams.leftMargin = dp(14);
        details.addView(info, infoParams);
    }

    private String buildAlbumDetails(MusicCatalog.Album album) {
        List<String> details = new ArrayList<>();
        if (!album.getYear().isEmpty()) {
            details.add(album.getYear());
        }
        if (!album.getLabel().isEmpty()) {
            details.add(album.getLabel());
        }
        details.add(getResources().getQuantityString(
                R.plurals.album_track_count, album.getTracks().size(), album.getTracks().size()));
        return android.text.TextUtils.join(" · ", details);
    }

    private void addTrackRow(MusicCatalog.Track track) {
        LinearLayout trackRow = new LinearLayout(this);
        trackRow.setGravity(Gravity.CENTER_VERTICAL);
        trackRow.setOrientation(LinearLayout.HORIZONTAL);
        trackRow.setPadding(dp(4), dp(12), dp(4), dp(12));
        trackRow.setFocusable(true);
        trackRow.setClickable(true);
        TypedValue selectableBackground = new TypedValue();
        if (getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, selectableBackground, true)) {
            trackRow.setBackgroundResource(selectableBackground.resourceId);
        }
        trackRow.setContentDescription(getString(
                R.string.play_track_accessibility, track.getName(), track.getArtistName()));
        trackRow.setOnClickListener(view -> requestTrackPlayback(track));
        catalogItemsContainer.addView(trackRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView trackNumber = new TextView(this);
        trackNumber.setText(String.format(Locale.getDefault(), "%02d", track.getNumber()));
        trackNumber.setTextColor(ContextCompat.getColor(this, R.color.primary));
        trackNumber.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        trackRow.addView(trackNumber, new LinearLayout.LayoutParams(dp(34), dp(24)));

        LinearLayout trackLabels = new LinearLayout(this);
        trackLabels.setOrientation(LinearLayout.VERTICAL);
        trackRow.addView(trackLabels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView trackName = new TextView(this);
        trackName.setText(track.getName());
        trackName.setTextColor(ContextCompat.getColor(this, R.color.on_surface));
        trackName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        trackName.setMaxLines(1);
        trackName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        trackLabels.addView(trackName);

        TextView trackGenre = createSecondaryLabel(track.getGenre().isEmpty()
                ? track.getArtistName()
                : track.getGenre());
        LinearLayout.LayoutParams genreParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        genreParams.topMargin = dp(3);
        trackLabels.addView(trackGenre, genreParams);

        TextView trackStatus = createSecondaryLabel("");
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(3);
        trackLabels.addView(trackStatus, statusParams);
        trackStatusViews.put(track.getId(), trackStatus);
        updateTrackStatus(track);

        TextView playGlyph = new TextView(this);
        playGlyph.setText(R.string.play_icon);
        playGlyph.setTextColor(ContextCompat.getColor(this, R.color.primary));
        playGlyph.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        playGlyph.setGravity(Gravity.CENTER);
        trackRow.addView(playGlyph, new LinearLayout.LayoutParams(dp(36), dp(36)));
    }

    private void requestTrackPlayback(MusicCatalog.Track track) {
        int trackIndex = getTrackIndex(track.getId());
        if (trackIndex < 0) {
            return;
        }
        if (track.isDownloaded()) {
            startPlayback(trackIndex);
            return;
        }
        if (!downloadingTrackIds.add(track.getId())) {
            return;
        }

        updateTrackStatus(track);
        downloadExecutor.execute(() -> {
            try {
                String localPath = libraryRepository.downloadTrack(track.getId(),
                        (downloadedBytes, totalBytes) -> runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) {
                                updateTrackDownloadProgress(track.getId(), downloadedBytes, totalBytes);
                            }
                        }));
                runOnUiThread(() -> {
                    downloadingTrackIds.remove(track.getId());
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    int currentTrackIndex = getTrackIndex(track.getId());
                    if (currentTrackIndex >= 0) {
                        MusicCatalog.Track currentTrack = playableTracks.get(currentTrackIndex);
                        currentTrack.setLocalPath(localPath);
                        updateTrackStatus(currentTrack);
                        startPlayback(currentTrackIndex);
                    }
                });
            } catch (IOException exception) {
                runOnUiThread(() -> {
                    downloadingTrackIds.remove(track.getId());
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    updateTrackStatus(track);
                    Snackbar.make(
                            findViewById(R.id.main),
                            getString(R.string.track_download_error, exception.getMessage()),
                            Snackbar.LENGTH_LONG).show();
                });
            }
        });
    }

    private void updateTrackStatus(MusicCatalog.Track track) {
        TextView status = trackStatusViews.get(track.getId());
        if (status == null) {
            return;
        }
        if (downloadingTrackIds.contains(track.getId())) {
            status.setText(R.string.track_downloading);
        } else if (track.isDownloaded()) {
            status.setText(R.string.track_offline_prompt);
        } else {
            status.setText(R.string.track_download_prompt);
        }
    }

    private void updateTrackDownloadProgress(String trackId, long downloadedBytes, long totalBytes) {
        TextView status = trackStatusViews.get(trackId);
        if (status == null) {
            return;
        }
        if (totalBytes > 0) {
            int percent = (int) Math.min(100, downloadedBytes * 100 / totalBytes);
            status.setText(getString(R.string.track_downloading_percent, percent));
        } else {
            status.setText(getString(
                    R.string.track_downloading_bytes, formatBytes(downloadedBytes)));
        }
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024 * 1024) {
            return String.format(Locale.getDefault(), "%d KB", Math.max(1, bytes / 1024));
        }
        return String.format(Locale.getDefault(), "%.1f MB", bytes / (1024f * 1024f));
    }

    private int getTrackIndex(String trackId) {
        for (int index = 0; index < playableTracks.size(); index++) {
            if (playableTracks.get(index).getId().equals(trackId)) {
                return index;
            }
        }
        return -1;
    }

    private void navigateBack() {
        if (selectedAlbum != null && selectedArtist != null) {
            showArtistAlbums(selectedArtist);
        } else if (selectedArtist != null) {
            showArtistList();
        }
    }

    private void startPlayback(int trackIndex) {
        if (trackIndex < 0 || trackIndex >= playableTracks.size()) {
            return;
        }
        pendingTrackIndex = trackIndex;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }

        if (mediaController == null) {
            catalogStatus.setText(R.string.playback_preparing);
            return;
        }
        playPendingTrack();
    }

    private void playPendingTrack() {
        if (mediaController == null || pendingTrackIndex < 0
                || pendingTrackIndex >= playableTracks.size()) {
            return;
        }

        List<MediaItem> mediaItems = new ArrayList<>();
        for (MusicCatalog.Track track : playableTracks) {
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                    .setTitle(track.getName())
                    .setArtist(track.getArtistName())
                    .setAlbumTitle(track.getAlbumName());
            if (!track.getCoverUrl().isEmpty()) {
                metadata.setArtworkUri(Uri.parse(track.getCoverUrl()));
            }
            Uri audioUri = track.isDownloaded()
                    ? Uri.fromFile(new File(track.getLocalPath()))
                    : Uri.parse(track.getAudioUrl());
            mediaItems.add(new MediaItem.Builder()
                    .setMediaId(track.getId())
                    .setUri(audioUri)
                    .setMediaMetadata(metadata.build())
                    .build());
        }

        int trackIndex = pendingTrackIndex;
        pendingTrackIndex = -1;
        mediaController.setMediaItems(mediaItems, trackIndex, 0);
        mediaController.prepare();
        mediaController.play();
        updateMiniPlayer();
    }

    private void togglePlayback() {
        if (mediaController == null) {
            return;
        }
        if (mediaController.isPlaying()) {
            mediaController.pause();
        } else {
            mediaController.play();
        }
    }

    private void playPreviousTrack() {
        if (mediaController == null) {
            return;
        }
        if (mediaController.hasPreviousMediaItem()) {
            mediaController.seekToPreviousMediaItem();
        } else {
            mediaController.seekTo(0);
        }
    }

    private void playNextTrack() {
        if (mediaController != null && mediaController.hasNextMediaItem()) {
            mediaController.seekToNextMediaItem();
        }
    }

    private void updateMiniPlayer() {
        if (mediaController == null || mediaController.getCurrentMediaItem() == null) {
            miniPlayer.setVisibility(View.GONE);
            return;
        }

        miniPlayer.setVisibility(View.VISIBLE);
        MediaMetadata metadata = mediaController.getMediaMetadata();
        nowPlayingTitle.setText(metadata.title == null
                ? getString(R.string.unknown_track)
                : metadata.title);
        nowPlayingArtist.setText(metadata.artist == null
                ? getString(R.string.unknown_artist)
                : metadata.artist);
        Uri artworkUri = metadata.artworkUri;
        String artworkUrl = artworkUri == null ? "" : artworkUri.toString();
        if (!artworkUrl.equals(displayedArtUrl)) {
            displayedArtUrl = artworkUrl;
            albumArtLoader.load(artworkUrl, nowPlayingArt);
        }

        boolean isPlaying = mediaController.isPlaying();
        playPauseButton.setText(isPlaying ? R.string.pause_icon : R.string.play_icon);
        playPauseButton.setContentDescription(getString(
                isPlaying ? R.string.pause : R.string.play));
        previousTrackButton.setEnabled(true);
        nextTrackButton.setEnabled(mediaController.hasNextMediaItem());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        if (mediaController != null) {
            mediaController.removeListener(playerListener);
        }
        if (controllerFuture != null) {
            MediaController.releaseFuture(controllerFuture);
        }
        catalogExecutor.shutdownNow();
        downloadExecutor.shutdownNow();
        albumArtLoader.shutdown();
        super.onDestroy();
    }
}
