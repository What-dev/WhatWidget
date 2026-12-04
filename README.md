# WhatWidget

Custom lock screen widgets and lock screen enhancements for **ColorOS 17** (Android 17 / API 37), powered by LSPosed (`libxposed` API 102). Widgets render with ColorOS's native frosted glass blur, dynamic wallpaper tinting, and contour glow—configured through a native **[suqi8/coui](https://github.com/suqi8/coui)** Liquid Glass UI.

## Widgets

- **Temperature (1×1)**: Open-gauge complication showing live temperature, today's low–high gradient bar with indicator dot, and weather icon (`°C`/`°F`, degree symbol toggle, gauge color options). Tap on lock screen to unlock and open Weather.
- **Sun Path (1×1)**: Solar-path wave graph tracking the real sun position across the horizon using ColorOS Weather's sunrise & sunset times, with an optional inset Day (blue sky) / Night (starry sky) backdrop, upcoming sunrise/sunset time toggle, and independent custom colors for the wave, sun dot, and time.
- **Sun Map (2×1)**: World day/night terminator map with smooth twilight shading, automatic Light/Dark theme switching based on daylight at your location, a breathing green location beacon, and an optional subsolar sun marker.
- **Wind Ring (1×1)**: Full circular gauge with centered wind speed and an overhanging white heading dot—supports classic Orange, speed-mapped Wind Level colors, or a Custom ring color.
- **Wind Comet (1×1)**: Tapered speed-colored comet arc streaming into an overhanging white heading dot.
- **Wind Dial (1×1)**: 36-tick compass bezel whose dashes fade smoothly to transparent at 130° away from the wind heading, with an orbiting speed-colored pointer.
- **Flashlight (1×1)**: Tap directly on the lock screen to toggle the rear LED flashlight without unlocking—supports System brightness or multi-step Cycle brightness with an optional 3-second quick-off toggle.
- **Custom Text (2×1)**: Customizable glass text card on your lock screen.

## Additional Features

- **Flexible Appearance (Global + Per-Widget + All Other Widgets)**:
  - Choose **Stock ColorOS Glass** (dynamic wallpaper tint + contour glow), **Pure Frosted Blur**, or **Solid Color** (with RGBA picker).
  - Switch between **Default** squircle and **Circle / Pill** card shapes globally, per widget, or across stock & third-party lock screen widgets.
- **Lock Screen Press & Hold Menu**: Press and hold empty space on the lock screen to open ColorOS's native tap-and-hold popup menu right where you pressed, unlock via fingerprint/PIN, and jump straight to **Home screen & Style** settings.
- **Live Interactive Previews**: Tap any widget in the preview banner to cycle live sample states (day/night, wind speeds, temperatures, torch levels).

## Requirements

- Rooted OPPO / OnePlus / realme device running **ColorOS 17** (Android 17 / API 37)
- LSPosed supporting **libxposed API 102**
- Stock `com.oplus.keyguard.style.widgets` and `com.nearme.instant.platform` packages intact

## Setup

1. Download and install the APK from [Releases](https://github.com/What-dev/WhatWidget/releases).
2. Open **LSPosed**, enable **WhatWidget**, and check **System UI** (`com.android.systemui`) and **Wallpapers & Style** (`com.oplus.wallpapers`) in its scope.
3. Reboot (or use **Restart System UI** in the General tab).
4. Long-press the lock screen → **Home screen & Style** → tap the widget area → open **WhatWidget** and add any widget.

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

- **[immorgue/immo.yamada](https://github.com/immorgue/immo.yamada)** — Pioneered open-source custom lock screen widget injection into ColorOS 17's `com.oplus.keyguard.style.widgets` / Pantanal pipeline and documented the hook architecture.
- **[suqi8/coui](https://github.com/suqi8/coui)** — ColorOS Compose Multiplatform UI components and Liquid Glass blur effects.
- **[libxposed](https://github.com/libxposed)** — Modern Xposed API 102 (`api` and `service`).
- **AI-Assisted Development** — Built collaboratively using AI coding agents alongside on-device ColorOS 17 reverse engineering and testing.

## License

Licensed under the [MIT License](LICENSE).
