package com.chasmet.modeliseur3d;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;

public final class SyncLanguage {
    private SyncLanguage() {}
    public static void choose(AppCompatActivity activity) {
        final String[] tags = {"", "fr", "en", "es", "ar", "pt"};
        final String[] labels = {activity.getString(R.string.language_system), "Français", "English", "Español", "العربية", "Português"};
        String current = AppCompatDelegate.getApplicationLocales().toLanguageTags();
        int checked = 0;
        for (int i = 1; i < tags.length; i++) {
            if (current.equals(tags[i]) || current.startsWith(tags[i] + "-")) checked = i;
        }
        new AlertDialog.Builder(activity).setTitle(R.string.language_title)
            .setSingleChoiceItems(labels, checked, (dialog, index) -> {
                dialog.dismiss();
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tags[index]));
            }).setNegativeButton(android.R.string.cancel, null).show();
    }
}
