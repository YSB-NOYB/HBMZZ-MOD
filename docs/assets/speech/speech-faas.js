/* 法斯网页广播链。Piper 底模之后套 faas_gen.py 同款 A/B/C + 回声 + 变调。 */
(function (root) {
  var MALE_SHIFT = -11;
  var ECHO_MS = [118, 237];
  var OUT_SR = 44100;

  var BROADCAST = {
    A: {
      highpass: 300,
      eqs: [
        { f: 500, q: 1, g: -4 },
        { f: 2000, q: 1, g: 3 },
        { f: 4000, q: 1, g: 5 },
        { f: 7000, q: 1, g: 2 }
      ],
      comp: { threshold: -22, ratio: 12, attack: 1, release: 50, makeup: 14 },
      limit: 0.95,
      volume: 3,
      limit2: 1
    },
    B: {
      highpass: 300,
      lowpass: 8200,
      eqs: [
        { f: 450, q: 1, g: -3 },
        { f: 1200, q: 1, g: 2 },
        { f: 3000, q: 1, g: 4 },
        { f: 6000, q: 1, g: -2 }
      ],
      comp: { threshold: -20, ratio: 6, attack: 10, release: 120, makeup: 6 },
      loudnorm: -16,
      truePeak: -1.5
    },
    C: {
      highpass: 280,
      lowpass: 7000,
      eqs: [
        { f: 400, q: 0.9, g: 6 },
        { f: 800, q: 1, g: 4 },
        { f: 1800, q: 1, g: -4 },
        { f: 3500, q: 1, g: -8 },
        { f: 5500, q: 1, g: -6 }
      ],
      comp: { threshold: -24, ratio: 8, attack: 8, release: 100, makeup: 8 },
      limit: 0.97,
      volume: 1.6,
      limit2: 1
    }
  };

  function copy(pcm) {
    var out = new Float32Array(pcm.length);
    out.set(pcm);
    return out;
  }

  function peakOf(pcm) {
    var p = 0;
    for (var i = 0; i < pcm.length; i++) {
      var a = pcm[i] < 0 ? -pcm[i] : pcm[i];
      if (a > p) p = a;
    }
    return p;
  }

  function mul(pcm, g) {
    for (var i = 0; i < pcm.length; i++) pcm[i] *= g;
    return pcm;
  }

  function clip(pcm, lim) {
    for (var i = 0; i < pcm.length; i++) {
      if (pcm[i] > lim) pcm[i] = lim;
      else if (pcm[i] < -lim) pcm[i] = -lim;
    }
    return pcm;
  }

  function trimSilence(pcm, sr) {
    var thr = 0.01;
    var pad = Math.round(0.02 * sr);
    var start = 0;
    var end = pcm.length - 1;
    while (start < end) {
      var a = pcm[start];
      if ((a < 0 ? -a : a) > thr) break;
      start++;
    }
    while (end > start) {
      var b = pcm[end];
      if ((b < 0 ? -b : b) > thr) break;
      end--;
    }
    start = Math.max(0, start - pad);
    end = Math.min(pcm.length - 1, end + pad);
    return pcm.subarray(start, end + 1);
  }

  function resampleLinear(input, fromSr, toSr) {
    if (fromSr === toSr) return copy(input);
    var ratio = toSr / fromSr;
    var n = Math.max(1, Math.round(input.length * ratio));
    var out = new Float32Array(n);
    var last = input.length - 1;
    for (var i = 0; i < n; i++) {
      var src = i / ratio;
      var i0 = src | 0;
      var frac = src - i0;
      var a = input[i0 > last ? last : i0];
      var b = input[i0 + 1 > last ? last : i0 + 1];
      out[i] = a + (b - a) * frac;
    }
    return out;
  }

  function hann(n) {
    var w = new Float32Array(n);
    if (n < 2) {
      w[0] = 1;
      return w;
    }
    for (var i = 0; i < n; i++) w[i] = 0.5 - 0.5 * Math.cos((2 * Math.PI * i) / (n - 1));
    return w;
  }

  function timeStretch(input, targetLen, sr) {
    if (input.length === targetLen) return copy(input);
    if (input.length < 32 || targetLen < 32) return resampleLinear(input, input.length, targetLen);
    var winSize = Math.round(sr * 0.03);
    if (winSize < 64) winSize = 64;
    if (winSize % 2) winSize++;
    var hopOut = Math.max(16, Math.round(sr * 0.0075));
    var hopIn = hopOut * (input.length / targetLen);
    var window = hann(winSize);
    var out = new Float32Array(targetLen);
    var acc = new Float32Array(targetLen);
    var inPos = 0;
    var outPos = 0;
    var inLen = input.length;
    while (outPos < targetLen && inPos < inLen) {
      for (var i = 0; i < winSize; i++) {
        var di = outPos + i;
        if (di >= targetLen) break;
        var si = (inPos + i) | 0;
        var s = si >= 0 && si < inLen ? input[si] : 0;
        out[di] += s * window[i];
        acc[di] += window[i];
      }
      inPos += hopIn;
      outPos += hopOut;
    }
    for (var j = 0; j < targetLen; j++) {
      if (acc[j] > 1e-4) out[j] /= acc[j];
    }
    return out;
  }

  function pitchShift(input, sr, semitones) {
    if (!semitones) return copy(input);
    var ratio = Math.pow(2, semitones / 12);
    if (Math.abs(ratio - 1) < 0.001) return copy(input);
    var shifted = resampleLinear(input, sr, sr / ratio);
    return timeStretch(shifted, input.length, sr);
  }

  function biquad(pcm, b0, b1, b2, a0, a1, a2) {
    var ia0 = 1 / a0;
    b0 *= ia0;
    b1 *= ia0;
    b2 *= ia0;
    a1 *= ia0;
    a2 *= ia0;
    var x1 = 0;
    var x2 = 0;
    var y1 = 0;
    var y2 = 0;
    var out = new Float32Array(pcm.length);
    for (var i = 0; i < pcm.length; i++) {
      var x0 = pcm[i];
      var y0 = b0 * x0 + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
      x2 = x1;
      x1 = x0;
      y2 = y1;
      y1 = y0;
      out[i] = y0;
    }
    return out;
  }

  function highpass(pcm, sr, freq) {
    var w0 = 2 * Math.PI * freq / sr;
    var cos = Math.cos(w0);
    var alpha = Math.sin(w0) / (2 * 0.7071067811865476);
    var b0 = (1 + cos) / 2;
    return biquad(pcm, b0, -(1 + cos), b0, 1 + alpha, -2 * cos, 1 - alpha);
  }

  function lowpass(pcm, sr, freq) {
    var w0 = 2 * Math.PI * freq / sr;
    var cos = Math.cos(w0);
    var alpha = Math.sin(w0) / (2 * 0.7071067811865476);
    var b0 = (1 - cos) / 2;
    return biquad(pcm, b0, 1 - cos, b0, 1 + alpha, -2 * cos, 1 - alpha);
  }

  function peaking(pcm, sr, freq, q, gainDb) {
    var w0 = 2 * Math.PI * freq / sr;
    var cos = Math.cos(w0);
    var A = Math.pow(10, gainDb / 40);
    var alpha = Math.sin(w0) / (2 * q);
    return biquad(
      pcm,
      1 + alpha * A,
      -2 * cos,
      1 - alpha * A,
      1 + alpha / A,
      -2 * cos,
      1 - alpha / A
    );
  }

  function compressor(pcm, sr, spec) {
    var thresh = Math.pow(10, spec.threshold / 20);
    var att = Math.exp(-1 / (sr * (spec.attack / 1000) + 1e-9));
    var rel = Math.exp(-1 / (sr * (spec.release / 1000) + 1e-9));
    var makeup = Math.pow(10, spec.makeup / 20);
    var env = 0;
    var out = new Float32Array(pcm.length);
    var invRatio = 1 / spec.ratio;
    for (var i = 0; i < pcm.length; i++) {
      var x = pcm[i];
      var a = x < 0 ? -x : x;
      env = a > env ? att * env + (1 - att) * a : rel * env + (1 - rel) * a;
      var gain = 1;
      if (env > thresh) {
        var envDb = 20 * Math.log10(env + 1e-12);
        var gr = (envDb - spec.threshold) * (1 - invRatio);
        gain = Math.pow(10, -gr / 20);
      }
      out[i] = x * gain * makeup;
    }
    return out;
  }

  function loudnorm(pcm, iLufs, truePeakDb) {
    var sum = 0;
    var peak = peakOf(pcm);
    for (var i = 0; i < pcm.length; i++) sum += pcm[i] * pcm[i];
    var rms = Math.sqrt(sum / Math.max(1, pcm.length));
    var target = Math.pow(10, iLufs / 20);
    var g = target / (rms + 1e-12);
    var tp = Math.pow(10, truePeakDb / 20);
    if (peak * g > tp) g = tp / (peak + 1e-12);
    return mul(copy(pcm), g);
  }

  function echo(pcm, sr, strength) {
    if (strength <= 0) return copy(pcm);
    var d1 = strength;
    var d2 = strength * 0.22;
    var off1 = Math.round(sr * ECHO_MS[0] / 1000);
    var off2 = Math.round(sr * ECHO_MS[1] / 1000);
    var out = new Float32Array(pcm.length + off2);
    var inGain = 1;
    var outGain = 0.9;
    for (var i = 0; i < out.length; i++) {
      var acc = 0;
      if (i < pcm.length) acc += inGain * pcm[i];
      var s1 = i - off1;
      if (s1 >= 0 && s1 < pcm.length) acc += pcm[s1] * d1;
      var s2 = i - off2;
      if (s2 >= 0 && s2 < pcm.length) acc += pcm[s2] * d2;
      out[i] = acc * outGain;
    }
    return out;
  }

  function applyBroadcast(pcm, sr, key) {
    var spec = BROADCAST[key] || BROADCAST.B;
    var x = copy(pcm);
    x = highpass(x, sr, spec.highpass);
    if (spec.lowpass) x = lowpass(x, sr, spec.lowpass);
    for (var i = 0; i < spec.eqs.length; i++) {
      var eq = spec.eqs[i];
      x = peaking(x, sr, eq.f, eq.q, eq.g);
    }
    x = compressor(x, sr, spec.comp);
    if (spec.loudnorm != null) x = loudnorm(x, spec.loudnorm, spec.truePeak);
    if (spec.limit != null) x = clip(x, spec.limit);
    if (spec.volume != null) x = mul(x, spec.volume);
    if (spec.limit2 != null) x = clip(x, spec.limit2);
    return x;
  }

  function pcm2wav(pcm, sampleRate) {
    var n = pcm.length;
    var view = new DataView(new ArrayBuffer(44 + n * 2));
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
    var p = 44;
    for (var i = 0; i < n; i++) {
      var v = pcm[i];
      if (v >= 1) view.setInt16(p, 0x7fff, true);
      else if (v <= -1) view.setInt16(p, -0x8000, true);
      else view.setInt16(p, (v * 0x8000) | 0, true);
      p += 2;
    }
    return view.buffer;
  }

  function process(pcm, sampleRate, opts) {
    opts = opts || {};
    var sr = sampleRate || 22050;
    var x = pcm instanceof Float32Array ? pcm : new Float32Array(pcm);
    if (!x.length) throw new Error("empty audio");
    x = trimSilence(x, sr);
    var pitch = (opts.pitch == null ? 0 : Number(opts.pitch)) + MALE_SHIFT;
    x = pitchShift(x, sr, pitch);
    var echoAmt = opts.echo == null ? 0.115 : Number(opts.echo);
    x = echo(x, sr, echoAmt);
    x = applyBroadcast(x, sr, String(opts.broadcast || "B").toUpperCase());
    x = resampleLinear(x, sr, OUT_SR);
    var peak = peakOf(x);
    if (peak > 1) mul(x, 0.99 / peak);
    return { pcm: x, sampleRate: OUT_SR };
  }

  function toWavBlob(pcm, sampleRate, opts) {
    var res = process(pcm, sampleRate, opts);
    return new Blob([pcm2wav(res.pcm, res.sampleRate)], { type: "audio/wav" });
  }

  root.SpeechFaas = {
    process: process,
    toWavBlob: toWavBlob,
    pcm2wav: pcm2wav,
    MALE_SHIFT: MALE_SHIFT
  };
})(typeof window !== "undefined" ? window : typeof globalThis !== "undefined" ? globalThis : this);
