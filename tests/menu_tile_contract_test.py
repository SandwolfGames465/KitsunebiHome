"""Resource/manifest/API isolation checks. Does not run Java or modify the repository."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

repo = Path(__file__).resolve().parents[1]
android = "{http://schemas.android.com/apk/res/android}"
manifest_path = repo / "AndroidManifest.xml"
if manifest_path.exists():
    text = manifest_path.read_text()
else:
    # The isolated staging tree only contains the additive manifest hunk.
    patch = (repo / "manifest.patch").read_text()
    added = "\n".join(line[1:] for line in patch.splitlines()
                      if line.startswith("+") and not line.startswith("+++"))
    text = '<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application>' + added.replace("</application></manifest>", "") + '</application></manifest>'
root = ET.fromstring(text)
tile = next(s for s in root.findall("./application/service")
            if s.get(android+"name") == ".MenuTileService")
assert tile.get(android+"enabled") == "@bool/menu_tile_enabled"
assert tile.get(android+"permission") == "android.permission.BIND_QUICK_SETTINGS_TILE"
assert tile.get(android+"exported") == "true"
assert tile.get(android+"label") == "@string/menu_tile_label"
assert tile.get(android+"icon") == "@drawable/ic_launcher_foreground"
assert tile.find("./intent-filter/action").get(android+"name") == "android.service.quicksettings.action.QS_TILE"
base = ET.parse(repo/"res/values/menu_tile.xml").getroot()
modern = ET.parse(repo/"res/values-v24/menu_tile.xml").getroot()
assert base.find("./bool[@name='menu_tile_enabled']").text == "false"
assert modern.find("./bool[@name='menu_tile_enabled']").text == "true"
assert base.find("./string[@name='menu_tile_label']").text == "Kitsunebi Menu"
source = (repo/"src/com/android/cts/kitsunebihome/MenuTileService.java").read_text()
assert "showDialog(dialog)" in source
assert "OsdWindow.open(this)" in source
assert "PendingIntent.getActivity" in source
assert "PendingIntent.FLAG_IMMUTABLE" in source
assert "Build.VERSION.SDK_INT >= 34" in source
for forbidden in ["MainActivity", "StatusBarManager", "sendBroadcast", "getDeclaredMethod",
                  "getDeclaredField", "GLOBAL_ACTION", "CLOSE_SYSTEM_DIALOGS"]:
    assert forbidden not in source, forbidden
# Below API 24, nothing in a loaded application class resolves the tile subclass.
for path in (repo/"src").rglob("*.java"):
    if path.name == "MenuTileService.java":
        continue
    assert not re.search(r"\bMenuTileService\b",path.read_text()), str(path)
print("Quick Settings tile static resource/API-isolation contract passed.")
