"""
A36 ProCam Studio — Windows 10/11 Desktop Companion for Samsung Galaxy A36 5G.

Features:
- Plug-and-play USB Tethering auto-discovery (no USB debugging required!)
- Full bidirectional remote camera control (lenses 16/25/50/MAC/Selfie, ISO, Shutter, EV,
  AF/MF focus, WB Kelvin, Open Gate 4:3, Creative Looks, NR Fix, UW Low-Noise, OIS/EIS, Torch, OLED Dim)
- Real-time laptop post-processing (Motion-adaptive Temporal Denoise, Bilateral Chroma NR,
  Deflicker, S-Log->Rec.709, Color Grading, 3D .CUBE LUTs, Clarity/Deblur, AI Background Blur/Chroma)
- Pro Phone Mic Audio routing + 80Hz High-Pass Filter + Noise Gate + Gain -> VB-Cable Virtual Mic
- Virtual Webcam output via pyvirtualcam (OBS Virtual Camera / Unity Capture) for Zoom, Meet, Teams, Discord, OBS!
"""

from __future__ import annotations

import sys
import time
from typing import Optional

import cv2
import numpy as np
from PySide6.QtCore import Qt, QTimer, Signal, QObject
from PySide6.QtGui import QImage, QPixmap
from PySide6.QtWidgets import (
    QApplication,
    QCheckBox,
    QComboBox,
    QFileDialog,
    QFormLayout,
    QGroupBox,
    QHBoxLayout,
    QLabel,
    QLineEdit,
    QMainWindow,
    QProgressBar,
    QPushButton,
    QSlider,
    QTabWidget,
    QVBoxLayout,
    QWidget,
)

from processing import PostProcessor, ProcessingParams
from transport import AudioStreamClient, ControlClient, DiscoveryListener, VideoStreamClient

try:
    import pyvirtualcam  # type: ignore
    _HAS_VCAM = True
except Exception:
    pyvirtualcam = None
    _HAS_VCAM = False


SONY_STYLE = """
QMainWindow, QWidget {
    background-color: #090A0D;
    color: #F3F4F6;
    font-family: 'Segoe UI', 'Consolas', sans-serif;
    font-size: 12px;
}
QGroupBox {
    border: 1px solid #262A33;
    border-radius: 4px;
    margin-top: 8px;
    padding-top: 8px;
    font-weight: bold;
    color: #FF6A00;
}
QGroupBox::title {
    subcontrol-origin: margin;
    left: 8px;
    padding: 0 4px;
}
QPushButton {
    background-color: #161920;
    border: 1px solid #303542;
    border-radius: 3px;
    padding: 6px 10px;
    color: #FFFFFF;
    font-weight: 600;
}
QPushButton:hover { border-color: #FF6A00; }
QPushButton:checked { background-color: #FF6A00; color: #000000; border-color: #FF6A00; }
QPushButton#primaryBtn {
    background-color: #FF6A00;
    color: #000000;
    border: 1px solid #FF6A00;
    font-weight: bold;
}
QPushButton#liveBtn {
    background-color: #16A34A;
    color: #FFFFFF;
    border: 1px solid #16A34A;
    font-weight: bold;
}
QLineEdit, QComboBox {
    background-color: #12141A;
    border: 1px solid #2D323E;
    border-radius: 3px;
    padding: 4px 6px;
    color: #FFFFFF;
}
QTabWidget::pane {
    border: 1px solid #262A33;
    background-color: #0D0F14;
}
QTabBar::tab {
    background: #13161C;
    border: 1px solid #262A33;
    padding: 6px 10px;
    color: #9CA3AF;
    font-weight: 600;
}
QTabBar::tab:selected {
    background: #1B1F27;
    color: #FF6A00;
    border-bottom: 2px solid #FF6A00;
}
QSlider::groove:horizontal {
    height: 4px;
    background: #2C313D;
    border-radius: 2px;
}
QSlider::handle:horizontal {
    background: #FF6A00;
    width: 12px;
    height: 12px;
    margin: -4px 0;
    border-radius: 6px;
}
QSlider::sub-page:horizontal {
    background: #FF6A00;
    border-radius: 2px;
}
QProgressBar {
    border: 1px solid #2D323E;
    background: #12141A;
    height: 12px;
    text-align: center;
}
QProgressBar::chunk {
    background-color: #22C55E;
}
"""


class SignalBridge(QObject):
    frame_ready = Signal(object)
    video_status = Signal(str)
    ctrl_status = Signal(bool)
    ctrl_state = Signal(dict)
    phone_found = Signal(dict)
    audio_level = Signal(float)


class ClickablePreview(QLabel):
    clicked = Signal(float, float)

    def mousePressEvent(self, event) -> None:
        if self.width() > 0 and self.height() > 0:
            nx = float(event.position().x()) / float(self.width())
            ny = float(event.position().y()) / float(self.height())
            self.clicked.emit(max(0.0, min(1.0, nx)), max(0.0, min(1.0, ny)))
        super().mousePressEvent(event)


class A36StudioWindow(QMainWindow):
    def __init__(self) -> None:
        super().__init__()
        self.setWindowTitle("A36 ProCam α Studio — USB Webcam & Real-Time Processor")
        self.resize(1380, 820)
        self.setStyleSheet(SONY_STYLE)

        self.bridge = SignalBridge()
        self.processor = PostProcessor()
        self.params = ProcessingParams()

        self._video_client: Optional[VideoStreamClient] = None
        self._ctrl_client: Optional[ControlClient] = None
        self._audio_client: Optional[AudioStreamClient] = None
        self._vcam = None
        self._vcam_size = (1920, 1080)
        self._latest_frame: Optional[np.ndarray] = None
        self._active_codec = "H264"
        self._discovered_ip = ""
        self._lenses = []
        self._fps_counter = 0
        self._fps_last_t = time.time()
        self._display_fps = 0.0
        self._suppress_ctrl_send = False

        self._build_ui()
        self._connect_signals()

        self._discovery = DiscoveryListener(port=5861, on_found=lambda m: self.bridge.phone_found.emit(m))
        self._discovery.start()

        self._render_timer = QTimer(self)
        self._render_timer.timeout.connect(self._process_and_render_tick)
        self._render_timer.start(16)

    def _build_ui(self) -> None:
        root = QWidget()
        self.setCentralWidget(root)
        outer = QVBoxLayout(root)
        outer.setContentsMargins(8, 8, 8, 8)
        outer.setSpacing(6)

        # Top connection & status bar (Sony EVF style)
        top = QHBoxLayout()
        title = QLabel("A36 ProCam α  STUDIO")
        title.setStyleSheet("font-size:15px; font-weight:bold; color:#FF6A00; letter-spacing:1px;")
        top.addWidget(title)

        top.addSpacing(12)
        top.addWidget(QLabel("Phone IP:"))
        self.ip_edit = QLineEdit("192.168.42.129")
        self.ip_edit.setFixedWidth(135)
        top.addWidget(self.ip_edit)

        self.btn_connect = QPushButton("CONNECT USB")
        self.btn_connect.setObjectName("primaryBtn")
        self.btn_connect.clicked.connect(self._toggle_connect)
        top.addWidget(self.btn_connect)

        self.btn_vcam = QPushButton("START VIRTUAL CAM")
        self.btn_vcam.clicked.connect(self._toggle_virtual_cam)
        top.addWidget(self.btn_vcam)

        top.addStretch()
        self.hud_status = QLabel("WAIT: Plug USB & enable USB Tethering + USB CAM mode on A36")
        self.hud_status.setStyleSheet("font-family:Consolas; color:#9CA3AF;")
        top.addWidget(self.hud_status)
        outer.addLayout(top)

        # Main split: Preview Left | Sony Control Tabs Right
        main = QHBoxLayout()
        main.setSpacing(8)
        outer.addLayout(main, 1)

        # Left preview panel
        left = QVBoxLayout()
        self.preview = ClickablePreview("Waiting for Galaxy A36 USB CAM stream…\n\n1. Plug phone via USB\n2. Enable USB Tethering on phone\n3. Switch A36 ProCam to USB CAM mode")
        self.preview.setAlignment(Qt.AlignCenter)
        self.preview.setMinimumSize(720, 480)
        self.preview.setStyleSheet("background:#030406; border:1px solid #262A33; color:#6B7280; font-family:Consolas;")
        self.preview.clicked.connect(self._on_preview_tap_focus)
        left.addWidget(self.preview, 1)

        self.hud_bottom = QLabel("ISO —  |  SS —  |  RES —  |  PROC FPS: 0.0  |  VCAM: OFF")
        self.hud_bottom.setStyleSheet("background:#0D0F14; border:1px solid #262A33; padding:5px 10px; font-family:Consolas; color:#E5E7EB;")
        left.addWidget(self.hud_bottom)
        main.addLayout(left, 3)

        # Right tabbed control deck
        self.tabs = QTabWidget()
        self.tabs.setFixedWidth(410)
        self.tabs.addTab(self._build_camera_tab(), "Camera")
        self.tabs.addTab(self._build_color_tab(), "Color/LUT")
        self.tabs.addTab(self._build_nr_tab(), "NR/Sharp")
        self.tabs.addTab(self._build_bg_audio_tab(), "BG/Audio")
        self.tabs.addTab(self._build_output_tab(), "Output")
        main.addWidget(self.tabs, 1)

    def _slider_row(self, layout: QFormLayout, label: str, min_v: int, max_v: int, init_v: int, fmt, on_change):
        row = QHBoxLayout()
        sl = QSlider(Qt.Horizontal)
        sl.setRange(min_v, max_v)
        sl.setValue(init_v)
        val_lbl = QLabel(fmt(init_v))
        val_lbl.setFixedWidth(54)
        val_lbl.setStyleSheet("font-family:Consolas; color:#FF6A00;")
        sl.valueChanged.connect(lambda v: (val_lbl.setText(fmt(v)), on_change(v)))
        row.addWidget(sl, 1)
        row.addWidget(val_lbl)
        layout.addRow(label, row)
        return sl, val_lbl

    def _build_camera_tab(self) -> QWidget:
        w = QWidget()
        v = QVBoxLayout(w)

        g_lens = QGroupBox("Lens & Format (Phone Hardware)")
        fl = QFormLayout(g_lens)
        self.combo_lens = QComboBox()
        self.combo_lens.currentIndexChanged.connect(self._send_lens)
        fl.addRow("Lens", self.combo_lens)

        self.combo_res = QComboBox()
        self.combo_res.addItems(["UHD_4K", "FHD_1080P", "HD_720P", "OPEN_GATE_4_3"])
        self.combo_res.setCurrentText("FHD_1080P")
        self.combo_res.currentTextChanged.connect(lambda r: self._send({"cmd": "set_resolution", "value": r}))
        fl.addRow("Stream Res", self.combo_res)

        self.combo_fps = QComboBox()
        self.combo_fps.addItems(["24", "30", "60"])
        self.combo_fps.setCurrentText("30")
        self.combo_fps.currentTextChanged.connect(lambda f: self._send({"cmd": "set_fps", "value": int(f)}))
        fl.addRow("FPS", self.combo_fps)

        self.combo_codec = QComboBox()
        self.combo_codec.addItems(["H264", "HEVC"])
        self.combo_codec.currentTextChanged.connect(self._on_codec_change)
        fl.addRow("Codec", self.combo_codec)

        self.sl_bitrate, _ = self._slider_row(fl, "Bitrate", 6, 70, 25, lambda x: f"{x}M", lambda x: self._send({"cmd": "set_bitrate", "mbps": x}))
        self.sl_zoom, _ = self._slider_row(fl, "Zoom", 10, 80, 10, lambda x: f"{x/10:.1f}x", lambda x: self._send({"cmd": "set_zoom", "ratio": x / 10.0}))
        v.addWidget(g_lens)

        g_exp = QGroupBox("Exposure, Focus & WB (Remote)")
        fe = QFormLayout(g_exp)
        self.chk_iso_auto = QCheckBox("Auto ISO")
        self.chk_iso_auto.setChecked(True)
        self.chk_iso_auto.toggled.connect(lambda a: self._send({"cmd": "set_iso", "auto": a, "value": self.sl_iso.value()}))
        fe.addRow(self.chk_iso_auto)
        self.sl_iso, _ = self._slider_row(fe, "ISO", 50, 3200, 200, lambda x: f"{x}", lambda x: self._send({"cmd": "set_iso", "auto": False, "value": x}) if not self.chk_iso_auto.isChecked() else None)

        self.chk_shutter_auto = QCheckBox("Auto Shutter")
        self.chk_shutter_auto.setChecked(True)
        self.chk_shutter_auto.toggled.connect(lambda a: self._send({"cmd": "set_shutter", "auto": a, "ns": int(1e9 / max(self.sl_shutter.value(), 1))}))
        fe.addRow(self.chk_shutter_auto)
        self.sl_shutter, _ = self._slider_row(fe, "Shutter", 15, 4000, 60, lambda x: f"1/{x}", lambda x: self._send({"cmd": "set_shutter", "auto": False, "ns": int(1e9 / max(x, 1))}) if not self.chk_shutter_auto.isChecked() else None)

        self.sl_ev, _ = self._slider_row(fe, "EV Step", -12, 12, 0, lambda x: f"{x:+d}", lambda x: self._send({"cmd": "set_ev", "step": x}))

        self.combo_wb = QComboBox()
        self.combo_wb.addItems(["AUTO", "DAYLIGHT", "CLOUDY", "TUNGSTEN", "FLUORESCENT", "SHADE"])
        self.combo_wb.currentTextChanged.connect(lambda p: self._send({"cmd": "set_wb", "preset": p, "kelvin": self.sl_kelvin.value()}))
        fe.addRow("WB Preset", self.combo_wb)
        self.sl_kelvin, _ = self._slider_row(fe, "Kelvin", 2200, 9500, 5500, lambda x: f"{x}K", lambda x: self._send({"cmd": "set_wb", "preset": self.combo_wb.currentText(), "kelvin": x}))

        self.combo_af = QComboBox()
        self.combo_af.addItems(["AFC", "AFS", "MF"])
        self.combo_af.currentTextChanged.connect(lambda m: self._send({"cmd": "set_focus_mode", "value": m}))
        fe.addRow("Focus Mode", self.combo_af)
        self.sl_mf, _ = self._slider_row(fe, "MF Dist", 0, 100, 0, lambda x: f"{x}%", lambda x: self._send({"cmd": "set_focus_distance", "value": (x / 100.0) * 10.0}))

        row_t = QHBoxLayout()
        self.btn_lock = QPushButton("AE/AF-L")
        self.btn_lock.setCheckable(True)
        self.btn_lock.toggled.connect(lambda b: self._send({"cmd": "set_lock", "locked": b}))
        self.btn_torch = QPushButton("TORCH")
        self.btn_torch.setCheckable(True)
        self.btn_torch.toggled.connect(lambda b: self._send({"cmd": "set_flash", "torch": b}))
        self.btn_dim = QPushButton("DIM PHONE")
        self.btn_dim.setCheckable(True)
        self.btn_dim.toggled.connect(lambda b: self._send({"cmd": "set_dim", "enabled": b}))
        row_t.addWidget(self.btn_lock)
        row_t.addWidget(self.btn_torch)
        row_t.addWidget(self.btn_dim)
        fe.addRow(row_t)
        v.addWidget(g_exp)

        g_isp = QGroupBox("Phone ISP Baseline")
        fi = QFormLayout(g_isp)
        self.combo_nr = QComboBox()
        self.combo_nr.addItems(["MIN", "STD", "HIGH", "ULTRA"])
        self.combo_nr.setCurrentText("HIGH")
        self.combo_nr.currentTextChanged.connect(lambda x: self._send({"cmd": "set_nr", "value": x}))
        fi.addRow("HW Noise Fix", self.combo_nr)

        self.combo_look = QComboBox()
        self.combo_look.addItems(["STANDARD", "NEUTRAL", "PORTRAIT", "VIVID", "FILM", "BW", "SLOG"])
        self.combo_look.setCurrentText("NEUTRAL")
        self.combo_look.currentTextChanged.connect(lambda x: self._send({"cmd": "set_look", "value": x}))
        fi.addRow("Feed Look", self.combo_look)

        self.combo_ab = QComboBox()
        self.combo_ab.addItems(["HZ_50", "HZ_60", "AUTO", "OFF"])
        self.combo_ab.currentTextChanged.connect(lambda x: self._send({"cmd": "set_antibanding", "value": x}))
        fi.addRow("Anti-Banding", self.combo_ab)

        chk_row = QHBoxLayout()
        self.chk_uw = QCheckBox("UW Clean")
        self.chk_uw.setChecked(True)
        self.chk_uw.toggled.connect(lambda b: self._send({"cmd": "set_uw_low_noise", "enabled": b}))
        self.chk_ois = QCheckBox("OIS")
        self.chk_ois.setChecked(True)
        self.chk_ois.toggled.connect(lambda b: self._send({"cmd": "set_ois", "enabled": b}))
        self.chk_eis = QCheckBox("EIS")
        self.chk_eis.setChecked(True)
        self.chk_eis.toggled.connect(lambda b: self._send({"cmd": "set_eis", "enabled": b}))
        chk_row.addWidget(self.chk_uw)
        chk_row.addWidget(self.chk_ois)
        chk_row.addWidget(self.chk_eis)
        fi.addRow(chk_row)
        v.addWidget(g_isp)
        v.addStretch()
        return w

    def _build_color_tab(self) -> QWidget:
        w = QWidget()
        v = QVBoxLayout(w)

        g_lut = QGroupBox("3D .CUBE LUT (Laptop Real-Time)")
        fl = QFormLayout(g_lut)
        row = QHBoxLayout()
        self.lbl_lut = QLabel("No LUT loaded")
        self.lbl_lut.setStyleSheet("color:#9CA3AF;")
        btn_load = QPushButton("Load .cube")
        btn_load.clicked.connect(self._choose_lut)
        btn_clear = QPushButton("Clear")
        btn_clear.clicked.connect(lambda: (self.processor.load_lut(""), self.lbl_lut.setText("No LUT loaded")))
        row.addWidget(self.lbl_lut, 1)
        row.addWidget(btn_load)
        row.addWidget(btn_clear)
        fl.addRow(row)
        self._slider_row(fl, "LUT Strength", 0, 100, 100, lambda x: f"{x}%", lambda x: setattr(self.params, "lut_strength", x / 100.0))
        chk_slog = QCheckBox("S-Log Flat → Rec.709 Base Curve")
        chk_slog.toggled.connect(lambda b: setattr(self.params, "slog_to_rec709", b))
        fl.addRow(chk_slog)
        v.addWidget(g_lut)

        g_grade = QGroupBox("Color Grading")
        fg = QFormLayout(g_grade)
        s_exp, _ = self._slider_row(fg, "Exposure", -20, 20, 0, lambda x: f"{x/10:+.1f}EV", lambda x: setattr(self.params, "exposure_ev", x / 10.0))
        s_con, _ = self._slider_row(fg, "Contrast", 60, 160, 100, lambda x: f"{x/100:.2f}", lambda x: setattr(self.params, "contrast", x / 100.0))
        s_hi, _ = self._slider_row(fg, "Highlights", -100, 100, 0, lambda x: f"{x:+d}", lambda x: setattr(self.params, "highlights", x / 100.0))
        s_sh, _ = self._slider_row(fg, "Shadows", -100, 100, 0, lambda x: f"{x:+d}", lambda x: setattr(self.params, "shadows", x / 100.0))
        s_sat, _ = self._slider_row(fg, "Saturation", 0, 200, 100, lambda x: f"{x}%", lambda x: setattr(self.params, "saturation", x / 100.0))
        s_tmp, _ = self._slider_row(fg, "Temp", -100, 100, 0, lambda x: f"{x:+d}", lambda x: setattr(self.params, "temperature", x / 100.0))
        s_tnt, _ = self._slider_row(fg, "Tint", -100, 100, 0, lambda x: f"{x:+d}", lambda x: setattr(self.params, "tint", x / 100.0))

        btn_reset = QPushButton("Reset Color Grade")
        btn_reset.clicked.connect(lambda: [sl.setValue(val) for sl, val in [(s_exp, 0), (s_con, 100), (s_hi, 0), (s_sh, 0), (s_sat, 100), (s_tmp, 0), (s_tnt, 0)]])
        fg.addRow(btn_reset)
        v.addWidget(g_grade)
        v.addStretch()
        return w

    def _build_nr_tab(self) -> QWidget:
        w = QWidget()
        v = QVBoxLayout(w)

        g_nr = QGroupBox("Laptop Noise Fix & Deblur Engine")
        fn = QFormLayout(g_nr)
        self._slider_row(fn, "Temporal NR", 0, 85, 35, lambda x: f"{x}%", lambda x: setattr(self.params, "temporal_denoise", x / 100.0))
        self._slider_row(fn, "Chroma NR", 0, 100, 45, lambda x: f"{x}%", lambda x: setattr(self.params, "spatial_chroma_nr", x / 100.0))
        self._slider_row(fn, "Deflicker", 0, 100, 0, lambda x: f"{x}%", lambda x: setattr(self.params, "deflicker", x / 100.0))
        self._slider_row(fn, "Clarity/Sharp", 0, 100, 25, lambda x: f"{x}%", lambda x: setattr(self.params, "sharpen", x / 100.0))

        chk_split = QCheckBox("Before / After Split Compare")
        chk_split.toggled.connect(lambda b: setattr(self.params, "split_compare", b))
        fn.addRow(chk_split)

        btn_uw = QPushButton("Preset: Ultra Wide Clean Fix")
        btn_uw.clicked.connect(lambda: (
            setattr(self.params, "temporal_denoise", 0.55),
            setattr(self.params, "spatial_chroma_nr", 0.75),
            setattr(self.params, "deflicker", 0.25),
            setattr(self.params, "sharpen", 0.22),
            self.hud_status.setText("Applied Ultra Wide Clean NR Preset"),
        ))
        fn.addRow(btn_uw)

        hint = QLabel("Temporal NR dramatically cleans 8MP Ultra Wide & low-light video using multi-frame motion-gated averaging right on your laptop CPU.")
        hint.setWordWrap(True)
        hint.setStyleSheet("color:#9CA3AF; font-size:11px;")
        fn.addRow(hint)
        v.addWidget(g_nr)
        v.addStretch()
        return w

    def _build_bg_audio_tab(self) -> QWidget:
        w = QWidget()
        v = QVBoxLayout(w)

        g_bg = QGroupBox("Background Blur / Virtual BG")
        fb = QFormLayout(g_bg)
        bg_status = "AI Segmentation ready (MediaPipe)" if self.processor.mediapipe_available else "Install mediapipe for AI Background Blur"
        lbl_mp = QLabel(bg_status)
        lbl_mp.setStyleSheet("color:#22C55E;" if self.processor.mediapipe_available else "color:#F59E0B;")
        fb.addRow(lbl_mp)

        combo_bg = QComboBox()
        combo_bg.addItems(["off", "blur", "green", "image"])
        combo_bg.currentTextChanged.connect(lambda m: setattr(self.params, "bg_mode", m))
        fb.addRow("Mode", combo_bg)
        self._slider_row(fb, "Blur Strength", 5, 65, 25, lambda x: f"{x}px", lambda x: setattr(self.params, "bg_blur_radius", x | 1))
        btn_bg_img = QPushButton("Choose Background Image…")
        btn_bg_img.clicked.connect(self._choose_bg_image)
        fb.addRow(btn_bg_img)
        v.addWidget(g_bg)

        g_au = QGroupBox("Phone Mic → Laptop Virtual Mic (VB-Cable)")
        fa = QFormLayout(g_au)
        self.chk_mic = QCheckBox("Enable Phone Mic Stream")
        self.chk_mic.setChecked(True)
        self.chk_mic.toggled.connect(self._toggle_audio_enabled)
        fa.addRow(self.chk_mic)

        self.combo_audio_dev = QComboBox()
        for dev in AudioStreamClient.list_output_devices():
            self.combo_audio_dev.addItem(dev["name"], dev["index"])
            if "cable input" in dev["name"].lower():
                self.combo_audio_dev.setCurrentIndex(self.combo_audio_dev.count() - 1)
        self.combo_audio_dev.currentIndexChanged.connect(self._on_audio_device_changed)
        fa.addRow("Route To", self.combo_audio_dev)

        self._slider_row(fa, "Mic Gain", 20, 300, 120, lambda x: f"{x}%", lambda x: self._set_audio_attr("gain", x / 100.0))
        self._slider_row(fa, "Noise Gate", -65, -18, -42, lambda x: f"{x}dB", lambda x: self._set_audio_attr("noise_gate_db", float(x)))
        chk_hp = QCheckBox("80Hz High-Pass Rumble Filter")
        chk_hp.setChecked(True)
        chk_hp.toggled.connect(lambda b: self._set_audio_attr("highpass_enabled", b))
        fa.addRow(chk_hp)

        self.mic_bar = QProgressBar()
        self.mic_bar.setRange(0, 100)
        fa.addRow("Level", self.mic_bar)
        v.addWidget(g_au)
        v.addStretch()
        return w

    def _build_output_tab(self) -> QWidget:
        w = QWidget()
        v = QVBoxLayout(w)

        g_out = QGroupBox("Open Gate Crop & Virtual Webcam")
        fo = QFormLayout(g_out)
        chk_mir = QCheckBox("Mirror Horizontal")
        chk_mir.toggled.connect(lambda b: setattr(self.params, "mirror_h", b))
        fo.addRow(chk_mir)

        combo_rot = QComboBox()
        combo_rot.addItems(["0", "90", "180", "270"])
        combo_rot.currentTextChanged.connect(lambda r: setattr(self.params, "rotate_deg", int(r)))
        fo.addRow("Rotate (°)", combo_rot)

        combo_crop = QComboBox()
        combo_crop.addItems(["full", "16:9", "9:16", "2.39:1"])
        combo_crop.currentTextChanged.connect(lambda c: setattr(self.params, "crop_aspect", c))
        fo.addRow("OG Crop", combo_crop)

        self._slider_row(fo, "PC Zoom", 10, 30, 10, lambda x: f"{x/10:.1f}x", lambda x: setattr(self.params, "digital_zoom", x / 10.0))

        self.combo_vcam_res = QComboBox()
        self.combo_vcam_res.addItems(["1920x1080", "1280x720", "2560x1440", "3840x2160"])
        fo.addRow("Virtual Cam", self.combo_vcam_res)

        vcam_note = QLabel(
            "Virtual Webcam requires OBS Studio Virtual Camera (installed automatically with OBS) "
            "or Unity Capture. Once started, select 'OBS Virtual Camera' inside Zoom, Google Meet, Teams, or Discord."
        )
        vcam_note.setWordWrap(True)
        vcam_note.setStyleSheet("color:#9CA3AF; font-size:11px;")
        fo.addRow(vcam_note)
        v.addWidget(g_out)
        v.addStretch()
        return w

    def _connect_signals(self) -> None:
        self.bridge.frame_ready.connect(self._on_frame_received)
        self.bridge.video_status.connect(lambda s: self.hud_status.setText(s))
        self.bridge.ctrl_status.connect(self._on_ctrl_status)
        self.bridge.ctrl_state.connect(self._on_remote_state)
        self.bridge.phone_found.connect(self._on_phone_discovered)
        self.bridge.audio_level.connect(lambda lv: self.mic_bar.setValue(int(lv * 100)))

    def _on_phone_discovered(self, info: dict) -> None:
        ips = info.get("ips") or []
        best_ip = info.get("senderIp") or (ips[0] if ips else "")
        if best_ip and best_ip != self._discovered_ip:
            self._discovered_ip = best_ip
            if self._video_client is None:
                self.ip_edit.setText(best_ip)
                self.hud_status.setText(f"Auto-found {info.get('model', 'A36')} at {best_ip} — click CONNECT USB")

    def _toggle_connect(self) -> None:
        if self._video_client is not None:
            self._disconnect()
            return
        ip = self.ip_edit.text().strip()
        if not ip:
            return
        self.processor.reset_temporal()
        self._active_codec = self.combo_codec.currentText()
        self._video_client = VideoStreamClient(
            ip=ip,
            port=5858,
            codec=self._active_codec,
            on_frame=lambda f: self.bridge.frame_ready.emit(f),
            on_status=lambda s: self.bridge.video_status.emit(s),
        )
        self._ctrl_client = ControlClient(
            ip=ip,
            port=5860,
            on_state=lambda d: self.bridge.ctrl_state.emit(d),
            on_status=lambda ok: self.bridge.ctrl_status.emit(ok),
        )
        self._audio_client = AudioStreamClient(
            ip=ip,
            port=5859,
            on_level=lambda lv: self.bridge.audio_level.emit(lv),
        )
        self._audio_client.enabled = self.chk_mic.isChecked()
        self._on_audio_device_changed()
        self._video_client.start()
        self._ctrl_client.start()
        self._audio_client.start()
        self.btn_connect.setText("DISCONNECT")
        self.btn_connect.setObjectName("liveBtn")
        self.btn_connect.setStyle(self.btn_connect.style())

    def _disconnect(self) -> None:
        for c in (self._video_client, self._ctrl_client, self._audio_client):
            if c is not None:
                c.stop()
        self._video_client = None
        self._ctrl_client = None
        self._audio_client = None
        self.btn_connect.setText("CONNECT USB")
        self.btn_connect.setObjectName("primaryBtn")
        self.btn_connect.setStyle(self.btn_connect.style())
        self.hud_status.setText("Disconnected")

    def _on_codec_change(self, codec: str) -> None:
        self._active_codec = codec
        self._send({"cmd": "set_codec", "value": codec})
        if self._video_client is not None:
            # Restart video decoder cleanly for new codec
            self._disconnect()
            QTimer.singleShot(450, self._toggle_connect)

    def _on_ctrl_status(self, connected: bool) -> None:
        if connected:
            self.hud_status.setText(f"● CONNECTED: {self.ip_edit.text().strip()}")

    def _on_remote_state(self, data: dict) -> None:
        self._suppress_ctrl_send = True
        try:
            if data.get("type") == "hello" and "lenses" in data:
                self._lenses = data["lenses"]
                self.combo_lens.clear()
                for l in self._lenses:
                    self.combo_lens.addItem(l["label"], l)
            live_iso = data.get("liveIso", 0)
            live_exp = data.get("liveShutterNs", 0)
            ss = f"1/{int(1e9 / live_exp)}" if 0 < live_exp < 4e8 else (f"{live_exp/1e9:.1f}\"" if live_exp > 0 else "—")
            lbl = data.get("streamLabel", "")
            kbps = data.get("encodedKbps", 0)
            vcam_str = "LIVE" if self._vcam is not None else "OFF"
            self.hud_bottom.setText(
                f"ISO {live_iso}  |  SS {ss}  |  {lbl} ({kbps/1000:.1f}M)  |  PROC {self._display_fps:.1f}fps  |  VCAM {vcam_str}"
            )
        finally:
            self._suppress_ctrl_send = False

    def _send(self, payload: dict) -> None:
        if self._suppress_ctrl_send or self._ctrl_client is None:
            return
        self._ctrl_client.send(payload)

    def _send_lens(self, idx: int) -> None:
        if self._suppress_ctrl_send or idx < 0 or idx >= len(self._lenses):
            return
        l = self._lenses[idx]
        self._send({"cmd": "set_lens", "id": l["id"], "role": l["role"]})

    def _on_preview_tap_focus(self, nx: float, ny: float) -> None:
        self._send({"cmd": "tap_focus", "x": nx, "y": ny})

    def _choose_lut(self) -> None:
        path, _ = QFileDialog.getOpenFileName(self, "Load 3D .CUBE LUT", "", "CUBE LUT (*.cube *.CUBE)")
        if path:
            name = self.processor.load_lut(path)
            self.lbl_lut.setText(name or "Invalid .cube")

    def _choose_bg_image(self) -> None:
        path, _ = QFileDialog.getOpenFileName(self, "Choose Background Image", "", "Images (*.png *.jpg *.jpeg *.webp)")
        if path:
            self.processor.load_bg_image(path)

    def _toggle_audio_enabled(self, enabled: bool) -> None:
        self._send({"cmd": "set_audio", "enabled": enabled})
        if self._audio_client is not None:
            self._audio_client.enabled = enabled

    def _on_audio_device_changed(self) -> None:
        if self._audio_client is not None:
            self._audio_client.output_device = self.combo_audio_dev.currentData()

    def _set_audio_attr(self, attr: str, value) -> None:
        if self._audio_client is not None:
            setattr(self._audio_client, attr, value)

    def _toggle_virtual_cam(self) -> None:
        if self._vcam is not None:
            try:
                self._vcam.close()
            except Exception:
                pass
            self._vcam = None
            self.btn_vcam.setText("START VIRTUAL CAM")
            self.btn_vcam.setObjectName("")
            self.btn_vcam.setStyle(self.btn_vcam.style())
            return

        if not _HAS_VCAM:
            self.hud_status.setText("Install pyvirtualcam + OBS Studio to enable Virtual Webcam")
            return

        try:
            w, h = map(int, self.combo_vcam_res.currentText().split("x"))
            self._vcam_size = (w, h)
            self._vcam = pyvirtualcam.Camera(width=w, height=h, fps=30)
            self.btn_vcam.setText(f"STOP VCAM ({self._vcam.device})")
            self.btn_vcam.setObjectName("liveBtn")
            self.btn_vcam.setStyle(self.btn_vcam.style())
        except Exception as e:
            self.hud_status.setText(f"Virtual cam error: {e}")

    def _on_frame_received(self, bgr: np.ndarray) -> None:
        self._latest_frame = bgr

    def _process_and_render_tick(self) -> None:
        frame = self._latest_frame
        if frame is None:
            return
        self._latest_frame = None

        processed = self.processor.process(frame, self.params)

        # Send to Windows Virtual Webcam (OBS Virtual Camera / Unity Capture)
        if self._vcam is not None:
            vw, vh = self._vcam_size
            out_cam = processed if (processed.shape[1] == vw and processed.shape[0] == vh) else cv2.resize(processed, (vw, vh), interpolation=cv2.INTER_LINEAR)
            rgb_cam = cv2.cvtColor(out_cam, cv2.COLOR_BGR2RGB)
            try:
                self._vcam.send(rgb_cam)
            except Exception:
                pass

        # Update GUI Preview
        rgb = cv2.cvtColor(processed, cv2.COLOR_BGR2RGB)
        h, w, ch = rgb.shape
        qimg = QImage(rgb.data, w, h, ch * w, QImage.Format_RGB888).copy()
        pix = QPixmap.fromImage(qimg).scaled(
            self.preview.size(), Qt.KeepAspectRatio, Qt.FastTransformation
        )
        self.preview.setPixmap(pix)

        self._fps_counter += 1
        now = time.time()
        if now - self._fps_last_t >= 1.0:
            self._display_fps = self._fps_counter / (now - self._fps_last_t)
            self._fps_counter = 0
            self._fps_last_t = now

    def closeEvent(self, event) -> None:
        self._discovery.stop()
        self._disconnect()
        if self._vcam is not None:
            try:
                self._vcam.close()
            except Exception:
                pass
        super().closeEvent(event)


def main() -> None:
    import traceback
    try:
        app = QApplication(sys.argv)
        win = A36StudioWindow()
        win.show()
        sys.exit(app.exec())
    except Exception:
        tb = traceback.format_exc()
        try:
            with open("a36_studio_error.log", "w", encoding="utf-8") as f:
                f.write(tb)
        except Exception:
            pass
        print("\n=== A36 ProCam Studio CRASH ===")
        print(tb)
        print("Saved error log to a36_studio_error.log")
        raise


if __name__ == "__main__":
    main()
