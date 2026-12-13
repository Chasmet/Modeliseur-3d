package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.chasmet.modeliseur3d.model.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.CancellationException;
import java.util.Locale;

/** Full-window crop editor. Only explicit confirmation changes the project. */
final class TripoDetailEditor extends LinearLayout {
    interface Apply {void accept(TripoDetailRegion region,boolean face);}
    private static final int PAPER=0xff162432,INK=0xfff4f9ff,MUTED=0xffbdccde,ACCENT=0xff63ebce,KEY=0xff283c50;
    private final LinearLayout toolbar,top;
    private final TextView hint,readout;
    private final ScrollView controls;
    final TripoDetailSelector selector;
    private final Bitmap image;
    private final Button verify;
    private final ExecutorService worker;
    private static final String HELP="Pince pour zoomer. Glisse les bords du cadre.\nGarde le front, les joues et le menton.";
    private Future<?> pending;
    private String checked;
    private boolean closed;

    static Dialog show(Activity owner,Bitmap image,TripoDetailRegion region,ExecutorService worker,Apply apply){
        Dialog dialog=new Dialog(owner,android.R.style.Theme_Material_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        TripoDetailEditor editor=new TripoDetailEditor(owner,image,region,worker,apply,dialog::dismiss);
        dialog.setContentView(editor);
        dialog.getWindow().setStatusBarColor(PAPER);
        dialog.getWindow().setNavigationBarColor(PAPER);
        dialog.setOnDismissListener(d->editor.release());
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        return dialog;
    }
    TripoDetailEditor(Context ctx,Bitmap image,TripoDetailRegion region,ExecutorService worker,Apply apply,Runnable close){
        super(ctx);this.image=image;this.worker=worker;setBackgroundColor(PAPER);
        setOrientation(VERTICAL);
        LinearLayout work=new LinearLayout(ctx);work.setOrientation(VERTICAL);
        top=new LinearLayout(ctx);top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(d(12),d(4),d(6),d(4));
        TextView title=label("Sync Zoom",16,INK);SyncUi.icon(title,R.drawable.sync_zoom,false);title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER_VERTICAL);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title,new LayoutParams(0,-2,1));
        verify=key("Repères","Vérifier le visage dans le cadre",KEY,ACCENT,this::verifyFace);
        LayoutParams verifyParams=new LayoutParams(d(86),d(48));verifyParams.rightMargin=d(7);
        top.addView(verify,verifyParams);
        top.addView(key("Annuler","Annuler le cadrage",PAPER,MUTED,close),new LayoutParams(-2,d(48)));
        work.addView(top,new LayoutParams(-1,-2));
        selector=new TripoDetailSelector(ctx,image,region);
        work.addView(selector,new LayoutParams(-1,0,1));
        addView(work,new LayoutParams(-1,0,1));
        toolbar=new LinearLayout(ctx);toolbar.setOrientation(VERTICAL);
        toolbar.setPadding(d(10),d(6),d(10),d(10));
        controls=new ScrollView(ctx);controls.addView(toolbar);
        addView(controls,new LayoutParams(-1,-2));
        LinearLayout zoom=row();
        zoom.addView(key("−","Dézoomer",KEY,INK,()->selector.zoomBy(.8f)),new LayoutParams(d(49),d(48)));
        readout=label("",15,ACCENT);readout.setTypeface(Typeface.DEFAULT_BOLD);
        zoom.addView(readout,new LayoutParams(0,-2,1));
        zoom.addView(key("+","Zoomer",KEY,INK,()->selector.zoomBy(1.25f)),new LayoutParams(d(49),d(48)));
        LinearLayout modes=row();
        button(modes,"Photo","Voir la photo entière",KEY,INK,selector::overview,1);
        button(modes,"Centrer","Agrandir et centrer la sélection",KEY,ACCENT,selector::focusCrop,1.15f);
        button(modes,"Rétablir","Revenir au cadre initial",KEY,INK,selector::reset,1.1f);
        hint=label(HELP,13,MUTED);hint.setMinLines(2);
        hint.setPadding(0,d(8),0,d(8));toolbar.addView(hint,new LayoutParams(-1,-2));
        LinearLayout actions=row();
        button(actions,"Autre détail","Valider un autre détail",KEY,INK,()->confirm(apply,close,false),1);
        button(actions,"Valider le visage","Valider le visage",ACCENT,0xff052c30,()->confirm(apply,close,true),1.42f);
        selector.observe(()->{
            if(checked!=null&&!checked.equals(selector.region().cacheKey()))clearCheck();
            String value=String.format(Locale.FRANCE,"×%.1f   ·   %d × %d px",selector.zoom(),selector.pixelsX(),selector.pixelsY());
            if(!value.contentEquals(readout.getText()))readout.setText(value);
        });
    }
    private void release(){
        closed=true;
        // A running native detector may still be reading the original image.
        // Leave that bitmap to the GC rather than recycle it concurrently.
        if(pending!=null&&!pending.isDone())pending.cancel(true);
        else if(!image.isRecycled())image.recycle();
    }
    private void clearCheck(){
        checked=null;selector.guides(null);verify.setText("Repères");
        verify.setContentDescription("Vérifier le visage dans le cadre");
        hint.setTextColor(MUTED);hint.setText(HELP);
    }
    private void verifyFace(){
        if(closed)return;
        if(selector.hasGuides()){clearCheck();return;}
        if(pending!=null&&!pending.isDone())return;
        TripoDetailRegion box=selector.region();
        checked=box.cacheKey();
        hint.setTextColor(MUTED);hint.setText("Vérification du visage sur ce téléphone…");
        verify.setText("…");verify.setEnabled(false);
        Context app=getContext().getApplicationContext();
        pending=worker.submit(()->{
            TripoFaceRelief result=null;
            boolean error=false;
            try(LocalComputeSlot ignored=LocalComputeSlot.acquire()){
                result=TripoFaceLandmarks.estimate(app,image,box);
            }catch(CancellationException stop){return;}
            catch(Exception|LinkageError|OutOfMemoryError unavailable){error=true;}
            TripoFaceRelief face=result;
            boolean failed=error;
            post(()->{
                if(closed)return;
                verify.setEnabled(true);verify.setText("Repères");
                if(!box.cacheKey().equals(checked))return;
                if(face!=null){
                    selector.guides(face.previewPoints());verify.setText("Masquer");
                    verify.setContentDescription("Masquer les repères du visage");
                    hint.setTextColor(ACCENT);
                    hint.setText("468 repères détectés. Vérifie les points jaunes sur les yeux, le nez et la bouche.");
                }else{
                    hint.setTextColor(0xffffd68c);
                    hint.setText(failed?"Détection indisponible. Le cadrage manuel reste possible.":
                            "Visage non confirmé. Cadre le front, les deux joues et le menton, puis réessaie.");
                }
                hint.announceForAccessibility(hint.getText());
                if(hint.getVisibility()!=VISIBLE)
                    Toast.makeText(getContext(),hint.getText(),Toast.LENGTH_LONG).show();
            });
        });
    }
    private void confirm(Apply apply,Runnable close,boolean face){
        try{
            apply.accept(selector.region(),face);close.run();
        }catch(IllegalArgumentException ex){
            Toast.makeText(getContext(),ex.getMessage(),Toast.LENGTH_LONG).show();
        }
    }
    private int d(int dp){return Math.round(dp*getResources().getDisplayMetrics().density);}
    private TextView label(String name,int size,int color){
        TextView t=new TextView(getContext());
        t.setGravity(Gravity.CENTER);t.setTextColor(color);t.setTextSize(size);t.setText(name);
        return t;
    }
    private Button key(String name,String description,int bg,int color,Runnable click){
        Button b=new Button(getContext());b.setAllCaps(false);b.setText(name);
        b.setContentDescription(description);b.setGravity(Gravity.CENTER);b.setTextColor(color);
        b.setTextSize(name.length()==1?25:14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        b.setPadding(d(3),0,d(3),0);b.setMinWidth(0);b.setMinimumWidth(d(48));b.setStateListAnimator(null);
        GradientDrawable box=new GradientDrawable();box.setColor(bg);box.setCornerRadius(d(13));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x447cb8cb),box,null));
        b.setOnClickListener(v->click.run());return b;
    }
    private LinearLayout row(){
        LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams p=new LayoutParams(-1,-2);p.topMargin=d(5);toolbar.addView(row,p);
        return row;
    }
    private void button(LinearLayout row,String name,String description,int bg,int color,Runnable run,float weight){
        LayoutParams params=new LayoutParams(0,-2,weight);
        if(row.getChildCount()>0)params.leftMargin=d(6);
        Button b=key(name,description,bg,color,run);b.setMinimumHeight(d(48));row.addView(b,params);
    }
    @Override protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        boolean wide=w>h&&w>=d(510);
        boolean compact=!wide&&h<d(535);
        int target=wide?HORIZONTAL:VERTICAL;
        if(getOrientation()!=target)setOrientation(target);
        LayoutParams work=(LayoutParams)getChildAt(0).getLayoutParams();
        work.width=wide?0:-1;work.height=wide?-1:0;
        LayoutParams panel=(LayoutParams)controls.getLayoutParams();
        panel.width=wide?Math.min(d(335),Math.round(w*.46f)):-1;
        panel.height=wide?-1:compact?Math.min(d(168),h/2):-2;
        hint.setVisibility(compact?GONE:VISIBLE);
        super.onMeasure(ws,hs);
    }
}
