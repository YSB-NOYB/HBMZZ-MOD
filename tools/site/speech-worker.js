/**
 * HBMZZ speech API. Cloudflare Worker + Workers AI Aura.
 * Visitors never download the 63MB Piper onnx.
 *
 * GET  /speech-api  voice metadata
 * POST /speech-api  { voice, text, ... } -> audio/wav
 */
const MODEL = "@cf/deepgram/aura-1";
const MAX_CHARS = 200;
const LESSAC_SPEAKER = "asteria";
const FAAS_SPEAKER = "orion";
const TTS_SR = 24000;
const OUT_SR = 44100;
const ECHO_MS = [118, 237];

const BROADCAST = {
  A: {
    highpass: 300,
    eqs: [
      { f: 500, q: 1, g: -4 },
      { f: 2000, q: 1, g: 3 },
      { f: 4000, q: 1, g: 5 },
      { f: 7000, q: 1, g: 2 },
    ],
    comp: { threshold: -22, ratio: 12, attack: 1, release: 50, makeup: 14 },
    limit: 0.95,
    volume: 3,
    limit2: 1,
  },
  B: {
    highpass: 300,
    lowpass: 8200,
    eqs: [
      { f: 450, q: 1, g: -3 },
      { f: 1200, q: 1, g: 2 },
      { f: 3000, q: 1, g: 4 },
      { f: 6000, q: 1, g: -2 },
    ],
    comp: { threshold: -20, ratio: 6, attack: 10, release: 120, makeup: 6 },
    loudnorm: -16,
    truePeak: -1.5,
  },
  C: {
    highpass: 280,
    lowpass: 7000,
    eqs: [
      { f: 400, q: 0.9, g: 6 },
      { f: 800, q: 1, g: 4 },
      { f: 1800, q: 1, g: -4 },
      { f: 3500, q: 1, g: -8 },
      { f: 5500, q: 1, g: -6 },
    ],
    comp: { threshold: -24, ratio: 8, attack: 8, release: 100, makeup: 8 },
    limit: 0.97,
    volume: 1.6,
    limit2: 1,
  },
};

const META = {
  default: "lessac",
  max_chars: MAX_CHARS,
  engine: "cloud",
  voices: {
    lessac: {
      engine: "cloud-tts",
      voice: "lessac",
      label: "lessac · 女声",
      model: "云端女声 · Aura asteria",
      sample_rate: 44100,
      output: "wav",
      max_chars: MAX_CHARS,
      bounds: {
        length_scale: { min: 0.5, max: 2.0, step: 0.01 },
        noise_scale: { min: 0.0, max: 1.5, step: 0.001 },
        noise_w: { min: 0.0, max: 1.5, step: 0.01 },
        sentence_silence: { min: 0.0, max: 2.0, step: 0.05 },
        volume: { min: 0.0, max: 2.0, step: 0.05 },
      },
      defaults: {
        length_scale: 1.0,
        noise_scale: 0.667,
        noise_w: 0.8,
        sentence_silence: 0.0,
        volume: 1.0,
        normalize: true,
      },
    },
    faas: {
      engine: "faas-rvc",
      voice: "法斯",
      label: "法斯 · 男声广播",
      model: "faas_gen · RVC 链 · 广播 A/B/C",
      sample_rate: 44100,
      output: "wav",
      sample_format: "16-bit PCM mono",
      max_chars: MAX_CHARS,
      bounds: {
        length_scale: { min: 0.62, max: 2.0, step: 0.01 },
        pitch: { min: -12, max: 12, step: 1 },
        index_rate: { min: 0.0, max: 1.0, step: 0.01 },
        echo: { min: 0.0, max: 1.0, step: 0.005 },
        protect: { min: 0.0, max: 0.5, step: 0.01 },
        rms_mix_rate: { min: 0.0, max: 1.0, step: 0.01 },
      },
      defaults: {
        length_scale: 0.78,
        broadcast: "off",
        pitch: 0,
        index_rate: 0,
        echo: 0.115,
        f0_method: "rmvpe",
        protect: 0.33,
        rms_mix_rate: 1.0,
        resample_sr: 0,
      },
      broadcasts: [
        { id: "A", name: "强压缩" },
        { id: "B", name: "平衡" },
        { id: "C", name: "闷喇叭" },
      ],
      f0_methods: ["rmvpe", "pm"],
      resample_rates: [0, 16000, 32000, 40000, 44100, 48000],
      previous_slowest_length_scale: 1.0,
    },
  },
};

function corsHeaders(request) {
  const origin = request.headers.get("Origin") || "";
  let allow = "https://hbm-zz.ysbdwz.dpdns.org";
  if (origin === "https://hbm-zz.ysbdwz.dpdns.org") allow = origin;
  if (origin === "https://ysb-noyb.github.io") allow = origin;
  if (/^https?:\/\/(localhost|127\.0\.0\.1)(:\d+)?$/.test(origin)) allow = origin;
  return {
    "Access-Control-Allow-Origin": allow,
    "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
    "Access-Control-Allow-Headers": "Content-Type",
    "Access-Control-Expose-Headers": "Content-Type, Content-Length",
    "Access-Control-Max-Age": "86400",
    Vary: "Origin",
  };
}

function json(request, body, status) {
  return new Response(JSON.stringify(body), {
    status: status || 200,
    headers: Object.assign(
      { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store" },
      corsHeaders(request)
    ),
  });
}

function copy(pcm) {
  const out = new Float32Array(pcm.length);
  out.set(pcm);
  return out;
}

function peakOf(pcm) {
  let p = 0;
  for (let i = 0; i < pcm.length; i++) {
    const a = pcm[i] < 0 ? -pcm[i] : pcm[i];
    if (a > p) p = a;
  }
  return p;
}

function mul(pcm, g) {
  for (let i = 0; i < pcm.length; i++) pcm[i] *= g;
  return pcm;
}

function clip(pcm, lim) {
  for (let i = 0; i < pcm.length; i++) {
    if (pcm[i] > lim) pcm[i] = lim;
    else if (pcm[i] < -lim) pcm[i] = -lim;
  }
  return pcm;
}

function hann(n) {
  const w = new Float32Array(n);
  if (n < 2) {
    w[0] = 1;
    return w;
  }
  for (let i = 0; i < n; i++) w[i] = 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (n - 1));
  return w;
}

function resampleLinear(input, fromSr, toSr) {
  if (fromSr === toSr) return copy(input);
  const ratio = toSr / fromSr;
  const n = Math.max(1, Math.round(input.length * ratio));
  const out = new Float32Array(n);
  const last = input.length - 1;
  for (let i = 0; i < n; i++) {
    const src = i / ratio;
    const i0 = src | 0;
    const frac = src - i0;
    const a = input[i0 > last ? last : i0];
    const b = input[i0 + 1 > last ? last : i0 + 1];
    out[i] = a + (b - a) * frac;
  }
  return out;
}

function timeStretch(input, targetLen, sr) {
  if (input.length === targetLen) return copy(input);
  if (input.length < 32 || targetLen < 32) return resampleLinear(input, input.length, targetLen);
  let winSize = Math.round(sr * 0.03);
  if (winSize < 64) winSize = 64;
  if (winSize % 2) winSize++;
  const hopOut = Math.max(16, Math.round(sr * 0.0075));
  const hopIn = hopOut * (input.length / targetLen);
  const window = hann(winSize);
  const out = new Float32Array(targetLen);
  const acc = new Float32Array(targetLen);
  let inPos = 0;
  let outPos = 0;
  const inLen = input.length;
  while (outPos < targetLen && inPos < inLen) {
    for (let i = 0; i < winSize; i++) {
      const di = outPos + i;
      if (di >= targetLen) break;
      const si = (inPos + i) | 0;
      const s = si >= 0 && si < inLen ? input[si] : 0;
      out[di] += s * window[i];
      acc[di] += window[i];
    }
    inPos += hopIn;
    outPos += hopOut;
  }
  for (let j = 0; j < targetLen; j++) {
    if (acc[j] > 1e-4) out[j] /= acc[j];
  }
  return out;
}

function pitchShift(input, sr, semitones) {
  if (!semitones) return copy(input);
  const ratio = Math.pow(2, semitones / 12);
  if (Math.abs(ratio - 1) < 0.001) return copy(input);
  const shifted = resampleLinear(input, sr, sr / ratio);
  return timeStretch(shifted, input.length, sr);
}

function biquad(pcm, b0, b1, b2, a0, a1, a2) {
  const ia0 = 1 / a0;
  b0 *= ia0;
  b1 *= ia0;
  b2 *= ia0;
  a1 *= ia0;
  a2 *= ia0;
  let x1 = 0, x2 = 0, y1 = 0, y2 = 0;
  const out = new Float32Array(pcm.length);
  for (let i = 0; i < pcm.length; i++) {
    const x0 = pcm[i];
    const y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
    x2 = x1;
    x1 = x0;
    y2 = y1;
    y1 = y0;
    out[i] = y0;
  }
  return out;
}

function highpass(pcm, sr, freq) {
  const w0 = (2 * Math.PI * freq) / sr;
  const cos = Math.cos(w0);
  const alpha = Math.sin(w0) / (2 * 0.7071067811865476);
  const b0 = (1 + cos) / 2;
  return biquad(pcm, b0, -(1 + cos), b0, 1 + alpha, -2 * cos, 1 - alpha);
}

function lowpass(pcm, sr, freq) {
  const w0 = (2 * Math.PI * freq) / sr;
  const cos = Math.cos(w0);
  const alpha = Math.sin(w0) / (2 * 0.7071067811865476);
  const b0 = (1 - cos) / 2;
  return biquad(pcm, b0, 1 - cos, b0, 1 + alpha, -2 * cos, 1 - alpha);
}

function peaking(pcm, sr, freq, q, gainDb) {
  const w0 = (2 * Math.PI * freq) / sr;
  const cos = Math.cos(w0);
  const A = Math.pow(10, gainDb / 40);
  const alpha = Math.sin(w0) / (2 * q);
  return biquad(pcm, 1 + alpha * A, -2 * cos, 1 - alpha * A, 1 + alpha / A, -2 * cos, 1 - alpha / A);
}

function compressor(pcm, sr, spec) {
  const thresh = Math.pow(10, spec.threshold / 20);
  const att = Math.exp(-1 / (sr * (spec.attack / 1000) + 1e-9));
  const rel = Math.exp(-1 / (sr * (spec.release / 1000) + 1e-9));
  const makeup = Math.pow(10, spec.makeup / 20);
  let env = 0;
  const out = new Float32Array(pcm.length);
  const invRatio = 1 / spec.ratio;
  for (let i = 0; i < pcm.length; i++) {
    const x = pcm[i];
    const a = x < 0 ? -x : x;
    env = a > env ? att * env + (1 - att) * a : rel * env + (1 - rel) * a;
    let gain = 1;
    if (env > thresh) {
      const envDb = 20 * Math.log10(env + 1e-12);
      const gr = (envDb - spec.threshold) * (1 - invRatio);
      gain = Math.pow(10, -gr / 20);
    }
    out[i] = x * gain * makeup;
  }
  return out;
}

function loudnorm(pcm, iLufs, truePeakDb) {
  let sum = 0;
  const peak = peakOf(pcm);
  for (let i = 0; i < pcm.length; i++) sum += pcm[i] * pcm[i];
  const rms = Math.sqrt(sum / Math.max(1, pcm.length));
  const target = Math.pow(10, iLufs / 20);
  let g = target / (rms + 1e-12);
  const tp = Math.pow(10, truePeakDb / 20);
  if (peak * g > tp) g = tp / (peak + 1e-12);
  return mul(copy(pcm), g);
}

function echo(pcm, sr, strength) {
  if (strength <= 0) return copy(pcm);
  const d1 = strength;
  const d2 = strength * 0.22;
  const off1 = Math.round((sr * ECHO_MS[0]) / 1000);
  const off2 = Math.round((sr * ECHO_MS[1]) / 1000);
  const out = new Float32Array(pcm.length + off2);
  for (let i = 0; i < out.length; i++) {
    let acc = 0;
    if (i < pcm.length) acc += pcm[i];
    const s1 = i - off1;
    if (s1 >= 0 && s1 < pcm.length) acc += pcm[s1] * d1;
    const s2 = i - off2;
    if (s2 >= 0 && s2 < pcm.length) acc += pcm[s2] * d2;
    out[i] = acc * 0.9;
  }
  return out;
}

function mix(a, b, t) {
  const n = Math.max(a.length, b.length);
  const out = new Float32Array(n);
  const u = Math.max(0, Math.min(1, Number(t)));
  for (let i = 0; i < n; i++) {
    const x = i < a.length ? a[i] : 0;
    const y = i < b.length ? b[i] : 0;
    out[i] = x * (1 - u) + y * u;
  }
  return out;
}

function rmsOf(pcm) {
  let s = 0;
  for (let i = 0; i < pcm.length; i++) s += pcm[i] * pcm[i];
  return Math.sqrt(s / Math.max(1, pcm.length));
}

function mixRms(processed, dry, rate) {
  const u = Math.max(0, Math.min(1, Number(rate)));
  const pR = rmsOf(processed);
  const dR = rmsOf(dry);
  const target = dR * (1 - u) + pR * u;
  const g = target / (pR + 1e-12);
  return mul(copy(processed), g);
}

function addNoise(pcm, scale) {
  const amt = Math.max(0, Number(scale) || 0) * 0.02;
  if (amt < 1e-6) return pcm;
  const out = copy(pcm);
  let s = 1234567;
  for (let i = 0; i < out.length; i++) {
    s = (s * 1103515245 + 12345) >>> 0;
    out[i] += ((s / 0x80000000) - 1) * amt;
  }
  return out;
}

function applyBroadcast(pcm, sr, key, protect) {
  const spec = BROADCAST[key] || BROADCAST.B;
  const prot = Math.max(0, Math.min(0.5, Number(protect == null ? 0.33 : protect)));
  const eqScale = 1 - prot * 1.4;
  let x = copy(pcm);
  x = highpass(x, sr, spec.highpass);
  if (spec.lowpass) x = lowpass(x, sr, spec.lowpass);
  for (let i = 0; i < spec.eqs.length; i++) {
    const eq = spec.eqs[i];
    x = peaking(x, sr, eq.f, eq.q, eq.g * eqScale);
  }
  const comp = Object.assign({}, spec.comp, { makeup: spec.comp.makeup * (1 - prot * 0.5) });
  x = compressor(x, sr, comp);
  if (spec.loudnorm != null) x = loudnorm(x, spec.loudnorm, spec.truePeak);
  if (spec.limit != null) x = clip(x, spec.limit);
  if (spec.volume != null) x = mul(x, spec.volume);
  if (spec.limit2 != null) x = clip(x, spec.limit2);
  return x;
}

function pcm2wav(pcm, sampleRate) {
  const n = pcm.length;
  const view = new DataView(new ArrayBuffer(44 + n * 2));
  view.setUint32(0, 0x46464952, true);
  view.setUint32(4, 36 + n * 2, true);
  view.setUint32(8, 0x45564157, true);
  view.setUint32(12, 0x20746d66, true);
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);
  view.setUint16(22, 1, true);
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  view.setUint32(36, 0x61746164, true);
  view.setUint32(40, n * 2, true);
  let p = 44;
  for (let i = 0; i < n; i++) {
    const v = pcm[i];
    if (v >= 1) view.setInt16(p, 0x7fff, true);
    else if (v <= -1) view.setInt16(p, -0x8000, true);
    else view.setInt16(p, (v * 0x8000) | 0, true);
    p += 2;
  }
  return view.buffer;
}

function findDataChunk(view, bytes) {
  let off = 12;
  while (off + 8 <= bytes.length) {
    const id = String.fromCharCode(bytes[off], bytes[off + 1], bytes[off + 2], bytes[off + 3]);
    const sz = view.getUint32(off + 4, true);
    if (id === "data") return { start: off + 8, size: sz };
    off += 8 + sz + (sz % 2);
  }
  return null;
}

function hexHead(bytes, n) {
  const parts = [];
  const lim = Math.min(n, bytes.length);
  for (let i = 0; i < lim; i++) parts.push((bytes[i] + 256).toString(16).slice(-2));
  return parts.join(" ");
}

function parseAudio(bytes, fallbackSr) {
  if (bytes.length < 16) throw new Error("tts too small " + bytes.length);
  const riff = bytes[0] === 0x52 && bytes[1] === 0x49 && bytes[2] === 0x46 && bytes[3] === 0x46;
  if (!riff) {
    throw new Error("tts not wav len=" + bytes.length + " head=" + hexHead(bytes, 16));
  }
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const sr = view.getUint32(24, true);
  const ch = view.getUint16(22, true) || 1;
  const bps = view.getUint16(34, true);
  const chunk = findDataChunk(view, bytes);
  if (!chunk) throw new Error("wav missing data");
  let size = chunk.size;
  if (size > bytes.length - chunk.start) size = bytes.length - chunk.start;
  if (bps !== 16) throw new Error("need 16-bit wav bps=" + bps);
  const n = Math.floor(size / 2 / ch);
  if (n < 16 || n > fallbackSr * 60) throw new Error("bad pcm n=" + n + " sr=" + sr + " len=" + bytes.length);
  const pcm = new Float32Array(n);
  for (let o = 0, i = 0; o < pcm.length; o++, i += ch) {
    pcm[o] = view.getInt16(chunk.start + i * 2, true) / 0x8000;
  }
  return { pcm: pcm, sampleRate: sr || fallbackSr };
}

function padSilence(pcm, sr, seconds) {
  const extra = Math.max(0, Math.round(Number(seconds || 0) * sr));
  if (!extra) return pcm;
  const out = new Float32Array(pcm.length + extra);
  out.set(pcm);
  return out;
}

function shapeLessac(pcm, sr, body) {
  let x = copy(pcm);
  const vol = body.volume == null ? 1 : Number(body.volume);
  if (vol !== 1) mul(x, vol);
  x = addNoise(x, body.noise_scale == null ? 0.667 : body.noise_scale);
  const nw = body.noise_w == null ? 0.8 : Number(body.noise_w);
  if (Math.abs(nw - 0.8) > 0.01) {
    const jitter = 1 + (nw - 0.8) * 0.08;
    x = timeStretch(x, Math.max(32, Math.round(x.length * jitter)), sr);
  }
  if (body.normalize !== false) {
    const peak = peakOf(x);
    if (peak > 1e-6) mul(x, 0.99 / peak);
  }
  x = padSilence(x, sr, body.sentence_silence);
  const ls = body.length_scale == null ? 1 : Number(body.length_scale);
  if (ls > 0 && Math.abs(ls - 1) > 0.01) {
    x = timeStretch(x, Math.max(32, Math.round(x.length * ls)), sr);
  }
  return x;
}

function shapeFaas(pcm, sr, body) {
  let x = copy(pcm);
  const ls = body.length_scale == null ? 0.78 : Number(body.length_scale);
  if (ls > 0 && Math.abs(ls - 1) > 0.01) {
    x = timeStretch(x, Math.max(32, Math.round(x.length * ls)), sr);
  }
  const pitch = body.pitch == null ? 0 : Number(body.pitch);
  x = pitchShift(x, sr, pitch);
  const echoAmt = body.echo == null ? 0.115 : Number(body.echo);
  x = echo(x, sr, echoAmt);
  const dry = copy(x);
  const bc = String(body.broadcast == null ? "off" : body.broadcast).toUpperCase();
  if (bc === "A" || bc === "B" || bc === "C") {
    const protect = body.protect == null ? 0.33 : Number(body.protect);
    x = applyBroadcast(x, sr, bc, protect);
  }
  const idx = body.index_rate == null ? 0 : Number(body.index_rate);
  if (idx > 0.001) {
    x = mix(dry, x, idx);
    const rmsMix = body.rms_mix_rate == null ? 1 : Number(body.rms_mix_rate);
    x = mixRms(x, dry, rmsMix);
  }
  let outSr = OUT_SR;
  const resample = Number(body.resample_sr == null ? 0 : body.resample_sr);
  if (resample === 16000 || resample === 32000 || resample === 40000 || resample === 44100 || resample === 48000) {
    outSr = resample;
  }
  x = resampleLinear(x, sr, outSr);
  const peak = peakOf(x);
  if (peak > 1) mul(x, 0.99 / peak);
  return { pcm: x, sampleRate: outSr };
}

async function asBytes(result) {
  if (!result) throw new Error("empty tts");
  if (ArrayBuffer.isView(result)) {
    return new Uint8Array(result.buffer, result.byteOffset, result.byteLength);
  }
  if (result instanceof ArrayBuffer || (result && typeof result.byteLength === "number" && typeof result.slice === "function" && !Array.isArray(result))) {
    return new Uint8Array(result);
  }
  if (result instanceof Uint8Array) return result;
  if (typeof result.arrayBuffer === "function") return new Uint8Array(await result.arrayBuffer());
  if (result && typeof result.getReader === "function") {
    return new Uint8Array(await new Response(result).arrayBuffer());
  }
  if (typeof result === "string") {
    const bin = atob(result);
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  }
  if (result.audio) return asBytes(result.audio);
  if (Array.isArray(result)) return Uint8Array.from(result);
  const tag = Object.prototype.toString.call(result);
  const keys = typeof result === "object" ? Object.keys(result).slice(0, 12).join(",") : "";
  throw new Error("unknown tts payload " + tag + " " + keys);
}

async function tts(env, text, speaker) {
  const result = await env.AI.run(MODEL, {
    text: text,
    speaker: speaker,
    encoding: "linear16",
    container: "wav",
    sample_rate: TTS_SR,
  });
  return asBytes(result);
}

function cleanText(raw) {
  return String(raw || "").replace(/\s+/g, " ").trim();
}

async function synthesize(env, body) {
  const text = cleanText(body.text);
  if (!text) throw new Error("empty text");
  if (text.length > MAX_CHARS) throw new Error("text too long");
  const voice = String(body.voice || "lessac").toLowerCase();
  const speaker = voice === "faas" ? FAAS_SPEAKER : LESSAC_SPEAKER;
  const bytes = await tts(env, text, speaker);
  if (bytes.length >= 3 && bytes[0] === 0x49 && bytes[1] === 0x44 && bytes[2] === 0x33) {
    throw new Error("tts returned mp3; expected wav");
  }
  const parsed = parseAudio(bytes, TTS_SR);
  if (voice === "faas") {
    const out = shapeFaas(parsed.pcm, parsed.sampleRate, body);
    if (peakOf(out.pcm) < 0.02) throw new Error("empty audio");
    return { buf: pcm2wav(out.pcm, out.sampleRate), type: "audio/wav", filename: "hbmzz-faas.wav" };
  }
  const pcm = shapeLessac(parsed.pcm, parsed.sampleRate, body);
  const out = resampleLinear(pcm, parsed.sampleRate, OUT_SR);
  if (peakOf(out) < 0.02) throw new Error("empty audio");
  return { buf: pcm2wav(out, OUT_SR), type: "audio/wav", filename: "hbmzz-lessac.wav" };
}

function apiPath(pathname) {
  return pathname === "/speech-api" || pathname === "/speech-api/" || pathname === "/" || pathname === "";
}

function rvcPath(pathname) {
  return pathname === "/speech-api/rvc" || pathname === "/speech-api/rvc/";
}

function rvcOrigin(env) {
  return String((env && env.RVC_ORIGIN) || "").trim().replace(/\/+$/, "");
}

const RVC_PROBE_MS = 2500;
const RVC_PROXY_MS = 100000;
const RVC_MAX_BYTES = 12 * 1024 * 1024;

async function probeRvc(env) {
  const origin = rvcOrigin(env);
  const token = String((env && env.RVC_TOKEN) || "");
  if (!origin || !token) return { rvc: false };
  try {
    const res = await fetch(origin + "/speech-api", {
      method: "GET",
      headers: { "X-HBMZZ-RVC-Token": token },
      signal: AbortSignal.timeout(RVC_PROBE_MS),
    });
    if (!res.ok) return { rvc: false };
    const body = await res.json();
    if (body && body.rvc === true) {
      return { rvc: true, rvc_path: "/speech-api/rvc", tts: "cloudflare" };
    }
  } catch (err) {}
  return { rvc: false };
}

async function proxyRvc(request, env) {
  const origin = rvcOrigin(env);
  const token = String((env && env.RVC_TOKEN) || "");
  if (!origin || !token) {
    return json(request, { error: "rvc offline", rvc: false }, 503);
  }
  const len = Number(request.headers.get("Content-Length") || "0");
  if (len > RVC_MAX_BYTES) {
    return json(request, { error: "too large" }, 413);
  }
  let raw;
  try {
    raw = await request.arrayBuffer();
  } catch (err) {
    return json(request, { error: "bad body" }, 400);
  }
  if (!raw || raw.byteLength < 8 || raw.byteLength > RVC_MAX_BYTES) {
    return json(request, { error: "bad body" }, 400);
  }
  let res;
  try {
    res = await fetch(origin + "/speech-api/rvc", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-HBMZZ-RVC-Token": token,
      },
      body: raw,
      signal: AbortSignal.timeout(RVC_PROXY_MS),
    });
  } catch (err) {
    return json(request, { error: "rvc timeout", rvc: false }, 504);
  }
  const out = await res.arrayBuffer();
  const bytes = new Uint8Array(out);
  const riff =
    bytes.length >= 12 &&
    bytes[0] === 0x52 &&
    bytes[1] === 0x49 &&
    bytes[2] === 0x46 &&
    bytes[3] === 0x46;
  if (!res.ok || !riff) {
    let message = "rvc failed";
    try {
      const parsed = JSON.parse(new TextDecoder().decode(bytes));
      if (parsed && parsed.error) message = String(parsed.error);
    } catch (err) {}
    const status = res.status >= 400 && res.status < 600 ? res.status : 502;
    return json(request, { error: message, rvc: false }, status >= 500 ? 502 : status);
  }
  return new Response(out, {
    status: 200,
    headers: Object.assign(
      {
        "Content-Type": "audio/wav",
        "Content-Disposition": 'inline; filename="hbmzz-faas.wav"',
        "Cache-Control": "no-store",
        "X-Content-Type-Options": "nosniff",
      },
      corsHeaders(request)
    ),
  });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.method === "OPTIONS") {
      if (!apiPath(url.pathname) && !rvcPath(url.pathname)) {
        return json(request, { error: "unknown" }, 404);
      }
      return new Response(null, { status: 204, headers: corsHeaders(request) });
    }
    if (rvcPath(url.pathname)) {
      if (request.method !== "POST") {
        return json(request, { error: "method" }, 405);
      }
      return proxyRvc(request, env);
    }
    if (!apiPath(url.pathname)) {
      return json(request, { error: "unknown" }, 404);
    }
    if (request.method === "GET") {
      const extra = await probeRvc(env);
      return json(request, Object.assign({}, META, extra), 200);
    }
    if (request.method !== "POST") {
      return json(request, { error: "method" }, 405);
    }
    if (!env.AI) {
      return json(request, { error: "AI binding missing" }, 500);
    }
    let body;
    try {
      body = await request.json();
    } catch (err) {
      return json(request, { error: "bad json" }, 400);
    }
    try {
      const audio = await synthesize(env, body || {});
      return new Response(audio.buf, {
        status: 200,
        headers: Object.assign(
          {
            "Content-Type": "audio/wav",
            "Content-Disposition": 'inline; filename="' + (audio.filename || "hbmzz-speech.wav") + '"',
            "Cache-Control": "no-store",
            "X-Content-Type-Options": "nosniff",
          },
          corsHeaders(request)
        ),
      });
    } catch (err) {
      return json(request, { error: String(err && err.message ? err.message : err) }, 400);
    }
  },
};
