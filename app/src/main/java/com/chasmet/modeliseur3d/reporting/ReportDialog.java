package com.chasmet.modeliseur3d.reporting;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.text.InputFilter;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.chasmet.modeliseur3d.BuildConfig;
import com.chasmet.modeliseur3d.R;
import java.util.Arrays;
import java.util.UUID;

/** Native report entry. Dormant until a verified HTTPS deployment and permission exist. */
public final class ReportDialog {
    private ReportDialog() {}

    public static boolean available(Context context) {
        return ReportClient.validEndpoint(BuildConfig.SYNC3D_REPORT_ENDPOINT)
                && context.checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED;
    }

    public static void add(AppCompatActivity activity, LinearLayout parent, String surface) {
        if (!available(activity)) return;
        parent.addView(button(activity, surface), new LinearLayout.LayoutParams(-1, -2));
    }

    /** Put the entry below the nearest existing horizontal row, not inside it. */
    public static void addAfter(AppCompatActivity activity, View anchor, String surface) {
        if (!available(activity)) return;
        View current = anchor;
        while (current.getParent() instanceof LinearLayout) {
            LinearLayout parent = (LinearLayout) current.getParent();
            if (parent.getOrientation() == LinearLayout.VERTICAL) {
                parent.addView(button(activity, surface), parent.indexOfChild(current) + 1,
                        new LinearLayout.LayoutParams(-1, -2));
                return;
            }
            current = parent;
        }
    }

    private static Button button(AppCompatActivity activity, String surface) {
        Button button = new Button(activity);
        button.setText(R.string.report_title); button.setAllCaps(false);
        button.setOnClickListener(v -> show(activity, surface));
        return button;
    }

    private static Spinner spinner(AppCompatActivity activity, int labels) {
        Spinner dropdown = new Spinner(activity);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(activity, labels,
                android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        dropdown.setAdapter(adapter);
        return dropdown;
    }

    private static TextView label(AppCompatActivity activity, LinearLayout panel, int text) {
        TextView view = new TextView(activity);
        view.setText(text); panel.addView(view); return view;
    }

    private static void show(AppCompatActivity activity, String surface) {
        if (!available(activity) || activity.isFinishing() || activity.isDestroyed()) return;
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (20 * activity.getResources().getDisplayMetrics().density);
        panel.setPadding(p, p, p, 0);
        label(activity, panel, R.string.report_notice);
        label(activity, panel, R.string.report_category);
        Spinner categories = spinner(activity, R.array.report_categories);
        panel.addView(categories);
        label(activity, panel, R.string.report_surface);
        Spinner surfaces = spinner(activity, R.array.report_surfaces);
        panel.addView(surfaces);
        int selected = Arrays.asList(ReportClient.SURFACES).indexOf(surface);
        surfaces.setSelection(selected < 0 ? 5 : selected);
        EditText comment = new EditText(activity);
        comment.setHint(R.string.report_comment);
        comment.setFilters(new InputFilter[] { new InputFilter.LengthFilter(500) });
        comment.setMinLines(2); comment.setMaxLines(5);
        panel.addView(comment);
        TextView status = new TextView(activity); panel.addView(status);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(panel);
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(R.string.report_title)
                .setView(scroll).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.report_send, null).create();
        dialog.show();
        final String[] retry = { null, null };
        Button send = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        send.setOnClickListener(v -> {
            String category = ReportClient.CATEGORIES[categories.getSelectedItemPosition()];
            String chosenSurface = ReportClient.SURFACES[surfaces.getSelectedItemPosition()];
            String entered = comment.getText().toString();
            String key = category + "|" + chosenSurface + "|" + entered;
            if (!key.equals(retry[0])) { retry[0] = key; retry[1] = UUID.randomUUID().toString(); }
            String id = retry[1];
            byte[] body;
            try { body = ReportClient.payload(id, category, chosenSurface, entered, BuildConfig.VERSION_NAME); }
            catch (Exception e) { status.setText(R.string.report_invalid); return; }
            send.setEnabled(false); comment.setEnabled(false); surfaces.setEnabled(false); categories.setEnabled(false);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            dialog.setCancelable(false);
            status.setText(R.string.report_sending);
            new Thread(() -> {
                boolean result = false;
                try { result = ReportClient.submit(BuildConfig.SYNC3D_REPORT_ENDPOINT, id, body); }
                catch (Exception ignored) { /* Do not log report text, URI or response. */ }
                boolean confirmed = result;
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                    dialog.setCancelable(true);
                    Button close = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
                    close.setEnabled(true);
                    if (confirmed) {
                        status.setText(activity.getString(R.string.report_received, id));
                        close.setText(android.R.string.ok);
                    } else {
                        status.setText(R.string.report_failed);
                        send.setEnabled(true); comment.setEnabled(true); surfaces.setEnabled(true); categories.setEnabled(true);
                    }
                });
            }, "sync3d-report").start();
        });
    }
}
