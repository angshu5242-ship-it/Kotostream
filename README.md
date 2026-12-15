# KotoStream Native Apps — Android TV, Android Mobile & Windows

Dedicated standalone client applications for **KotoStream** (`https://kotostream.dpdns.org`): Anime, Hindi Dub, Movies & TV, Stremio Addons, and Manga.

---

## Prebuilt Downloads (`releases/`)

| Platform | Binary | Package / Version | Highlights |
| :--- | :--- | :--- | :--- |
| **Android TV / Google TV / Fire TV** | [`releases/KotoStream-Android-TV.apk`](releases/KotoStream-Android-TV.apk) | `com.kotostream.tv` (`v2.0-tv`) | Launches directly in 10-foot TV Mode (`?source=tv&tv=1`), dedicated Leanback Home Screen banner, D-pad spatial navigation, Media keys & smart hardware Back unwinding |
| **Android Mobile & Tablet** | [`releases/KotoStream-Android-Mobile.apk`](releases/KotoStream-Android-Mobile.apk) | `com.kotostream.app` (`v2.0`) | Fullscreen landscape player rotation, Picture-in-Picture (PiP) with Prev/Next episode actions, popup ad blocking |
| **Windows 10 / 11 (x64)** | [`releases/KotoStream-Windows-x64.exe`](releases/KotoStream-Windows-x64.exe) | `v2.0.0` (Single-File EXE) | Native dark titlebar, Edge WebView2 GPU video acceleration, `F11` borderless fullscreen, `--tv` / `Ctrl+Shift+T` TV Mode toggle, persistent sign-in & watch history |

---

## Repository Structure

### 1. `android-tv/` — Dedicated Android TV App (`com.kotostream.tv`)
- Separate package ID (`com.kotostream.tv`) so it installs cleanly alongside or independently from the mobile app.
- Android TV Home Screen launcher (`LEANBACK_LAUNCHER`) with custom `tv_banner.png`.
- Forces TV Mode via `KotoNative.isTv() == true` + `/?source=tv&tv=1`.
- Forwards remote D-pad, `MediaPlayPause`, `MediaRewind`, `MediaFastForward`, `MediaTrackNext`/`Prev`, `Search`, and `Back` cleanly into KotoStream's remote engine (`window.__kotoTvBack()`).

**Build from source:**
```powershell
cd android-tv
.\gradlew.bat assembleRelease
```

### 2. `android-mobile/` — Dedicated Android Mobile App (`com.kotostream.app`)
- Fullscreen video orientation handling, Picture-in-Picture (`onUserLeaveHint` auto-enter while watching), system edge-to-edge bar padding, and persistent cookies/history.

**Build from source:**
```powershell
cd android-mobile
.\gradlew.bat assembleRelease
```

### 3. `windows/` — Dedicated Windows Desktop App (`KotoStream-Windows-x64.exe`)
- Zero-dependency build using Windows built-in `.NET Framework 4.x` (`csc.exe`) and `Microsoft.Web.WebView2` (`v1.0.2903.40`) embedded inside a single self-extracting executable (`~886 KB`).
- **Shortcuts inside Windows App:**
  - `F11`: Toggle Borderless Fullscreen
  - `Ctrl + Shift + T` (or launch with `KotoStream-Windows-x64.exe --tv`): Toggle **10-foot TV App Mode**
  - `F5`: Reload

**Build from source (Windows 10/11):**
```powershell
cd windows
.\build.ps1
```
