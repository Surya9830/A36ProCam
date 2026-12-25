"""
Low-latency USB Tethering / LAN Transport Layer for A36 ProCam Studio (Windows 10/11).

- UDP auto-discovery listener on port 5861 (auto-finds Samsung A36 over USB Tethering)
- TCP Annex-B H.264/HEVC video decoder via PyAV/FFmpeg on port 5858
- TCP JSON-lines bidirectional camera control & live telemetry on port 5860
- TCP 48kHz 16-bit LE mono PCM audio receiver + Noise Gate / HPF / Gain routing on port 5859
"""

from __future__ import annotations

import json
import socket
import threading
import time
from typing import Callable, Dict, List, Optional

import av
import numpy as np

try:
    import sounddevice as sd  # type: ignore
    _HAS_AUDIO = True
except Exception:
    sd = None
    _HAS_AUDIO = False


class _SocketByteStream:
    """Thin file-like wrapper around a TCP socket so PyAV/FFmpeg can demux Annex-B in real time."""

    def __init__(self, sock: socket.socket):
        self._sock = sock

    def read(self, size: int = 65536) -> bytes:
        try:
            data = self._sock.recv(size)
            return data
        except socket.timeout:
            return b""
        except OSError:
            return b""


class DiscoveryListener(threading.Thread):
    def __init__(self, port: int, on_found: Callable[[dict], None]):
        super().__init__(daemon=True)
        self.port = port
        self.on_found = on_found
        self._running = True

    def stop(self) -> None:
        self._running = False

    def run(self) -> None:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        try:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            sock.bind(("", self.port))
            sock.settimeout(0.8)
            while self._running:
                try:
                    data, addr = sock.recvfrom(4096)
                    msg = json.loads(data.decode("utf-8", errors="ignore"))
                    if msg.get("app") == "A36ProCam":
                        msg["senderIp"] = addr[0]
                        self.on_found(msg)
                except socket.timeout:
                    continue
                except Exception:
                    continue
        except Exception:
            pass
        finally:
            try:
                sock.close()
            except Exception:
                pass


class VideoStreamClient(threading.Thread):
    def __init__(
        self,
        ip: str,
        port: int,
        codec: str,
        on_frame: Callable[[np.ndarray], None],
        on_status: Callable[[str], None],
    ):
        super().__init__(daemon=True)
        self.ip = ip
        self.port = port
        self.codec = codec
        self.on_frame = on_frame
        self.on_status = on_status
        self._running = True
        self._sock: Optional[socket.socket] = None

    def stop(self) -> None:
        self._running = False
        if self._sock is not None:
            try:
                self._sock.close()
            except Exception:
                pass

    def run(self) -> None:
        while self._running:
            try:
                self.on_status(f"Connecting video {self.ip}:{self.port}…")
                sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
                sock.settimeout(4.0)
                sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                sock.setsockopt(socket.SOL_SOCKET, socket.SO_RCVBUF, 2 * 1024 * 1024)
                sock.connect((self.ip, self.port))
                sock.settimeout(2.0)
                self._sock = sock
                self.on_status("Video stream live")

                fmt = "hevc" if self.codec.upper() in ("HEVC", "H265", "H.265") else "h264"
                stream_obj = _SocketByteStream(sock)
                container = av.open(
                    stream_obj,
                    format=fmt,
                    options={"fflags": "nobuffer+discardcorrupt", "flags": "low_delay", "probesize": "65536", "analyzeduration": "0"},
                )
                for frame in container.decode(video=0):
                    if not self._running:
                        break
                    bgr = frame.to_ndarray(format="bgr24")
                    self.on_frame(bgr)
                container.close()
            except Exception as e:
                if self._running:
                    self.on_status(f"Reconnecting video ({e})")
                    time.sleep(1.0)
            finally:
                if self._sock is not None:
                    try:
                        self._sock.close()
                    except Exception:
                        pass
                    self._sock = None


class ControlClient(threading.Thread):
    def __init__(
        self,
        ip: str,
        port: int,
        on_state: Callable[[dict], None],
        on_status: Callable[[bool], None],
    ):
        super().__init__(daemon=True)
        self.ip = ip
        self.port = port
        self.on_state = on_state
        self.on_status = on_status
        self._running = True
        self._sock: Optional[socket.socket] = None
        self._lock = threading.Lock()

    def stop(self) -> None:
        self._running = False
        with self._lock:
            if self._sock is not None:
                try:
                    self._sock.close()
                except Exception:
                    pass
                self._sock = None

    def send(self, payload: dict) -> None:
        data = (json.dumps(payload) + "\n").encode("utf-8")
        with self._lock:
            if self._sock is not None:
                try:
                    self._sock.sendall(data)
                except Exception:
                    pass

    def run(self) -> None:
        while self._running:
            try:
                sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
                sock.settimeout(4.0)
                sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                sock.connect((self.ip, self.port))
                sock.settimeout(1.5)
                with self._lock:
                    self._sock = sock
                self.on_status(True)
                self.send({"cmd": "get_state"})

                buf = ""
                while self._running:
                    try:
                        chunk = sock.recv(8192)
                        if not chunk:
                            break
                        buf += chunk.decode("utf-8", errors="ignore")
                        while "\n" in buf:
                            line, buf = buf.split("\n", 1)
                            line = line.strip()
                            if not line:
                                continue
                            try:
                                msg = json.loads(line)
                                self.on_state(msg)
                            except Exception:
                                pass
                    except socket.timeout:
                        continue
            except Exception:
                pass
            finally:
                self.on_status(False)
                with self._lock:
                    if self._sock is not None:
                        try:
                            self._sock.close()
                        except Exception:
                            pass
                        self._sock = None
                if self._running:
                    time.sleep(1.2)


class AudioStreamClient(threading.Thread):
    """Receives 48kHz 16-bit mono PCM from the Galaxy A36 mic, applies HPF + Noise Gate + Gain,
    and routes straight to the selected Windows audio output / VB-Cable Virtual Mic."""

    def __init__(
        self,
        ip: str,
        port: int,
        on_level: Callable[[float], None],
    ):
        super().__init__(daemon=True)
        self.ip = ip
        self.port = port
        self.on_level = on_level
        self._running = True
        self.enabled = True
        self.output_device: Optional[int] = None
        self.gain: float = 1.2
        self.noise_gate_db: float = -42.0
        self.highpass_enabled: bool = True
        self._hp_prev_x = 0.0
        self._hp_prev_y = 0.0

    @staticmethod
    def list_output_devices() -> List[Dict]:
        if not _HAS_AUDIO:
            return []
        out = []
        try:
            for idx, dev in enumerate(sd.query_devices()):
                if dev.get("max_output_channels", 0) > 0:
                    out.append({"index": idx, "name": dev["name"]})
        except Exception:
            pass
        return out

    def stop(self) -> None:
        self._running = False

    def _highpass_80hz(self, x: np.ndarray) -> np.ndarray:
        # Lightweight 1-pole high-pass at ~80Hz @ 48kHz to kill desk/AC rumble
        alpha = 0.9896
        y = np.empty_like(x)
        px = self._hp_prev_x
        py = self._hp_prev_y
        for i in range(len(x)):
            xi = float(x[i])
            yi = alpha * (py + xi - px)
            y[i] = yi
            px = xi
            py = yi
        self._hp_prev_x = px
        self._hp_prev_y = py
        return y

    def run(self) -> None:
        while self._running:
            if not self.enabled or not _HAS_AUDIO:
                time.sleep(0.3)
                continue
            sock = None
            out_stream = None
            try:
                sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
                sock.settimeout(4.0)
                sock.connect((self.ip, self.port))
                sock.settimeout(1.5)

                out_stream = sd.OutputStream(
                    samplerate=48000,
                    channels=1,
                    dtype="int16",
                    device=self.output_device,
                    blocksize=960,
                )
                out_stream.start()

                rem = b""
                while self._running and self.enabled:
                    try:
                        raw = sock.recv(4096)
                        if not raw:
                            break
                    except socket.timeout:
                        continue
                    data = rem + raw
                    usable = (len(data) // 2) * 2
                    rem = data[usable:]
                    if usable == 0:
                        continue
                    samples = np.frombuffer(data[:usable], dtype=np.int16).astype(np.float32) / 32768.0
                    if self.highpass_enabled:
                        samples = self._highpass_80hz(samples)

                    rms = float(np.sqrt(np.mean(samples * samples)) + 1e-9)
                    db = 20.0 * np.log10(rms)
                    self.on_level(float(np.clip((db + 60.0) / 55.0, 0.0, 1.0)))

                    if db < self.noise_gate_db:
                        samples *= 0.05  # smooth noise gate floor
                    samples = np.tanh(samples * self.gain) * 0.95  # soft limiter
                    pcm = (samples * 32767.0).astype(np.int16)
                    out_stream.write(pcm.reshape(-1, 1))
            except Exception:
                time.sleep(1.0)
            finally:
                if out_stream is not None:
                    try:
                        out_stream.stop()
                        out_stream.close()
                    except Exception:
                        pass
                if sock is not None:
                    try:
                        sock.close()
                    except Exception:
                        pass
