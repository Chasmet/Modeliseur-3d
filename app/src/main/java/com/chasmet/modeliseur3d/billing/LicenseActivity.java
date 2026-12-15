package com.chasmet.modeliseur3d.billing;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import android.widget.Toast;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.Locale;
import com.chasmet.modeliseur3d.R;

public final class LicenseActivity extends AppCompatActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView remaining, status;
    private Button buy, enter;
    private boolean automaticGate;
    private String pendingExport;
    private final ExecutorService exportWorker = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<String> exportDocument = registerForActivityResult(
        new ActivityResultContracts.CreateDocument("model/gltf-binary"), uri -> {
            String name = pendingExport;
            pendingExport = null;
            if (uri == null || name == null) return;
            exportWorker.execute(() -> {
                boolean ok = false;
                try {
                    File folder = new File(getFilesDir(), "cloud_models").getCanonicalFile();
                    File source = new File(folder, name).getCanonicalFile();
                    if (!name.matches("[a-f0-9]{32}\\.glb") ||
                        !folder.equals(source.getParentFile()) || !source.isFile() ||
                        source.length() < 12) throw new IOException("GLB indisponible");
                    try (FileInputStream in = new FileInputStream(source);
                         OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException("Destination indisponible");
                        byte[] bytes = new byte[65536];
                        int n;
                        while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
                    }
                    ok = true;
                } catch (IOException | RuntimeException ignored) {}
                final boolean success = ok;
                runOnUiThread(() -> {
                    if (!isDestroyed()) Toast.makeText(this, success ?
                        getString(R.string.license_export_ok) :
                        getString(R.string.license_export_error),
                        Toast.LENGTH_LONG).show();
                });
            });
        });
    private void exportSavedModels() {
        File folder = new File(getFilesDir(), "cloud_models");
        File[] files = folder.listFiles((dir, name) ->
            name.matches("[a-f0-9]{32}\\.glb") && new File(dir, name).isFile());
        if (files == null || files.length == 0) {
            Toast.makeText(this, getString(R.string.license_no_files), Toast.LENGTH_SHORT).show();
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        String[] labels = new String[files.length];
        java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", getResources().getConfiguration().getLocales().get(0));
        for (int i = 0; i < files.length; i++) {
            labels[i] = files[i].getName().substring(0, 8) + " · " +
                format.format(new java.util.Date(files[i].lastModified())) + " · " +
                getString(R.string.license_size, files[i].length() / 1048576.0);
        }
        new AlertDialog.Builder(this).setTitle(getString(R.string.license_export_pick))
            .setItems(labels, (dialog, index) -> {
                pendingExport = files[index].getName();
                exportDocument.launch("Sync3D-" + pendingExport.substring(0, 8) + ".glb");
            }).setNegativeButton(getString(R.string.license_cancel), null).show();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (isFinishing() || isDestroyed()) return;
            updateScreen();
            ui.postDelayed(this, 1000);
        }
    };
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        automaticGate = getIntent().getBooleanExtra("gate", false);
        if (b != null) pendingExport = b.getString("pendingExport");
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = (int)(24 * getResources().getDisplayMetrics().density);
        content.setPadding(p, p, p, p);
        scroll.addView(content);
        setContentView(scroll);
        Button language = new Button(this); language.setAllCaps(false); language.setText(R.string.language_title);
        language.setOnClickListener(v -> com.chasmet.modeliseur3d.SyncLanguage.choose(this)); content.addView(language);
        TextView title = new TextView(this);
        title.setText(getString(R.string.license_title)); title.setTextSize(26); title.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(title);
        TextView explanation = new TextView(this);
        explanation.setText(getString(R.string.license_intro));
        explanation.setPadding(0,p,0,p); content.addView(explanation);
        remaining = new TextView(this); remaining.setTextSize(20); content.addView(remaining);
        status = new TextView(this); status.setPadding(0,p/2,0,p/2); content.addView(status);
        buy = new Button(this); buy.setAllCaps(false); content.addView(buy);
        buy.setOnClickListener(v -> PlayLicense.get(this).buy(this));
        Button restore = new Button(this);
        restore.setAllCaps(false); restore.setText(getString(R.string.license_restore)); content.addView(restore);
        restore.setOnClickListener(v -> PlayLicense.get(this).connect());
        enter = new Button(this); enter.setAllCaps(false); content.addView(enter);
        enter.setOnClickListener(v -> {
            if (PlayLicense.get(this).owned() || ReviewAccess.active() || TrialStore.remaining(this) > 0) {
                finish();
            }
        });
        if (ReviewAccess.configured(com.chasmet.modeliseur3d.BuildConfig.SYNC3D_REVIEW_CODE_SHA256)) {
            Button review = new Button(this);
            review.setAllCaps(false); review.setText(R.string.review_access);
            content.addView(review);
            review.setOnClickListener(v -> {
                if (ReviewAccess.active()) {
                    ReviewAccess.end(); updateScreen(); return;
                }
                android.widget.EditText code = new android.widget.EditText(this);
                code.setSingleLine(true);
                code.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
                code.setHint(R.string.review_code);
                new AlertDialog.Builder(this).setTitle(R.string.review_access).setView(code)
                    .setNegativeButton(R.string.license_cancel,null)
                    .setPositiveButton(R.string.review_unlock,(d,w)->{
                        String submitted=code.getText().toString();
                        code.setText("");
                        if (ReviewAccess.unlock(submitted,com.chasmet.modeliseur3d.BuildConfig.SYNC3D_REVIEW_CODE_SHA256)) {
                            updateScreen();
                        } else Toast.makeText(this,R.string.review_invalid,Toast.LENGTH_SHORT).show();
                    }).show();
            });
        }
        com.chasmet.modeliseur3d.reporting.ReportDialog.add(this,content,"other");
        Button export = new Button(this);
        export.setAllCaps(false); export.setText(getString(R.string.license_export));
        export.setOnClickListener(v -> exportSavedModels()); content.addView(export);
        TextView note = new TextView(this);
        note.setText(getString(R.string.license_note));
        note.setPadding(0,p,0,0); content.addView(note);
    }
    private void updateScreen() {
        PlayLicense license = PlayLicense.get(this);
        long left = TrialStore.remaining(this);
        boolean reviewActive = ReviewAccess.active();
        boolean owned = license.owned();
        long sec = (left + 999) / 1000;
        remaining.setText(reviewActive ? getString(R.string.review_active) : owned ? getString(R.string.license_active) : left == 0 ? getString(R.string.license_expired) :
            getString(R.string.license_remaining, sec/3600, (sec/60)%60, sec%60));
        status.setText(reviewActive ? R.string.review_active : license.statusResource());
        buy.setText(owned ? getString(R.string.license_already) : license.price().isEmpty() ?
            getString(R.string.license_unavailable) : getString(R.string.license_buy, license.price()));
        buy.setEnabled(!reviewActive && license.canBuy());
        enter.setText(owned || reviewActive ? getString(R.string.license_enter) : getString(R.string.license_continue));
        enter.setEnabled(owned || reviewActive || left > 0);
    }
    @Override protected void onResume() {
        super.onResume(); PlayLicense.get(this).connect(); ui.removeCallbacks(tick); tick.run();
    }
    @Override protected void onPause() { ui.removeCallbacks(tick); super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("pendingExport", pendingExport);
    }
    @Override protected void onDestroy() {
        exportWorker.shutdown();
        super.onDestroy();
    }
    @SuppressWarnings("deprecation") @Override public void onBackPressed() {
        if (PlayLicense.get(this).owned() || ReviewAccess.active() || TrialStore.remaining(this) > 0) super.onBackPressed();
        else moveTaskToBack(true);
    }
}
