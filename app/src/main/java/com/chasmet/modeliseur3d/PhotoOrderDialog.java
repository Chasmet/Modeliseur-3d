package com.chasmet.modeliseur3d;

import android.graphics.Bitmap;
import android.net.Uri;
import android.view.Gravity;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Android document providers do not guarantee the order in which the user tapped. */
final class PhotoOrderDialog {
    interface Confirm { void accept(List<Uri> ordered); }

    static void show(AppCompatActivity activity, String[] slots, List<Uri> inputs,
                     Bitmap[] previews, Confirm confirm) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            for (Bitmap image : previews) image.recycle();
            return;
        }
        int unit=Math.round(8*activity.getResources().getDisplayMetrics().density);
        List<Uri> sources=new ArrayList<>(inputs);
        LinearLayout content=new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(unit*2,unit,unit*2,unit);
        TextView hint=new TextView(activity);
        hint.setText("Touche deux images pour les échanger. La validation remplace les quatre photos de travail. Tes GLB restent enregistrés.");
        content.addView(hint);
        ImageButton[] cells=new ImageButton[4];
        int[] picked={-1};
        for(int row=0;row<2;row++){
            LinearLayout line=new LinearLayout(activity);
            content.addView(line);
            for(int col=0;col<2;col++){
                int i=row*2+col;
                LinearLayout card=new LinearLayout(activity);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(unit/2,unit,unit/2,0);
                line.addView(card,new LinearLayout.LayoutParams(0,-2,1));
                TextView name=new TextView(activity);
                name.setText(slots[i]);
                name.setGravity(Gravity.CENTER);
                card.addView(name);
                ImageButton image=cells[i]=new ImageButton(activity);
                image.setImageBitmap(previews[i]);
                image.setContentDescription("Échanger la vue "+slots[i]);
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setBackgroundColor(0xFFE7EDF3);
                image.setPadding(unit/2,unit/2,unit/2,unit/2);
                card.addView(image,new LinearLayout.LayoutParams(-1,unit*14));
                image.setOnClickListener(v->{
                    int from=picked[0];
                    if(from<0){
                        picked[0]=i;
                        image.setBackgroundColor(0xFFFFB77E);
                        image.setSelected(true);
                        hint.setText(slots[i]+" sélectionnée. Touche son nouvel emplacement.");
                    }else{
                        Collections.swap(sources,from,i);
                        Bitmap previous=previews[from];
                        previews[from]=previews[i];previews[i]=previous;
                        cells[from].setImageBitmap(previews[from]);
                        cells[i].setImageBitmap(previews[i]);
                        cells[from].setBackgroundColor(0xFFE7EDF3);
                        cells[from].setSelected(false);
                        picked[0]=-1;
                        hint.setText("Touche deux images pour les échanger. La validation remplace les quatre photos de travail. Tes GLB restent enregistrés.");
                    }
                });
            }
        }
        ScrollView scroll=new ScrollView(activity);scroll.addView(content);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Ordre des vues")
                .setView(scroll).setNegativeButton("Annuler",null)
                .setPositiveButton("Importer les 4 vues",(d,w)->confirm.accept(sources)).create();
        dialog.setOnDismissListener(d->{
            for(ImageButton cell:cells)cell.setImageDrawable(null);
            for(Bitmap image:previews)image.recycle();
        });
        dialog.show();
    }

    private PhotoOrderDialog(){}
}
