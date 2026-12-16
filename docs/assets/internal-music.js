/* HBMZZ 内部工具 · 网易云播放器（从原 music.html 并入，无口令逻辑） */
(function () {
  'use strict';
  // Full catalog search + play both go through hbmzz-nmc (CORS *).
  // Zone /music-api play still 404s from Cloudflare IPs.
  var NMC_DEV = 'https://hbmzz-nmc.3759424411.workers.dev';
  var API = NMC_DEV;
  var PLAY_API = NMC_DEV;

  var $ = function (id) { return document.getElementById(id); };
  var audio = $('audio');
  if (!audio || !$('searchForm')) return;

  var tracks = [];
  var current = -1;
  var resolvedURL = '';

  var fmt = function (s) {
    if (!isFinite(s) || s < 0) s = 0;
    s = Math.floor(s);
    return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0');
  };
  var proxyImg = function (u) { return u ? (API + '/img?u=' + encodeURIComponent(u)) : ''; };
  var esc = function (s) {
    return String(s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  };

  function setStatus(msg, err) {
    $('results').innerHTML = '<div class="status' + (err ? ' err' : '') + '">' + msg + '</div>';
  }

  function renderList() {
    var box = $('results');
    if (!tracks.length) { setStatus('没有找到歌曲'); return; }
    box.innerHTML = tracks.map(function (t, i) {
      var cover = proxyImg(t.pic);
      var dur = t.duration ? fmt(t.duration / 1000) : '--:--';
      return '<div class="track' + (i === current ? ' active' : '') + '" data-i="' + i + '">'
        + '<span class="track-play">' + (i === current ? '♪' : '▶') + '</span>'
        + (cover ? '<img class="track-cover" src="' + cover + '" alt="" loading="lazy">' : '<span class="track-cover"></span>')
        + '<span class="track-main"><span class="track-name">' + esc(t.name) + '</span>'
        + '<span class="track-sub">' + esc(t.artist || '未知歌手') + (t.album ? ' · ' + esc(t.album) : '') + '</span></span>'
        + '<span class="track-dur">' + dur + '</span></div>';
    }).join('');
    box.querySelectorAll('.track').forEach(function (el) {
      el.addEventListener('click', function () { play(parseInt(el.dataset.i, 10)); });
    });
  }

  function nowMeta() {
    if (current < 0) return;
    var t = tracks[current];
    $('nTitle').textContent = t.name;
    $('nArtist').textContent = (t.artist || '未知歌手') + (t.album ? ' · ' + t.album : '');
    var cover = proxyImg(t.pic);
    $('cover').style.backgroundImage = cover ? 'url("' + cover + '")' : '';
    $('cover').style.backgroundSize = 'cover';
    $('lnNetease').href = 'https://music.163.com/#/song?id=' + t.id;
  }

  function playSrc(id) {
    return PLAY_API + '/play?id=' + id;
  }

  function play(i) {
    if (i < 0 || i >= tracks.length) return;
    current = i;
    renderList();
    nowMeta();
    $('btnPlay').textContent = '…';
    var t = tracks[i];
    var src = playSrc(t.id);
    resolvedURL = src;
    $('lnWorker').href = src;
    audio.volume = $('vol').value / 100;
    try { if (actx) actx.resume(); } catch (_) {}
    audio.src = src;
    try { sendTrack(); } catch (_) {}
    audio.play().then(function () {
      $('btnPlay').textContent = '❚❚';
      try { sendTrack(); } catch (_) {}
    }).catch(function (err) {
      $('btnPlay').textContent = '▶';
      if (err && err.name === 'NotAllowedError') return;
    });
  }

  $('btnPlay').addEventListener('click', function () {
    if (current < 0) { setStatus('先搜一首歌'); return; }
    if (audio.paused) audio.play().catch(function () {}); else audio.pause();
  });
  $('btnPrev').addEventListener('click', function () { play((current - 1 + tracks.length) % tracks.length); });
  $('btnNext').addEventListener('click', function () { play((current + 1) % tracks.length); });
  $('vol').addEventListener('input', function (e) { audio.volume = e.target.value / 100; });
  $('seek').addEventListener('input', function (e) {
    if (isFinite(audio.duration)) audio.currentTime = audio.duration * (e.target.value / 1000);
  });
  audio.addEventListener('timeupdate', function () {
    if (isFinite(audio.duration)) $('seek').value = Math.round(audio.currentTime / audio.duration * 1000);
    $('tCur').textContent = fmt(audio.currentTime);
  });
  audio.addEventListener('loadedmetadata', function () { $('tDur').textContent = fmt(audio.duration); });
  audio.addEventListener('play', function () { $('btnPlay').textContent = '❚❚'; try { sendTrack(); } catch (_) {} });
  audio.addEventListener('pause', function () { $('btnPlay').textContent = '▶'; try { sendTrack(); } catch (_) {} });
  audio.addEventListener('ended', function () { if (current + 1 < tracks.length) play(current + 1); });
  audio.addEventListener('error', function () {
    $('btnPlay').textContent = '▶';
    if (current >= 0 && audio.src) {
      var box = $('results');
      var note = document.createElement('div');
      note.className = 'status err';
      note.textContent = '这首歌在当前网络 / 版权限制下无法播放（游戏里同样会跳过）。换个关键词试试。';
      box.insertBefore(note, box.firstChild);
    }
  });

  var actx = null, srcNode = null, fxChain = null, audioIn = null;
  var notchNode = null, dryGain = null, wetGain = null, mixOut = null;
  function buildFX() {
    if (actx) return;
    var AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return;
    actx = new AC();
    srcNode = actx.createMediaElementSource(audio);
    audioIn = actx.createGain();
    mixOut = actx.createGain();
    mixOut.connect(actx.destination);
    dryGain = actx.createGain(); dryGain.gain.value = 1;
    wetGain = actx.createGain(); wetGain.gain.value = 0;
    notchNode = actx.createBiquadFilter(); notchNode.type = 'notch';
    notchNode.frequency.value = 1000; notchNode.Q.value = 8;
    audioIn.connect(dryGain); dryGain.connect(mixOut);
    audioIn.connect(notchNode); notchNode.connect(wetGain); wetGain.connect(mixOut);
    var hp = actx.createBiquadFilter(); hp.type = 'highpass'; hp.frequency.value = 380;
    var lp = actx.createBiquadFilter(); lp.type = 'lowpass'; lp.frequency.value = 4200;
    var sh = actx.createWaveShaper();
    var n = 1024, curve = new Float32Array(n), i, x;
    for (i = 0; i < n; i++) { x = i * 2 / n - 1; curve[i] = Math.tanh(x * 2.2); }
    sh.curve = curve; sh.oversample = '2x';
    var g = actx.createGain(); g.gain.value = 0.9;
    hp.connect(lp); lp.connect(sh); sh.connect(g);
    fxChain = { in: hp, out: g };
    srcNode.connect(audioIn);
    delayNode = actx.createDelay(0.4);
    delayNode.delayTime.value = 0.15;
    delayGain = actx.createGain(); delayGain.gain.value = 0;
    delayFb = actx.createGain(); delayFb.gain.value = 0.3;
    audioIn.connect(delayNode);
    delayNode.connect(delayFb); delayFb.connect(delayNode);
    delayNode.connect(delayGain); delayGain.connect(mixOut);
    distGain = actx.createGain(); distGain.gain.value = 0;
    fxChain.out.connect(distGain); distGain.connect(mixOut);
    var nlen = Math.max(1, Math.round(actx.sampleRate * 2));
    var nbuf = actx.createBuffer(1, nlen, actx.sampleRate);
    var nd = nbuf.getChannelData(0);
    for (var ni = 0; ni < nlen; ni++) nd[ni] = Math.random() * 2 - 1;
    var noise = actx.createBufferSource();
    noise.buffer = nbuf; noise.loop = true;
    noiseGain = actx.createGain(); noiseGain.gain.value = 0;
    noise.connect(noiseGain); noiseGain.connect(mixOut);
    try { noise.start(); } catch (_) {}
  }
  function reroute() {
    if (!actx || !audioIn) return;
    try { audioIn.disconnect(); } catch (_) {}
    try { fxChain.out.disconnect(); } catch (_) {}
    if ($('fx').checked) { audioIn.connect(fxChain.in); fxChain.out.connect(dryGain); fxChain.out.connect(notchNode); }
    else { audioIn.connect(dryGain); audioIn.connect(notchNode); }
    try { actx.resume(); } catch (_) {}
  }
  var delayNode = null, delayGain = null, delayFb = null, noiseGain = null, distGain = null;
  $('fx').addEventListener('change', function () { buildFX(); reroute(); });

  var LINK_KEY = 'hbmzz-audio-link';
  var LINK_CH = null;
  try { if (window.BroadcastChannel) LINK_CH = new BroadcastChannel('hbmzz-music-link'); } catch (e) {}
  var linkPeerAt = 0;
  var linked = false;
  var curNotch = { enabled: false, freq: 1000, q: 8, depth: 1 };
  var LINK_ROOM = 'hbmzz';
  var LINK_BUSES = [
    'https://hbmzz-link.3759424411.workers.dev',
    NMC_DEV
  ];
  function linkBuses() {
    var out = LINK_BUSES.slice();
    try {
      if (location.protocol !== 'https:') {
        out.push(location.origin);
        out.push('http://127.0.0.1:8780');
        out.push('http://localhost:8780');
      }
    } catch (e) {}
    var seen = {}, uniq = [];
    for (var i = 0; i < out.length; i++) {
      var u = out[i] && String(out[i]).replace(/\/+$/, '');
      if (!u || u === 'null' || u.indexOf('file:') === 0 || seen[u]) continue;
      seen[u] = 1;
      uniq.push(u);
    }
    return uniq;
  }
  function linkPost(msg) {
    msg.from = 'music';
    msg.role = 'netease';
    msg.name = '网易云音乐';
    msg.ts = Date.now();
    msg.room = LINK_ROOM;
    if (LINK_CH) { try { LINK_CH.postMessage(msg); } catch (e) {} }
    try { localStorage.setItem(LINK_KEY, JSON.stringify(msg)); } catch (e) {}
    var body = JSON.stringify(msg);
    linkBuses().forEach(function (base) {
      try {
        fetch(base + '/link?room=' + encodeURIComponent(LINK_ROOM), {
          method: 'POST', mode: 'cors', cache: 'no-store',
          headers: { 'Content-Type': 'application/json' },
          body: body
        }).catch(function () {});
      } catch (e) {}
    });
  }
  function setLinked(on) {
    linked = !!on;
    var bar = $('mlink');
    if (bar) bar.classList.toggle('online', linked);
    if ($('mLinkState')) $('mLinkState').textContent = linked ? '已连接' : '未连接';
    document.body.setAttribute('data-linked', linked ? '1' : '0');
    // Linked audio is the workbench ReasimDsp chain, not this page's 破喇叭.
    audio.muted = linked;
    if ($('fx')) {
      $('fx').disabled = linked;
      if (linked) $('fx').checked = false;
      try { reroute(); } catch (_) {}
    }
  }
  function linkUI() {
    var on = (Date.now() - linkPeerAt) < 8000;
    setLinked(on);
  }
  function sendTrack() {
    var t = tracks[current];
    linkPost({ type: 'track', track: {
      title: t ? t.name : '未在播放',
      artist: t ? (t.artist || '') : '',
      id: t && t.id ? t.id : null,
      playing: !!(t && current >= 0 && !audio.paused)
    }});
  }
  function applyNotch(p) {
    if (!p) return;
    curNotch = { enabled: !!p.enabled, freq: +p.freq || 1000, q: +p.q || 8, depth: (p.depth == null ? 1 : +p.depth) };
    var b = $('notchBadge');
    if (b) {
      if (linked) {
        b.textContent = '工作台全链路处理（不是破喇叭）';
        b.classList.add('on');
      } else if (curNotch.enabled) {
        var hz = curNotch.freq >= 1000 ? (curNotch.freq / 1000).toFixed(2) + ' kHz' : Math.round(curNotch.freq) + ' Hz';
        b.textContent = '削频：' + hz + ' · Q ' + curNotch.q.toFixed(1) + ' · ' + Math.round(curNotch.depth * 100) + '%';
        b.classList.add('on');
      } else {
        b.textContent = '削频：未启用（到工作台调）';
        b.classList.remove('on');
      }
    }
    var nl = $('mNotch');
    if (nl) {
      nl.textContent = linked ? 'reasim 全链路' : (curNotch.enabled ? ('削频 ' + Math.round(curNotch.freq) + 'Hz') : '削频未启用');
      nl.classList.toggle('on', linked || curNotch.enabled);
    }
  }
  function applyMix(m) {
    if (!m) return;
    // Never treat 破喇叭 / broadcast as the NetEase mix path.
    if ($('fx')) $('fx').checked = false;
    if (m.notch) applyNotch(m.notch);
    else applyNotch(curNotch);
  }
  function linkOnMessage(m) {
    if (!m || m.from !== 'tools') return;
    if (m.type === 'bye') {
      linkPeerAt = 0;
      setLinked(false);
      return;
    }
    linkPeerAt = Date.now();
    setLinked(true);
    if (m.type === 'mix') applyMix(m);
    else if (m.type === 'notch') applyNotch(m.notch);
    else if (m.type === 'hello') { linkPost({ type: 'hello' }); sendTrack(); }
  }
  function linkPoll() {
    try {
      var raw = localStorage.getItem(LINK_KEY);
      if (raw) {
        var m = JSON.parse(raw);
        if (m && m.from === 'tools' && m.type !== 'bye' && m.ts && Date.now() - m.ts < 8000) linkOnMessage(m);
      }
    } catch (_) {}
    linkBuses().forEach(function (base) {
      fetch(base + '/link?room=' + encodeURIComponent(LINK_ROOM) + '&from=tools', { cache: 'no-store', mode: 'cors' })
        .then(function (r) { return r.ok ? r.json() : null; })
        .then(function (m) {
          if (m && m.from === 'tools' && m.type !== 'bye' && m.ts && Date.now() - m.ts < 8000) linkOnMessage(m);
        })
        .catch(function () {});
    });
  }
  if (LINK_CH) LINK_CH.onmessage = function (e) { linkOnMessage(e.data); };
  window.addEventListener('storage', function (e) {
    if (e.key === LINK_KEY && e.newValue) { try { linkOnMessage(JSON.parse(e.newValue)); } catch (_) {} }
  });
  function linkBye() { try { linkPost({ type: 'bye' }); } catch (_) {} }
  window.addEventListener('pagehide', function (e) { if (!e.persisted) linkBye(); });
  window.addEventListener('beforeunload', linkBye);
  setInterval(function () { linkPost({ type: 'hello' }); sendTrack(); linkPoll(); linkUI(); }, 2000);
  linkPost({ type: 'hello' }); linkPoll(); linkUI();

  $('searchForm').addEventListener('submit', async function (e) {
    e.preventDefault();
    var kw = $('q').value.trim();
    if (!kw) return;
    setStatus('搜索中…');
    try {
      var r = await fetch(API + '/search?s=' + encodeURIComponent(kw) + '&limit=40', { cache: 'no-store' });
      if (!r.ok) throw new Error('HTTP ' + r.status);
      var d = await r.json();
      tracks = d.songs || [];
      current = -1;
      $('listHead').textContent = '“' + esc(kw) + '” · ' + tracks.length + ' 首';
      renderList();
    } catch (err) {
      setStatus('搜索失败：' + (err.message || err), true);
    }
  });
})();
