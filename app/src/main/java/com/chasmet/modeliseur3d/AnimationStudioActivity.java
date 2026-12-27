package com.chasmet.modeliseur3d;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.os.BundleCompat;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local animation studio. The page never receives a filesystem path or document URI. */
public final class AnimationStudioActivity extends AppCompatActivity {
    private static final String ORIGIN = "https://modeliseur.local";
    private static final String PAGE = ORIGIN + "/studio/index.html";
    private static final String MIME = "model/gltf-binary";
    private static final String SCENE_MIME = "application/octet-stream";
    private static final int MAX_SELECTION = 32;
    private static final int LIMIT = StudioDocument.GLB_LIMIT;
    private enum Kind { STUDIO, LIVING, PROJECT, GODOT, GAME }
    private static final int CHUNK = 128 * 1024;
    private static final String BAD_INPUT = "Ce fichier ne contient pas un GLB 2.0 complet. Choisis un fichier .glb.";
    private static final String CANCELLED = "Import annulé. Le personnage actuel est conservé.";
    private static final String BAD_OUTPUT = "Échec de l’export. Vérifie le dossier et l’espace disponible.";

    private WebView view;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Bridge bridge = new Bridge();
    private volatile boolean closed, exporting, choosing;
    private boolean ready, choosingProject, choosingTerrain;
    private Kind pendingKind = Kind.STUDIO;
    private final ConcurrentHashMap<String, Source> living = new ConcurrentHashMap<>();
    private final Set<Uri> originals = new LinkedHashSet<>();
    private volatile Source source;
    private File pending;
    private final ArrayList<String> deferred = new ArrayList<>();

    private static final class Source {
        final File file;
        final String name;
        final Uri original;
        final String url;
        Source(File file, String name, Uri original) {
            String suffix = file.getName().endsWith(StudioDocument.SCENE_SUFFIX) ? StudioDocument.SCENE_SUFFIX : ".glb";
            this.url = ORIGIN + "/model/" + UUID.randomUUID() + suffix;
            this.file = file;
            this.name = name;
            this.original = original;
        }
    }

    private final ActivityResultLauncher<Intent> picker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (closed) return;
                Intent data = result.getData();
                if (result.getResultCode() != RESULT_OK || data == null) {
                    importStopped(CANCELLED);
                    return;
                }
                Uri uri = data.getData();
                // Some Android file managers return a single item via ClipData.
                ClipData items = data.getClipData();
                if (uri == null && items != null && items.getItemCount() == 1)
                    uri = items.getItemAt(0).getUri();
                if (!document(uri)) {
                    importStopped("Choisis un seul fichier local depuis l’application Fichiers du téléphone.");
                    return;
                }
                load(null, uri);
            });

    private final ActivityResultLauncher<Intent> livingPicker = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (closed) return;
                Intent data = result.getData();
                if (result.getResultCode() != RESULT_OK || data == null) {
                    livingStopped("Import annulé. La scène est conservée.");
                    return;
                }
                Set<Uri> files = new LinkedHashSet<>();
                ClipData items = data.getClipData();
                if (items != null && items.getItemCount() > MAX_SELECTION) {
                    livingStopped("Sélectionne au plus " + MAX_SELECTION + " GLB par import.");
                    return;
                }
                if (data.getData() != null) files.add(data.getData());
                if (items != null) for (int i = 0; i < items.getItemCount(); i++)
                    files.add(items.getItemAt(i).getUri());
                if (files.isEmpty() || files.size() > MAX_SELECTION || ((choosingProject || choosingTerrain) && files.size() != 1)) {
                    livingStopped(choosingProject ? "Choisis une seule scène .syncscene." : "Sélection GLB invalide.");
                    return;
                }
                for (Uri uri : files) if (!document(uri)) {
                    livingStopped("Choisis un document local depuis l’application Fichiers.");
                    return;
                }
                originals.addAll(files);
                loadLiving(files, choosingProject, choosingTerrain);
            });

    private final ActivityResultLauncher<String> saver = makeSaver(MIME);
    private final ActivityResultLauncher<String> sceneSaver = makeSaver(SCENE_MIME);
    private final ActivityResultLauncher<String> zipSaver = makeSaver("application/zip");
    private ActivityResultLauncher<String> makeSaver(String mime) {
        return registerForActivityResult(
            new ActivityResultContracts.CreateDocument(mime) {
                @Override public Intent createIntent(Context context, String name) {
                    return super.createIntent(context, name).putExtra(Intent.EXTRA_LOCAL_ONLY, true);
                }
            }, this::saveCopy);
    }

    private static boolean document(Uri uri) {
        return uri != null && "content".equals(uri.getScheme()) && uri.getAuthority() != null
                && !uri.getAuthority().isEmpty();
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        String job = getIntent().getStringExtra("job");
        if (job != null && !job.matches("[a-f0-9]{32}")) { finish(); return; }
        if (state != null) {
            pending = restore(state.getString("pending"));
            exporting = pending != null;
            choosingProject = state.getBoolean("choosingProject");
            choosingTerrain = state.getBoolean("choosingTerrain");
            if (state.getBoolean("pendingGodot")) pendingKind = Kind.GODOT;
            else if (state.getBoolean("pendingGame")) pendingKind = Kind.GAME;
            else if (state.getBoolean("pendingProject")) pendingKind = Kind.PROJECT;
            else if (state.getBoolean("pendingLiving")) pendingKind = Kind.LIVING;
            ArrayList<Uri> selected = BundleCompat.getParcelableArrayList(state, "livingOriginals", Uri.class);
            if (selected != null) originals.addAll(selected);
            File input = restore(state.getString("source"));
            String original = state.getString("original");
            if (input != null) source = new Source(input, state.getString("name", "Personnage.glb"),
                    original == null ? null : Uri.parse(original));
        }
        view = new WebView(this);
        android.widget.LinearLayout screen = new android.widget.LinearLayout(this);
        screen.setOrientation(android.widget.LinearLayout.VERTICAL);
        screen.setBackgroundColor(0xff10283d);
        android.widget.LinearLayout tools = new android.widget.LinearLayout(this);
        int dp = Math.round(getResources().getDisplayMetrics().density * 6);
        tools.setPadding(dp,dp/2,dp,dp/2);
        for (String engine : new String[]{"Sync Scène","Sync Action"}) {
            android.widget.Button button = new android.widget.Button(this);
            button.setText(engine);
            button.setAllCaps(false);
            button.setTextColor(0xff10283d);
            button.setBackgroundResource(engine.equals("Sync Scène")?R.drawable.bg_manga_card:R.drawable.bg_manga_button);
            button.setOnClickListener(v -> startActivity(new Intent(this,
                    com.chasmet.modeliseur3d.manga.MangaActivity.class).putExtra("engine",engine)));
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(0,-2,1);
            lp.setMargins(dp,dp/2,dp,dp/2);
            tools.addView(button,lp);
        }
        screen.addView(tools,-1,-2);
        screen.addView(view,new android.widget.LinearLayout.LayoutParams(-1,0,1));
        setContentView(screen);
        WebSettings settings = view.getSettings();
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        // The isolated local studio stores control positions and sprint preference.
        settings.setDomStorageEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_NO_CACHE);
        settings.setJavaScriptEnabled(true);
        view.addJavascriptInterface(bridge, "StudioAndroid");
        view.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView w, String url) { return true; }
            @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) { return true; }
            @Override public WebResourceResponse shouldInterceptRequest(WebView w, WebResourceRequest r) {
                if (!"GET".equals(r.getMethod())) return forbidden();
                return resource(r.getUrl().toString());
            }
            @Override public void onPageFinished(WebView w, String url) {
                if (closed || ready || !PAGE.equals(url)) return;
                ready = true;
                if (source != null) notifySource();
                else if (job != null && !choosing)
                    load(new File(getFilesDir(), "cloud_models/" + job + ".glb"), null);
                for (String code : deferred) js(code);
                deferred.clear();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (!ready || view == null) { finish(); return; }
                view.evaluateJavascript("typeof window.studioBack==='function' && window.studioBack()",
                        handled -> { if (!closed && !"true".equals(handled)) finish(); });
            }
        });
        view.loadUrl(PAGE);
        // Only reap this feature's abandoned files, e.g. after process death.
        io.execute(() -> {
            File[] files = getCacheDir().listFiles((dir, name) -> temporaryName(name));
            if (files == null) return;
            long old = System.currentTimeMillis() - 24L * 3600 * 1000;
            for (File f : files) if (f.lastModified() < old) discard(f);
        });
    }

    private WebResourceResponse resource(String url) {
        if (closed) return forbidden();
        try {
            String type;
            if (PAGE.equals(url)) type = "text/html";
            else if ((ORIGIN + "/studio/studio.js").equals(url)) type = "application/javascript";
            else if ((ORIGIN + "/studio/studio.css").equals(url)) type = "text/css";
            else {
                Source active = source;
                if (active == null || !active.url.equals(url)) {
                    // One opaque, single-use capability per selected file. Opening
                    // the next GLB never invalidates a fetch already in progress.
                    Source selected = living.remove(url);
                    if (selected == null) return forbidden();
                    try {
                        InputStream data = new FileInputStream(selected.file);
                        String mime = url.endsWith(StudioDocument.SCENE_SUFFIX) ? SCENE_MIME : MIME;
                        return new WebResourceResponse(mime, null, 200, "OK",
                                Collections.singletonMap("Cache-Control", "no-store"), data);
                    } finally {
                        // Android keeps the open descriptor readable after unlink.
                        discard(selected.file);
                    }
                }
                return new WebResourceResponse(MIME, null, 200, "OK",
                        Collections.singletonMap("Cache-Control", "no-store"), new FileInputStream(active.file));
            }
            return new WebResourceResponse(type, "UTF-8", getAssets().open(url.substring(ORIGIN.length() + 1)));
        } catch (IOException | SecurityException e) { return forbidden(); }
    }

    private static WebResourceResponse forbidden() {
        return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", null,
                new ByteArrayInputStream(new byte[0]));
    }

    private void js(String code) {
        if (closed || view == null || isFinishing()) return;
        if (ready) view.evaluateJavascript(code, null);
        else deferred.add(code);
    }

    private void message(String text) {
        js("window.studioMessage(" + JSONObject.quote(text) + ")");
    }

    private void notifySource() {
        Source active = source;
        js("window.studioLoad(" + JSONObject.quote(active.url) + "," + JSONObject.quote(active.name) + ")");
    }

    private void importStopped(String reason) {
        choosing = false;
        message(reason);
    }

    private void chooseCreation() {
        if (closed || choosing || exporting || isFinishing()) return;
        choosing = true;
        io.execute(() -> {
            File[] models = new File(getFilesDir(), "cloud_models").listFiles(
                    (dir, name) -> name.matches("[a-f0-9]{32}\\.glb") && new File(dir, name).isFile());
            if (models == null) models = new File[0];
            final File[] list = models;
            Arrays.sort(list, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
            String[] labels = new String[list.length];
            SimpleDateFormat date = new SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE);
            for (int i = 0; i < list.length; i++) {
                if (closed) return;
                labels[i] = project(list[i]) + "  ·  " + date.format(new Date(list[i].lastModified()))
                        + String.format(Locale.FRANCE, "  ·  %.1f Mio", list[i].length() / 1048576.0);
            }
            runOnUiThread(() -> {
                if (closed || isFinishing()) return;
                if (list.length == 0) {
                    importStopped("Aucune création enregistrée. Choisis un fichier du téléphone ou crée un modèle.");
                    return;
                }
                new AlertDialog.Builder(this).setIcon(R.drawable.sync_galerie).setTitle("Sync Galerie")
                        .setItems(labels, (dialog, index) -> load(list[index], null))
                        .setNegativeButton("Annuler", (dialog, which) -> importStopped(CANCELLED))
                        .setOnCancelListener(dialog -> importStopped(CANCELLED)).show();
            });
        });
    }

    private void pick(boolean alternative) {
        if (closed || choosing || exporting || isFinishing()) return;
        choosing = true;
        try {
            // Deliberately omit EXTRA_MIME_TYPES. Some providers grey out all
            // unknown extensions when this array is present, even with a wildcard.
            picker.launch(new Intent(alternative ? Intent.ACTION_GET_CONTENT : Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("*/*")
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException unavailable) {
            choosing = false;
            if (!alternative) pick(true);
            else message("Aucun sélecteur de fichiers disponible. Active l’application Fichiers sur le téléphone.");
        }
    }

    private void pickLiving(boolean scene, boolean terrain, boolean fallback) {
        if (closed || choosing || exporting || isFinishing()) return;
        choosing = true;
        choosingProject = scene;
        choosingTerrain = terrain;
        try {
            // Local copies are embedded when saving a project, so no URI
            // permission is needed after the working session.
            livingPicker.launch(new Intent(fallback ? Intent.ACTION_GET_CONTENT : Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, !scene && !terrain)
                    .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException unavailable) {
            choosing = false;
            if (!fallback) pickLiving(scene, terrain, true);
            else livingStopped("Active l’application Fichiers pour ouvrir tes modèles.");
        }
    }

    private void livingStopped(String error) {
        choosing = false;
        js("(window.livingMessage || window.studioMessage)(" + JSONObject.quote(error) + ")");
    }

    private void loadLiving(Set<Uri> files, boolean scene, boolean terrain) {
        choosing = true;
        io.execute(() -> {
            String issue = null;
            int left = StudioDocument.PROJECT_LIMIT;
            int added = 0;
            for (Source entry : living.values()) left -= (int) entry.file.length();
            for (Uri uri : files) {
                if (closed) return;
                File temp = null;
                try {
                    String suffix = scene ? StudioDocument.SCENE_SUFFIX : ".glb";
                    temp = File.createTempFile("studio-", suffix, getCacheDir());
                    try (InputStream input = getContentResolver().openInputStream(uri);
                         FileOutputStream out = new FileOutputStream(temp)) {
                        copy(input, out, scene ? left : Math.min(left, LIMIT));
                    }
                    if (scene) StudioDocument.verifyProject(temp);
                    else StudioDocument.verifyGlb(temp, false, false);
                    String name = documentName(uri);
                    Source incoming = new Source(temp, scene && "Personnage.glb".equals(name)
                            ? "Décor vivant.syncscene" : name, uri);
                    left -= (int) temp.length();
                    added++;
                    runOnUiThread(() -> {
                        if (closed || isFinishing()) { discard(incoming.file); return; }
                        living.put(incoming.url, incoming);
                        String callback = scene ? "livingProject" : terrain ? "livingTerrain" : "livingLoad";
                        js("window." + callback + "(" + JSONObject.quote(incoming.url)
                                + "," + JSONObject.quote(incoming.name) + ")");
                    });
                } catch (IOException | RuntimeException e) {
                    discard(temp);
                    issue = e instanceof InvalidInput ? e.getMessage()
                            : scene ? "Projet .syncscene invalide ou inaccessible."
                            : "Vérifie le format GLB et l’accès au fichier.";
                }
            }
            final String result = issue == null ? null : files.size() == 1 ? issue :
                    added + " fichier(s) sur " + files.size() + " transmis. " + issue;
            runOnUiThread(() -> {
                if (result != null) livingStopped(result);
                else choosing = false;
            });
        });
    }

    private static String safeName(String name) {
        if (name == null) return "";
        return name.substring(0, Math.min(96, name.length()))
                .replaceAll("[^\\p{L}\\p{N} _.-]", "_").trim();
    }

    private static String project(File model) {
        File meta = new File(model.getPath() + ".json");
        if (meta.isFile() && meta.length() <= 65536) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(meta))) {
                byte[] data = new byte[(int) meta.length()];
                in.readFully(data);
                String name = safeName(new JSONObject(new String(data, StandardCharsets.UTF_8))
                        .optString("projectName"));
                if (!name.isEmpty()) return name;
            } catch (IOException | JSONException | SecurityException ignored) { }
        }
        return "Création " + model.getName().substring(0, 8);
    }

    private String documentName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            int column = c == null ? -1 : c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
            if (column >= 0 && c.moveToFirst() && !c.isNull(column)) {
                String name = c.getString(column).replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}/\\\\]", "_").trim();
                if (name.length() > 96) name = name.substring(0, 96);
                if (!name.isEmpty()) return name;
            }
        } catch (RuntimeException ignored) { }
        return "Personnage.glb";
    }

    private void load(File model, Uri uri) {
        choosing = true;
        io.execute(() -> {
            File temp = null;
            try {
                temp = File.createTempFile("studio-", ".glb", getCacheDir());
                try (InputStream input = model == null ? getContentResolver().openInputStream(uri)
                        : new FileInputStream(model);
                     FileOutputStream out = new FileOutputStream(temp)) {
                    copy(input, out, LIMIT);
                }
                try { StudioDocument.verifyGlb(temp, false, false); }
                catch (IOException invalid) { throw new InvalidInput(BAD_INPUT); }
                Source incoming = new Source(temp, model == null ? documentName(uri) : project(model) + ".glb", uri);
                runOnUiThread(() -> {
                    choosing = false;
                    if (closed || isFinishing()) { discard(incoming.file); return; }
                    Source previous = source;
                    source = incoming;
                    if (previous != null) discard(previous.file);
                    notifySource();
                });
            } catch (IOException | RuntimeException e) {
                discard(temp);
                String reason = e instanceof InvalidInput ? e.getMessage()
                        : e instanceof SecurityException ? "Accès refusé. Sélectionne à nouveau le fichier depuis le téléphone."
                        : "Lecture impossible. Vérifie que le fichier est stocké sur le téléphone et que l’espace libre suffit.";
                runOnUiThread(() -> importStopped(reason));
            }
        });
    }

    private static final class InvalidInput extends IOException {
        private static final long serialVersionUID = 1L;
        InvalidInput(String reason) { super(reason); }
    }

    private static void copy(InputStream input, OutputStream output, int limit) throws IOException {
        if (input == null || output == null) throw new IOException();
        int total = 0;
        byte[] buffer = new byte[65536];
        for (int n; (n = input.read(buffer)) != -1; ) {
            if (n <= 0 || Thread.currentThread().isInterrupted()) throw new IOException();
            if ((total += n) > limit) throw new InvalidInput(limit == LIMIT
                    ? "Ce GLB dépasse 96 Mio." : "La sélection dépasse les 256 Mio disponibles pour la scène.");
            output.write(buffer, 0, n);
        }
        output.flush();
    }

    public final class Bridge {
        private File staging;
        private FileOutputStream out;
        private int remaining;
        private String fileName;
        private Kind kind = Kind.STUDIO;

        @JavascriptInterface public void openLiving() { runOnUiThread(() -> pickLiving(false, false, false)); }
        @JavascriptInterface public void openTerrain() { runOnUiThread(() -> pickLiving(false, true, false)); }
        @JavascriptInterface public void openProject() { runOnUiThread(() -> pickLiving(true, false, false)); }

        @JavascriptInterface public void open() { runOnUiThread(() -> pick(false)); }
        @JavascriptInterface public void browse() { runOnUiThread(() -> pick(true)); }
        @JavascriptInterface public void creations() { runOnUiThread(AnimationStudioActivity.this::chooseCreation); }
        @JavascriptInterface public void back() { runOnUiThread(AnimationStudioActivity.this::finish); }

        @JavascriptInterface public synchronized boolean begin(String name, int bytes) {
            return start(name, bytes, Kind.STUDIO);
        }

        @JavascriptInterface public synchronized boolean beginLiving(String name, int bytes) {
            return start(name, bytes, Kind.LIVING);
        }

        @JavascriptInterface public synchronized boolean beginProject(String name, int bytes) {
            return start(name, bytes, Kind.PROJECT);
        }

        @JavascriptInterface public synchronized boolean beginGame(String name, int bytes, boolean zip) {
            return start(name, bytes, zip ? Kind.GODOT : Kind.GAME);
        }

        private boolean start(String name, int bytes, Kind format) {
            boolean scene = format == Kind.PROJECT;
            if (closed || choosing || staging != null || exporting || bytes < (scene ? 13 : 28)
                    || bytes > ((scene || format == Kind.GODOT) ? StudioDocument.PROJECT_LIMIT : LIMIT)) return false;
            kind = format;
            String suffix = scene ? StudioDocument.SCENE_SUFFIX : format == Kind.GODOT ? ".zip" : ".glb";
            fileName = safeName(name).replaceFirst("(?i)\\.(glb|syncscene|zip)$", "");
            if (fileName.isEmpty()) fileName = scene ? "Decor-vivant" : "Personnage-anime";
            fileName += suffix;
            try {
                staging = File.createTempFile("studio-", suffix, getCacheDir());
                out = new FileOutputStream(staging);
                remaining = bytes;
                return true;
            } catch (IOException | RuntimeException e) { cancel(); return false; }
        }

        @JavascriptInterface public synchronized boolean chunk(String encoded) {
            if (closed || out == null || encoded == null || encoded.isEmpty()
                    || encoded.length() > ((CHUNK + 2) / 3) * 4) {
                cancel();
                return false;
            }
            try {
                byte[] next = Base64.decode(encoded, Base64.NO_WRAP);
                if (next.length == 0 || next.length > CHUNK || next.length > remaining) {
                    cancel();
                    return false;
                }
                out.write(next);
                remaining -= next.length;
                return true;
            } catch (IOException | RuntimeException e) { cancel(); return false; }
        }

        @JavascriptInterface public synchronized void finish() {
            if (exporting || closed) return;
            final Kind format = kind;
            try {
                if (out == null || remaining != 0) throw new IOException();
                out.close();
                out = null;
                if (format == Kind.PROJECT) StudioDocument.verifyProject(staging);
                else if (format == Kind.GODOT) StudioDocument.verifyGodot(staging);
                else if (format == Kind.GAME) StudioDocument.verifyGame(staging);
                else StudioDocument.verifyGlb(staging, true, format == Kind.STUDIO);
                final File file = staging;
                final String name = fileName;
                staging = null;
                runOnUiThread(() -> offer(file, name, format));
            } catch (IOException | RuntimeException e) {
                cancel();
                runOnUiThread(() -> saved(false, format == Kind.GAME || format == Kind.GODOT
                        ? "Export de scène incomplet." : format == Kind.PROJECT ? "Projet incomplet. Export annulé." : "GLB animé incomplet. Export annulé.", format));
            }
        }

        @JavascriptInterface public synchronized void cancel() {
            if (out != null) try { out.close(); } catch (IOException ignored) { }
            out = null;
            discard(staging);
            staging = null;
            remaining = 0;
        }
    }

    private void offer(File file, String name, Kind format) {
        if (closed || isFinishing() || exporting) { discard(file); return; }
        pending = file;
        pendingKind = format;
        exporting = true;
        try { (format == Kind.GODOT ? zipSaver : format == Kind.PROJECT ? sceneSaver : saver).launch(name); }
        catch (RuntimeException e) { saveCopy(null); }
    }

    private void saveCopy(Uri target) {
        final File file = pending;
        final Kind format = pendingKind;
        final boolean scene = format == Kind.PROJECT;
        pending = null;
        if (file == null || !document(target) || originals.contains(target) || (source != null && target.equals(source.original))) {
            discard(file);
            saved(false, target == null ? "Export annulé." : "Choisis un nouveau fichier pour la copie.", format);
            return;
        }
        io.execute(() -> {
            boolean ok = false;
            String failure = BAD_OUTPUT;
            try {
                try (InputStream in = new FileInputStream(file);
                     OutputStream out = getContentResolver().openOutputStream(target, "wt")) {
                    copy(in, out, (scene || format == Kind.GODOT) ? StudioDocument.PROJECT_LIMIT : LIMIT);
                }
                if (format != Kind.STUDIO) {
                    failure = "Copie écrite, mais impossible de confirmer son contenu. Garde l’original.";
                    try (InputStream copy = getContentResolver().openInputStream(target)) {
                        StudioDocument.verifySaved(file, copy);
                    }
                }
                if(!scene && format!=Kind.GODOT)
                    GlbAlbum.retain(this,file,format==Kind.GAME?"Scène animée":"Sync Motion · "+documentName(target));
                ok = true;
            } catch (IOException | RuntimeException e) { ok = false; }
            finally { discard(file); }
            final boolean success = ok;
            final String text = !ok ? failure : scene ? "Scène enregistrée et vérifiée."
                    : format == Kind.GODOT ? "ZIP Godot enregistré et vérifié."
                    : format == Kind.GAME ? "Scène GLB enregistrée et vérifiée."
                    : format == Kind.LIVING ? "GLB enregistré et vérifié." : "Copie animée enregistrée.";
            runOnUiThread(() -> saved(success, text, format));
        });
    }

    private void saved(boolean ok, String result, Kind format) {
        exporting = false;
        String callback = format == Kind.PROJECT || format == Kind.GAME || format == Kind.GODOT ? "livingSaved" : "studioSaved";
        js("window." + callback + "(" + ok + "," + JSONObject.quote(result) + ")");
    }

    private static void discard(File file) {
        if (file != null && !file.delete() && file.exists()) {
            android.util.Log.w("AnimationStudio", "Fichier de travail à nettoyer au prochain démarrage.");
        }
    }
    private static boolean temporaryName(String name) {
        return name != null && name.matches("studio-[0-9]+\\.(glb|syncscene|zip)");
    }
    private File restore(String name) {
        if (!temporaryName(name)) return null;
        File file = new File(getCacheDir(), name);
        return file.isFile() ? file : null;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (source != null) {
            state.putString("source", source.file.getName());
            state.putString("name", source.name);
            if (source.original != null) state.putString("original", source.original.toString());
        }
        state.putBoolean("choosingProject", choosingProject);
        state.putBoolean("choosingTerrain", choosingTerrain);
        state.putParcelableArrayList("livingOriginals", new ArrayList<>(originals));
        if (pending != null) {
            state.putString("pending", pending.getName());
            state.putBoolean("pendingGodot", pendingKind == Kind.GODOT);
            state.putBoolean("pendingGame", pendingKind == Kind.GAME);
            state.putBoolean("pendingProject", pendingKind == Kind.PROJECT);
            state.putBoolean("pendingLiving", pendingKind == Kind.LIVING);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (view != null) {
            view.onResume();
            if (ready) js("window.studioResume && window.studioResume()");
        }
    }

    @Override protected void onPause() {
        if (view != null) {
            if (ready) js("window.studioPause && window.studioPause()");
            view.onPause();
        }
        super.onPause();
    }

    @Override protected void onDestroy() {
        closed = true;
        bridge.cancel();
        for (Source entry : living.values()) discard(entry.file);
        living.clear();
        if (!isChangingConfigurations()) {
            if (source != null) discard(source.file);
            discard(pending);
        }
        // Let any already accepted SAF write finish before releasing the worker.
        io.shutdown();
        if (view != null) {
            view.removeJavascriptInterface("StudioAndroid");
            view.stopLoading();
            view.destroy();
            view = null;
        }
        super.onDestroy();
    }
}
