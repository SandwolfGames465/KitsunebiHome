from pathlib import Path
src=Path(__file__).resolve().parents[1]/'src/com/android/cts/kitsunebihome'
main=(src/'MainActivity.java').read_text()
controls=(src/'LauncherControls.java').read_text()
media=(src/'MediaPage.java').read_text()
guide=(src/'LiveGuide.java').read_text()
assert 'Hide Games from Home' not in main and '"hideGames"' not in main
assert '"Hide Games from Apps", "hideGamesFromApps"' in controls
assert 'getBoolean(key, ("hideGamesFromApps".equals(key) || AudioNormalization.KEY.equals(key)))' in controls
assert main.count('!sp.getBoolean("hideGamesFromApps", true)')==2
assert 'if (games) { if (isGame(a)) l.add(a); }' in main
assert 'KEYCODE_BUTTON_X) { LibrarySettings.show(this); return true; }' in main
assert '(X) Libraries' in (src/'LastInput.java').read_text()
assert '+ Add media' not in media and '+ Add folder' not in media and 'TextView addB' not in media
assert media.count('Your library is empty. Open Libraries & Paths')==3
strip=guide.split('bar.removeAllViews();',1)[1].split('final int generation',1)[0]
assert strip.count('bar.addView(chip(')==3
assert '"All", "all"' in strip and '"Favorites", "favs"' in strip
assert 'i < LiveData.SLOTS' in strip and '"Slot " + (i + 1)' in strip
assert '.setFocusable(true)' in guide
assert 'setHorizontalScrollBarEnabled(false)' in guide
for label in ['Playlists...','Playback options...','Channel order...','Reload']:
    assert label not in strip
for setting in ['Playlist slots','Refresh playlists and guide','Network buffer','Guide channel order','Corner clock']:
    assert setting in controls
print('Games filter/default, centralized Libraries/X/empty states and five-chip guide strip verified')
