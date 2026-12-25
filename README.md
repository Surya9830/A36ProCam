# A36 ProCam α (v2.0.0-alpha)

Sony Alpha / FX3-inspired native Android Pro Camera (`Kotlin` + `Jetpack Compose` + `Camera2` + `CameraX Extensions`) tuned specifically for the **Samsung Galaxy A36 5G** (`SM-A366`, Snapdragon 6 Gen 3, Android 15 / One UI 7+).

## What's New in v2.0.0-alpha
- **Open Gate (`OG 4:3`) Full-Sensor Video Recording**
  - Dynamically probes every true 4:3 video resolution exposed for `MediaRecorder` on each lens and records full sensor height instead of cropping to 16:9.
  - Overlay selectable **Open Gate Frame Guides**: `16:9`, `2.39:1` Cinema Anamorphic, or `9:16` Vertical Reels/Shorts.
- **Ultra Wide Video Noise Fix & Per-Lens Quality Tuning**
  - Forces **`NOISE_REDUCTION_MODE_HIGH_QUALITY`**, **`HOT_PIXEL_MODE_HIGH_QUALITY`**, **`SHADING_MODE_HIGH_QUALITY`**, and **`COLOR_CORRECTION_MODE_HIGH_QUALITY`** during **video recording and preview** (not just still photos!).
  - **UW Low-Noise Mode** (ON by default): applies HQ denoise with restrained edge sharpening (`EDGE_MODE_FAST` to prevent crunchy grain halos) and caps Ultra Wide/Macro video at an adaptive **30p** shutter budget so the 8MP GC08A3 gathers more light per frame instead of spiking ISO noise.
  - **50Hz / 60Hz / Auto Anti-Banding** (`50Hz` default for India AC lighting) to eliminate indoor flicker bands.
  - HEVC encoding bitrate up to **`120 Mbps`**, plus live **`HIGH ISO NR`** and **`SLOW SHUTTER`** EVF warning chips.
- **Blur Fix Burst (`BF+`) + Chroma/Luma Denoise**
  - Captures a fast 4-frame burst, scores every frame with **Laplacian variance sharpness**, discards blurry frames, aligns & stacks the sharpest frames, applies **edge-preserving chroma + mild luma denoise**, and finishes with noise-gated unsharp sharpening.
- **Sony Creative Looks** (`ST`, `PT`, `NT`, `VV`, `FL`, `BW`, `LOG`)
  - Hardware `TonemapCurve` (when supported) + software grading for computational HDR+/Night/BlurFix shots.
- **Authentic Sony Alpha / FX3 UI**
  - Top EVF status strip (`[M] / [OG 4:3] / [NR++] / [BF+] / [HLG] / [STBY | ● REC] / DISP / MENU`).
  - Bottom single-line **LCD Exposure Strip** (`SS | F1.8 | ISO | EV | WB | AF | LOOK | AE-L`) with expandable **ticked ruler control wheel & Sony Orange center needle**.
  - Iconic **2×6 `Fn` Quick Menu**, color-coded **left-rail tabbed `MENU`**, `DISP` modes (`FULL` / `INFO` / `CLEAN`), **CH1/CH2 dual audio meters**, **`S&Q` Slow-Mo mode**, focal-length prime lens badges (`16mm / 25mm / 50mm / MAC`), and physical **`PLAY | Fn | Shutter | C1 (Probe) | FLIP`** deck.

## Samsung Galaxy A36 5G Hardware Mapping
| Lens | Sensor / Specs | Notes |
| --- | --- | --- |
| **16mm (0.6x)** | GalaxyCore GC08A3, 8MP, f/2.2 (`ID 2 / 58`) | UW Low-Noise video tuned (JPG/HEIC/Open Gate/Video; Samsung locks RAW) |
| **25mm (1x)** | Sony IMX882, 50MP, f/1.8, PDAF, OIS (`ID 0 / 23 / 56`) | Full 50MP or 12.5MP, **RAW DNG**, OIS, Open Gate 4:3, HLG10 |
| **50mm (2x)** | Virtual 2x crop backed by IMX882 | Quick portrait/street framing pill |
| **MAC** | GalaxyCore GC05A3, 5MP, f/2.4 (`ID 60`) | Close-up lens with Focus Peaking & RAW DNG support |
| **SELFIE** | GalaxyCore GC12A2, 12MP, f/2.2 (`ID 1 / 3`) | 4K@30 / 1080p@30, 10-bit HLG10 video, mirror toggle |

## Download & Install
- **Direct APK:** [A36ProCam-v2.0.0-alpha-debug.apk](https://github.com/Surya9830/A36ProCam/raw/apk-release/A36ProCam-v2.0.0-alpha-debug.apk)
- **USB Debug Install:**
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```
- Installs cleanly **over v1.0.0** (`versionCode 2`).
