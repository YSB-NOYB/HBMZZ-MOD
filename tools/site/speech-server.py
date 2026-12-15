# -*- coding: utf-8 -*-
"""Local speech page. Two voices, two panels.

lessac: Piper en_US-lessac-medium only. Real piper CLI parameters.
法斯: existing faas.pth chain (Piper draft, RVC, broadcast, echo).
Does not download a model.

Config (first match wins: process env, then speech.env, then speech.env.example):

  HBMZZ_TTS_PYTHON   Python that has piper installed
  HBMZZ_PIPER_MODEL  lessac .onnx (default: tts_model_parts/en_US-lessac-medium.onnx)
  HBMZZ_FAAS_GEN     path to faas_gen.py
  HBMZZ_SPEECH_HOST  bind address (default: 127.0.0.1)
  HBMZZ_SPEECH_PORT  port (default: 8766)

Stay in tools/site. Copy speech.env.example to speech.env if the example
paths do not match. Paths are relative to this folder (tools/site), then
the repo root as fallback. Double-click run-speech.bat, or:

  python speech-server.py

and open http://127.0.0.1:8766/speech.html
"""
from __future__ import annotations

import base64
import hmac
import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile
import threading
from http.server import ThreadingHTTPServer, SimpleHTTPRequestHandler
from pathlib import Path
from urllib.parse import urlparse

REPO = Path(__file__).resolve().parents[2]
DOCS = REPO / "docs"
TTS_DIR = REPO / "tts_model_parts"
SITE_DIR = Path(__file__).resolve().parent
MAX_CHARS = 200
MAX_WAV_BYTES = 8 * 1024 * 1024


def _load_env_file(path: Path, preset: set, override: bool) -> None:
    if not path.is_file():
        return
    for raw_line in path.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        key = key.strip()
        value = value.strip()
        if len(value) >= 2 and value[0] == value[-1] and value[0] in ("'", '"'):
            value = value[1:-1]
        if not key or key in preset:
            continue
        if not override and key in os.environ:
            continue
        os.environ[key] = value


_PRESET_ENV = {key for key in os.environ if key.startswith("HBMZZ_")}
_load_env_file(SITE_DIR / "speech.env.example", _PRESET_ENV, False)
_load_env_file(SITE_DIR / "speech.env", _PRESET_ENV, True)


def _path_from_env(name: str, default: Path) -> Path:
    raw = os.environ.get(name, "").strip()
    if not raw:
        return default
    path = Path(raw)
    if path.is_absolute():
        return path
    for base in (SITE_DIR, REPO):
        candidate = (base / path).resolve()
        if candidate.exists():
            return candidate
    return (SITE_DIR / path).resolve()


HOST = os.environ.get("HBMZZ_SPEECH_HOST", "127.0.0.1").strip() or "127.0.0.1"
PORT = int(os.environ.get("HBMZZ_SPEECH_PORT", "8766"))
RVC_TOKEN = os.environ.get("HBMZZ_RVC_TOKEN", "").strip()
ALLOWED_ORIGINS = {
    "https://hbm-zz.ysbdwz.dpdns.org",
    "https://ysb-noyb.github.io",
}
PY = _path_from_env("HBMZZ_TTS_PYTHON", Path(sys.executable))
PIPER_MODEL = _path_from_env(
    "HBMZZ_PIPER_MODEL", TTS_DIR / "en_US-lessac-medium.onnx"
)
FAAS_GEN = _path_from_env("HBMZZ_FAAS_GEN", REPO / "tools" / "site" / "faas_gen.py")

# Piper length_scale: smaller is faster. 1.00 was the old 法斯 slowest preset.
FAAS_LENGTH_MIN = 0.62
FAAS_LENGTH_MAX = 2.0

PIPER_BOUNDS = {
    "length_scale": {"min": 0.5, "max": 2.0, "step": 0.01},
    "noise_scale": {"min": 0.0, "max": 1.5, "step": 0.001},
    "noise_w": {"min": 0.0, "max": 1.5, "step": 0.01},
    "sentence_silence": {"min": 0.0, "max": 2.0, "step": 0.05},
    "volume": {"min": 0.0, "max": 2.0, "step": 0.05},
}

FAAS_BOUNDS = {
    "length_scale": {"min": FAAS_LENGTH_MIN, "max": FAAS_LENGTH_MAX, "step": 0.01},
    "pitch": {"min": -12, "max": 12, "step": 1},
    "index_rate": {"min": 0.0, "max": 1.0, "step": 0.01},
    "echo": {"min": 0.0, "max": 1.0, "step": 0.005},
    "protect": {"min": 0.0, "max": 0.5, "step": 0.01},
    "rms_mix_rate": {"min": 0.0, "max": 1.0, "step": 0.01},
}

_LOCK = threading.Lock()
_FAAS = None


def _load_faas():
    global _FAAS
    if _FAAS is not None:
        return _FAAS
    spec = importlib.util.spec_from_file_location("faas_gen", FAAS_GEN)
    if spec is None or spec.loader is None:
        raise RuntimeError("faas_gen.py missing (set HBMZZ_FAAS_GEN)")
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)

    def run(cmd, **kw):
        kw.setdefault("capture_output", True)
        kw["text"] = True
        kw["encoding"] = "utf-8"
        kw["errors"] = "replace"
        proc = subprocess.run(cmd, **kw)
        if proc.returncode != 0:
            err = (proc.stderr or "")[-800:]
            raise RuntimeError("command failed exit=%s\n%s" % (proc.returncode, err))
        return proc

    mod.run = run
    _FAAS = mod
    return mod


def _fail(message: str) -> None:
    sys.stderr.write(message.rstrip() + "\n")
    raise SystemExit(1)


def _ckpt_path(faas) -> Path:
    return Path(faas.RVC) / faas.RVC_CKPT


def _index_path(faas) -> Path:
    return Path(faas.RVC) / faas.RVC_INDEX


def _fmt(value: float) -> str:
    return ("%.4f" % value).rstrip("0").rstrip(".")


def _broadcast_key(body: dict, faas) -> str:
    raw = str(body.get("broadcast") if body.get("broadcast") is not None else "off").strip().upper()
    if raw in ("", "OFF", "NONE", "0", "FALSE", "NO"):
        return "OFF"
    if raw in faas.BROADCAST_BASE:
        return raw
    raise ValueError("bad broadcast")


def _finish(faas, segs, out_wav: Path, broadcast: str, echo: float) -> None:
    bc = str(broadcast or "OFF").upper()
    if bc in faas.BROADCAST_BASE:
        faas.finish_one(segs, out_wav, bc, echo, wav_sr=22050, wav_ch=1, make_ogg=False)
        return
    list_file = None
    joined = None
    try:
        with tempfile.NamedTemporaryFile("w", suffix=".concat.txt", delete=False, encoding="utf-8") as handle:
            for seg in segs:
                handle.write("file '%s'\n" % Path(seg).as_posix())
            list_file = handle.name
        joined = Path(list_file).with_suffix(".joined.wav")
        faas.run([
            faas.FF, "-hide_banner", "-loglevel", "error", "-y",
            "-f", "concat", "-safe", "0", "-i", list_file,
            "-c:a", "pcm_s16le", "-ar", "44100", "-ac", "2", str(joined),
        ])
        af = ""
        if echo and float(echo) > 0:
            af = faas.echo_chain(float(echo)) or ""
        af = af + "aresample=22050,aformat=sample_rates=22050:channel_layouts=mono"
        faas.run([
            faas.FF, "-hide_banner", "-loglevel", "error", "-y",
            "-i", str(joined), "-af", af,
            "-ar", "22050", "-ac", "1", "-c:a", "pcm_s16le", str(out_wav),
        ])
    finally:
        if list_file:
            try:
                os.unlink(list_file)
            except OSError:
                pass
        if joined is not None:
            try:
                joined.unlink(missing_ok=True)
            except TypeError:
                if joined.exists():
                    joined.unlink()
            except OSError:
                pass


def convert_rvc(body: dict) -> bytes:
    if not isinstance(body, dict):
        raise ValueError("body must be an object")
    faas = _load_faas()
    if not _ckpt_path(faas).is_file():
        raise RuntimeError("missing faas.pth")
    if not _index_path(faas).is_file():
        raise RuntimeError("missing faas index")
    raw_b64 = body.get("wav") or body.get("audio") or ""
    if not isinstance(raw_b64, str) or not raw_b64.strip():
        raise ValueError("missing wav")
    try:
        wav_in = base64.b64decode(raw_b64)
    except Exception:
        raise ValueError("bad wav")
    wav_in = _check_wav(wav_in)
    f0_method = str(body.get("f0_method") or "rmvpe")
    if f0_method not in ("rmvpe", "pm"):
        raise ValueError("bad f0")
    try:
        resample = int(body.get("resample_sr", 0))
    except (TypeError, ValueError):
        raise ValueError("bad resample")
    if resample not in (0, 16000, 32000, 40000, 44100, 48000):
        raise ValueError("bad resample")
    pitch = int(round(_num(FAAS_BOUNDS, body, "pitch", 0)))
    index_rate = _num(FAAS_BOUNDS, body, "index_rate", 0.75)
    echo = _num(FAAS_BOUNDS, body, "echo", 0.115)
    protect = _num(FAAS_BOUNDS, body, "protect", 0.33)
    rms_mix = _num(FAAS_BOUNDS, body, "rms_mix_rate", 1.0)
    broadcast = _broadcast_key(body, faas)
    tmp = Path(tempfile.mkdtemp(prefix="faas_rvc_"))
    in_wav = tmp / "in.wav"
    ready = tmp / "ready.wav"
    out_wav = tmp / "out.wav"
    try:
        in_wav.write_bytes(wav_in)
        faas.run([
            faas.FF, "-hide_banner", "-loglevel", "error", "-y",
            "-i", str(in_wav),
            "-ar", "48000", "-ac", "1", "-c:a", "pcm_s16le", str(ready),
        ])
        groups = [[ready]]
        converted = _rvc(
            faas, groups, tmp / "rvc", pitch, index_rate,
            f0_method, protect, rms_mix, resample,
        )
        segs = converted[0] if converted else []
        if not segs:
            raise RuntimeError("rvc produced no audio")
        _finish(faas, segs, out_wav, broadcast, echo)
        return _check_wav(out_wav.read_bytes())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def meta() -> dict:
    faas = _load_faas()
    ckpt = _ckpt_path(faas)
    index = _index_path(faas)
    return {
        "default": "faas",
        "max_chars": MAX_CHARS,
        "rvc": True,
        "rvc_path": "/speech-api/rvc",
        "tts": "cloudflare",
        "voices": {
            "lessac": {
                "engine": "piper",
                "voice": "lessac",
                "label": "lessac · 女声",
                "model": str(PIPER_MODEL),
                "sample_rate": 22050,
                "output": "wav",
                "max_chars": MAX_CHARS,
                "bounds": PIPER_BOUNDS,
                "defaults": {
                    "length_scale": 1.0,
                    "noise_scale": 0.667,
                    "noise_w": 0.8,
                    "sentence_silence": 0.0,
                    "volume": 1.0,
                    "normalize": True,
                },
            },
            "faas": {
                "engine": "faas-rvc",
                "voice": "法斯",
                "label": "法斯 · 男声广播",
                "model": str(ckpt),
                "index": str(index),
                "sample_rate": 48000,
                "output": "wav",
                "sample_format": "16-bit PCM mono",
                "max_chars": MAX_CHARS,
                "bounds": FAAS_BOUNDS,
                "defaults": {
                    "length_scale": 0.78,
                    "broadcast": "off",
                    "pitch": 0,
                    "index_rate": 0.75,
                    "echo": 0.115,
                    "f0_method": "rmvpe",
                    "protect": 0.33,
                    "rms_mix_rate": 1.0,
                    "resample_sr": 0,
                },
                "broadcasts": [
                    {"id": "A", "name": "强压缩"},
                    {"id": "B", "name": "平衡"},
                    {"id": "C", "name": "闷喇叭"},
                ],
                "f0_methods": ["rmvpe", "pm"],
                "resample_rates": [0, 16000, 32000, 40000, 44100, 48000],
                "previous_slowest_length_scale": 1.0,
            },
        },
    }


def _num(bounds: dict, body: dict, key: str, default: float) -> float:
    bound = bounds[key]
    value = float(body[key]) if key in body and body[key] not in (None, "") else float(default)
    if value != value or value in (float("inf"), float("-inf")):
        raise ValueError(key + " is not a number")
    step = float(bound["step"])
    if step > 0:
        value = round(round(value / step) * step, 6)
    lo, hi = float(bound["min"]), float(bound["max"])
    if value < lo - 1e-9 or value > hi + 1e-9:
        raise ValueError(key + " out of range")
    if value < lo:
        value = lo
    if value > hi:
        value = hi
    return value


def _flag(body: dict, key: str, default: bool) -> bool:
    if key not in body or body[key] is None:
        return default
    value = body[key]
    if isinstance(value, bool):
        return value
    if isinstance(value, (int, float)):
        return value != 0
    return str(value).strip().lower() not in ("0", "false", "no", "off", "")


def _clean_text(text: str) -> str:
    value = str(text or "").replace("\r\n", " ").replace("\n", " ").replace("\r", " ").replace("\t", " ").strip()
    out = []
    last_space = False
    for ch in value:
        if ch == " ":
            if not last_space:
                out.append(" ")
            last_space = True
        elif ch.isprintable():
            out.append(ch)
            last_space = False
    cleaned = "".join(out).strip()
    if len(cleaned) > MAX_CHARS:
        raise ValueError("text too long")
    return cleaned


def _rvc(faas, groups, outdir, pitch, index_rate, f0_method, protect, rms_mix_rate, resample_sr):
    indext = outdir / "in"
    outt = outdir / "out"
    indext.mkdir(parents=True, exist_ok=True)
    outt.mkdir(parents=True, exist_ok=True)
    mapping = []
    gidx = 0
    for si, segs in enumerate(groups):
        for seg in segs:
            dst = indext / ("seg_%04d.wav" % gidx)
            shutil.copy2(seg, dst)
            mapping.append((gidx, si))
            gidx += 1
    if gidx == 0:
        return [[] for _ in groups]
    env = os.environ.copy()
    env.pop("PYTORCH_CUDA_ALLOC_CONF", None)
    env["RVC_CUDA_GRAPH"] = "0"
    faas.run(
        [
            faas.PY_RVC, "-m", "infer.cli",
            "--model", faas.RVC_CKPT,
            "--input", str(indext),
            "--output", str(outt),
            "--f0-method", f0_method,
            "--pitch", str(int(pitch)),
            "--index", faas.RVC_INDEX,
            "--index-rate", str(index_rate),
            "--protect", str(protect),
            "--rms-mix-rate", str(rms_mix_rate),
            "--resample-sr", str(int(resample_sr)),
            "--format", "wav",
            "--overwrite",
        ],
        cwd=faas.RVC,
        env=env,
    )
    result = [[] for _ in groups]
    for gidx, si in mapping:
        src = outt / ("seg_%04d.wav" % gidx)
        if src.exists():
            result[si].append(src)
    for si in range(len(groups)):
        result[si].sort()
    return result


def _check_wav(data: bytes) -> bytes:
    if len(data) <= 44 or len(data) > MAX_WAV_BYTES or not data.startswith(b"RIFF"):
        raise RuntimeError("bad wav size")
    return data


def synthesize_lessac(body: dict, text: str) -> bytes:
    if not PIPER_MODEL.is_file():
        raise RuntimeError("missing lessac model")
    length_scale = _num(PIPER_BOUNDS, body, "length_scale", 1.0)
    noise_scale = _num(PIPER_BOUNDS, body, "noise_scale", 0.667)
    noise_w = _num(PIPER_BOUNDS, body, "noise_w", 0.8)
    sentence_silence = _num(PIPER_BOUNDS, body, "sentence_silence", 0.0)
    volume = _num(PIPER_BOUNDS, body, "volume", 1.0)
    normalize = _flag(body, "normalize", True)
    tmp = Path(tempfile.mkdtemp(prefix="lessac_page_"))
    out_wav = tmp / "out.wav"
    cmd = [
        str(PY), "-m", "piper",
        "--model", str(PIPER_MODEL),
        "--output_file", str(out_wav),
        "--length_scale", _fmt(length_scale),
        "--noise_scale", _fmt(noise_scale),
        "--noise_w", _fmt(noise_w),
        "--sentence_silence", _fmt(sentence_silence),
        "--volume", _fmt(volume),
    ]
    if not normalize:
        cmd.append("--no-normalize")
    try:
        proc = subprocess.run(
            cmd, input=text, text=True, capture_output=True,
            encoding="utf-8", errors="replace",
        )
        if proc.returncode != 0 or not out_wav.is_file():
            err = (proc.stderr or "")[-800:]
            raise RuntimeError("piper failed exit=%s\n%s" % (proc.returncode, err))
        return _check_wav(out_wav.read_bytes())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def synthesize_faas(body: dict, text: str) -> bytes:
    faas = _load_faas()
    if not _ckpt_path(faas).is_file():
        raise RuntimeError("missing faas.pth")
    if not _index_path(faas).is_file():
        raise RuntimeError("missing faas index")

    length_scale = _num(FAAS_BOUNDS, body, "length_scale", 0.78)
    broadcast = _broadcast_key(body, faas)
    f0_method = str(body.get("f0_method") or "rmvpe")
    if f0_method not in ("rmvpe", "pm"):
        raise ValueError("bad f0")
    try:
        resample = int(body.get("resample_sr", 0))
    except (TypeError, ValueError):
        raise ValueError("bad resample")
    if resample not in (0, 16000, 32000, 40000, 44100, 48000):
        raise ValueError("bad resample")

    pitch = int(round(_num(FAAS_BOUNDS, body, "pitch", 0)))
    index_rate = _num(FAAS_BOUNDS, body, "index_rate", 0.75)
    echo = _num(FAAS_BOUNDS, body, "echo", 0.115)
    protect = _num(FAAS_BOUNDS, body, "protect", 0.33)
    rms_mix = _num(FAAS_BOUNDS, body, "rms_mix_rate", 1.0)

    tmp = Path(tempfile.mkdtemp(prefix="faas_page_"))
    out_wav = tmp / "out.wav"
    try:
        raws = faas.step_piper_batch([text], _fmt(length_scale), tmp / "piper")
        groups = faas.prepare_and_split(raws, tmp)
        converted = _rvc(
            faas, groups, tmp / "rvc", pitch, index_rate,
            f0_method, protect, rms_mix, resample,
        )
        segs = converted[0] if converted else []
        if not segs:
            raise RuntimeError("faas produced no audio")
        _finish(faas, segs, out_wav, broadcast, echo)
        return _check_wav(out_wav.read_bytes())
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def synthesize(body: dict) -> bytes:
    if not isinstance(body, dict):
        raise ValueError("body must be an object")
    text = _clean_text(body.get("text", ""))
    if not text:
        raise ValueError("empty text")
    voice = str(body.get("voice") or "faas").strip().lower()
    with _LOCK:
        if voice == "lessac":
            return synthesize_lessac(body, text)
        if voice == "faas":
            return synthesize_faas(body, text)
    raise ValueError("bad voice")


class Handler(SimpleHTTPRequestHandler):
    extensions_map = {
        **SimpleHTTPRequestHandler.extensions_map,
        ".wasm": "application/wasm",
        ".data": "application/octet-stream",
        ".onnx": "application/octet-stream",
        ".js": "text/javascript",
    }

    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(DOCS), **kwargs)

    def _path(self) -> str:
        return urlparse(self.path).path

    def _host_name(self) -> str:
        return (self.headers.get("Host") or "").split(":")[0].strip().lower()

    def _local_page(self) -> bool:
        return self._host_name() in ("127.0.0.1", "localhost", "::1")

    def _authorized(self) -> bool:
        got = (self.headers.get("X-HBMZZ-RVC-Token") or "").strip()
        if RVC_TOKEN and got and hmac.compare_digest(got, RVC_TOKEN):
            return True
        return self._local_page()

    def _cors(self) -> None:
        origin = (self.headers.get("Origin") or "").strip()
        allow = "https://hbm-zz.ysbdwz.dpdns.org"
        if origin in ALLOWED_ORIGINS:
            allow = origin
        elif origin and self._local_page() and (
            origin.startswith("http://127.0.0.1") or origin.startswith("http://localhost")
        ):
            allow = origin
        self.send_header("Access-Control-Allow-Origin", allow)
        self.send_header("Access-Control-Allow-Methods", "GET, POST, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, X-HBMZZ-RVC-Token")
        self.send_header("Access-Control-Expose-Headers", "Content-Type, Content-Length")
        self.send_header("Access-Control-Max-Age", "86400")
        self.send_header("Vary", "Origin")

    def _send_json(self, code: int, obj: dict) -> None:
        raw = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self._cors()
        self.end_headers()
        self.wfile.write(raw)

    def _send_wav(self, wav: bytes) -> None:
        self.send_response(200)
        self.send_header("Content-Type", "audio/wav")
        self.send_header("Content-Length", str(len(wav)))
        self.send_header("Cache-Control", "no-store")
        self._cors()
        self.end_headers()
        self.wfile.write(wav)

    def do_OPTIONS(self) -> None:
        if self._path() not in ("/speech-api", "/speech-api/", "/speech-api/rvc", "/speech-api/rvc/"):
            self.send_error(404)
            return
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self) -> None:
        if self._path() in ("/speech-api", "/speech-api/"):
            if not self._authorized():
                self._send_json(401, {"error": "unauthorized", "rvc": False})
                return
            try:
                payload = meta()
            except Exception as exc:
                self._send_json(500, {"error": str(exc)})
                return
            self._send_json(200, payload)
            return
        super().do_GET()

    def do_POST(self) -> None:
        path = self._path()
        is_rvc = path in ("/speech-api/rvc", "/speech-api/rvc/")
        if path not in ("/speech-api", "/speech-api/") and not is_rvc:
            self._send_json(404, {"error": "unknown"})
            return
        if not self._authorized():
            self._send_json(401, {"error": "unauthorized", "rvc": False})
            return
        try:
            length = int(self.headers.get("Content-Length") or "0")
        except ValueError:
            length = 0
        limit = 12 * 1024 * 1024 if is_rvc else 64 * 1024
        if length <= 0 or length > limit:
            self._send_json(400, {"error": "bad body"})
            return
        raw = self.rfile.read(length)
        try:
            body = json.loads(raw.decode("utf-8"))
            if is_rvc:
                with _LOCK:
                    wav = convert_rvc(body)
            else:
                wav = synthesize(body)
        except Exception as exc:
            self._send_json(400, {"error": str(exc)})
            return
        self._send_wav(wav)


def _find_cloudflared() -> str:
    raw = os.environ.get("HBMZZ_CLOUDFLARED", "").strip()
    if raw:
        path = Path(raw)
        if path.is_file():
            return str(path)
    for cand in (SITE_DIR / "bin" / "cloudflared.exe", SITE_DIR / "bin" / "cloudflared"):
        if cand.is_file():
            return str(cand)
    found = shutil.which("cloudflared")
    return found or ""


def _start_tunnel():
    token = os.environ.get("HBMZZ_CLOUDFLARED_TOKEN", "").strip()
    if not token:
        sys.stdout.write("tunnel off: set HBMZZ_CLOUDFLARED_TOKEN in speech.env\n")
        sys.stdout.flush()
        return None
    exe = _find_cloudflared()
    if not exe:
        sys.stdout.write("tunnel skipped: cloudflared binary missing\n")
        sys.stdout.flush()
        return None
    proc = subprocess.Popen(
        [exe, "tunnel", "--no-autoupdate", "run", "--token", token],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.STDOUT,
    )
    sys.stdout.write("tunnel hbmzz-rvc pid %s\n" % proc.pid)
    sys.stdout.flush()
    return proc


def main() -> None:
    if not DOCS.is_dir():
        _fail("missing docs/ (run from the HBMZZ-MOD repo)")
    if not PY.is_file():
        _fail("missing python interpreter " + str(PY) + " (edit speech.env in this folder)")
    if not PIPER_MODEL.is_file():
        _fail("missing lessac model " + str(PIPER_MODEL) + " (edit speech.env in this folder)")
    if not FAAS_GEN.is_file():
        _fail("missing faas_gen.py " + str(FAAS_GEN) + " (edit speech.env in this folder)")
    faas = _load_faas()
    ckpt = _ckpt_path(faas)
    index = _index_path(faas)
    if not ckpt.is_file():
        _fail("missing " + str(ckpt))
    if not index.is_file():
        _fail("missing " + str(index))
    tunnel = _start_tunnel()
    try:
        httpd = ThreadingHTTPServer((HOST, PORT), Handler)
    except OSError as exc:
        if tunnel is not None:
            tunnel.terminate()
        _fail("port " + str(PORT) + " " + str(exc))
    sys.stdout.write("speech http://%s:%d/speech.html\n" % (HOST, PORT))
    sys.stdout.write("voice lessac " + str(PIPER_MODEL) + "\n")
    sys.stdout.write("voice faas " + str(ckpt) + "\n")
    sys.stdout.write("faas length_scale %.2f..%.2f\n" % (FAAS_LENGTH_MIN, FAAS_LENGTH_MAX))
    if tunnel is not None:
        sys.stdout.write("share via Worker /speech-api/rvc while this process is up\n")
    sys.stdout.flush()
    try:
        httpd.serve_forever()
    finally:
        httpd.server_close()
        if tunnel is not None and tunnel.poll() is None:
            tunnel.terminate()
            try:
                tunnel.wait(timeout=8)
            except Exception:
                tunnel.kill()


if __name__ == "__main__":
    main()
