# A36 ProCam

Native Android camera app (`Kotlin` + `Jetpack Compose` + `Camera2` + `CameraX Extensions`) engineered specifically to unlock the maximum photo and video capabilities of the **Samsung Galaxy A36 5G** (`SM-A366`, Snapdragon 6 Gen 3, Android 15 / One UI 7+).

## Samsung Galaxy A36 5G Hardware Mapping
| Lens | Sensor / Specs | Features in A36 ProCam |
| --- | --- | --- |
| **1x Wide Main** | Sony IMX882, 50MP, f/1.8, PDAF, OIS (`ID 0 / 23 / 56`) | **12.5MP binned & Full 50MP**, **RAW / RAW+JPG (DNG)**, OIS, Manual ISO/Shutter/MF/WB |
| **2x Crop** | Virtual 2x crop backed by IMX882 | Quick crisp 2x framing pill with pinch zoom up to hardware max |
| **0.6x Ultra Wide** | GalaxyCore GC08A3, 8MP, f/2.2 (`ID 2 / 58`) | Max-quality JPG/HEIC, Video, HDR+/Night stack (auto-notifies where Samsung locks RAW) |
| **Macro** | GalaxyCore GC05A3, 5MP, f/2.4 (`ID 60`) | Direct Macro ID switch, Focus Peaking, **RAW DNG** support when exposed |
| **Front Selfie** | GalaxyCore GC12A2, 12MP, f/2.2 (`ID 1 / 3`) | 4K@30 / 1080p@30, **10-bit HLG HDR video**, mirror toggle, vendor Portrait/Retouch |

> **Samsung Camera2 API note:** Samsung One UI marks some Galaxy A36 lenses as `LIMITED`, locks `RAW` on the Ultra Wide and Front sensors, and may hide auxiliary IDs (`56`, `58`, `60`) from `cameraIdList`. A36 ProCam safely probes both standard and hidden Samsung aux IDs, shows a live **Camera2 & Sensor Probe** report (memory chip icon in the top bar), and automatically falls back cleanly without crashing.

## Features
- **Max Quality ISP Flags** (`EDGE_MODE`, `NOISE_REDUCTION_MODE`, `COLOR_CORRECTION_MODE`, `TONEMAP_MODE`, `HOT_PIXEL_MODE`, `SHADING_MODE` all set to `HIGH_QUALITY`), **JPEG Q100**, **HEIC**, **RAW (DNG)**, and **RAW+JPG** pairing.
- **Pro Manual Controls**: ISO, Shutter Speed (`1/12000s`–`30s` capped to device range), EV compensation, Manual Focus (`AF-C` / `AF-S` / `MF`), White Balance presets + **Kelvin slider** (`2200K–9500K` via `RggbChannelVector`), Tap-to-Focus/Meter, and AE/AF Lock.
- **Computational HDR+ & Night Mode**:
  - **HDR+**: Captures 3 or 5 exposure-bracketed frames, aligns handheld shift, and fuses highlights/shadows using Mertens-style well-exposedness weighting + subtle tone curve & noise-gated unsharp sharpening.
  - **Night**: Captures 3, 5, or 7 frames with OIS, aligns shifts, merges with motion/ghost rejection, lifts shadows gently, and sharpens micro-detail.
  - Toggle **Prefer Samsung ISP Extensions** in Settings to switch between our custom stacker and Samsung's vendor CameraX extensions (`HDR`, `NIGHT`, `BOKEH`, `FACE_RETOUCH`).
- **Pro Video**:
  - **4K@30fps**, **1080p@60fps**, **1080p@30fps**, **720p@60fps**, plus **High-Speed Slow-Mo** (`createConstrainedHighSpeedCaptureSession`) when exposed by the sensor.
  - **10-bit HDR (`HLG10` / `HEVC Main10HDR10`)** toggle when supported on API 33+.
  - Selectable high bitrate (`35 / 60 / 85 / 100 Mbps`), independent **OIS** & **Gyro-EIS / Preview Stabilization** toggles, Pause/Resume, live audio level meter, and still **Snapshot during recording**.
- **Pro Viewfinder Overlays** (pure OLED `#000000` theme):
  - Live **RGB + Luminance Histogram** with clip warning
  - Real-time Sobel **Focus Peaking** (Gold / Red / Cyan / Green)
  - **Zebra Stripes** (`≥95%` overexposure warning)
  - Composition Grid (`3×3`, `4×4`, Golden Ratio) & **Virtual Horizon Spirit Level**
- **Built-in Gallery & Diagnostics**:
  - MediaStore saving to `DCIM/A36ProCam`
  - Pinch-to-zoom viewer, **EXIF inspector**, `RAW`/`VIDEO` badges, Share & Delete
  - **Volume Up/Down** physical shutter support & self-timer (`3s / 10s`)
  - Live **Camera2 & Sensor Probe** listing every discovered lens, hardware level, RAW/RAW10, OIS/EIS, HLG10, 50MP high-res, slow-mo profiles, and direct tap-to-switch Camera ID selection.

## Build & Install
Built APK: `app/build/outputs/apk/debug/app-debug.apk`

Install over USB debugging:
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
Or copy `app-debug.apk` to your Galaxy A36 and open it to sideload (allow "Install unknown apps").

To rebuild from source:
```bash
gradle assembleDebug --no-daemon
```
