# WhatWidget — Widgets List

← [Back to README](README.md)

All widgets are rendered natively in ColorOS & OxygenOS (16 / 17)'s lock screen pipeline with **Stock Glass**, **Pure Frosted Blur**, or **Solid Color** backgrounds, and support **Default** squircle or **Circle / Pill** shapes. Gradient-enabled widgets also support a **Custom Gradient** editor (2–6 draggable color stops, presets, and RGB picker).

## Weather Complications
### Temparature

- **Temperature (1×1)**: Open-gauge complication showing live temperature, today's low–high gradient bar with an indicator dot, and a weather condition icon (`°C`/`°F`, degree symbol toggle, gauge color options). Tap on lock screen to unlock and open Weather.

### Sun
  
- **Sun Path (1×1)**: Solar-path wave graph tracking the real sun position across the horizon using ColorOS Weather's sunrise & sunset times, with an optional inset Day (blue sky) / Night (starry sky) backdrop, upcoming sunrise/sunset time toggle (no AM/PM), and independent custom colors for the wave, sun dot, and time.
- **Sun Map (2×1)**: World day/night terminator map with smooth twilight shading, automatic Light/Dark theme switching based on daylight at your location, a breathing green location beacon, and an optional subsolar sun marker.

### Wind

- **Wind Ring (1×1)**: Full circular gauge with centered wind speed and an overhanging white heading dot—supports classic Orange, speed-mapped Wind Level colors, or a Custom ring color.
- **Wind Comet (1×1)**: Tapered speed-colored comet arc streaming into an overhanging white heading dot.
- **Wind Dial (1×1)**: 36-tick compass bezel whose dashes fade smoothly to transparent at 130° away from the wind heading, with an orbiting speed-colored pointer.

## System Info

- **CPU (1×1)**: Open-gauge processor load complication (`0%`–`100%`) with a green-to-red load gradient bar, overhanging indicator dot, `%` symbol toggle, gauge bar color modes (**Load Gradient**, **Follow Icon**, **Custom**), and an IC chip icon in the bottom gauge opening. Tap on lock screen to unlock and open Phone Manager (or About Device).
- **RAM (1×1)**: Open-gauge memory usage complication (`0%`–`100%`) with a green-to-red load gradient bar, overhanging indicator dot, `%` symbol toggle, gauge bar color modes, and a DIMM RAM stick icon. Tap on lock screen to unlock and open Phone Manager (or About Device).
- **Storage (1×1)**: Open-gauge internal storage usage complication (`0%`–`100%`) with a green-to-red load gradient bar, overhanging indicator dot, `%` symbol toggle, gauge bar color modes, and a hard drive icon. Tap on lock screen to unlock and open Storage settings.
- **Battery Time (2×1)**: Wide complication displaying the phone's OS-calculated remaining battery duration (`14h 25m` or `1d 4h`), live battery percentage, battery icon, and capsule level bar. Automatically switches to estimated time until full with a lightning icon while charging, and switches to a **Dual-Device** layout (**Dual Gauges** or **Inline Bars**) showing Phone + connected Bluetooth headphones/earbuds battery side by side whenever audio accessories are connected. Supports configurable time format, status subtitle toggle, and bar color modes (**Battery Level**, **Follow Text**, **Custom Color**, **Gradient**). Tap on lock screen to unlock and open Battery settings.

## Utility & Test

- **Wallet (1×1)**: Quick-launch shortcut that prompts fingerprint/PIN unlock and opens Google Wallet—supports **Monochrome**, **Color Cards**, and **Gradient** icon styles, plus independent **Top Card Color** options (**Match Card**, **Custom Color**, or **Gradient**) with optional **Custom Darkness / Opacity** sliders.
- **Year Progress (2×1)**: Progress complication tracking the **Year**, **Month**, **Week**, or **Day** across three styles (**Dot Matrix**, **Vertical Ticks**, and **Progress Bar**), with configurable title format, metric (percent, elapsed, or remaining), subtitle, and custom fill/track colors. Tap on lock screen to unlock and open Calendar.
- **Flashlight (1×1)**: Tap directly on the lock screen to toggle the rear LED flashlight without unlocking—supports System brightness or multi-step Cycle brightness with an optional 3-second quick-off toggle.
- **Brightness (1×1 → 1×2 / 2×1)**: Sun outline icon whose inner fill reflects live screen brightness. Tap directly on the lock screen (no unlock needed) to expand into a Control Center-style pill slider framed in native glass, flick in any direction to expand in that direction without changing the level, or drag and hold to expand and scrub smoothly in one gesture. Supports smart auto-direction (up at top, down at bottom, left/right into open space in the middle) and optional auto-collapse.
- **Sound Mode (1×1 → 1×2 / 2×1)**: Ringer state complication (**Sound**, **Vibrate**, **Silent**). Tap directly on the lock screen (no unlock needed) to expand into a full-pill Control Center sliding selector with iOS-style rubber-band & spring wiggle physics, animated selection icons, pull-past-end-to-dismiss, smart auto-direction, and optional auto-collapse. Also supports quick flick-to-expand in any direction or drag-and-hold scrubbing directly from the `1×1` card.
  - **Swipe-to-DND**: When expanded, swipe toward either long side (left/right when `1×2` vertical, up/down when `2×1` horizontal) to pull a progressive frosted-blur-to-solid purple cover over the inner pill track with a smoothly feathered leading edge and rigidly sliding crescent moon, toggling Do Not Disturb without unlocking. Swipe toward either long side again to peel it away.
  - **1×1 DND Icon Style**: Choose between **Icon Only** or **Circle Fill** (a solid colored circle background behind the crescent moon).
  - **8-Color Customization**: Customize **Selector Icons**, **Dark Track** (with opacity), **Selector Pill**, **Selected Icon**, **DND Cover**, **DND Cover Icon**, **1×1 DND Circle Background**, and **1×1 DND Icon**, with a one-tap **Reset** button.
- **Custom Text (2×1)**: Customizable glass text card on your lock screen.
