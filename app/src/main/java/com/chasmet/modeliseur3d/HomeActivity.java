package com.chasmet.modeliseur3d;

import android.content.Intent;
import android.content.ClipData;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.os.Bundle;
import android.widget.TabHost;
import android.widget.TextView;
import com.chasmet.modeliseur3d.update.UpdateManager;
import com.chasmet.modeliseur3d.mcp.McpConnectionService;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

/** Accueil des moteurs locaux, du catalogue et du pont MCP ChatGPT. */
public final class HomeActivity extends AppCompatActivity {
    private final ActivityResultLauncher<String[]> glbPicker = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            this::openChosenGlb
    );

    private void openChosenGlb(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // Some providers only grant temporary access, which is sufficient here.
        }
        Intent intent = new Intent(this, CloudModelViewerActivity.class);
        intent.putExtra(CloudModelViewerActivity.EXTRA_CONTENT_URI, uri.toString());
        intent.setData(uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri("GLB local", uri));
        startActivity(intent);
    }

    private final android.os.Handler connectionUi = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable refreshConnection = new Runnable() {
        @Override public void run() {
            boolean enabled = McpConnectionService.enabled(HomeActivity.this);
            ((android.widget.Button)findViewById(R.id.mcpConnectionButton)).setText(enabled ? "Désactiver Sync Lien" : "Activer Sync Lien");
            ((TextView)findViewById(R.id.mcpHomeStatus)).setText("Sync Lien · "+McpConnectionService.status(HomeActivity.this));
            if(enabled)connectionUi.postDelayed(this, 2000);
        }
    };
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.initialize(this);
        com.chasmet.modeliseur3d.diagnostics.DiagnosticLog.record("INFO","Ouverture de l’application "+UpdateManager.currentVersion(this));
        setContentView(R.layout.activity_home);
        SyncUi.icon(findViewById(R.id.settingsButton), R.drawable.sync_reglages, false);
        SyncUi.icon(findViewById(R.id.quickSingle), R.drawable.sync_photo, true);
        SyncUi.icon(findViewById(R.id.quickFusion), R.drawable.sync_fusion, true);
        SyncUi.icon(findViewById(R.id.quickLast), R.drawable.sync_vue, false);
        SyncUi.icon(findViewById(R.id.tabOpenGlbButton), R.drawable.sync_vue, false);
        SyncUi.icon(findViewById(R.id.tabOpenAssetsButton), R.drawable.sync_collection, false);
        SyncUi.icon(findViewById(R.id.mode25dButton), R.drawable.sync_relief, false);
        SyncUi.icon(findViewById(R.id.mode3dButton), R.drawable.sync_profils, false);
        SyncUi.icon(findViewById(R.id.offline3dButton), R.drawable.sync_ia, false);
        SyncUi.icon(findViewById(R.id.sf3dButton), R.drawable.sync_ia, false);
        SyncUi.icon(findViewById(R.id.singleImage3dButton), R.drawable.sync_photo, false);
        SyncUi.icon(findViewById(R.id.fusion360Button), R.drawable.sync_fusion, false);
        SyncUi.icon(findViewById(R.id.openGlbButton), R.drawable.sync_vue, false);
        SyncUi.icon(findViewById(R.id.assets3dButton), R.drawable.sync_collection, false);
        SyncUi.icon(findViewById(R.id.mcpConnectionButton), R.drawable.sync_lien, false);

        ((TextView)findViewById(R.id.homeVersion)).setText("Sync 3D · "+UpdateManager.currentVersion(this));

        findViewById(R.id.mcpConnectionButton).setOnClickListener(view -> {
            boolean connect = !McpConnectionService.enabled(this);
            McpConnectionService.setEnabled(this, connect);
            boolean notificationPermissionNeeded = connect && android.os.Build.VERSION.SDK_INT >= 33
                    && androidx.core.content.ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (notificationPermissionNeeded) {
                androidx.core.app.ActivityCompat.requestPermissions(this,
                        new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 803);
            } else if (connect) {
                requestBackgroundExemption();
            }
            connectionUi.removeCallbacks(refreshConnection);
            refreshConnection.run();
        });
        TabHost tabs = findViewById(android.R.id.tabhost);
        tabs.setup();
        // Le lecteur GLB est un véritable onglet permanent, en première position.
        tabs.addTab(tabs.newTabSpec("viewer").setIndicator(tabTitle("Sync Vue", R.drawable.sync_vue)).setContent(R.id.tabViewer));
        tabs.addTab(tabs.newTabSpec("25d").setIndicator(tabTitle("Sync Relief", R.drawable.sync_relief)).setContent(R.id.tab25d));
        tabs.addTab(tabs.newTabSpec("3d").setIndicator(tabTitle("Sync Profils", R.drawable.sync_profils)).setContent(R.id.tab3d));
        tabs.addTab(tabs.newTabSpec("trellis").setIndicator(tabTitle("Sync IA", R.drawable.sync_ia)).setContent(R.id.tabTrellis));
        tabs.addTab(tabs.newTabSpec("fusion360").setIndicator(tabTitle("Sync Fusion", R.drawable.sync_fusion)).setContent(R.id.tabFusion360));
        findViewById(R.id.quickSingle).setOnClickListener(v -> findViewById(R.id.singleImage3dButton).performClick());
        findViewById(R.id.quickFusion).setOnClickListener(v -> findViewById(R.id.fusion360Button).performClick());
        android.content.SharedPreferences tabsPrefs = getPreferences(MODE_PRIVATE);
        String rememberedTab = savedInstanceState != null
                ? savedInstanceState.getString("homeTabTag", null)
                : tabsPrefs.getString("homeTabTag", null);
        // Présenter le nouveau lecteur au premier lancement de cette version.
        if (!tabsPrefs.getBoolean("glbTabIntroShown", false)) {
            rememberedTab = "viewer";
        } else if (rememberedTab == null) {
            // Ancienne version : l'IA locale était l'onglet par défaut.
            rememberedTab = "trellis";
        }
        tabs.setCurrentTabByTag(rememberedTab);
        tabsPrefs.edit().putBoolean("glbTabIntroShown", true).apply();
        android.widget.HorizontalScrollView tabScroll = findViewById(R.id.homeTabsScroll);
        Runnable scrollToActiveTab = () -> {
            android.view.View current = tabs.getTabWidget().getChildAt(tabs.getCurrentTab());
            if (current != null) {
                tabScroll.smoothScrollTo(Math.max(0, current.getLeft() - 8), 0);
            }
        };
        Runnable links = () -> {
            boolean viewer="viewer".equals(tabs.getCurrentTabTag());
            findViewById(R.id.openGlbButton).setVisibility(viewer?android.view.View.GONE:android.view.View.VISIBLE);
            findViewById(R.id.assets3dButton).setVisibility(viewer?android.view.View.GONE:android.view.View.VISIBLE);
        };
        links.run();
        tabs.setOnTabChangedListener(tag -> {
            links.run();
            tabsPrefs.edit().putString("homeTabTag", tag).apply();
            tabScroll.post(scrollToActiveTab);
        });
        tabScroll.post(scrollToActiveTab);
        findViewById(R.id.settingsButton).setOnClickListener(view -> startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.mode25dButton).setOnClickListener(view ->
                startActivity(new Intent(this, MainActivityV52.class))
        );
        findViewById(R.id.mode3dButton).setOnClickListener(view ->
                startActivity(new Intent(this, Manual3DActivity.class))
        );
        findViewById(R.id.offline3dButton).setOnClickListener(view -> startActivity(new Intent(this, Offline3DActivity.class)));
        findViewById(R.id.singleImage3dButton).setOnClickListener(view -> startActivity(new Intent(this, Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_SINGLE_IMAGE,true)));
        findViewById(R.id.sf3dButton).setOnClickListener(view -> startActivity(new Intent(this, Sf3dActivity.class)));
        findViewById(R.id.fusion360Button).setOnClickListener(view -> startActivity(new Intent(this, Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_FUSION_360,true)));
        findViewById(R.id.assets3dButton).setOnClickListener(view ->
                startActivity(new Intent(this, Asset3DActivity.class))
        );
        android.view.View.OnClickListener openGlb = view ->
                glbPicker.launch(new String[]{"model/gltf-binary", "application/octet-stream", "*/*"});
        findViewById(R.id.openGlbButton).setOnClickListener(openGlb);
        findViewById(R.id.tabOpenGlbButton).setOnClickListener(openGlb);
        findViewById(R.id.tabOpenAssetsButton).setOnClickListener(view ->
                startActivity(new Intent(this, Asset3DActivity.class)));
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode==803 && McpConnectionService.enabled(this)) requestBackgroundExemption();
    }

    private void requestBackgroundExemption() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return;
        android.os.PowerManager power=(android.os.PowerManager)getSystemService(POWER_SERVICE);
        if (power==null || power.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:"+getPackageName())));
        } catch (RuntimeException unavailable) {
            try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (RuntimeException ignored) { }
        }
    }

    private TextView tabTitle(String text, int icon) {
        TextView title = new TextView(this);
        title.setText(text); title.setTextSize(12); title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_selected},{}},
                new int[]{android.graphics.Color.WHITE,0xFF121722}));
        title.setGravity(android.view.Gravity.CENTER);
        title.setMinWidth((int) (96 * getResources().getDisplayMetrics().density));
        int inset = (int) (8 * getResources().getDisplayMetrics().density);
        title.setPadding(inset, inset, inset, inset);
        title.setMinHeight(inset*7);
        SyncUi.icon(title, icon, true);
        android.graphics.drawable.StateListDrawable background = new android.graphics.drawable.StateListDrawable();
        for (boolean selected : new boolean[]{true,false}) {
            android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
            shape.setColor(selected ? 0xFF006C61 : 0xFFDEE5EF); shape.setCornerRadius(8 * getResources().getDisplayMetrics().density);
            background.addState(selected ? new int[]{android.R.attr.state_selected} : new int[]{},shape);
        }
        title.setBackground(background);
        title.setContentDescription(text);
        return title;
    }
    @Override protected void onStart() {
        super.onStart();
        if (McpConnectionService.enabled(this)) McpConnectionService.start(this);
        connectionUi.removeCallbacks(refreshConnection);
        refreshConnection.run();
    }
    @Override protected void onStop() {
        connectionUi.removeCallbacks(refreshConnection);
        super.onStop();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("homeTabTag", ((TabHost) findViewById(android.R.id.tabhost)).getCurrentTabTag());
        super.onSaveInstanceState(state);
    }
    @Override protected void onResume() {
        super.onResume();
        String last=getSharedPreferences("offline_workshop",MODE_PRIVATE).getString("last","");
        android.view.View recent=findViewById(R.id.quickLast);
        boolean available=last.matches("[a-f0-9]{32}")&&new java.io.File(getFilesDir(),"cloud_models/"+last+".glb").isFile();
        recent.setVisibility(available?android.view.View.VISIBLE:android.view.View.GONE);
        recent.setOnClickListener(v->startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",last)));
        UpdateManager.schedule(this);
        android.content.SharedPreferences checks=UpdateManager.prefs(this);
        long now=System.currentTimeMillis(), lastCheck=checks.getLong("homeCheckMs",0);
        String pending=UpdateManager.pendingVersion(this);
        ((TextView)findViewById(R.id.updateHomeStatus)).setText(pending.isEmpty()?"":"Mise à jour "+pending+" disponible dans Réglages.");
        if (UpdateManager.automatic(this) && (now<lastCheck || now-lastCheck>=15*60_000L)) {
            checks.edit().putLong("homeCheckMs",now).apply();
            UpdateManager.executor.execute(() -> {
                try { UpdateManager.check(getApplicationContext()); } catch (Exception ignored) { }
                runOnUiThread(() -> {
                    if(isFinishing()||isDestroyed())return;
                    String version = UpdateManager.pendingVersion(this);
                    ((TextView) findViewById(R.id.updateHomeStatus)).setText(version.isEmpty() ? "" : "Mise à jour " + version + " disponible dans Réglages.");
                });
            });
        }
    }
}
