package com.chasmet.modeliseur3d;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import com.chasmet.modeliseur3d.update.UpdateManager;
import java.io.File;

/** Local entry points. Creating a scene retains the previous home and its tab state. */
public final class StudioHubActivity extends AppCompatActivity {
    private final SharedPreferences.OnSharedPreferenceChangeListener updates = (prefs, key) -> {
        if ("pending".equals(key) && !isDestroyed() && !isFinishing()) renderUpdate();
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.studio_hub);
        UpdateManager.schedule(this);
        ((TextView) findViewById(R.id.hubVersion)).setText(getString(
                R.string.hub_version, UpdateManager.currentVersion(this)));
        findViewById(R.id.hubCreate).setOnClickListener(v ->
                startActivity(new Intent(this, HomeActivity.class)));
        findViewById(R.id.hubAnimate).setOnClickListener(v ->
                startActivity(new Intent(this, AnimationStudioActivity.class)));
        findViewById(R.id.hubManga).setOnClickListener(v ->
                startActivity(new Intent(this, com.chasmet.modeliseur3d.manga.MangaActivity.class)));
        findViewById(R.id.hubAlbum).setOnClickListener(v ->
                startActivity(new Intent(this, GlbAlbumActivity.class)));
        findViewById(R.id.hubCompress).setOnClickListener(v ->
                startActivity(new Intent(this, CompressionActivity.class)));
        findViewById(R.id.hubSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
    }

    private void renderUpdate() {
        String pending = UpdateManager.pendingVersion(this);
        ((TextView) findViewById(R.id.hubSettings)).setText(pending.isEmpty()
                ? getString(R.string.hub_settings) : getString(R.string.hub_update, pending));
    }

    @Override protected void onResume() {
        super.onResume();
        UpdateManager.prefs(this).registerOnSharedPreferenceChangeListener(updates);
        renderUpdate();
        UpdateManager.onForeground(this);
        String id = getSharedPreferences("offline_workshop", MODE_PRIVATE).getString("last", "");
        View resume = findViewById(R.id.hubRecent);
        boolean ok = id.matches("[a-f0-9]{32}") &&
                new File(getFilesDir(), "cloud_models/" + id + ".glb").isFile();
        resume.setVisibility(ok ? View.VISIBLE : View.GONE);
        resume.setOnClickListener(v -> startActivity(
                new Intent(this, AnimationStudioActivity.class).putExtra("job", id)));
    }

    @Override protected void onPause() {
        UpdateManager.prefs(this).unregisterOnSharedPreferenceChangeListener(updates);
        super.onPause();
    }
}
