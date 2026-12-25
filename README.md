# A36 ProCam α (v3.0.0-alpha) — Galaxy A36 Camera + USB Webcam Studio

Sony Alpha / FX3-inspired native Android Pro Camera (`Kotlin` + `Jetpack Compose` + `Camera2` + `CameraX Extensions`) **plus** a plug-and-play **Windows 10/11 USB Webcam & Real-Time Post-Processing Studio** (`A36Studio/`).

## Quick Downloads (v3.0.0-alpha)
- **Android APK (Samsung Galaxy A36 5G):** [A36ProCam-v3.0.0-alpha-debug.apk](https://github.com/Surya9830/A36ProCam/raw/apk-release/A36ProCam-v3.0.0-alpha-debug.apk) *(installs cleanly right over v2.0.0 / v1.0.0)*
- **Windows 10/11 Studio App:** [A36Studio-Windows.zip](https://github.com/Surya9830/A36ProCam/raw/apk-release/A36Studio-Windows.zip) *(extract & run `install_windows.bat` → `run_studio.bat`)*

## New in v3.0.0-alpha: Plug-and-Play USB Webcam + Laptop Processing
- **Zero USB Debugging Required:** Plug your Galaxy A36 into your Windows 10/11 laptop, switch **A36 ProCam α** to **`USB CAM`**, tap **`TETHER`**, and enable **USB tethering**.
- **Auto-Discovery:** UDP beacon (`:5861`) lets **A36 Studio** detect your phone instantly over USB Tethering.
- **Clean Hardware Feed:** Direct `MediaCodec` Surface encoder streaming clean **H.264 / H.265** Annex-B (`:5858`) up to **4K@30 / 1080p@60 / Open Gate `4:3`** + **48 kHz PCM Phone Mic** (`:5859`) + **JSON-lines Full Control Server** (`:5860`).
- **Full Remote Control from Laptop:** Switch lenses (`16mm / 25mm / 50mm / MAC / Selfie`), ISO, Shutter, EV, AF/MF focus, Tap-to-Focus, WB Kelvin, Open Gate `4:3`, NR Fix, UW Clean, Anti-Banding, Creative Looks, OIS/EIS, Torch, Zoom & **OLED Dim Thermal Saver**.
- **100% Laptop Real-Time Post-Processing:**
  - **Temporal Motion-Adaptive Denoise** + **Bilateral Chroma NR** (makes Ultra Wide & low-light video look cinema-clean)
  - **3D `.CUBE` LUT Loader** + **`S-Log → Rec.709`** + Exposure/Contrast/Highlights/Shadows/Saturation/Temp/Tint grading
  - **Deflicker** + **Noise-Gated Clarity/Sharpening** + **Before/After Split Compare**
  - **AI Background Blur / Chroma Green / Custom Image** (MediaPipe Selfie Segmentation)
  - **Pro Mic Routing:** 80 Hz High-Pass Rumble Filter + Noise Gate + Limiter/Gain → **VB-Cable Virtual Mic**
  - **Virtual Webcam Output:** `pyvirtualcam` → **OBS Virtual Camera** (works in Zoom, Google Meet, Microsoft Teams, Discord, OBS).

See [`A36Studio/README_WINDOWS.md`](A36Studio/README_WINDOWS.md) for full Windows setup instructions.

## Core Phone Features (from v2.0.0)
- **Open Gate (`OG 4:3`)** full-sensor video recording with `16:9` / `2.39:1` / `9:16` frame guides
- **Ultra Wide Video Noise Fix** (always-on `HIGH_QUALITY` NR/hot-pixel/shading/color correction + restrained sharpening + adaptive `30p` shutter budget + `50Hz` anti-banding + up to `120 Mbps` HEVC)
- **Blur Fix Burst (`BF+`)** (Laplacian sharpness ranking, blurry-frame rejection, aligned stack, chroma/luma denoise & unsharp deblur)
- **Sony Creative Looks** (`ST`, `PT`, `NT`, `VV`, `FL`, `BW`, `LOG`)
- **Authentic Sony Alpha / FX3 UI** (top EVF strip, bottom `SS | F1.8 | ISO | EV | WB | AF | LOOK | AE-L` LCD bar with ticked ruler dial, 2×6 `Fn` quick menu, color-coded tabbed `MENU`, `DISP` modes, `S&Q`, CH1/CH2 audio bars, `PLAY / Fn / Shutter / C1 / FLIP` deck).
