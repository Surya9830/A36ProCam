# A36 ProCam α Studio (Windows 10 / 11 Companion)

Turn your **Samsung Galaxy A36 5G** into a full-control, cinema-grade **USB Webcam** where **all heavy post-processing runs on your Windows laptop**.

## Zero-Debugging USB Setup (Plug & Play)
1. **Install Prerequisites on Windows 10/11:**
   - **Python 3.10–3.12** (check *"Add Python to PATH"* during install).
   - **OBS Studio** (gives you the free `OBS Virtual Camera` driver so Zoom, Google Meet, Microsoft Teams, Discord, etc. see your processed A36 feed).
   - *(Optional for Phone Mic → Laptop Virtual Mic):* **VB-Audio Virtual Cable** (`CABLE Input`).
2. **Run Installer:** Double-click `install_windows.bat` inside `A36Studio/`.
3. **Connect Your Samsung Galaxy A36 via USB:**
   - Plug the USB cable between your Galaxy A36 and Windows laptop.
   - Open **A36 ProCam α** on your phone → select **`USB CAM`** mode on the mode dial.
   - Tap **`TETHER`** on the phone banner → turn **USB tethering ON** *(zero USB debugging required!)*.
4. **Launch Studio:** Double-click `run_studio.bat` on Windows.
   - The Studio app **auto-discovers** your Galaxy A36 over USB Tethering (usually `192.168.42.129`).
   - Click **`CONNECT USB`**, then click **`START VIRTUAL CAM`**.
   - In Zoom / Meet / Teams / Discord / OBS, pick **`OBS Virtual Camera`** (and **`CABLE Output`** for mic if using VB-Cable).

## Features Running 100% on Your Laptop
- **Temporal + Bilateral Chroma Denoise:** Eliminates 8MP Ultra Wide & low-light video grain in real time with motion-gated anti-ghosting.
- **Color Grading & `.CUBE` 3D LUTs:** Load any film/cinema `.cube` LUT, toggle `S-Log -> Rec.709`, tweak Exposure, Contrast, Highlights, Shadows, Saturation, Temp & Tint.
- **Clarity / Deblur & Deflicker:** Noise-gated edge sharpening and indoor 50Hz/60Hz LED flicker smoothing.
- **AI Background Blur / Virtual BG:** MediaPipe person segmentation with bokeh blur, chroma green, or custom background image.
- **Open Gate 4:3 Cropping:** Record full-sensor `OG 4:3` from your A36 and frame `16:9`, `9:16` Vertical, or `2.39:1` Cinema right on Windows!
- **Full Remote Camera Control:** Switch lenses (`16mm / 25mm / 50mm / MAC / Selfie`), ISO, Shutter Speed, EV, Manual Focus, White Balance Kelvin, Creative Looks, NR Fix, UW Low-Noise, OIS/EIS, Torch, Zoom, and **OLED Dim Thermal Saver**.
- **Pro Audio Routing:** 48 kHz phone mic stream with **80 Hz High-Pass Rumble Filter**, **Noise Gate**, **Soft Limiter/Gain**, routed directly to **VB-Cable**.
