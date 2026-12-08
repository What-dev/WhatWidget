# WhatWidget

Custom lock screen widgets and lock screen enhancements for **ColorOS & OxygenOS 16 / 17** (Android 16–17 / API 36–37), powered by LSPosed (`libxposed` API 102). Widgets render with ColorOS's native frosted glass blur, dynamic wallpaper tinting, and contour glow—configured through a native **[suqi8/coui](https://github.com/suqi8/coui)** Liquid Glass UI.

## Widgets

WhatWidget includes custom lock screen widgets for weather, sun tracking, wind, system info (CPU, RAM, storage, battery time), time progress, and quick utilities. **[View full Widgets List →](WIDGETS.md)**

## Additional Features

- **Flexible Appearance (Global + Per-Widget + All Other Widgets)**:
  - Choose **Stock ColorOS Glass** (dynamic wallpaper tint + contour glow), **Pure Frosted Blur**, or **Solid Color** (with RGBA picker).
  - Switch between **Default** squircle and **Circle / Pill** card shapes globally, per widget, or across stock & third-party lock screen widgets.
- **Resizable Lock Screen Widget Container**: Drag the corner handle in **Wallpapers & Style** or set custom per-clock (or **All Clocks**) grid dimensions (`1×1` up to `6×6`) from the **General** tab *(ColorOS 17)*.
- **Lock Screen Press & Hold Menu**: Press and hold empty space on the lock screen to open ColorOS's native tap-and-hold popup menu right where you pressed, unlock via fingerprint/PIN, and jump straight to **Home screen & Style** settings.
- **In-App Update Checker**: Automatically checks GitHub Releases on launch and notifies you when a new version is available, with one-tap download & standard Android package installation from the **About** tab.
- **Live Interactive Previews**: Tap any widget in the preview banner to cycle live sample states (day/night, wind speeds, temperatures, CPU/RAM/storage load, battery charging/remaining, torch levels).
- **Floating Quick-Restart Menu**: Expandable top-right restart button (with root) to quickly restart **System UI** or **Wallpapers & Style** after changing hooks or layouts.

## Requirements

- Rooted OPPO / OnePlus / realme device running **ColorOS or OxygenOS 16 / 17** (Android 16–17 / API 36–37)
- LSPosed supporting **libxposed API 102**
- Stock `com.oplus.keyguard.style.widgets` and `com.nearme.instant.platform` packages intact

## Setup

1. Download and install the APK from [Releases](https://github.com/What-dev/WhatWidget/releases).
2. (Optional) Give WhatWidget root access via your Root Manager for SystemUI restart button functionality
3. Open **LSPosed**, enable **WhatWidget**, and check **System UI** (`com.android.systemui`) and **Wallpapers & Style** (`com.oplus.wallpapers`) in its scope.
4. Reboot (or use the top-right **Restart** button to restart **System UI** / **Wallpapers & Style**).
5. Long-press the lock screen → **Home screen & Style** → tap the widget area → open **WhatWidget** and add any widget.

## Build from Source

Requires JDK 21 and Android SDK Platform 37:

```bash
./gradlew assembleDebug
```

Release build (R8 minified):

```bash
./gradlew assembleRelease
```

## Credits & Acknowledgments

- **[immorgue/immo.yamada](https://github.com/immorgue/immo.yamada)** — Used hooks from Yamada to add native widgets, couldn't have done anything without the hooks.
- **[suqi8/coui](https://github.com/suqi8/coui)** — ColorOS Compose Multiplatform UI components and Liquid Glass blur effects.
- **[libxposed](https://github.com/libxposed)** — Modern Xposed API 102 (`api` and `service`).
- **AI-Assisted Development** — Built using AI coding agents alongside on-device ColorOS 17 reverse engineering and testing.

## License

Licensed under the [MIT License](LICENSE).
