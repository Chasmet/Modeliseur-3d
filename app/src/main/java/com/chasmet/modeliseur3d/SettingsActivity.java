package com.chasmet.modeliseur3d;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import com.chasmet.modeliseur3d.update.*;
import java.io.File;
import java.text.DateFormat;
import java.util.Date;
import com.chasmet.modeliseur3d.diagnostics.*;
import java.util.concurrent.*;

public final class SettingsActivity extends AppCompatActivity {
    private final ExecutorService diagnostics=Executors.newSingleThreadExecutor();
    private TextView logText;
    private String diagnosticReport="";
    private Button refreshLogs,verifyModels,copyLogs;
    private void ui(Runnable r){runOnUiThread(()->{if(!isDestroyed())r.run();});}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);DiagnosticLog.initialize(this);ScrollView scroll=new ScrollView(this);LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);int p=(int)(20*getResources().getDisplayMetrics().density);layout.setPadding(p,p,p,p);scroll.addView(layout);setContentView(scroll);
        TextView heading=new TextView(this);heading.setText("Sync Réglages");heading.setTextSize(25);SyncUi.icon(heading,R.drawable.sync_reglages,false);layout.addView(heading);
        Button language=new Button(this);language.setText(R.string.language_title);language.setAllCaps(false);layout.addView(language);
        language.setOnClickListener(v->SyncLanguage.choose(this));
        TextView version=new TextView(this);version.setText("Sync 3D · Version "+UpdateManager.currentVersion(this));layout.addView(version);
        Button mcp=new Button(this);mcp.setText("Sync Lien · Connexion et serveur MCP");mcp.setAllCaps(false);layout.addView(mcp);SyncUi.icon(mcp,R.drawable.sync_lien,false);
        mcp.setOnClickListener(v->startActivity(new Intent(this,com.chasmet.modeliseur3d.mcp.PhoneMcpSettingsActivity.class)));
        Button license=new Button(this);license.setText("Sync Licence · Achat à vie et restauration");license.setAllCaps(false);layout.addView(license);
        license.setOnClickListener(v->startActivity(new Intent(this,com.chasmet.modeliseur3d.billing.LicenseActivity.class)));
        Button credits=new Button(this);
        credits.setAllCaps(false);
        credits.setText("Sync Crédits · Technologies et licences");
        SyncUi.icon(credits,R.drawable.sync_credits,false);
        credits.setOnClickListener(v->SyncUi.credits(this));
        layout.addView(credits);
        TextView attribution=new TextView(this);
        attribution.setText("Sync 30 Numérique\nSync Photo, Sync Volume et Sync Fusion utilisent TripoSR (Tripo AI et Stability AI).");
        layout.addView(attribution);
        TextView title=new TextView(this);title.setText("Sync Mise à jour");title.setTextSize(21);SyncUi.icon(title,R.drawable.sync_maj,false);title.setPadding(0,p,0,p/3);layout.addView(title);
        TextView note=new TextView(this);note.setText("Les mises à jour de Sync3D sont distribuées uniquement par Google Play, sans frais supplémentaires.");layout.addView(note);
        Button play=new Button(this);play.setText("Ouvrir Google Play");play.setAllCaps(false);layout.addView(play);
        play.setOnClickListener(v->{String id=getPackageName();try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+id)).setPackage("com.android.vending"));}catch(ActivityNotFoundException e){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id="+id)));}});
        TextView diagnosticTitle=new TextView(this);diagnosticTitle.setText("Sync Diagnostic");diagnosticTitle.setTextSize(21);SyncUi.icon(diagnosticTitle,R.drawable.sync_diagnostic,false);diagnosticTitle.setPadding(0,p,0,p/3);layout.addView(diagnosticTitle);
        refreshLogs=new Button(this);refreshLogs.setText("Actualiser le diagnostic");refreshLogs.setAllCaps(false);layout.addView(refreshLogs);refreshLogs.setOnClickListener(v->refreshDiagnostics(false));
        verifyModels=new Button(this);verifyModels.setText("Vérifier les fichiers des moteurs IA");verifyModels.setAllCaps(false);layout.addView(verifyModels);verifyModels.setOnClickListener(v->refreshDiagnostics(true));
        copyLogs=new Button(this);copyLogs.setText("Copier tous les logs");copyLogs.setAllCaps(false);layout.addView(copyLogs);copyLogs.setEnabled(false);
        copyLogs.setOnClickListener(v->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Sync Diagnostic · Sync 3D",diagnosticReport));Toast.makeText(this,"Diagnostic et logs copiés",Toast.LENGTH_SHORT).show();});
        Button clear=new Button(this);clear.setText("Effacer uniquement le journal");clear.setAllCaps(false);layout.addView(clear);
        clear.setOnClickListener(v->new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Effacer le journal ?").setMessage("Seules les lignes du journal sont effacées. Photos, modèles et réglages restent conservés.").setNegativeButton("Annuler",null).setPositiveButton("Effacer",(dialog,which)->{DiagnosticLog.clear();refreshDiagnostics(false);}).show());
        logText=new TextView(this);logText.setTextIsSelectable(true);logText.setTextSize(12);logText.setTypeface(android.graphics.Typeface.MONOSPACE);layout.addView(logText);refreshDiagnostics(false);
    }
    private void refreshDiagnostics(boolean verify){
        refreshLogs.setEnabled(false);verifyModels.setEnabled(false);copyLogs.setEnabled(false);logText.setText(verify?"Vérification des empreintes des moteurs IA…":"Lecture du diagnostic…");
        diagnostics.execute(()->{
            try{String report=AppDiagnostics.report(this,verify);ui(()->{diagnosticReport=report;logText.setText(report);copyLogs.setEnabled(true);});}
            catch(Exception e){DiagnosticLog.record("ERREUR","Diagnostic",e);ui(()->logText.setText("Diagnostic indisponible : "+DiagnosticLog.sanitize(e.getMessage())));}
            finally{ui(()->{refreshLogs.setEnabled(true);verifyModels.setEnabled(true);});}
        });
    }
    @Override protected void onDestroy(){diagnostics.shutdownNow();super.onDestroy();}
}
