# Patches

> Generated from `patches-list.json` — **v1.3.0** (`main`) · **12 patches** across **2 apps** · back to [README](README.md)

---

## Creators' App (jp.co.sony.ips.portalapp)

**Supported versions:** `3.6.2`

| Patch | Details |
|---|---|
| **Bluetooth-only location access** | Restricts location access and location-gated Wi-Fi/cell queries to when a camera is actively connected via Bluetooth, and stops location polling on disconnect. |
| **Enable HEIF image transfer** | Allows transferring 10-bit HEIF (.HIF) images and Remote Shooting HEIF postviews on Android devices. |

---

## Sync (com.laurencedawson.reddit_sync)

**Supported versions:** `v23.06.30-13:39`

| Patch | Details |
|---|---|
| **Dual-pane split ratio** | Adds a "Dual pane split ratio" option in Tablet settings (40/60, 45/55, 50/50, 55/45, 60/40, or align divider to center crease). |
| **Fix foldable window metrics** | Replaces deprecated Display.getWidth()/getHeight() with WindowMetrics bounds on Android 11+ for accurate foldable and multi-window sizing. |
| **Foldable columns** | Adds a "Columns (unfolded)" option for Cards view in portrait mode on foldable devices. |
| **Hinge-aware tablet mode** | Drives Sync's foldable tablet mode with the hinge angle sensor and adds a "Dual pane (unfolded)" toggle in Tablet settings. |
| **Tabletop media mode** | Moves media to the top half of the screen when the foldable is half-folded (60°–140°). |
| **Unfolded bottom sheets** | Adds unfolded bottom sheet width and tap-side anchoring options in Foldable settings (works with or without Tablet mode). |
| **Unfolded font size** | Adds a "Base font size (unfolded)" option in General settings for foldable devices. |
| **Unfolded landscape columns** | Adds a "Columns (unfolded landscape)" option for Cards view on foldable devices. |
| **Unfolded media layout** | Adds unfolded gallery grid column count (Media settings) and card preview max height (Cards settings) options. |
| **Unfolded view type** | Adds a "View type (unfolded)" option in Posts settings to switch view mode automatically when unfolded. |

---
