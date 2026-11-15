# Sky Windglide

A glider game for Android and the browser. Ride updrafts and tailwinds through rain, dust and smoke across 100 levels: 1–10 are a gentle warm-up, 11–79 run 4–6 minutes, 80–90 about 6 minutes and 91–100 a full 8 minutes. On levels 91–100 the terrain is rebuilt every time you lose.

## Play in a browser

Open `web/index.html`. Controls: `W`/`S` or `↑`/`↓` tilt, `Space` boosts, `R` restarts, `P` pauses, `M` mutes. On a phone, left thumb tilts and right thumb boosts.

Add `?unlock` to the address to open every level for testing (remembered on that device; `?lock` turns it off), or `?level=N` to start on level N.

## Project layout

| Folder | What it holds |
|---|---|
| `web/` | The whole game: one self-contained `index.html` |
| `android/` | Android app that bundles the game in a WebView, plus AdMob ads |
| `site/` | Privacy policy, home page and `app-ads.txt` for hosting |

## Build the Android app

Needs JDK 21 and the Android SDK (platform 36).

```bash
cd android
./gradlew assembleDebug      # debug APK, always uses Google's test ads
```

`android/release.ps1` (Windows PowerShell) builds a signed `.aab` for Google Play and a signed `.apk`. It creates your own signing key on first run; the key is git-ignored and is never part of this repository.

The release ad ids in `android/app/src/release/res/values/ads.xml` are Google's public test ids. Replace them with your own AdMob ids before publishing.

## Licence

[MIT](LICENSE) © 2026 Suraj Narayanan Kutty.
