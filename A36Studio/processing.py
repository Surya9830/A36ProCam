"""
Real-time Laptop Post-Processing Pipeline for A36 ProCam Studio.

Runs 100% on your Windows laptop for dramatically cleaner output than on-phone processing:
  1. Open Gate 4:3 crop & aspect framing + rotation/mirror + digital zoom
  2. Motion-adaptive Temporal Denoise (crushes Ultra Wide & low-light video grain with minimal ghosting)
  3. Bilateral Chroma + mild Luma Denoise (removes purple/green shadow blotches)
  4. Temporal Deflicker (smooths indoor 50Hz/60Hz LED brightness flicker)
  5. Color Grading (S-Log -> Rec.709, Exposure, Contrast, Highlights, Shadows, Temp/Tint, Sat) + 3D .CUBE LUTs
  6. Edge-aware Clarity / Unsharp Deblur (noise-gated so grain is never sharpened)
  7. Background Blur / Chroma Green / Custom Image virtual background (MediaPipe Selfie Segmentation)
"""

from __future__ import annotations

from dataclasses import dataclass
from typing import Optional
import os

import cv2
import numpy as np

try:
    import mediapipe as mp  # type: ignore
    _HAS_MEDIAPIPE = True
except Exception:
    mp = None
    _HAS_MEDIAPIPE = False


@dataclass
class ProcessingParams:
    # Denoise & Sharpness
    temporal_denoise: float = 0.35      # 0..0.85
    spatial_chroma_nr: float = 0.45     # 0..1.0
    deflicker: float = 0.0              # 0..1.0
    sharpen: float = 0.25               # 0..1.0
    split_compare: bool = False

    # Color Grading & LUT
    slog_to_rec709: bool = False
    exposure_ev: float = 0.0            # -2.5 .. +2.5
    contrast: float = 1.0               # 0.5 .. 1.8
    highlights: float = 0.0             # -1.0 .. +1.0
    shadows: float = 0.0                # -1.0 .. +1.0
    saturation: float = 1.0             # 0.0 .. 2.0
    temperature: float = 0.0            # -1.0 (cool) .. +1.0 (warm)
    tint: float = 0.0                   # -1.0 (green) .. +1.0 (magenta)
    lut_strength: float = 1.0           # 0.0 .. 1.0

    # Background / Segmentation
    bg_mode: str = "off"                # "off" | "blur" | "green" | "image"
    bg_blur_radius: int = 25            # odd kernel size 5..75

    # Geometry & Open Gate Crop
    mirror_h: bool = False
    rotate_deg: int = 0                 # 0 | 90 | 180 | 270
    crop_aspect: str = "full"           # "full" | "16:9" | "9:16" | "2.39:1"
    digital_zoom: float = 1.0           # 1.0 .. 3.0


class CubeLut3D:
    """Fast vectorized loader & applier for standard Adobe/Resolve .CUBE 3D LUT files."""

    def __init__(self, size: int, table: np.ndarray, name: str):
        self.size = size
        self.table = table.astype(np.float32)  # shape (N, N, N, 3) in RGB order [0..1]
        self.name = name

    @staticmethod
    def load(path: str) -> Optional["CubeLut3D"]:
        if not path or not os.path.isfile(path):
            return None
        size = 0
        vals = []
        with open(path, "r", encoding="utf-8", errors="ignore") as f:
            for raw in f:
                line = raw.strip()
                if not line or line.startswith("#") or line.startswith("TITLE") or line.startswith("DOMAIN_"):
                    continue
                if line.upper().startswith("LUT_3D_SIZE"):
                    parts = line.split()
                    if len(parts) >= 2:
                        size = int(parts[1])
                    continue
                parts = line.split()
                if len(parts) == 3:
                    try:
                        vals.append([float(parts[0]), float(parts[1]), float(parts[2])])
                    except ValueError:
                        continue
        if size <= 1 or len(vals) != size * size * size:
            return None
        # .CUBE iterates R fastest, then G, then B -> reshape (B, G, R, 3)
        arr = np.array(vals, dtype=np.float32).reshape((size, size, size, 3))
        return CubeLut3D(size=size, table=arr, name=os.path.basename(path))

    def apply_bgr(self, img_bgr: np.ndarray, strength: float = 1.0) -> np.ndarray:
        if strength <= 0.001:
            return img_bgr
        n = self.size - 1
        # Work at half precision-friendly float32 on RGB
        rgb = img_bgr[:, :, ::-1].astype(np.float32) * (1.0 / 255.0)
        scaled = np.clip(rgb, 0.0, 1.0) * n

        # Nearest-trilinear fast lookup (fast enough for real-time 1080p on CPU!)
        r0 = np.floor(scaled[:, :, 0]).astype(np.int32)
        g0 = np.floor(scaled[:, :, 1]).astype(np.int32)
        b0 = np.floor(scaled[:, :, 2]).astype(np.int32)
        r1 = np.minimum(r0 + 1, n)
        g1 = np.minimum(g0 + 1, n)
        b1 = np.minimum(b0 + 1, n)

        fr = (scaled[:, :, 0] - r0)[..., None]
        fg = (scaled[:, :, 1] - g0)[..., None]
        fb = (scaled[:, :, 2] - b0)[..., None]

        t = self.table
        c000 = t[b0, g0, r0]
        c001 = t[b0, g0, r1]
        c010 = t[b0, g1, r0]
        c011 = t[b0, g1, r1]
        c100 = t[b1, g0, r0]
        c101 = t[b1, g0, r1]
        c110 = t[b1, g1, r0]
        c111 = t[b1, g1, r1]

        c00 = c000 + (c001 - c000) * fr
        c01 = c010 + (c011 - c010) * fr
        c10 = c100 + (c101 - c100) * fr
        c11 = c110 + (c111 - c110) * fr
        c0 = c00 + (c01 - c00) * fg
        c1 = c10 + (c11 - c10) * fg
        out_rgb = c0 + (c1 - c0) * fb

        if strength < 0.999:
            out_rgb = rgb * (1.0 - strength) + out_rgb * strength

        return np.clip(out_rgb[:, :, ::-1] * 255.0, 0, 255).astype(np.uint8)


class PostProcessor:
    def __init__(self) -> None:
        self._ema_frame: Optional[np.ndarray] = None
        self._ema_luma: Optional[float] = None
        self._lut: Optional[CubeLut3D] = None
        self._bg_image: Optional[np.ndarray] = None
        self._segmenter = None
        self._seg_init_tried = False
        self._prev_mask: Optional[np.ndarray] = None

    @property
    def mediapipe_available(self) -> bool:
        return _HAS_MEDIAPIPE

    def load_lut(self, path: str) -> Optional[str]:
        if not path:
            self._lut = None
            return None
        lut = CubeLut3D.load(path)
        self._lut = lut
        return lut.name if lut else None

    def load_bg_image(self, path: str) -> bool:
        if not path or not os.path.isfile(path):
            self._bg_image = None
            return False
        img = cv2.imread(path, cv2.IMREAD_COLOR)
        if img is None:
            return False
        self._bg_image = img
        return True

    def reset_temporal(self) -> None:
        self._ema_frame = None
        self._ema_luma = None
        self._prev_mask = None

    def process(self, frame_bgr: np.ndarray, p: ProcessingParams) -> np.ndarray:
        raw_ref = frame_bgr.copy() if p.split_compare else None
        out = frame_bgr

        # 1. Rotation / Mirror / Open Gate Crop / Digital Zoom
        out = self._apply_geometry(out, p)
        if p.split_compare and raw_ref is not None:
            raw_ref = self._apply_geometry(raw_ref, p)

        # 2. Motion-adaptive Temporal Denoise (kills Ultra Wide & low-light grain!)
        if p.temporal_denoise > 0.01:
            out = self._apply_temporal_denoise(out, p.temporal_denoise)

        # 3. Spatial Bilateral Chroma Denoise (removes purple/green blotches without softening edges)
        if p.spatial_chroma_nr > 0.01:
            out = self._apply_chroma_denoise(out, p.spatial_chroma_nr)

        # 4. Indoor LED Temporal Deflicker
        if p.deflicker > 0.01:
            out = self._apply_deflicker(out, p.deflicker)

        # 5. Color Grading + S-Log->709 + 3D .CUBE LUT
        out = self._apply_color_grade(out, p)

        # 6. Edge-aware Noise-Gated Sharpen / Clarity
        if p.sharpen > 0.01:
            out = self._apply_sharpen(out, p.sharpen)

        # 7. Background Blur / Chroma Green / Custom Image
        if p.bg_mode != "off":
            out = self._apply_background(out, p)

        # Optional Before / After vertical split compare
        if p.split_compare and raw_ref is not None and raw_ref.shape == out.shape:
            h, w = out.shape[:2]
            mid = w // 2
            merged = out.copy()
            merged[:, :mid] = raw_ref[:, :mid]
            cv2.line(merged, (mid, 0), (mid, h), (0, 106, 255), 2)
            cv2.putText(merged, "RAW CAM", (14, 30), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (255, 255, 255), 2)
            cv2.putText(merged, "STUDIO", (mid + 14, 30), cv2.FONT_HERSHEY_SIMPLEX, 0.7, (0, 140, 255), 2)
            return merged

        return out

    def _apply_geometry(self, img: np.ndarray, p: ProcessingParams) -> np.ndarray:
        out = img
        if p.rotate_deg == 90:
            out = cv2.rotate(out, cv2.ROTATE_90_CLOCKWISE)
        elif p.rotate_deg == 180:
            out = cv2.rotate(out, cv2.ROTATE_180)
        elif p.rotate_deg == 270:
            out = cv2.rotate(out, cv2.ROTATE_90_COUNTERCLOCKWISE)

        if p.mirror_h:
            out = cv2.flip(out, 1)

        # Open Gate aspect crop
        if p.crop_aspect != "full":
            h, w = out.shape[:2]
            ratio_map = {"16:9": 16.0 / 9.0, "9:16": 9.0 / 16.0, "2.39:1": 2.39}
            target = ratio_map.get(p.crop_aspect, 0.0)
            if target > 0.0:
                cur = w / float(h)
                if cur > target:
                    nw = int(h * target)
                    x0 = (w - nw) // 2
                    out = out[:, x0:x0 + nw]
                else:
                    nh = int(w / target)
                    y0 = (h - nh) // 2
                    out = out[y0:y0 + nh, :]

        # Smooth center digital zoom
        if p.digital_zoom > 1.01:
            h, w = out.shape[:2]
            cw = max(64, int(w / p.digital_zoom))
            ch = max(64, int(h / p.digital_zoom))
            x0 = (w - cw) // 2
            y0 = (h - ch) // 2
            out = cv2.resize(out[y0:y0 + ch, x0:x0 + cw], (w, h), interpolation=cv2.INTER_CUBIC)

        return out

    def _apply_temporal_denoise(self, img: np.ndarray, amount: float) -> np.ndarray:
        f = img.astype(np.float32)
        if self._ema_frame is None or self._ema_frame.shape != f.shape:
            self._ema_frame = f
            return img

        diff = np.mean(np.abs(f - self._ema_frame), axis=2, keepdims=True)
        # Threshold scales with denoise amount; moving regions snap cleanly to current frame (zero ghosting)
        thresh = 10.0 + amount * 18.0
        motion_mask = np.clip((diff - 4.0) / thresh, 0.0, 1.0)
        blend = (1.0 - motion_mask) * np.clip(amount * 0.85, 0.0, 0.78)
        res = f * (1.0 - blend) + self._ema_frame * blend
        self._ema_frame = res
        return np.clip(res, 0, 255).astype(np.uint8)

    def _apply_chroma_denoise(self, img: np.ndarray, strength: float) -> np.ndarray:
        ycrcb = cv2.cvtColor(img, cv2.COLOR_BGR2YCrCb)
        y, cr, cb = cv2.split(ycrcb)
        d = 5 if strength < 0.6 else 7
        sigma_c = 18.0 + strength * 42.0
        cr_d = cv2.bilateralFilter(cr, d=d, sigmaColor=sigma_c, sigmaSpace=12)
        cb_d = cv2.bilateralFilter(cb, d=d, sigmaColor=sigma_c, sigmaSpace=12)
        # Very gentle luma smoothing only on high strength so pores/hair stay crisp
        if strength > 0.5:
            y_d = cv2.bilateralFilter(y, d=5, sigmaColor=10.0 + (strength - 0.5) * 18.0, sigmaSpace=6)
            y = cv2.addWeighted(y, 0.65, y_d, 0.35, 0)
        return cv2.cvtColor(cv2.merge([y, cr_d, cb_d]), cv2.COLOR_YCrCb2BGR)

    def _apply_deflicker(self, img: np.ndarray, strength: float) -> np.ndarray:
        mean_luma = float(np.mean(img))
        if self._ema_luma is None:
            self._ema_luma = mean_luma
            return img
        self._ema_luma = self._ema_luma * 0.90 + mean_luma * 0.10
        ratio = self._ema_luma / max(mean_luma, 1.0)
        # Blend only subtle exposure jumps (flicker) so real lighting changes pass through smoothly
        clamped_ratio = 1.0 + (np.clip(ratio, 0.88, 1.12) - 1.0) * strength
        return np.clip(img.astype(np.float32) * clamped_ratio, 0, 255).astype(np.uint8)

    def _apply_color_grade(self, img: np.ndarray, p: ProcessingParams) -> np.ndarray:
        needs_grade = (
            p.slog_to_rec709
            or abs(p.exposure_ev) > 0.01
            or abs(p.contrast - 1.0) > 0.01
            or abs(p.highlights) > 0.01
            or abs(p.shadows) > 0.01
            or abs(p.saturation - 1.0) > 0.01
            or abs(p.temperature) > 0.01
            or abs(p.tint) > 0.01
        )
        out = img
        if needs_grade:
            f = out.astype(np.float32) * (1.0 / 255.0)
            if p.slog_to_rec709:
                # Lift-undo & filmic S-curve tailored for A36 flat S-Log curve
                f = np.clip((f - 0.06) / 0.84, 0.0, 1.0)
                f = f * f * (3.0 - 2.0 * f) * 0.85 + f * 0.15

            if abs(p.exposure_ev) > 0.01:
                f *= (2.0 ** p.exposure_ev)

            if abs(p.shadows) > 0.01:
                shadow_mask = (1.0 - np.clip(f, 0.0, 1.0)) ** 2
                f += p.shadows * 0.28 * shadow_mask * np.clip(f, 0.0, 1.0) * 2.0

            if abs(p.highlights) > 0.01:
                hi_mask = np.clip(f, 0.0, 1.0) ** 2
                f += p.highlights * 0.25 * hi_mask

            if abs(p.contrast - 1.0) > 0.01:
                f = (f - 0.5) * p.contrast + 0.5

            if abs(p.temperature) > 0.01 or abs(p.tint) > 0.01:
                # BGR channels: warm boosts R & trims B; magenta boosts R/B & trims G
                f[:, :, 2] *= (1.0 + p.temperature * 0.16 + p.tint * 0.08)
                f[:, :, 1] *= (1.0 - p.tint * 0.10)
                f[:, :, 0] *= (1.0 - p.temperature * 0.16 + p.tint * 0.06)

            if abs(p.saturation - 1.0) > 0.01:
                luma = (0.114 * f[:, :, 0] + 0.587 * f[:, :, 1] + 0.299 * f[:, :, 2])[..., None]
                f = luma + (f - luma) * p.saturation

            out = np.clip(f * 255.0, 0, 255).astype(np.uint8)

        if self._lut is not None and p.lut_strength > 0.01:
            out = self._lut.apply_bgr(out, p.lut_strength)

        return out

    def _apply_sharpen(self, img: np.ndarray, amount: float) -> np.ndarray:
        blur = cv2.GaussianBlur(img, (0, 0), sigmaX=1.2)
        diff = cv2.subtract(img, blur) if False else (img.astype(np.int16) - blur.astype(np.int16))
        # Noise gate: ignore tiny flat-sky/shadow grain variations < 3
        mask = (np.abs(diff) > 3).astype(np.float32)
        out = img.astype(np.float32) + diff.astype(np.float32) * mask * (amount * 1.15)
        return np.clip(out, 0, 255).astype(np.uint8)

    def _ensure_segmenter(self) -> None:
        if self._seg_init_tried:
            return
        self._seg_init_tried = True
        if _HAS_MEDIAPIPE:
            try:
                self._segmenter = mp.solutions.selfie_segmentation.SelfieSegmentation(model_selection=1)
            except Exception:
                self._segmenter = None

    def _apply_background(self, img: np.ndarray, p: ProcessingParams) -> np.ndarray:
        self._ensure_segmenter()
        if self._segmenter is None:
            return img
        h, w = img.shape[:2]
        # Segment at 320x180 for blazing real-time FPS on laptop CPU
        small_rgb = cv2.cvtColor(cv2.resize(img, (320, 180)), cv2.COLOR_BGR2RGB)
        res = self._segmenter.process(small_rgb)
        if res.segmentation_mask is None:
            return img
        mask = np.clip((res.segmentation_mask - 0.35) / 0.35, 0.0, 1.0)
        if self._prev_mask is not None and self._prev_mask.shape == mask.shape:
            mask = self._prev_mask * 0.45 + mask * 0.55
        self._prev_mask = mask
        mask_full = cv2.GaussianBlur(cv2.resize(mask, (w, h), interpolation=cv2.INTER_LINEAR), (9, 9), 0)[..., None]

        if p.bg_mode == "blur":
            k = max(5, int(p.bg_blur_radius) | 1)
            bg = cv2.GaussianBlur(img, (k, k), 0)
        elif p.bg_mode == "green":
            bg = np.zeros_like(img)
            bg[:, :] = (0, 255, 0)
        elif p.bg_mode == "image" and self._bg_image is not None:
            bg = cv2.resize(self._bg_image, (w, h), interpolation=cv2.INTER_LINEAR)
        else:
            return img

        comp = img.astype(np.float32) * mask_full + bg.astype(np.float32) * (1.0 - mask_full)
        return np.clip(comp, 0, 255).astype(np.uint8)
