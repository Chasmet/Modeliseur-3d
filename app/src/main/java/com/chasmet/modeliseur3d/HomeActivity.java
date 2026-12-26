package com.chasmet.modeliseur3d;

import android.content.Intent;
import android.content.ClipData;
import android.net.Uri;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.os.Bundle;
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
        renderModernHome();
    }
    private void open(Class<?> type){startActivity(new Intent(this,type));}
    private void classic(){startActivity(new Intent(this,Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_SINGLE_IMAGE,true));}
    private void fusion(){startActivity(new Intent(this,Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_FUSION_360,true));}
    private void contour(){startActivity(new Intent(this,Offline3DActivity.class).putExtra(Offline3DActivity.EXTRA_CONTOUR,true));}
    private void chooseGlb(){glbPicker.launch(new String[]{"model/gltf-binary","application/octet-stream","*/*"});}
    private void renderModernHome(){
        SyncDesign d=new SyncDesign(this);android.widget.LinearLayout root=d.column();root.setBackgroundColor(SyncDesign.BG);
        android.widget.LinearLayout header=d.row();header.setBackgroundColor(SyncDesign.NAVY);d.pad(header,16,12);
        header.addView(d.icon(R.drawable.sync_ia,0xff38dfc5,29));TextView version=d.text("Sync 3D · "+UpdateManager.currentVersion(this),20,SyncDesign.WHITE,true);version.setId(R.id.homeVersion);android.widget.LinearLayout.LayoutParams vp=new android.widget.LinearLayout.LayoutParams(0,-2,1);vp.leftMargin=d.dp(8);header.addView(version,vp);
        android.widget.Button settings=d.action("Réglages",SyncDesign.NAVY,SyncDesign.WHITE,()->open(SettingsActivity.class));settings.setId(R.id.settingsButton);header.addView(settings,new android.widget.LinearLayout.LayoutParams(-2,-2));root.addView(header);
        android.widget.LinearLayout body=d.column();d.pad(body,16,14);android.widget.ScrollView scroll=d.scroll(body);root.addView(scroll,new android.widget.LinearLayout.LayoutParams(-1,0,1));
        body.addView(d.text("Choisir un moteur",23,SyncDesign.INK,true));
        android.widget.LinearLayout classic=d.engine("Sync 3D","Moteur classique · TripoSR","Stable",SyncDesign.TEAL,R.drawable.sync_photo,this::classic);classic.setId(R.id.singleImage3dButton);d.add(body,classic,12);
        android.widget.LinearLayout max=d.engine("Sync 3D Max","Moteur avancé · Stable Fast 3D","Bêta",SyncDesign.VIOLET,R.drawable.sync_ia,()->open(Sf3dActivity.class));max.setId(R.id.sf3dButton);d.add(body,max,10);
        android.widget.LinearLayout sg=d.engine("Sync SG Max","TripoSG · moteur local en validation","Alpha",0xff9a5a18,R.drawable.sync_ia,()->startActivity(new Intent(this,Sf3dActivity.class).putExtra(Sf3dActivity.EXTRA_SG,true)));sg.setId(R.id.sg3dButton);d.add(body,sg,10);
        d.add(body,d.text("Autres outils",20,SyncDesign.INK,true),20);
        android.widget.LinearLayout r=d.row();android.widget.LinearLayout f=d.tool("Sync Fusion",R.drawable.sync_fusion,this::fusion);f.setId(R.id.fusion360Button);d.weight(r,f,0);d.weight(r,d.tool("Sync Contour",R.drawable.sync_relief,this::contour),10);d.add(body,r,10);
        android.widget.LinearLayout r2=d.row();android.widget.LinearLayout view=d.tool("Sync Vue",R.drawable.sync_vue,this::chooseGlb);view.setId(R.id.openGlbButton);d.weight(r2,view,0);android.widget.LinearLayout library=d.tool("Sync Collection",R.drawable.sync_collection,()->open(Asset3DActivity.class));library.setId(R.id.assets3dButton);d.weight(r2,library,10);d.add(body,r2,10);
        android.widget.Button recent=d.action("Revoir le dernier modèle",SyncDesign.WHITE,SyncDesign.TEAL,()->{});recent.setId(R.id.quickLast);recent.setVisibility(android.view.View.GONE);d.add(body,recent,10);
        android.widget.LinearLayout advanced=d.column();advanced.setVisibility(android.view.View.GONE);android.widget.Button more=d.action("Plus d’outils et connexion",SyncDesign.BG,SyncDesign.TEAL,()->advanced.setVisibility(advanced.getVisibility()==android.view.View.VISIBLE?android.view.View.GONE:android.view.View.VISIBLE));d.add(body,more,12);d.add(body,advanced,0);
        android.widget.LinearLayout r3=d.row();android.widget.LinearLayout relief=d.tool("Sync Relief",R.drawable.sync_relief,()->open(MainActivityV52.class));relief.setId(R.id.mode25dButton);d.weight(r3,relief,0);android.widget.LinearLayout profiles=d.tool("Sync Profils",R.drawable.sync_profils,()->open(Manual3DActivity.class));profiles.setId(R.id.mode3dButton);d.weight(r3,profiles,10);d.add(advanced,r3,5);
        android.widget.LinearLayout volume=d.tool("Sync Volume · Tous les modes",R.drawable.sync_ia,()->open(Offline3DActivity.class));volume.setId(R.id.offline3dButton);d.add(advanced,volume,10);
        TextView mcpStatus=d.text("Sync Lien · MCP déconnecté",13,SyncDesign.MUTED,false);mcpStatus.setId(R.id.mcpHomeStatus);d.add(advanced,mcpStatus,10);
        android.widget.Button mcp=d.action("Activer Sync Lien",SyncDesign.WHITE,SyncDesign.TEAL,this::toggleLink);mcp.setId(R.id.mcpConnectionButton);d.add(advanced,mcp,6);
        TextView update=d.text("",13,SyncDesign.TEAL,true);update.setId(R.id.updateHomeStatus);d.add(body,update,10);
        android.widget.LinearLayout nav=d.row();nav.setBackgroundColor(SyncDesign.NAVY);d.pad(nav,5,7);
        addNav(d,nav,"Atelier",R.drawable.sync_ia,0xff6ef0d3,()->scroll.smoothScrollTo(0,0));addNav(d,nav,"Modèles",R.drawable.sync_vue,SyncDesign.WHITE,this::showModels);addNav(d,nav,"Réglages",R.drawable.sync_reglages,SyncDesign.WHITE,()->open(SettingsActivity.class));root.addView(nav);
        setContentView(root);
    }
    private void addNav(SyncDesign d,android.widget.LinearLayout nav,String text,int icon,int color,Runnable click){android.widget.LinearLayout item=d.column();item.setGravity(android.view.Gravity.CENTER);item.addView(d.icon(icon,color,24));item.addView(d.text(text,11,color,true));d.pad(item,4,3);item.setContentDescription(text);item.setClickable(true);item.setFocusable(true);item.setOnClickListener(v->click.run());d.weight(nav,item,0);}
    private void showModels(){String last=getSharedPreferences("offline_workshop",MODE_PRIVATE).getString("last","");java.io.File f=new java.io.File(getFilesDir(),"cloud_models/"+last+".glb");boolean has=last.matches("[a-f0-9]{32}")&&f.isFile();String[] labels=has?new String[]{"Revoir le dernier modèle","Ouvrir un GLB","Sync Collection"}:new String[]{"Ouvrir un GLB","Sync Collection"};new androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Mes modèles").setItems(labels,(a,i)->{String value=labels[i];if(value.startsWith("Revoir"))startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",last));else if(value.startsWith("Ouvrir"))chooseGlb();else open(Asset3DActivity.class);}).show();}
    private void toggleLink(){boolean connect=!McpConnectionService.enabled(this);McpConnectionService.setEnabled(this,connect);boolean permission=connect&&android.os.Build.VERSION.SDK_INT>=33&&androidx.core.content.ContextCompat.checkSelfPermission(this,android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED;if(permission)androidx.core.app.ActivityCompat.requestPermissions(this,new String[]{android.Manifest.permission.POST_NOTIFICATIONS},803);else if(connect)requestBackgroundExemption();connectionUi.removeCallbacks(refreshConnection);refreshConnection.run();}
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
