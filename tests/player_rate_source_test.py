"""Source invariants only. No claim about native VLC playback, AV sync or device frame pacing."""
from pathlib import Path
import re
root = Path(__file__).resolve().parents[1]
source = root/'src/com/android/cts/kitsunebihome'
player = (source/'PlayerActivity.java').read_text()
calls = []
for path in source.glob('*.java'):
    for match in re.finditer(r'\.setRate\s*\(([^)]*)\)', path.read_text()):
        calls.append((path.name, match.group(1).strip()))
assert calls == [('PlayerActivity.java', '1f')], calls
assert re.search(r'created = new MediaPlayer\(vlc\);\s+created.setRate\(1f\);', player)
for obsolete in ('buildUp', 'lastRate', 'videoFps()', '.getRate(', 'learnedFromBuildUp'):
    assert obsolete not in player, obsolete
assert not (source/'LiveBufferBuildUp.java').exists()
assert 'learnedFromBuildUp' not in (source/'LiveBufferPolicy.java').read_text()
# Pinned flags intentionally untouched. Neither test nor production infers actual native queue depth.
assert 'options.add("--audio-time-stretch")' in player
assert 'media.addOption(":adaptive-maxbuffer=" + BUILDUP_GOAL_MS)' in player
assert 'media.addOption(":adaptive-livedelay=" + BUILDUP_GOAL_MS)' in player
assert 'normalizationSession.addOptions(options)' in player
assert 'if (progressEvidence() || hold.release(now)' in player
print('player rate source guard passed, one initialization-only 1f request, no buffer rate controller')
