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
        TextView heading=new TextView(this);heading.setText(getString(R.string.settings_heading));heading.setTextSize(25);SyncUi.icon(heading,R.drawable.sync_reglages,false);layout.addView(heading);
        Button language=new Button(this);language.setText(R.string.language_title);language.setAllCaps(false);layout.addView(language);
        language.setOnClickListener(v->SyncLanguage.choose(this));
        TextView version=new TextView(this);version.setText(getString(R.string.settings_version,UpdateManager.currentVersion(this)));layout.addView(version);
        Button license=new Button(this);license.setText(getString(R.string.settings_license));license.setAllCaps(false);layout.addView(license);
        license.setOnClickListener(v->startActivity(new Intent(this,com.chasmet.modeliseur3d.billing.LicenseActivity.class)));
        Button credits=new Button(this);
        credits.setAllCaps(false);
        credits.setText(getString(R.string.settings_credits));
        SyncUi.icon(credits,R.drawable.sync_credits,false);
        credits.setOnClickListener(v->SyncUi.credits(this));
        layout.addView(credits);
        TextView attribution=new TextView(this);
        attribution.setText(getString(R.string.settings_attribution));
        layout.addView(attribution);
        TextView title=new TextView(this);title.setText(getString(R.string.settings_updates));title.setTextSize(21);SyncUi.icon(title,R.drawable.sync_maj,false);title.setPadding(0,p,0,p/3);layout.addView(title);
        TextView note=new TextView(this);note.setText(getString(R.string.settings_updates_note));layout.addView(note);
        Button play=new Button(this);play.setText(getString(R.string.settings_open_play));play.setAllCaps(false);layout.addView(play);
        play.setOnClickListener(v->{String id=getPackageName();try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("market://details?id="+id)).setPackage("com.android.vending"));}catch(ActivityNotFoundException e){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://play.google.com/store/apps/details?id="+id)));}});
        Button privacy=new Button(this);privacy.setText(R.string.settings_privacy);privacy.setAllCaps(false);layout.addView(privacy);
        privacy.setOnClickListener(v->{
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://sync30.onrender.com/numerique/sync3d/confidentialite.html")));}
            catch(ActivityNotFoundException e){Toast.makeText(this,getString(R.string.settings_privacy_url),Toast.LENGTH_LONG).show();}
        });
        com.chasmet.modeliseur3d.reporting.ReportDialog.add(this,layout,"other");
        TextView diagnosticTitle=new TextView(this);diagnosticTitle.setText(getString(R.string.settings_diagnostic));diagnosticTitle.setTextSize(21);SyncUi.icon(diagnosticTitle,R.drawable.sync_diagnostic,false);diagnosticTitle.setPadding(0,p,0,p/3);layout.addView(diagnosticTitle);
        refreshLogs=new Button(this);refreshLogs.setText(getString(R.string.settings_refresh));refreshLogs.setAllCaps(false);layout.addView(refreshLogs);refreshLogs.setOnClickListener(v->refreshDiagnostics(false));
        verifyModels=new Button(this);verifyModels.setText(getString(R.string.settings_verify_models));verifyModels.setAllCaps(false);layout.addView(verifyModels);verifyModels.setOnClickListener(v->refreshDiagnostics(true));
        copyLogs=new Button(this);copyLogs.setText(getString(R.string.settings_copy_logs));copyLogs.setAllCaps(false);layout.addView(copyLogs);copyLogs.setEnabled(false);
        copyLogs.setOnClickListener(v->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Sync Diagnostic · Sync 3D",diagnosticReport));Toast.makeText(this,getString(R.string.settings_logs_copied),Toast.LENGTH_SHORT).show();});
        Button clear=new Button(this);clear.setText(getString(R.string.settings_clear_logs));clear.setAllCaps(false);layout.addView(clear);
        clear.setOnClickListener(v->new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(getString(R.string.settings_clear_title)).setMessage(getString(R.string.settings_clear_note)).setNegativeButton(android.R.string.cancel,null).setPositiveButton(getString(R.string.settings_clear),(dialog,which)->{DiagnosticLog.clear();refreshDiagnostics(false);}).show());
        logText=new TextView(this);logText.setTextIsSelectable(true);logText.setTextSize(12);logText.setTypeface(android.graphics.Typeface.MONOSPACE);layout.addView(logText);refreshDiagnostics(false);
    }
    private void refreshDiagnostics(boolean verify){
        refreshLogs.setEnabled(false);verifyModels.setEnabled(false);copyLogs.setEnabled(false);logText.setText(verify?getString(R.string.settings_verifying):getString(R.string.settings_reading));
        diagnostics.execute(()->{
            try{String report=AppDiagnostics.report(this,verify);ui(()->{diagnosticReport=report;logText.setText(report);copyLogs.setEnabled(true);});}
            catch(Exception e){DiagnosticLog.record("ERREUR","Diagnostic",e);ui(()->logText.setText(getString(R.string.settings_error,DiagnosticLog.sanitize(e.getMessage()))));}
            finally{ui(()->{refreshLogs.setEnabled(true);verifyModels.setEnabled(true);});}
        });
    }
    @Override protected void onDestroy(){diagnostics.shutdownNow();super.onDestroy();}
}
