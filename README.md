# WhatWidget

Custom lock screen widgets and enhancements for **ColorOS & OxygenOS 16 / 17** (Android 16–17), powered by LSPosed (`libxposed` API 102).

> [!IMPORTANT]
>Instantweb Service Framework Required!! >Download from APKMirror if you do not >have.

## Features

- **Custom Lock Screen Widgets** — Weather, sun, wind, system info, battery, progress, and quick utility widgets rendered with native ColorOS glass. **[View Widgets List →](WIDGETS.md)**
- **Resizable Widget Container** — Drag the corner handle in **Wallpapers & Style** or set custom grid sizes (`1×1`–`6×6`) per clock or globally.
- **Custom Appearance & Shapes** — Switch between Stock Glass, Pure Frosted Blur, or Solid Color and Default or Circle/Pill shapes globally, per widget, or across stock/third-party widgets.
- **Lock Screen Press & Hold Menu** — Long-press empty space on the lock screen to open ColorOS's native menu and jump to **Home screen & Style**.
- **In-App Controls** — Live interactive widget previews, built-in GitHub update checker, and quick root restart for System UI / Wallpapers & Style.

## Requirements

- Rooted OPPO / OnePlus / realme device on **ColorOS or OxygenOS 16 / 17** (Android 16–17)
- LSPosed supporting **libxposed API 102**
- Stock `com.oplus.keyguard.style.widgets` and `com.nearme.instant.platform` packages intact

## Setup

1. Install the APK from [Releases](https://github.com/What-dev/WhatWidget/releases).
2. *(Optional)* Grant root access for the in-app System UI / Wallpapers restart menu.
3. Enable **WhatWidget** in LSPosed and scope **System UI** (`com.android.systemui`) and **Wallpapers & Style** (`com.oplus.wallpapers`).
4. Reboot or restart System UI and Wallpapers & Style.
5. Long-press the lock screen → **Home screen & Style** → tap the widget area → add widgets under **WhatWidget**.

## Build from Source

Requires JDK 21 and Android SDK Platform 37:

```bash
./gradlew assembleDebug    # debug build
./gradlew assembleRelease  # R8 minified release build
```

## Credits

- **[immorgue/immo.yamada](https://github.com/immorgue/immo.yamada)** — Native ColorOS widget hook reference.
- **[suqi8/coui](https://github.com/suqi8/coui)** — ColorOS Compose UI components and Liquid Glass effects.
- **[libxposed](https://github.com/libxposed)** — Modern Xposed API 102.
- **AI-Assisted Development** — Built with AI coding agents alongside on-device ColorOS 17 reverse engineering and testing.

## License

[MIT License](LICENSE)
