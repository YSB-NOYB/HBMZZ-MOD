/* =====================================================================
   HBMZZ 官网内部工具 · 访问保护 (site-guard v2)
   ---------------------------------------------------------------------
   与页面 <head> 内联引导互相校验，任一侧被删除/篡改即整页自毁。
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

  var KEY       = 'hbmzz-wzh-guard';
  /* 口令只以加盐 SHA-256 哈希保存，明文不落盘、不写入公开仓库 */
  var PASS_HASH = 'de4fce4f5d24a86825e0e34d92c06c5b8e754871b92bc8cb190236a03f06c325';
  var ANCHOR_ID = 'hbmzz-ga';
  var EXPECT    = {
    badge:         'HBZ-BADGE-7C1',
    'internal':          'HBZ-IT-7C1',
    'internal-badge':    'HBZ-ITB-7C1',
    'internal-notice':   'HBZ-ITN-7C1',
    'internal-aezz':     'HBZ-ITA-7C1'
  };

  function digest(s) { return sha256(s + '|' + KEY); }
  function anchor()  { return document.getElementById(ANCHOR_ID); }
  window.__HBMZZ_VERIFY__ = function (raw) { return digest(raw) === PASS_HASH; };

  var page = 'badge';
  try { var _a = anchor(); if (_a) page = _a.getAttribute('data-page') || 'badge'; } catch (e) {}
  /* 内部工具三页共用同一会话：入口验一次，两个工具页直接放行 */
  var INTERNAL_PAGES = { 'internal':1, 'internal-badge':1, 'internal-notice':1, 'internal-aezz':1 };
  var SKEY = INTERNAL_PAGES[page] ? 'hbz_internal_ok'
           : 'hbz_badge_ok';

  function boom(reason) {
    if (typeof window.__HBMZZ_BOOM__ === 'function') { window.__HBMZZ_BOOM__(reason); return; }
    if (window.__HBMZZ_DESTROYED) return;
    window.__HBMZZ_DESTROYED = true;
    try { sessionStorage.clear(); } catch (e) {}
    var h = '<!doctype html><html lang="zh-CN"><head><meta charset="utf-8"><title>完整性校验失败 · HBMZZ</title></head>' +
      '<body style="margin:0;background:#070809;color:#ff5b5b;font:600 14px Consolas,monospace;padding:40px">' +
      'INTEGRITY LOCK — 页面已销毁（' + reason + '）</body></html>';
    try { document.open(); document.write(h); document.close(); } catch (e) {}
    setInterval(function () {
      try { if (document.body) document.body.innerHTML = '<div style="padding:40px;color:#ff5b5b;font:600 14px Consolas,monospace">INTEGRITY LOCK — 页面已销毁</div>'; } catch (e) {}
    }, 400);
  }

  function integrity() {
    if (window.__HBMZZ_DESTROYED) return false;
    if (window.__HBMZZ_BOOTSTRAP__ !== true) { boom('内联引导缺失'); return false; }
    var a = anchor();
    if (!a) { boom('锚点缺失'); return false; }
    var pg = a.getAttribute('data-page'), tk = a.getAttribute('data-t');
    if (!pg || EXPECT[pg] !== tk) { boom('锚点校验不符'); return false; }
    if (typeof window.__HBMZZ_VERIFY__ !== 'function') { boom('校验函数缺失'); return false; }
    return true;
  }

  if (!integrity()) return;

  var gate     = document.getElementById('gate');
  var gateForm = document.getElementById('gateForm');
  var gateInput= document.getElementById('gateInput');
  var gateMsg  = document.getElementById('gateMsg');
  if (!gate || !gateForm || !gateInput) { boom('口令门结构缺失'); return; }

  function unlock() {
    gate.classList.add('hidden');
    try { if (typeof window.render === 'function') window.render(); } catch (e) {}
    try { if (typeof window.redraw === 'function') window.redraw(); } catch (e) {}
  }

  gateForm.addEventListener('submit', function (e) {
    e.preventDefault();
    if (!integrity()) return;
    var raw = gateInput.value;
    if (!raw) { gateMsg.textContent = '请输入口令'; return; }
    if (digest(raw) === PASS_HASH) {
      try { sessionStorage.setItem(SKEY, '1'); } catch (err) {}
      gateMsg.classList.add('ok'); gateMsg.textContent = '校验通过';
      unlock();
    } else {
      gateMsg.textContent = '口令不正确'; gateInput.select();
    }
  });

  var unlocked = false;
  try { unlocked = sessionStorage.getItem(SKEY) === '1'; } catch (e) {}
  if (unlocked) unlock();

  setInterval(function () {
    if (!integrity()) return;
    if (!gate || !gate.parentNode || !gateForm || !gateInput) { boom('口令门结构缺失'); return; }
    var u = false;
    try { u = sessionStorage.getItem(SKEY) === '1'; } catch (e) {}
    if (!u && gate.classList.contains('hidden')) gate.classList.remove('hidden');
  }, 700);

  window.__HBMZZ_GUARD_OK = true;
})();
