package com.chasmet.modeliseur3d;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.graphics.drawable.DrawableCompat;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Presentation only. Never change project metadata, engine IDs, server payloads or logs. */
public final class SyncUi {
    private SyncUi() {}

    public static void icon(TextView view, int resource, boolean above) {
        Drawable image = DrawableCompat.wrap(AppCompatResources.getDrawable(view.getContext(), resource)).mutate();
        DrawableCompat.setTintList(image, view.getTextColors());
        view.setCompoundDrawablePadding(Math.round((above ? 3 : 9) * view.getResources().getDisplayMetrics().density));
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(above ? null : image, above ? image : null, null, null);
    }

    public static String progress(String message, String tool) {
        if (message == null) return "";
        return message.replace("Préparation locale de TripoSR", tool + " · Préparation locale")
                .replace("TripoSR IA 3D", tool)
                .replace("Détourage IS-Net embarqué", "Sync Découpe")
                .replace("Depth Anything V2 local", "Sync Profondeur");
    }

    static void credits(Context context) {
        String[] names = {"TripoSR · Tripo AI et Stability AI", "Face Mesh · Google et MediaPipe",
                "Depth Anything V2 Small", "IS-Net Anime, ONNX Runtime et AndroidX",
                "Three.js · Affichage et animation 3D", "Meshoptimizer · Sync Compression sans perte",
                "glTF Validator · The Khronos Group", "Stable Fast 3D · Powered by Stability AI"};
        String[][] files = {
                {"models/TripoSR-NOTICE.txt", "models/TripoSR-LICENSE.txt"},
                {"models/FaceMesh-NOTICE.txt", "models/FaceMesh-LICENSE.txt"},
                {"licenses/depth-anything-v2-small-NOTICE.txt","licenses/depth-anything-v2-small-Apache-2.0.txt"},
                {"THIRD_PARTY_NOTICES.txt","licenses/androidx-exifinterface-Apache-2.0.txt","licenses/onnx-runtime-MIT.txt"},
                {"licenses/three-MIT.txt"},
                {"licenses/meshoptimizer-MIT.txt"},
                {"licenses/gltf-validator.txt"}, {"sf3d/NOTICE.txt", "sf3d/LICENSE.md", "licenses/onnx-runtime-MIT.txt"}
        };
        new AlertDialog.Builder(context).setTitle("Sync Crédits").setIcon(R.drawable.sync_credits)
                .setItems(names, (dialog, index) -> {
                    StringBuilder notice = new StringBuilder();
                    for (String file : files[index]) {
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                                context.getAssets().open(file), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) notice.append(line).append('\n');
                            notice.append('\n');
                        } catch (IOException e) {
                            notice.append("Document indisponible · ").append(file).append('\n');
                        }
                    }
                    TextView text = new TextView(context);
                    text.setText(notice);
                    text.setTextIsSelectable(true);
                    text.setTextSize(14);
                    int gap = Math.round(20 * context.getResources().getDisplayMetrics().density);
                    text.setPadding(gap, gap, gap, gap);
                    ScrollView scroll = new ScrollView(context);
                    scroll.addView(text);
                    new AlertDialog.Builder(context).setTitle(names[index]).setView(scroll)
                            .setPositiveButton("Fermer", null).show();
                }).setNegativeButton("Fermer", null).show();
    }
}
