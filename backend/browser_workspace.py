"""Phone-only Files and Notes tools. Registered on the existing browser MCP instance.
No database, billing, new Render service or access to arbitrary phone paths.
"""
import json
import base64
import math
import re
from mcp.server.fastmcp import Image

WORKSPACE_ACTIONS = frozenset({
    'publication_prepare', 'publication_status', 'publication_list', 'publication_cancel', 'publication_submit', 'video_editor_project_read', 'video_editor_project_save', 'video_editor_project_list', 'video_editor_project_new', 'video_editor_project_open', 'video_editor_project_duplicate', 'video_editor_project_rename', 'video_editor_project_trash', 'video_editor_project_restore', 'video_editor_status', 'video_editor_export', 'video_editor_resume', 'video_editor_verify_output', 'video_editor_cancel', 'video_editor_offline_audit', 'cut_submit', 'cut_status', 'cut_cancel', 'cut_resume', 'cut_schedule', 'cut_planning', 'files_references', 'files_archive', 'workspace_capabilities',
    "workspace_status", "files_list", "files_mkdir", "files_write_text",
    "files_read_text", "files_read_bytes", "files_move", "files_trash",
    "files_trash_list", "files_restore", "files_import", "files_downloads",
    "files_render", "files_inspect", "files_import_download", "files_preview", "notes_list", "notes_read", "notes_save",
    "notes_trash", "notes_restore", "notes_export",
    "video_editor_status", "video_editor_project_read", "video_editor_project_save",
    "video_editor_preset_alpha_omega", "video_editor_export", "video_editor_cancel",
    "video_editor_verify_output", "media_info", "media_frame", "media_codecs", "files_catalog", "files_copy",
    "document_read", "document_page", "media_transcribe", "media_model_status",
})


def validate_path(path: str, root: bool = False) -> str:
    if not isinstance(path, str) or len(path) > 700 or path.startswith("/") or "\\" in path or "\x00" in path:
        raise ValueError("Chemin relatif invalide.")
    if not path and root:
        return path
    if not path or any(not p.strip() or p.startswith(".") or len(p) > 120 for p in path.split("/")):
        raise ValueError("Chemin ou nom interdit.")
    return path


# The Android Files UI shows virtual categories. Map only those labels to the
# existing private CHK workspace, never to arbitrary Android filesystem paths.
_VISIBLE_ROOTS = {
    "Documents": "Categories/Documents",
    "Images": "Categories/Images",
    "Vidéos": "Categories/Videos",
    "Videos": "Categories/Videos",
    "Audio": "Categories/Audio",
}


def canonical_visible_path(path: str) -> str:
    if not isinstance(path, str) or not path:
        return path
    head, sep, tail = path.partition("/")
    destination = _VISIBLE_ROOTS.get(head)
    return destination + (sep + tail if sep else "") if destination else path


def canonical_workspace_args(action: str, args: dict) -> dict:
    """Accept Files breadcrumb paths on the pre-update APK as well as on newer APKs."""
    values = dict(args)
    if action.startswith("files_") and action != "files_external" or action in {
        "document_read", "document_page", "media_info", "media_frame",
        "media_transcribe", "notes_export",
    }:
        for key in ("path", "folder", "destination", "source"):
            if isinstance(values.get(key), str):
                values[key] = canonical_visible_path(values[key])
        if isinstance(values.get("paths"), list):
            values["paths"] = [canonical_visible_path(p) for p in values["paths"]]
    if action == "upload_file" and isinstance(values.get("files"), list):
        values["files"] = [
            {**entry, "workspace_path": canonical_visible_path(entry["workspace_path"])}
            if isinstance(entry, dict) and isinstance(entry.get("workspace_path"), str)
            else entry for entry in values["files"]
        ]
    return values


def validate_file_read(action, args):
    """Only explicit CHK inputs. A task may reference a prior step, resolved again on Android."""
    validate_path(args.get("path"))
    fields = {"path", "expected_size", "expected_sha256", "compute_sha256", "page", "time_s"}
    if action == "files_render":
        fields.update({"width", "height", "yaw", "pitch", "zoom", "animation_index",
                       "test_animation", "metadata_only"})
    if action in {"files_hash", "files_detect_format"}:
        fields = {"path"}
    if action == "files_verify":
        fields = {"path", "expected_sha256"}
    if set(args) - fields:
        raise ValueError("Paramètre de lecture de fichier non reconnu.")
    for key in ("test_animation", "compute_sha256", "metadata_only"):
        if key in args and type(args[key]) is not bool:
            raise ValueError("Booléen attendu pour " + key)
    if "expected_sha256" in args and not (
        isinstance(args["expected_sha256"], str)
        and re.fullmatch(r"[a-fA-F0-9]{64}|\$[A-Za-z0-9_-]+\.sha256", args["expected_sha256"])
    ):
        raise ValueError("Empreinte SHA-256 invalide.")
    for key, low, high in [
        ("width", 64, 1024), ("height", 64, 1024), ("page", 1, 2**31 - 1),
        ("animation_index", -1, 2**31 - 1), ("expected_size", 0, 6_000_000_000),
        ("time_s", 0, 86400), ("pitch", -89, 89), ("yaw", -360000, 360000), ("zoom", .1, 8)
    ]:
        if key not in args:
            continue
        value = args[key]
        numeric = key in {"time_s", "pitch", "yaw", "zoom"}
        if (type(value) is not int and not (numeric and type(value) is float and math.isfinite(value))) or not low <= value <= high:
            raise ValueError("Valeur hors limites pour " + key)


def register_workspace(mcp, issue, owner, state, stage_file, remove_transfer):
    read = {"readOnlyHint": True, "openWorldHint": False}
    write = {"readOnlyHint": False, "destructiveHint": False, "openWorldHint": False}

    async def call(action, args=None):
        row = state.get(owner.get())
        if row and row.get("workspace_version", 0)<4 and action in {'video_editor_resume', 'video_editor_project_list', 'video_editor_offline_audit', 'cut_status', 'publication_list', 'video_editor_project_restore', 'video_editor_project_new', 'video_editor_project_rename', 'files_archive', 'publication_cancel', 'publication_status', 'cut_planning', 'video_editor_project_open', 'publication_submit', 'video_editor_project_duplicate', 'publication_prepare', 'video_editor_project_trash', 'cut_resume', 'files_references', 'cut_submit', 'cut_schedule', 'cut_cancel', 'workspace_capabilities'}:
            return {"ok": False, "error": "Cette fonction nécessite la mise à jour CHK (protocole 4)."}
        if row and not row.get("workspace_version"):
            return {"ok": False, "error": "Mets à jour l’APK CHK Agent Browser pour activer Fichiers et Notes."}
        if row and row.get("workspace_version",0)<2 and (action.startswith("media_") or action in {"files_catalog","files_copy","video_editor_project_save"}):
            return {"ok":False,"error":"Mets à jour l’APK CHK Agent Browser pour utiliser le nouveau Studio et les outils média."}
        if row and row.get("workspace_version",0)<3 and action in {"document_read","document_page","media_transcribe","media_model_status"}:
            return {"ok":False,"error":"Mets à jour l’APK CHK Agent Browser pour lire les PDF, OCR et audio."}
        return await issue(action, canonical_workspace_args(action, args or {}))

    async def path_call(action, path, args=None, root=False):
        try:
            validate_path(path, root)
            return await call(action, {"path": path, **(args or {})})
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}

    @mcp.tool(annotations=read)
    async def browser_workspace_status() -> dict:
        """Check installed phone Files/Notes capabilities and actual storage limits."""
        return await call("workspace_status")

    @mcp.tool(annotations=read)
    async def browser_files_list(path: str = "", query: str = "", offset: int = 0) -> dict:
        """List up to 50 CHK workspace entries. Use Documents/..., Images/...,\n        Vidéos/... or Audio/... exactly as displayed on the Android Files tab.\n        Canonical Categories/<type>/... paths remain valid; empty path is raw root.\n        Search filters names in this folder; next_offset paginates results."""
        return await path_call("files_list", path, {"query": query[:120], "offset": max(0, offset)}, root=True)

    @mcp.tool(annotations=write)
    async def browser_files_create_folder(path: str) -> dict:
        """Create a folder on the phone. Parent must exist; existing content is never overwritten."""
        return await path_call("files_mkdir", path)

    @mcp.tool(annotations=write)
    async def browser_files_write_text(path: str, text: str, overwrite: bool = False) -> dict:
        """Create UTF-8 text, Markdown, CSV, JSON, HTML or source documents (max 64 KiB).
        Explicit overwrite=true is required to replace an existing file. Does not create DOCX/PDF."""
        if len(text.encode("utf-8")) > 65536:
            return {"ok": False, "error": "Document supérieur à 64 Ko."}
        return await path_call("files_write_text", path, {"text": text, "overwrite": overwrite})

    @mcp.tool(annotations=read)
    async def browser_files_read_text(path: str, offset: int = 0) -> dict:
        """Read UTF-8 text or extract text from a PDF, DOCX or picture (OCR). Speech in FR is supported for an audio/video file. 12,000 characters per page; use next_offset or document_read for page navigation. Preview permission is required for transcription."""
        return await path_call("files_read_text", path, {"offset": max(0, offset)})

    @mcp.tool(annotations=read)
    async def browser_files_read_bytes(path: str, offset: int = 0) -> dict:
        """Read an 8 KiB base64 chunk of any owner-requested file. Includes MIME, total size and next_offset.
        Use for exact binary retrieval; it does not parse a PDF or transcribe a video."""
        return await path_call("files_read_bytes", path, {"offset": max(0, offset)})

    @mcp.tool(annotations=write)
    async def browser_files_move(path: str, destination: str) -> dict:
        """Rename or move an entry within Files. Refuses overwrite and moving a folder into itself."""
        try:
            validate_path(destination)
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}
        return await path_call("files_move", path, {"destination": destination})

    @mcp.tool(annotations=write)
    async def browser_files_trash(path: str) -> dict:
        """Move a requested file/folder to recoverable phone trash. Returns its restore ID."""
        return await path_call("files_trash", path)

    @mcp.tool(annotations=read)
    async def browser_files_trash_list() -> dict:
        """List up to 100 recoverable deleted Files entries and restore IDs."""
        return await call("files_trash_list")

    @mcp.tool(annotations=write)
    async def browser_files_restore(id: str) -> dict:
        """Restore a trashed file/folder to its original path. Parent must exist; refuses overwrite."""
        return await call("files_restore", {"id": id[:100]})

    @mcp.tool(annotations={**write, "openWorldHint": True})
    async def browser_files_import(files: list[dict], folder: str = "") -> dict:
        """Save 1–8 requested documents/images/videos to persistent Files on the phone.
        Each item: name, and exactly source_url (public HTTPS) or base64. Max 12 MiB/file and 32 MiB total.
        Imported files remain after app updates. Existing destinations are refused."""
        row = state.get(owner.get())
        if not row:
            return {"ok": False, "error": "Navigateur hors ligne."}
        if not row.get("workspace_version"):
            return {"ok": False, "error": "Mets à jour l’APK pour activer Fichiers."}
        staged = []
        try:
            validate_path(folder, root=True)
            if not isinstance(files, list) or not 1 <= len(files) <= 8:
                raise ValueError("Entre 1 et 8 fichiers requis.")
            for f in files:
                descriptor = await stage_file(owner.get(), row, f)
                staged.append(descriptor)
                if sum(x["size"] for x in staged) > 32 * 1024 * 1024:
                    raise ValueError("Ensemble supérieur à 32 Mo.")
            return await call("files_import", {"files": staged, "folder": folder})
        except (ValueError, TypeError) as exc:
            return {"ok": False, "error": str(exc)}
        finally:
            for item in staged:
                remove_transfer(row, item["id"])

    @mcp.tool(annotations=read)
    async def browser_files_downloads() -> dict:
        """List completed app downloads available to copy into Files. Does not access other app folders."""
        return await call("files_downloads")

    @mcp.tool(annotations=write)
    async def browser_files_import_download(name: str, destination: str) -> dict:
        """Copy a named completed CHK browser download into persistent Files. Refuses overwrite."""
        try:
            validate_path(name)
            if "/" in name:
                raise ValueError("Nom de téléchargement simple requis.")
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}
        return await path_call("files_import_download", destination, {"name": name})

    async def offscreen(action, params):
        args = {k: v for k, v in params.items() if v is not None}
        try:
            validate_file_read(action, args)
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}
        row = state.get(owner.get())
        if row and row.get("workspace_version", 0) < 4:
            return {"ok": False, "error": "Mets à jour CHK Agent Browser pour les aperçus hors écran."}
        reply = await call(action, args)
        if not reply.get("ok"):
            return reply
        try:
            data = json.loads(reply["result"])
            if not isinstance(data, dict) or data.get("offscreen") is not True:
                raise ValueError()
            encoded = data.pop("jpeg_base64", None)
            if action == "files_inspect" or args.get("metadata_only") or not data.get("render_verified"):
                return data
            if data.get("render_verified") is not True or not isinstance(encoded, str) or len(encoded) > 200000:
                raise ValueError()
            raw = base64.b64decode(encoded, validate=True)
            if not raw.startswith(b"\xff\xd8") or not raw.endswith(b"\xff\xd9") or len(raw) > 150000:
                raise ValueError()
            return [Image(data=raw, format="jpeg"), json.dumps(data, ensure_ascii=False)]
        except (ValueError, KeyError, TypeError):
            return {"ok": False, "error": "Réponse hors écran non vérifiable."}

    @mcp.tool(annotations=read)
    async def browser_files_inspect(path: str, expected_sha256: str | None = None,
                                    expected_size: int | None = None, compute_sha256: bool = True,
                                    page: int = 1, time_s: float = 0):
        """Inspect one CHK file offscreen. Return detected format, compatibility, content sample and SHA-256.
        A known expected_sha256 is needed for integrity_verified. No image, playback or foreground launch.
        """
        return await offscreen("files_inspect", dict(path=path, expected_sha256=expected_sha256,
                               expected_size=expected_size, compute_sha256=compute_sha256, page=page, time_s=time_s))

    @mcp.tool(annotations=read)
    async def browser_files_render(path: str, width: int | None = None, height: int | None = None,
                                   page: int = 1, time_s: float = 0, yaw: float = 0, pitch: float = 0,
                                   zoom: float = 1, animation_index: int | None = None, test_animation: bool = False,
                                   expected_sha256: str | None = None, expected_size: int | None = None,
                                   compute_sha256: bool = False, metadata_only: bool = False):
        """Return a live CHK offscreen JPEG and observations with phone preview sharing enabled.
        GLB yaw/pitch in degrees, zoom 0.1–8, animations from 0 (-1 for bind pose). test_animation compares two poses.
        Image, PDF/Office page from 1, text, video at time_s or silent waveform. Dimensions 64–1024 pixels.
        Check render_verified and animation_verified separately. An offscreen result is never a foreground window.
        """
        return await offscreen("files_render", dict(path=path, width=width, height=height, page=page,
                               time_s=time_s, yaw=yaw, pitch=pitch, zoom=zoom, animation_index=animation_index,
                               test_animation=test_animation, expected_sha256=expected_sha256,
                               expected_size=expected_size, compute_sha256=compute_sha256, metadata_only=metadata_only))

    @mcp.tool(annotations=read)
    async def browser_files_preview(path: str):
        """Show a bounded JPEG from CHK Files. With the new APK use browser_files_render for GLB, media and page controls."""
        reply = await path_call("files_preview", path)
        if not reply.get("ok"):
            return reply
        try:
            data = json.loads(reply["result"])
            raw = base64.b64decode(data["jpeg_base64"], validate=True)
            if len(raw) > 150000 or not raw.startswith(b"\xff\xd8"):
                raise ValueError("Aperçu invalide")
            return Image(data=raw, format="jpeg")
        except (ValueError, KeyError, TypeError):
            return {"ok": False, "error": "Aperçu invalide."}

    @mcp.tool(annotations={**write, "openWorldHint": True})
    async def browser_upload_workspace_file(selector: str, paths: list[str], expected_host: str = "") -> dict:
        """Send 1–8 existing Files documents to input[type=file] without the phone picker.
        Confirms the site's received file count. Check active destination before upload.
        Local files are passed by read-only content URI; maximum total 512 MiB."""
        try:
            if not 0 < len(selector) < 350 or not 1 <= len(paths) <= 8:
                raise ValueError("Sélecteur ou nombre de fichiers invalide.")
            row = state.get(owner.get())
            if not row:
                raise ValueError("Navigateur hors ligne.")
            from urllib.parse import urlparse
            active = urlparse(row.get("page", "")).hostname
            if not active or (expected_host and active.lower() != expected_host.lower()):
                raise ValueError("Page active différente de la destination autorisée.")
            descriptors = [{"workspace_path": validate_path(p)} for p in paths]
            return await call("upload_file", {"selector": selector, "files": descriptors, "expected_host": active})
        except (ValueError, TypeError) as exc:
            return {"ok": False, "error": str(exc)}

    @mcp.tool(annotations=read)
    async def browser_notes_list(query: str = "", deleted: bool = False, offset: int = 0) -> dict:
        """List 50 phone note summaries, pinned first, including IDs and revision numbers.
        Search matches title/body. deleted=true lists recoverable trash. Body requires notes_read."""
        return await call("notes_list", {"query": query[:120], "deleted": deleted, "offset": max(0, offset)})

    @mcp.tool(annotations=read)
    async def browser_notes_read(id: str) -> dict:
        """Read full owner-requested note including body, source URL and optimistic revision."""
        return await call("notes_read", {"id": id[:100]})

    @mcp.tool(annotations=write)
    async def browser_notes_save(title: str, body: str, id: str = "", revision: int = 0, source_url: str = "", pinned: bool = False) -> dict:
        """Create a phone note with empty id; update an existing note using its last read revision.
        Max title 120 / body 12,000 characters. Preserves concurrent edits by refusing stale revisions.
        Read before updating; include the source URL and pinned status to preserve them."""
        if len(title) > 120 or len(body) > 12000 or len(source_url) > 2000:
            return {"ok": False, "error": "Note trop longue."}
        return await call("notes_save", {"title": title, "body": body, "id": id[:100], "revision": revision, "source_url": source_url, "pinned": pinned})

    @mcp.tool(annotations=write)
    async def browser_notes_trash(id: str, revision: int) -> dict:
        """Move a requested note to recoverable trash. Requires its current revision."""
        return await call("notes_trash", {"id": id[:100], "revision": revision})

    @mcp.tool(annotations=write)
    async def browser_notes_restore(id: str, revision: int) -> dict:
        """Restore a note from trash. Requires its current revision returned by deleted notes list."""
        return await call("notes_restore", {"id": id[:100], "revision": revision})

    @mcp.tool(annotations=write)
    async def browser_notes_export(id: str, path: str) -> dict:
        """Export a saved phone note to a new Markdown file in Files. Includes source URL; no overwrite."""
        return await path_call("notes_export", path, {"id": id[:100]})


    # CHK Studio vidéo — editor runs entirely on the Android device.
    # These tools use the existing authenticated, owner-bound MCP relay.
    @mcp.tool(annotations=read)
    async def browser_video_editor_status() -> dict:
        """Read local video rendering status (idle/running/completed/failed), MP4 path and percent.
        Use while checking a long mobile Media3 export; no access to unrelated phone files."""
        return await call("video_editor_status")

    @mcp.tool(annotations=write)
    async def browser_video_editor_preset_alpha_omega() -> dict:
        """Create an editable 60 s project directly from the existing GROK_01..06.mp4 and
        cut_1..6.wav files in CHK Files. Does NOT export or overwrite video."""
        return await call("video_editor_preset_alpha_omega")

    @mcp.tool(annotations=read)
    async def browser_video_editor_project_read() -> dict:
        """Read the local editing timeline: ordered clips, audio cuts, filters, trims and output."""
        return await call("video_editor_project_read")

    @mcp.tool(annotations=write)
    async def browser_video_editor_project_save(project: dict, expected_revision: int | None = None) -> dict:
        """Save a complete offline video editing project. Provide name, output (relative MP4
        path in Files), clips list ({path,start_ms,duration_ms,filter,fade_ms}) and audio
        list ({path,start_ms,duration_ms}). Clip options: speed (0.25–4), rotation
        (-180–180), text (500 chars), mute, filter (aucun/noir/cinema/chaud/froid/contraste/nuit/vintage),
        fade_ms (0–1500). Project: aspect_ratio (source or width:height, e.g. 9:16,16:9,1:1),
        aspect_mode (fit/crop), resolution (480/720/1080), mute_original (default false;
        default true when external audio exists). Empty drafts may be saved.
        Audio clips play sequentially from zero and must not outlast video; shorter tracks stop.
        Original video audio is retained by default, or can be mixed with external audio
        by setting mute_original=false. Existing video sources are not modified.
        Read current project first and pass its revision as expected_revision to avoid overwriting
        a newer edit. All paths must be relative to CHK Files, no URLs or absolute paths."""
        if not isinstance(project, dict):
            return {"ok": False, "error": "Projet JSON obligatoire."}
        if len(json.dumps(project)) > 64000:
            return {"ok": False, "error": "Projet trop grand."}
        try:
            validate_path(project.get("output", ""))
            clips = project.get("clips")
            audio = project.get("audio", [])
            if not isinstance(clips, list) or not 0 <= len(clips) <= 40:
                raise ValueError("0 à 40 vidéos requises (au moins une pour exporter).")
            if not isinstance(audio, list) or len(audio) > 40:
                raise ValueError("0 à 40 fichiers audio.")
            for element in clips + audio:
                if not isinstance(element, dict):
                    raise ValueError("Média non structuré.")
                validate_path(element.get("path", ""))
        except (ValueError, TypeError) as exc:
            return {"ok": False, "error": str(exc)}
        return await call("video_editor_project_save", {"project": project, **({"expected_revision":expected_revision} if expected_revision is not None else {})})

    @mcp.tool(annotations=write)
    async def browser_video_editor_export(replace: bool = False, resume: bool = False) -> dict:
        """START a background MP4 export using the saved mobile project, media and filters.
        Immediate acknowledgment; use browser_video_editor_status to track progress.
        Refuses existing output unless replace=true. May use significant phone battery."""
        return await call("video_editor_resume" if resume else "video_editor_export", {"replace": replace})

    @mcp.tool(annotations=read)
    async def browser_video_editor_verify_output() -> dict:
        """Verify the exported local MP4: actual duration, video/audio streams, size,
        dimensions and availability of source files. Returns valid=false when missing or
        incomplete. Does not claim visual quality or lip-sync verification."""
        return await call("video_editor_verify_output")

    @mcp.tool(annotations=write)
    async def browser_video_editor_cancel() -> dict:
        """Cancel current local MP4 export. The unfinished partial MP4 is deleted."""
        return await call("video_editor_cancel")


    @mcp.tool(annotations=read)
    async def browser_files_catalog(category: str = "all", folder: str = "", query: str = "", sort: str = "name", offset: int = 0) -> dict:
        """Browse imported CHK files by category: all/image/video/audio/document/archive/recent/other.
        'all' lists one folder; categories traverse below folder (max 5000 entries, reports truncated).
        Sort name/date/size; pages of 50; includes free phone storage and category counts.
        Uses CHK workspace only; import phone/cloud content first through Files."""
        if category not in {"all","image","video","audio","document","archive","recent","other"} or sort not in {"name","date","size"}:
            return {"ok":False,"error":"Catégorie ou tri invalide."}
        try:
            validate_path(folder,root=True)
        except ValueError as exc:
            return {"ok":False,"error":str(exc)}
        return await call("files_catalog",{"category":category,"folder":folder,"query":query[:120],"sort":sort,"offset":max(0,offset)})

    @mcp.tool(annotations=write)
    async def browser_files_copy(path: str, destination: str) -> dict:
        """Copy a file inside CHK Files (max 512 MiB). Parent must exist. Refuses overwrite and folders."""
        try:
            validate_path(destination)
        except ValueError as exc:
            return {"ok":False,"error":str(exc)}
        return await path_call("files_copy",path,{"destination":destination})

    @mcp.tool(annotations=read)
    async def browser_media_info(path: str) -> dict:
        """Inspect a requested phone video/audio of any Android extractor-supported container.
        Reports dimensions, duration, rotation, audio/video track MIME and decoder availability.
        Arbitrary ratios are read; container/codec support depends on the phone. No transcription."""
        return await path_call("media_info",path)

    @mcp.tool(annotations=read)
    async def browser_media_codecs() -> dict:
        """List the actual phone's available decoder and encoder names/MIME types.
        Use before promising a format can play or export. Export target is MP4 H.264/AAC."""
        return await call("media_codecs")

    @mcp.tool(annotations=read)
    async def browser_media_frame(path: str, time_ms: int = 0):
        """Read a bounded JPEG video frame near requested time (nearest keyframe, max 640 px).
        Allows visual analysis across portrait/landscape/square ratios. Phone preview sharing
        must be enabled. Repeated frames sample video; this is not exhaustive motion or audio analysis."""
        if not 0 <= time_ms <= 86400000:
            return {"ok":False,"error":"Instant invalide."}
        reply=await path_call("media_frame",path,{"time_ms":time_ms})
        if not reply.get("ok"):
            return reply
        try:
            data=json.loads(reply["result"])
            raw=base64.b64decode(data["jpeg_base64"],validate=True)
            if len(raw)>150000 or not raw.startswith(b"\xff\xd8"):
                raise ValueError("Image invalide")
            return Image(data=raw,format="jpeg")
        except (ValueError,KeyError,TypeError):
            return {"ok":False,"error":"Image vidéo invalide."}


    # Multimodal reader v3. Read-only commands run exclusively on the owner's Android app.
    @mcp.tool(annotations=read)
    async def browser_document_read(path: str, page: int = 1, page_count: int = 8, offset: int = 0) -> dict:
        """Extract text from local PDF / scanned PDF with on-phone OCR, DOCX, or pictures.
        page is 1-based; 1–8 PDF pages per call, with next_page for subsequent pages.
        The file remains unchanged. No external OCR service receives the content."""
        if page<1 or not 1<=page_count<=8 or offset<0:
            return {"ok":False,"error":"Page, nombre de pages ou position invalide."}
        return await path_call("document_read",path,{"page":page,"page_count":page_count,"offset":offset})

    @mcp.tool(annotations=read)
    async def browser_document_page(path: str, page: int = 1):
        """Display a scanned or native PDF page as JPEG for visual inspection.
        Pages are 1-based; read-only, local Android PDF renderer; preview consent required."""
        if page<1 or page>10000:
            return {"ok":False,"error":"Numéro de page invalide."}
        reply=await path_call("document_page",path,{"page":page-1})
        if not reply.get("ok"):
            return reply
        try:
            data=json.loads(reply["result"])
            raw=base64.b64decode(data["jpeg_base64"],validate=True)
            if len(raw)>180000 or not raw.startswith(b"\\xff\\xd8"):
                raise ValueError("Image PDF non reconnue.")
            return Image(data=raw,format="jpeg")
        except (ValueError,KeyError,TypeError):
            return {"ok":False,"error":"Aperçu de la page indisponible."}

    @mcp.tool(annotations=read)
    async def browser_media_model_status() -> dict:
        """Check whether French and English offline voice-recognition models are installed on the phone."""
        return await call("media_model_status")

    @mcp.tool(annotations={**read,"openWorldHint":True})
    async def browser_media_transcribe(path: str, language: str = "fr", max_seconds: int = 120) -> dict:
        """Transcribe owner-authorized audio or a video's audio track locally in French or English.
        First call may download the open-source Vosk voice model (about 40 MB) to the phone.
        Audio is never uploaded to Render or to a transcription service. Preview consent required.
        Source formats depend on Android audio codecs, and recognition may be inaccurate."""
        if language not in {"fr","en"} or not 1<=max_seconds<=180:
            return {"ok":False,"error":"Langue fr/en et durée de 1 à 180 s attendues."}
        return await path_call("media_transcribe",path,{"language":language,"max_seconds":max_seconds})

    @mcp.tool(annotations=read)
    async def browser_capabilities() -> dict:
        """Read the installed APK's exact commands and limits. Protocol 4 required for new features."""
        return await call("workspace_capabilities")

    @mcp.tool(annotations=write)
    async def browser_studio_project(operation: str, id: str = "", name: str = "", trash: bool = False) -> dict:
        """Manage Studio projects: list/new/open/duplicate/rename/trash/restore/offline_audit. Existing files remain on the phone."""
        allowed = {"list", "new", "open", "duplicate", "rename", "trash", "restore", "offline_audit"}
        if operation not in allowed:
            return {"ok": False, "error": "Opération Studio inconnue"}
        action = "video_editor_offline_audit" if operation == "offline_audit" else "video_editor_project_" + operation
        return await call(action, {"id": id, "name": name, "trash": trash})

    @mcp.tool(annotations=write)
    async def browser_cut(operation: str, request: dict) -> dict:
        """Cut local videos (submit: path, seconds or segments=[{start_ms,end_ms}], request_id; output folder is generated), read status, resume interrupted cuts, cancel, prepare a reminder schedule or read planning. A reminder is NOT a confirmed platform publication."""
        if operation not in {"submit", "status", "resume", "cancel", "schedule", "planning"}:
            return {"ok": False, "error": "Opération Cut inconnue"}
        return await call("cut_" + operation, request)

    @mcp.tool(annotations=write)
    async def browser_publication(operation: str, request: dict) -> dict:
        """Prepare/list/status/cancel an organic publication or submit its verified browser click. Submit requires an observed selector, correct account/domain and observable success. Never repeat an uncertain submission. Paid campaigns are preparation only."""
        if operation not in {"prepare", "status", "list", "cancel", "submit"}:
            return {"ok": False, "error": "Opération publication inconnue"}
        return await call("publication_" + operation, request)

    @mcp.tool(annotations=read)
    async def browser_files_references(path: str) -> dict:
        """Find projects/publications using a file before renaming, moving or trashing it."""
        return await path_call("files_references", path)

    @mcp.tool(annotations=write)
    async def browser_files_archive(paths: list[str], destination: str) -> dict:
        """Create a local ZIP of selected files/folders, without modifying originals. Refuses overwriting."""
        if not 1 <= len(paths) <= 500:
            return {"ok": False, "error": "Sélection de 1 à 500 éléments requise"}
        try:
            for path in paths: validate_path(path)
            validate_path(destination)
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}
        return await call("files_archive", {"paths": paths, "destination": destination})
