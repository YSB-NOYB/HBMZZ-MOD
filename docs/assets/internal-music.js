/* HBMZZ 内部工具 · 网易云播放器（从原 music.html 并入，无口令逻辑） */
(function () {
  'use strict';
  var API = (location.hostname === 'hbm-zz.ysbdwz.dpdns.org')
    ? '/music-api'
    : 'https://hbm-zz.ysbdwz.dpdns.org/music-api';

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

  async function resolveURL(id) {
    try {
      var r = await fetch(API + '/url?id=' + id, { cache: 'no-store' });
      if (r.ok) {
        var d = await r.json();
        if (d.url && !/\/404$/.test(d.url) && /music\.126\.net/.test(d.url)) {
          return { src: API + '/audio?u=' + encodeURIComponent(d.url), direct: d.url, via: 'worker' };
        }
      }
    } catch (e) { /* fallback */ }
    var outer = 'https://music.163.com/song/media/outer/url?id=' + id + '.mp3';
    return { src: outer, direct: outer, via: 'browser' };
  }

  async function play(i) {
    if (i < 0 || i >= tracks.length) return;
    current = i;
    renderList();
    nowMeta();
    $('btnPlay').textContent = '…';
    resolvedURL = '';
    var t = tracks[i];
    try {
      var r = await resolveURL(t.id);
      resolvedURL = r.direct;
      $('lnWorker').href = r.direct;
      audio.src = r.src;
      audio.volume = $('vol').value / 100;
      try { sendTrack(); } catch (_) {}
      audio.play().then(function () {
        $('btnPlay').textContent = '❚❚';
        try { sendTrack(); } catch (_) {}
      }).catch(function () { $('btnPlay').textContent = '▶'; });
    } catch (e) {
      $('btnPlay').textContent = '▶';
      setStatus('播放失败：' + (e.message || e), true);
    }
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
  }
  function reroute() {
    if (!actx || !audioIn) return;
    try { audioIn.disconnect(); } catch (_) {}
    try { fxChain.out.disconnect(); } catch (_) {}
    if ($('fx').checked) { audioIn.connect(fxChain.in); fxChain.out.connect(dryGain); fxChain.out.connect(notchNode); }
    else { audioIn.connect(dryGain); audioIn.connect(notchNode); }
    try { actx.resume(); } catch (_) {}
  }
  $('fx').addEventListener('change', function () { buildFX(); reroute(); });

  var LINK_KEY = 'hbmzz-audio-link';
  var LINK_CH = null;
  try { if (window.BroadcastChannel) LINK_CH = new BroadcastChannel('hbmzz-music-link'); } catch (e) {}
  var linkPeerAt = 0;
  var curNotch = { enabled: false, freq: 1000, q: 8, depth: 1 };
  function linkPost(msg) {
    msg.from = 'music'; msg.ts = Date.now();
    if (LINK_CH) { try { LINK_CH.postMessage(msg); } catch (e) {} }
    try { localStorage.setItem(LINK_KEY, JSON.stringify(msg)); } catch (e) {}
  }
  function linkUI() {
    var on = (Date.now() - linkPeerAt) < 8000;
    var bar = $('mlink');
    if (!bar) return;
    bar.classList.toggle('online', on);
    $('mLinkState').textContent = on ? '已连接' : '未连接';
  }
  function sendTrack() {
    var t = tracks[current];
    linkPost({ type: 'track', track: {
      title: t ? t.name : '未在播放',
      artist: t ? (t.artist || '') : '',
      playing: !!(t && current >= 0 && !audio.paused)
    }});
  }
  function applyNotch(p) {
    if (!p) return;
    curNotch = { enabled: !!p.enabled, freq: +p.freq || 1000, q: +p.q || 8, depth: (p.depth == null ? 1 : +p.depth) };
    buildFX();
    if (actx && notchNode) {
      var t = actx.currentTime, d = curNotch.enabled ? curNotch.depth : 0;
      notchNode.frequency.setTargetAtTime(curNotch.freq, t, 0.02);
      notchNode.Q.setTargetAtTime(curNotch.q, t, 0.02);
      dryGain.gain.setTargetAtTime(1 - d, t, 0.02);
      wetGain.gain.setTargetAtTime(d, t, 0.02);
    }
    var b = $('notchBadge');
    if (!b) return;
    if (curNotch.enabled) {
      var hz = curNotch.freq >= 1000 ? (curNotch.freq / 1000).toFixed(2) + ' kHz' : Math.round(curNotch.freq) + ' Hz';
      b.textContent = '削频：' + hz + ' · Q ' + curNotch.q.toFixed(1) + ' · ' + Math.round(curNotch.depth * 100) + '%';
      b.classList.add('on');
    } else { b.textContent = '削频：未启用（到「工具」页调）'; b.classList.remove('on'); }
    var nl = $('mNotch');
    if (nl) {
      nl.textContent = curNotch.enabled ? ('削频 ' + Math.round(curNotch.freq) + 'Hz') : '削频未启用';
      nl.classList.toggle('on', curNotch.enabled);
    }
  }
  function linkOnMessage(m) {
    if (!m || m.from !== 'tools') return;
    linkPeerAt = Date.now(); linkUI();
    if (m.type === 'notch') applyNotch(m.notch);
    else if (m.type === 'hello') linkPost({ type: 'hello' });
  }
  if (LINK_CH) LINK_CH.onmessage = function (e) { linkOnMessage(e.data); };
  window.addEventListener('storage', function (e) {
    if (e.key === LINK_KEY && e.newValue) { try { linkOnMessage(JSON.parse(e.newValue)); } catch (_) {} }
  });
  setInterval(function () { linkPost({ type: 'hello' }); sendTrack(); linkUI(); }, 3500);
  linkPost({ type: 'hello' }); linkUI();

  $('searchForm').addEventListener('submit', async function (e) {
    e.preventDefault();
    var kw = $('q').value.trim();
    if (!kw) return;
    setStatus('搜索中…');
    try {
      var r = await fetch(API + '/search?s=' + encodeURIComponent(kw) + '&limit=20', { cache: 'no-store' });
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
