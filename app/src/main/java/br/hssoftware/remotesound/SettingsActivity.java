package br.hssoftware.remotesound;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.WindowCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.media3.common.util.UnstableApi;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@UnstableApi
public class SettingsActivity extends AppCompatActivity {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private SharedPreferences preferences;
    private MusicLibraryRepository libraryRepository;
    private TextInputLayout catalogUrlLayout;
    private TextInputEditText catalogUrlInput;
    private MaterialButton saveUrlButton;
    private MaterialButton refreshCatalogButton;
    private MaterialButton clearLocalDataButton;
    private View progress;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        setContentView(R.layout.activity_settings);

        preferences = getSharedPreferences(AppPreferences.NAME, MODE_PRIVATE);
        libraryRepository = new MusicLibraryRepository(this);
        catalogUrlLayout = findViewById(R.id.catalog_url_layout);
        catalogUrlInput = findViewById(R.id.catalog_url_input);
        saveUrlButton = findViewById(R.id.save_catalog_url_button);
        refreshCatalogButton = findViewById(R.id.refresh_catalog_button);
        clearLocalDataButton = findViewById(R.id.clear_local_data_button);
        progress = findViewById(R.id.settings_progress);
        status = findViewById(R.id.settings_status);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settings_root), (view, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        catalogUrlInput.setText(preferences.getString(AppPreferences.KEY_CATALOG_URL, ""));
        findViewById(R.id.settings_back_button).setOnClickListener(view -> finish());
        saveUrlButton.setOnClickListener(view -> saveCatalogUrl());
        refreshCatalogButton.setOnClickListener(view -> refreshCatalog());
        clearLocalDataButton.setOnClickListener(view -> confirmClearLocalData());
    }

    private void saveCatalogUrl() {
        String catalogUrl = getEnteredCatalogUrl();
        if (!isValidCatalogUrl(catalogUrl)) {
            catalogUrlLayout.setError(getString(R.string.invalid_catalog_url));
            return;
        }

        catalogUrlLayout.setError(null);
        saveCatalogUrlPreference(catalogUrl);
        showStatus(R.string.settings_url_saved);
        setResult(RESULT_OK);
    }

    private void refreshCatalog() {
        String catalogUrl = getEnteredCatalogUrl();
        if (!isValidCatalogUrl(catalogUrl)) {
            catalogUrlLayout.setError(getString(R.string.invalid_catalog_url));
            return;
        }

        catalogUrlLayout.setError(null);
        saveCatalogUrlPreference(catalogUrl);
        setResult(RESULT_OK);
        setBusy(true);
        showStatus(R.string.clearing_local_data);
        long libraryGeneration = libraryRepository.getLibraryGeneration();

        executor.execute(() -> {
            try {
                MusicCatalog catalog = CatalogRepository.fetch(catalogUrl);
                libraryRepository.saveCatalog(catalog, libraryGeneration);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setBusy(false);
                    status.setVisibility(View.GONE);
                    Snackbar.make(
                            findViewById(R.id.settings_root),
                            getResources().getQuantityString(
                                    R.plurals.settings_refresh_success,
                                    catalog.getArtists().size(),
                                    catalog.getArtists().size()),
                            Snackbar.LENGTH_LONG).show();
                });
            } catch (IOException exception) {
                showOperationError(exception);
            }
        });
    }

    private void confirmClearLocalData() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.clear_local_data_title)
                .setMessage(R.string.clear_local_data_confirmation)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.clear_local_data, (dialog, which) -> clearLocalData())
                .show();
    }

    private void clearLocalData() {
        setResult(RESULT_OK);
        setBusy(true);
        showStatus(R.string.catalog_loading);

        executor.execute(() -> {
            try {
                libraryRepository.clearLocalLibrary();
                AlbumArtLoader.clearPersistentCache(getApplicationContext());
                PlaybackService.clearCachedAudio(getApplicationContext());
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setBusy(false);
                    status.setVisibility(View.GONE);
                    Snackbar.make(
                            findViewById(R.id.settings_root),
                            R.string.local_data_cleared,
                            Snackbar.LENGTH_LONG).show();
                });
            } catch (IOException exception) {
                showOperationError(exception);
            }
        });
    }

    private void saveCatalogUrlPreference(String catalogUrl) {
        preferences.edit().putString(AppPreferences.KEY_CATALOG_URL, catalogUrl).apply();
    }

    private String getEnteredCatalogUrl() {
        return catalogUrlInput.getText() == null
                ? ""
                : catalogUrlInput.getText().toString().trim();
    }

    private boolean isValidCatalogUrl(String value) {
        if (value.isEmpty()) {
            return false;
        }

        try {
            URI uri = new URI(value);
            String scheme = uri.getScheme();
            return uri.getHost() != null
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        saveUrlButton.setEnabled(!busy);
        refreshCatalogButton.setEnabled(!busy);
        clearLocalDataButton.setEnabled(!busy);
    }

    private void showStatus(int message) {
        status.setVisibility(View.VISIBLE);
        status.setText(message);
    }

    private void showOperationError(IOException exception) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            setBusy(false);
            status.setVisibility(View.GONE);
            Snackbar.make(
                    findViewById(R.id.settings_root),
                    getString(R.string.settings_operation_error, exception.getMessage()),
                    Snackbar.LENGTH_LONG).show();
        });
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }
}
