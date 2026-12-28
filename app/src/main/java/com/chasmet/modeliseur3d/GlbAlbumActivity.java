package com.chasmet.modeliseur3d;

import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.widget.*;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.text.SimpleDateFormat;

public final class GlbAlbumActivity extends AppCompatActivity {
    private static final int INK=0xff112c40,TEAL=0xff086e65,SOFT=0xffe2efee;
    private static final String MIME="model/gltf-binary";
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private GlbAlbum store;
    private String pending;
    private TextView summary,empty;
    private EditText search;
    private Button filters,sort;
    private int mode;
    private boolean oldest;
    private List<GlbAlbum.Entry> all=new ArrayList<>(),shown=new ArrayList<>();
    private final ActivityResultLauncher<String[]> picker=registerForActivityResult(
            new ActivityResultContracts.OpenMultipleDocuments(),uris->{
                if(uris==null||uris.isEmpty())return;
                summary.setText("Import en cours…");
                io.execute(()->{
                    int count=0;
                    for(Uri u:uris){
                        if(!"content".equals(u.getScheme()))continue;
                        try(InputStream in=getContentResolver().openInputStream(u)){
                            store.add(in,displayName(u),true);count++;
                        }catch(Exception ignored){}
                    }
                    String msg=count+" ajouté(s)"+(count==uris.size()?"":" · "+(uris.size()-count)+" refusé(s). GLB 2.0 autonome, 96 Mo max.");
                    ui(()->{reset();toast(msg);refresh();});
                });
            });
    private final ActivityResultLauncher<String> saver=registerForActivityResult(
            new ActivityResultContracts.CreateDocument(MIME),uri->{
                String id=pending;pending=null;
                if(id==null||uri==null||!"content".equals(uri.getScheme()))return;
                io.execute(()->{
                    File f=store.file(id);
                    try{
                        if((getPackageName()+".fileprovider").equals(uri.getAuthority()))throw new IOException();
                        try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                            GlbAlbum.copy(in,out,f.length());
                        }
                        ui(()->toast("GLB exporté"));
                    }catch(Exception e){ui(()->toast("Échec de l’export. Le modèle est conservé."));}
                });
            });
    private String displayName(Uri u){
        try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst())return c.getString(0);
        }catch(Exception ignored){}
        return "Import";
    }
    private void ui(Runnable r){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())r.run();});}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    private LinearLayout group(int orientation){
        LinearLayout l=new LinearLayout(this);l.setOrientation(orientation);l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    private TextView label(String name,int size,int color,boolean bold){
        TextView t=new TextView(this);t.setText(name);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);return t;
    }
    private Button button(String name,int color,int ink,Runnable action){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setTextSize(14);b.setTextColor(ink);
        b.setBackgroundTintList(null);b.setBackground(bg(color,13));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(10),dp(6),dp(10),dp(6));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setOnClickListener(v->action.run());return b;
    }
    private void flex(LinearLayout parent,View child){
        parent.addView(child,new LinearLayout.LayoutParams(0,-2,1));
    }
    private void gap(LinearLayout p,int n){p.addView(new Space(this),dp(n),dp(n));}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);store=new GlbAlbum(this);
        if(state!=null){pending=state.getString("pending");mode=state.getInt("mode");oldest=state.getBoolean("oldest");}
        LinearLayout root=group(1);root.setGravity(Gravity.TOP);root.setBackgroundColor(0xfff3f6fa);
        root.setPadding(dp(14),dp(14),dp(14),0);
        LinearLayout bar=group(0);root.addView(bar,-1,-2);
        Button back=button("‹",0xffe2eaf1,INK,this::finish);back.setTextSize(23);back.setContentDescription("Retour");
        bar.addView(back,dp(48),-2);gap(bar,10);flex(bar,label("Album GLB",22,INK,true));
        bar.addView(button("Importer",TEAL,Color.WHITE,()->{
            try{picker.launch(new String[]{"*/*"});}catch(RuntimeException e){toast("Sélecteur indisponible");}
        }));
        gap(root,12);search=new EditText(this);search.setSingleLine();search.setTextSize(16);search.setTextColor(INK);
        search.setHint("Rechercher un modèle");search.setHintTextColor(0xff526879);search.setBackground(bg(Color.WHITE,14));
        search.setPadding(dp(15),dp(12),dp(15),dp(12));root.addView(search,-1,-2);
        if(state!=null)search.setText(state.getString("query",""));
        gap(root,10);LinearLayout row=group(0);root.addView(row,-1,-2);
        filters=button("Tous",SOFT,TEAL,()->new AlertDialog.Builder(this).setTitle("Afficher")
            .setItems(new String[]{"Tous les modèles","Favoris","Avec animations"},(d,i)->{mode=i;filter();}).show());
        sort=button("Plus récents",SOFT,TEAL,()->{oldest=!oldest;filter();});
        flex(row,filters);gap(row,8);flex(row,sort);
        summary=label("Chargement…",14,0xff496477,false);summary.setPadding(dp(3),dp(14),0,dp(8));root.addView(summary);
        ListView list=new ListView(this);list.setDivider(null);list.setDividerHeight(dp(9));list.setAdapter(rows);
        list.setOnItemClickListener((p,v,i,id)->open(shown.get(i)));
        empty=label("",16,0xff42596b,false);empty.setGravity(Gravity.CENTER);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));root.addView(empty,new LinearLayout.LayoutParams(-1,0,1));
        list.setEmptyView(empty);setContentView(root);
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){filter();}
            public void afterTextChanged(Editable s){}
        });
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putString("pending",pending);b.putString("query",search.getText().toString());
        b.putInt("mode",mode);b.putBoolean("oldest",oldest);
    }
    @Override protected void onResume(){super.onResume();refresh();}
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
    private void refresh(){
        io.execute(()->{List<GlbAlbum.Entry> latest=store.list();ui(()->{all=latest;filter();});});
    }
    private void reset(){mode=0;oldest=false;search.setText("");}
    private void filter(){
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        shown.clear();long size=0;
        for(GlbAlbum.Entry e:all){
            if(mode==1&&!e.favorite||mode==2&&e.clips<=0||!e.name.toLowerCase(Locale.ROOT).contains(q))continue;
            shown.add(e);size+=e.size;
        }
        if(oldest)Collections.reverse(shown);
        filters.setText(new String[]{"Tous ▾","Favoris ▾","Animés ▾"}[mode]);sort.setText(oldest?"Plus anciens ↑":"Plus récents ↓");
        summary.setText(shown.size()+" modèle(s)  ·  "+bytes(size));
        empty.setText(all.isEmpty()?"Tes créations apparaîtront ici.\nTu peux aussi importer des GLB.":"Aucun résultat pour cette sélection.");
        rows.notifyDataSetChanged();
    }
    private String bytes(long size){return android.text.format.Formatter.formatFileSize(this,size);}
    private void open(GlbAlbum.Entry e){
        startActivity(new Intent(this,CloudModelViewerActivity.class).putExtra("job",e.id).putExtra("autoplay",true));
    }
    private final BaseAdapter rows=new BaseAdapter(){
        public int getCount(){return shown.size();}
        public Object getItem(int i){return shown.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View unused,ViewGroup parent){
            GlbAlbum.Entry e=shown.get(i);LinearLayout card=group(0);card.setBackground(bg(Color.WHITE,17));card.setPadding(dp(10),dp(14),dp(8),dp(14));
            ImageView icon=new ImageView(GlbAlbumActivity.this);
            icon.setImageResource(e.clips>0?R.drawable.hub_runner:R.drawable.hub_cube);
            icon.setBackground(bg(e.clips>0?0xffe1e4ff:0xffd5faee,12));icon.setPadding(dp(7),dp(7),dp(7),dp(7));card.addView(icon,dp(49),dp(54));gap(card,10);
            LinearLayout body=group(1);flex(card,body);
            TextView title=label((e.favorite?"★ ":"")+e.name,16,INK,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);body.addView(title);
            body.addView(label(new SimpleDateFormat("dd/MM/yy HH:mm",Locale.FRANCE).format(new Date(e.time))+" · "+bytes(e.size),12,0xff496477,false));
            body.addView(label(e.clips<0?"En-tête illisible":e.clips==0?"Ouvrir en 3D":"▶ "+e.clips+" animation(s)",13,TEAL,true));
            Button more=button("•••",0xffeef3f6,INK,()->menu(e));more.setContentDescription("Options de "+e.name);more.setFocusable(false);
            card.addView(more,dp(48),-2);card.setOnClickListener(v->open(e));return card;
        }
    };
    private void menu(GlbAlbum.Entry e){
        new AlertDialog.Builder(this).setTitle(e.name).setItems(new String[]{"Ouvrir en 3D","Animer dans Sync Motion","Exporter le GLB","Partager","Renommer",e.favorite?"Retirer des favoris":"Ajouter aux favoris","Supprimer…"},(d,i)->{
            switch(i){
                case 0:open(e);break;
                case 1:startActivity(new Intent(this,AnimationStudioActivity.class).putExtra("job",e.id));break;
                case 2:pending=e.id;try{saver.launch(e.name+".glb");}catch(RuntimeException ex){pending=null;toast("Export indisponible");}break;
                case 3:share(e);break;
                case 4:rename(e);break;
                case 5:store.prefs.edit().putBoolean("star"+e.id,!e.favorite).apply();refresh();break;
                case 6:new AlertDialog.Builder(this).setTitle("Supprimer "+e.name+" ?")
                    .setMessage("Le GLB sera supprimé définitivement de l’application, y compris de l’atelier. Les fichiers externes resteront intacts.")
                    .setNegativeButton("Garder",null).setPositiveButton("Supprimer",(dialog,which)->io.execute(()->{
                        boolean ok=store.delete(e.id);ui(()->{toast(ok?"Modèle supprimé":"Suppression impossible");refresh();});
                    })).show();break;
            }
        }).show();
    }
    private void rename(GlbAlbum.Entry e){
        EditText field=new EditText(this);field.setSingleLine();field.setText(e.name);field.selectAll();
        new AlertDialog.Builder(this).setTitle("Nom dans l’album").setView(field).setNegativeButton("Annuler",null)
            .setPositiveButton("Enregistrer",(d,i)->{
                String n=GlbAlbum.clean(field.getText().toString());if(n.isEmpty()){toast("Nom vide");return;}
                store.prefs.edit().putString(e.id,n).apply();search.setText("");refresh();
            }).show();
    }
    private void share(GlbAlbum.Entry e){
        try{
            Uri u=FileProvider.getUriForFile(this,getPackageName()+".fileprovider",e.file,e.name+".glb");
            Intent intent=new Intent(Intent.ACTION_SEND).setType(MIME).putExtra(Intent.EXTRA_STREAM,u)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("GLB",u));startActivity(Intent.createChooser(intent,"Partager le GLB"));
        }catch(RuntimeException ex){toast("Partage indisponible");}
    }
}
