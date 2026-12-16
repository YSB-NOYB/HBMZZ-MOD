/* =====================================================================
   HBMZZ 官网内部工具 · 访问保护 (site-guard v2)
   ---------------------------------------------------------------------
   口令门只做口令校验；不设完整性自毁，页面永远可用。
   门 DOM 沿用官网原版浮层 (#gate)，本文件只接管校验与完整性监视。
   ===================================================================== */
(function () {
  'use strict';
  if (window.__HBMZZ_GUARD_OK) return;

  /* ---- 纯 JS SHA-256：不依赖 crypto.subtle，file:// 与 http 均可用 ---- */
  function sha256(message) {
    function rotr(v, b) { return (v >>> b) | (v << (32 - b)); }
    var K = [0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
      0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
      0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
      0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
      0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
      0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
      0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
      0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2];
    var H = [0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19];
    var bytes = [], i, c;
    for (i = 0; i < message.length; i++) {
      c = message.charCodeAt(i);
      if (c < 128) bytes.push(c);
      else if (c < 2048) bytes.push(0xC0 | (c >> 6), 0x80 | (c & 63));
      else if (c < 55296 || c >= 57344) bytes.push(0xE0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
      else { c = 65536 + ((c & 1023) << 10) | (message.charCodeAt(++i) & 1023);
        bytes.push(0xF0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63)); }
    }
    var bitLen = bytes.length * 8;
    bytes.push(0x80);
    while (bytes.length % 64 !== 56) bytes.push(0);
    var hi = Math.floor(bitLen / 4294967296), lo = bitLen >>> 0;
    bytes.push((hi >>> 24) & 255,(hi >>> 16) & 255,(hi >>> 8) & 255,hi & 255,
               (lo >>> 24) & 255,(lo >>> 16) & 255,(lo >>> 8) & 255,lo & 255);
    for (var off = 0; off < bytes.length; off += 64) {
      var w = new Array(64), t;
      for (t = 0; t < 16; t++) w[t] = (bytes[off+t*4]<<24)|(bytes[off+t*4+1]<<16)|(bytes[off+t*4+2]<<8)|bytes[off+t*4+3];
      for (t = 16; t < 64; t++) {
        var s0 = rotr(w[t-15],7)^rotr(w[t-15],18)^(w[t-15]>>>3);
        var s1 = rotr(w[t-2],17)^rotr(w[t-2],19)^(w[t-2]>>>10);
        w[t] = (w[t-16]+s0+w[t-7]+s1)|0;
      }
      var a=H[0],b=H[1],cc=H[2],d=H[3],e=H[4],f=H[5],g=H[6],h=H[7];
      for (t = 0; t < 64; t++) {
        var S1=rotr(e,6)^rotr(e,11)^rotr(e,25), ch=(e&f)^((~e)&g);
        var t1=(h+S1+ch+K[t]+w[t])|0;
        var S0=rotr(a,2)^rotr(a,13)^rotr(a,22), maj=(a&b)^(a&cc)^(b&cc);
        var t2=(S0+maj)|0;
        h=g;g=f;f=e;e=(d+t1)|0;d=cc;cc=b;b=a;a=(t1+t2)|0;
      }
      H[0]=(H[0]+a)|0;H[1]=(H[1]+b)|0;H[2]=(H[2]+cc)|0;H[3]=(H[3]+d)|0;
      H[4]=(H[4]+e)|0;H[5]=(H[5]+f)|0;H[6]=(H[6]+g)|0;H[7]=(H[7]+h)|0;
    }
    return H.map(function (x) { var s=(x>>>0).toString(16); while(s.length<8)s='0'+s; return s; }).join('');
  }

  /* 口令只以加盐 SHA-256 哈希保存，明文不落盘、不写入公开仓库。
     两套盐是历史页（工牌 / 内部工具）各自用过的；同一把钥匙对两套都过。 */
  var PASS_TABLE = [
    { salt: 'hbmzz-wzh-guard', hash: 'de4fce4f5d24a86825e0e34d92c06c5b8e754871b92bc8cb190236a03f06c325' },
    { salt: 'hbmzz-badge',     hash: '9c396e61f433320f7b89966f608dc50550183b52657da7abf0db66d696c637cd' }
  ];
  var ANCHOR_ID = 'hbmzz-ga';
  var EXPECT    = {
    badge:         'HBZ-BADGE-7C1',
    'internal':          'HBZ-IT-7C1',
    'internal-badge':    'HBZ-ITB-7C1',
    'internal-notice':   'HBZ-ITN-7C1',
    'internal-aezz':     'HBZ-ITA-7C1'
  };

  function cleanKey(s) {
    return String(s || '')
      .replace(/[\u200B-\u200D\uFEFF]/g, '')
      .replace(/^\s+|\s+$/g, '')
      .replace(/\s+/g, '');
  }
  function keyOk(raw) {
    var s = cleanKey(raw);
    if (!s) return false;
    var i;
    for (i = 0; i < PASS_TABLE.length; i++) {
      if (sha256(s + '|' + PASS_TABLE[i].salt) === PASS_TABLE[i].hash) return true;
    }
    return false;
  }
  function anchor()  { return document.getElementById(ANCHOR_ID); }
  window.__HBMZZ_VERIFY__ = function (raw) { return keyOk(raw); };

  var page = 'badge';
  try { var _a = anchor(); if (_a) page = _a.getAttribute('data-page') || 'badge'; } catch (e) {}
  /* 内部工具各页共用同一会话：入口验一次，子页直接放行 */
  var INTERNAL_PAGES = { 'internal':1, 'internal-badge':1, 'internal-notice':1, 'internal-aezz':1 };
  var SKEY = INTERNAL_PAGES[page] ? 'hbz_internal_ok'
           : 'hbz_badge_ok';

  var gate     = document.getElementById('gate');
  var gateForm = document.getElementById('gateForm');
  var gateInput= document.getElementById('gateInput');
  var gateMsg  = document.getElementById('gateMsg');
  if (!gate || !gateForm || !gateInput) return;

  function unlock() {
    gate.classList.add('hidden');
    try { if (typeof window.render === 'function') window.render(); } catch (e) {}
    try { if (typeof window.redraw === 'function') window.redraw(); } catch (e) {}
  }

  gateForm.addEventListener('submit', function (e) {
    e.preventDefault();
    var raw = gateInput.value;
    if (!cleanKey(raw)) { gateMsg.textContent = '请输入口令'; return; }
    if (keyOk(raw)) {
      try { sessionStorage.setItem(SKEY, '1'); } catch (err) {}
      gateMsg.classList.add('ok'); gateMsg.textContent = '校验通过';
      unlock();
    } else {
      gateMsg.textContent = '口令不正确'; gateInput.select();
    }
  });

  var unlocked = false;
  try { unlocked = sessionStorage.getItem(SKEY) === '1'; } catch (e) {}
  function isLocalPreview() {
    var h = String(location.hostname || '').toLowerCase();
    if (!h || h === 'localhost' || h === '127.0.0.1' || h === '::1' || h === '[::1]') return true;
    if (/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[0-1])\.)/.test(h)) return true;
    if (h.indexOf('.') === -1) return true;
    return false;
  }
  if (isLocalPreview()) {
    try { sessionStorage.setItem(SKEY, '1'); } catch (e) {}
    unlock();
  } else if (unlocked) unlock();

  setInterval(function () {
    if (!gate || !gate.parentNode || !gateForm || !gateInput) return;
    if (isLocalPreview()) { if (!gate.classList.contains('hidden')) unlock(); return; }
    var u = false;
    try { u = sessionStorage.getItem(SKEY) === '1'; } catch (e) {}
    if (!u && gate.classList.contains('hidden')) gate.classList.remove('hidden');
  }, 700);

  window.__HBMZZ_GUARD_OK = true;
})();
