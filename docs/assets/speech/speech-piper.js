/* Piper lessac in the browser. Same-origin model + wasm, no local Python. */
(function (root) {
  var BASE = "assets/speech/";
  var ready = null;
  var session = null;
  var config = null;
  var ortRef = null;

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

  function shapePcm(pcm, opts) {
    var vol = opts.volume == null ? 1 : Number(opts.volume);
    var sil = opts.sentence_silence == null ? 0 : Number(opts.sentence_silence);
    var sr = opts.sampleRate || 22050;
    var extra = Math.max(0, Math.round(sil * sr));
    var out = extra > 0 ? new Float32Array(pcm.length + extra) : new Float32Array(pcm.length);
    var peak = 0;
    for (var i = 0; i < pcm.length; i++) {
      var v = pcm[i] * vol;
      out[i] = v;
      var a = v < 0 ? -v : v;
      if (a > peak) peak = a;
    }
    if (opts.normalize !== false && peak > 1e-6) {
      var g = 0.99 / peak;
      for (var j = 0; j < pcm.length; j++) out[j] *= g;
    }
    return out;
  }

  function loadScript(src) {
    return new Promise(function (resolve, reject) {
      var s = document.createElement("script");
      s.src = src;
      s.onload = resolve;
      s.onerror = function () { reject(new Error("无法加载 " + src)); };
      document.head.appendChild(s);
    });
  }

  function fetchProgress(url, onProgress) {
    return fetch(url).then(function (res) {
      if (!res.ok) throw new Error("无法读取 " + url);
      var total = Number(res.headers.get("Content-Length") || 0);
      if (!res.body || !res.body.getReader) {
        return res.arrayBuffer();
      }
      var reader = res.body.getReader();
      var chunks = [];
      var loaded = 0;
      function pump() {
        return reader.read().then(function (step) {
          if (step.done) {
            var buf = new Uint8Array(loaded);
            var off = 0;
            for (var i = 0; i < chunks.length; i++) {
              buf.set(chunks[i], off);
              off += chunks[i].length;
            }
            return buf.buffer;
          }
          chunks.push(step.value);
          loaded += step.value.length;
          if (onProgress) onProgress(loaded, total);
          return pump();
        });
      }
      return pump();
    });
  }

  function init(onProgress) {
    if (ready) return ready;
    ready = Promise.resolve()
      .then(function () {
        if (!root.ort) return loadScript(BASE + "ort/ort.min.js");
      })
      .then(function () {
        if (!root.createPiperPhonemize) return loadScript(BASE + "piper/piper_phonemize.js");
      })
      .then(function () {
        ortRef = root.ort;
        ortRef.env.wasm.numThreads = 1;
        ortRef.env.wasm.wasmPaths = BASE + "ort/";
        return fetch(BASE + "voices/en_US-lessac-medium.onnx.json");
      })
      .then(function (res) {
        if (!res.ok) throw new Error("缺少 lessac 配置");
        return res.json();
      })
      .then(function (json) {
        config = json;
        if (onProgress) onProgress(0, 1);
        return fetchProgress(BASE + "voices/en_US-lessac-medium.onnx", onProgress);
      })
      .then(function (buf) {
        return ortRef.InferenceSession.create(buf);
      })
      .then(function (s) {
        session = s;
      });
    return ready;
  }

  function phonemize(text, voice) {
    return new Promise(function (resolve, reject) {
      root.createPiperPhonemize({
        print: function (data) {
          try {
            resolve(JSON.parse(data).phoneme_ids);
          } catch (err) {
            reject(err);
          }
        },
        printErr: function (msg) {
          reject(new Error(String(msg)));
        },
        locateFile: function (url) {
          if (url.endsWith(".wasm")) return BASE + "piper/piper_phonemize.wasm";
          if (url.endsWith(".data")) return BASE + "piper/piper_phonemize.data";
          return url;
        }
      }).then(function (mod) {
        mod.callMain([
          "-l", voice,
          "--input", JSON.stringify([{ text: String(text || "").trim() }]),
          "--espeak_data", "/espeak-ng-data"
        ]);
      }).catch(reject);
    });
  }

  function int64Tensor(ort, values, dims) {
    try {
      return new ort.Tensor("int64", values, dims);
    } catch (err) {
      var big = new BigInt64Array(values.length);
      for (var i = 0; i < values.length; i++) big[i] = BigInt(values[i]);
      return new ort.Tensor("int64", big, dims);
    }
  }

  function synthesizePcm(text, opts) {
    opts = opts || {};
    var cleaned = String(text || "").replace(/\s+/g, " ").trim();
    if (!cleaned) return Promise.reject(new Error("empty text"));
    return init(opts.onProgress).then(function () {
      var voice = (config.espeak && config.espeak.voice) || "en-us";
      return phonemize(cleaned, voice);
    }).then(function (ids) {
      if (!ids || !ids.length) throw new Error("phonemize produced no ids");
      var inf = config.inference || {};
      var noiseScale = opts.noise_scale != null ? Number(opts.noise_scale) : inf.noise_scale;
      var lengthScale = opts.length_scale != null ? Number(opts.length_scale) : inf.length_scale;
      var noiseW = opts.noise_w != null ? Number(opts.noise_w) : inf.noise_w;
      var feeds = {
        input: int64Tensor(ortRef, ids, [1, ids.length]),
        input_lengths: int64Tensor(ortRef, [ids.length], [1]),
        scales: new ortRef.Tensor("float32", [noiseScale, lengthScale, noiseW])
      };
      return session.run(feeds);
    }).then(function (out) {
      var pcm = out.output.data;
      if (!(pcm instanceof Float32Array)) pcm = new Float32Array(pcm);
      var sr = (config.audio && config.audio.sample_rate) || 22050;
      pcm = shapePcm(pcm, {
        volume: opts.volume,
        normalize: opts.normalize,
        sentence_silence: opts.sentence_silence,
        sampleRate: sr
      });
      return { pcm: pcm, sampleRate: sr };
    });
  }

  function synthesize(text, opts) {
    return synthesizePcm(text, opts).then(function (res) {
      return new Blob([pcm2wav(res.pcm, res.sampleRate)], { type: "audio/wav" });
    });
  }

  root.SpeechPiper = { init: init, synthesize: synthesize, synthesizePcm: synthesizePcm };
})(window);
