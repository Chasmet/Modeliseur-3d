package com.chasmet.modeliseur3d.billing;

import android.app.Activity;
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
import com.chasmet.modeliseur3d.StudioHubActivity;
import java.util.Locale;

public final class LicenseActivity extends AppCompatActivity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView remaining, status;
    private Button buy, enter;
    private boolean automaticGate;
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
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int p = (int)(24 * getResources().getDisplayMetrics().density);
        content.setPadding(p, p, p, p);
        scroll.addView(content);
        setContentView(scroll);
        TextView title = new TextView(this);
        title.setText("Sync3D · Licence"); title.setTextSize(26); title.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(title);
        TextView explanation = new TextView(this);
        explanation.setText("24 heures de découverte gratuite. Achat unique à vie, mises à jour comprises. Aucun abonnement ni paiement automatique.");
        explanation.setPadding(0,p,0,p); content.addView(explanation);
        remaining = new TextView(this); remaining.setTextSize(20); content.addView(remaining);
        status = new TextView(this); status.setPadding(0,p/2,0,p/2); content.addView(status);
        buy = new Button(this); buy.setAllCaps(false); content.addView(buy);
        buy.setOnClickListener(v -> PlayLicense.get(this).buy(this));
        Button restore = new Button(this);
        restore.setAllCaps(false); restore.setText("Restaurer mon achat"); content.addView(restore);
        restore.setOnClickListener(v -> PlayLicense.get(this).connect());
        enter = new Button(this); enter.setAllCaps(false); content.addView(enter);
        enter.setOnClickListener(v -> {
            if (PlayLicense.get(this).owned() || TrialStore.remaining(this) > 0) {
                finish();
            }
        });
        TextView note = new TextView(this);
        note.setText("Tes modèles ne sont pas supprimés à l'expiration. Les achats sont gérés par Google Play.");
        note.setPadding(0,p,0,0); content.addView(note);
    }
    private void updateScreen() {
        PlayLicense license = PlayLicense.get(this);
        long left = TrialStore.remaining(this);
        boolean owned = license.owned();
        long sec = (left + 999) / 1000;
        remaining.setText(owned ? "Licence à vie active" : left == 0 ? "Essai terminé" :
            String.format(Locale.FRANCE, "Essai restant : %02d h %02d min %02d s", sec/3600, (sec/60)%60, sec%60));
        status.setText(license.status());
        buy.setText(owned ? "Licence déjà acquise" : license.price().isEmpty() ?
            "Achat à vie · Prix Google Play indisponible" : "Acheter à vie · " + license.price());
        buy.setEnabled(license.canBuy());
        enter.setText(owned ? "Accéder à Sync3D" : "Continuer l'essai");
        enter.setEnabled(owned || left > 0);
    }
    @Override protected void onResume() {
        super.onResume(); PlayLicense.get(this).connect(); ui.removeCallbacks(tick); tick.run();
    }
    @Override protected void onPause() { ui.removeCallbacks(tick); super.onPause(); }
    @SuppressWarnings("deprecation") @Override public void onBackPressed() {
        if (PlayLicense.get(this).owned() || TrialStore.remaining(this) > 0) super.onBackPressed();
        else moveTaskToBack(true);
    }
}
