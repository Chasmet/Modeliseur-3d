"""Check consistency and Play text limits; never upload or mark a declaration."""
import json
from pathlib import Path
root=Path(__file__).resolve().parents[2] / "docs/sync-3d"
data=json.loads((root/"PLAY_LISTINGS_5_LANGUAGES.json").read_text(encoding="utf-8"))
assert data["packageName"]=="com.sync30.sync3d"
assert data["defaultLanguage"]=="fr-FR"
assert data["status"]=="draft-not-entered-in-console"
assert set(data["listings"])=={"fr-FR","en-US","es-ES","ar","pt-BR"}
assert data["purchase"]["id"]=="sync3d_lifetime" and data["purchase"]["option"]=="lifetime"
assert data["purchase"]["trialHours"]==24 and not data["purchase"]["subscription"]
for locale, listing in data["listings"].items():
    for field, limit in {"title":30,"short":80,"full":4000}.items():
        value=listing[field]
        assert isinstance(value,str) and 0<len(value)<=limit,(locale,field,len(value))
    print(locale,*(f"{field}={len(listing[field])}" for field in ("title","short","full")))
fr=data["listings"]["fr-FR"]
assert fr["title"]=="Sync3D : Modélisation 3D"
for field, filename in {"title":"titre.txt","short":"description-courte.txt","full":"description-complete.txt"}.items():
    assert (root/"fr-FR"/filename).read_text(encoding="utf-8").rstrip("\n")==fr[field],filename
print("French files match the canonical draft. No Play submission or policy declaration verified by this check.")
