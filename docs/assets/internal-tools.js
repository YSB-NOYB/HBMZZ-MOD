/* =====================================================================
   HBMZZ 官网 · 内部工具浮层入口
   ---------------------------------------------------------------------
   点击导航「内部工具」在当前页浮出密钥小窗（样式与原工牌密码门完全一致）。
   校验通过后在本窗内摆出两个工具：工牌生成器 + 裁员通知生成器。
   两个工具页为无密钥版本（internal/*.html），外层验过即可，内层不再要口令。
   口令与 site-guard.js 完全一致，会话内保持解锁。
   ===================================================================== */
(function () {
  'use strict';
  if (window.__HBMZZ_IT_READY__) return;
  window.__HBMZZ_IT_READY__ = true;

  /* ---- 纯 JS SHA-256，与 site-guard.js 逐字一致 ---- */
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
  var PASS_HASH = 'de4fce4f5d24a86825e0e34d92c06c5b8e754871b92bc8cb190236a03f06c325';
  var SKEY      = 'hbz_wzh_ok';
  function digest(s) { return sha256(s + '|' + KEY); }

  /* ---- 防篡改：与页面内联引导互相校验，任一侧被删/改即自毁 ---- */
  var ANCHOR_ID = 'hbmzz-it-ga';
  var EXPECT_TK = 'HBZ-IT-7C1';
  function anchor() { return document.getElementById(ANCHOR_ID); }
  function destroy(reason) {
    if (typeof window.__HBMZZ_IT_BOOM__ === 'function') { window.__HBMZZ_IT_BOOM__(reason); return; }
    if (window.__HBMZZ_IT_DESTROYED) return;
    window.__HBMZZ_IT_DESTROYED = true;
    try { sessionStorage.removeItem(SKEY); } catch (e) {}
    var o = document.getElementById('itOverlay'); if (o && o.parentNode) o.parentNode.removeChild(o);
    var s = document.getElementById('itStyles'); if (s && s.parentNode) s.parentNode.removeChild(s);
  }
  function integrity() {
    if (window.__HBMZZ_IT_DESTROYED) return false;
    if (window.__HBMZZ_IT_BOOT__ !== true) { destroy('内联引导缺失'); return false; }
    var a = anchor();
    if (!a || a.getAttribute('data-t') !== EXPECT_TK) { destroy('锚点校验不符'); return false; }
    if (typeof window.__HBMZZ_IT_VERIFY__ !== 'function') { destroy('校验函数缺失'); return false; }
    return true;
  }
  if (!integrity()) return;
  /* 用真实校验覆盖内联占位 */
  window.__HBMZZ_IT_VERIFY__ = function (raw) { return digest(raw) === PASS_HASH; };

  /* ---- 样式：门完全复刻 badge.html 的 #gate / .gate-card ---- */
  var css =
    '#itOverlay[hidden],#itGate[hidden],#itPanel[hidden]{display:none!important}' +
    '#itOverlay{position:fixed;inset:0;z-index:300;background:rgba(7,8,9,.94);backdrop-filter:blur(6px);' +
      'display:flex;align-items:flex-start;justify-content:center;padding:24px;overflow:auto}' +
    '#itOverlay.locked{align-items:center;overflow:hidden}' +
    '#itGate{width:min(400px,100%);border:1px solid var(--line,#232a33);border-radius:var(--radius,3px);' +
      'background:var(--panel,#0f1318);padding:26px 24px}' +
    '#itGate h3{margin:0 0 6px;font:700 17px/1.3 var(--mono,monospace);letter-spacing:.02em;color:var(--text,#d9e0e8)}' +
    '#itGate p{margin:0 0 18px;color:var(--text-dim,#93a0b0);font:500 13px/1.5 var(--sans,sans-serif)}' +
    '#itGate input{width:100%;box-sizing:border-box;background:var(--panel-2,#141a20);border:1px solid var(--line,#232a33);' +
      'border-radius:2px;color:var(--text,#d9e0e8);padding:11px 12px;font:500 15px/1.4 var(--mono,monospace);' +
      'letter-spacing:.14em;outline:none;transition:border-color .15s}' +
    '#itGate input:focus{border-color:var(--amber-dim,#8a5c14)}' +
    '#itMsg{min-height:18px;margin-top:10px;font:500 12px/1.4 var(--mono,monospace);color:#e04a4a}' +
    '#itMsg.ok{color:var(--mint,#43d9a3)}' +
    '#itGate .it-close{margin-top:16px;background:none;border:0;color:var(--text-mute,#67737f);' +
      'font:500 12px var(--mono,monospace);cursor:pointer;padding:6px}' +
    '#itGate .it-close:hover{color:var(--text,#d9e0e8)}' +
    '#itPanel{width:min(1100px,100%);margin:0 auto}' +
    '#itPanel .it-bar{position:sticky;top:0;z-index:2;display:flex;align-items:center;gap:12px;' +
      'padding:12px 16px;margin-bottom:18px;border:1px solid var(--line,#232a33);border-radius:var(--radius,3px);' +
      'background:rgba(15,19,24,.96);backdrop-filter:blur(8px)}' +
    '#itPanel .it-bar .t{font:700 14px var(--mono,monospace);color:var(--amber,#f5a524);letter-spacing:.04em}' +
    '#itPanel .it-bar .s{font:500 11.5px var(--mono,monospace);color:var(--text-mute,#67737f)}' +
    '#itPanel .it-bar .it-close{margin-left:auto;background:none;border:1px solid var(--line,#232a33);' +
      'border-radius:2px;color:var(--text-dim,#93a0b0);font:600 12px var(--mono,monospace);cursor:pointer;padding:6px 12px}' +
    '#itPanel .it-bar .it-close:hover{color:var(--text,#d9e0e8);border-color:var(--amber-dim,#8a5c14)}' +
    '#itPanel .embed-card{background:linear-gradient(180deg,var(--panel-2,#141a20),var(--panel,#0f1318));' +
      'border:1px solid var(--line,#232a33);border-radius:var(--radius,3px);overflow:hidden;margin-bottom:22px}' +
    '#itPanel .embed-hd{display:flex;align-items:center;gap:10px;padding:12px 16px;border-bottom:1px solid var(--line,#232a33);' +
      'font:600 13px var(--mono,monospace);color:var(--text,#d9e0e8)}' +
    '#itPanel .embed-hd .tag{color:var(--amber,#f5a524);font-weight:700}' +
    '#itPanel .embed-hd .hint{margin-left:auto;color:var(--text-mute,#67737f);font:500 11px var(--mono,monospace)}' +
    '#itPanel .embed-frame{display:block;width:100%;height:1320px;border:0;background:var(--bg,#0a0c0f)}' +
    '@media(max-width:760px){#itPanel .embed-frame{height:1500px}}';

  var st = document.createElement('style');
  st.id = 'itStyles';
  st.textContent = css;
  (document.head || document.documentElement).appendChild(st);

  var overlay, gate, panel, pass, msg, closeGate;

  function isUnlocked() {
    try { return sessionStorage.getItem(SKEY) === '1'; } catch (e) { return false; }
  }
  function markUnlocked() {
    try { sessionStorage.setItem(SKEY, '1'); } catch (e) {}
  }

  function showGate() {
    gate.hidden = false;
    panel.hidden = true;
    overlay.classList.add('locked');
    document.body.style.overflow = 'hidden';
    setTimeout(function () { try { pass.focus(); } catch (e) {} }, 30);
  }
  function showPanel() {
    gate.hidden = true;
    panel.hidden = false;
    overlay.classList.remove('locked');
    try { document.body.style.overflow = ''; } catch (e) {}
  }
  function close() {
    overlay.hidden = true;
    try { document.body.style.overflow = ''; } catch (e) {}
  }
  function open() {
    build();
    overlay.hidden = false;
    try { overlay.scrollTop = 0; } catch (e) {}
    if (isUnlocked()) showPanel();
    else showGate();
  }

  function bind() {
    gate.addEventListener('submit', function (e) {
      e.preventDefault();
      if (!integrity()) return;
      var raw = pass.value;
      if (!raw) { msg.className = ''; msg.textContent = '请输入口令'; return; }
      if (digest(raw) === PASS_HASH) {
        markUnlocked();
        msg.className = 'ok'; msg.textContent = '校验通过';
        setTimeout(showPanel, 250);
      } else {
        msg.className = ''; msg.textContent = '口令不正确';
        try { pass.select(); } catch (er) {}
      }
    });
    closeGate.addEventListener('click', close);
    var barClose = document.getElementById('itBarClose');
    if (barClose) barClose.addEventListener('click', close);
    overlay.addEventListener('click', function (e) {
      if (e.target === overlay && overlay.classList.contains('locked')) close();
    });
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && overlay && !overlay.hidden) close();
    });
  }

  function build() {
    if (overlay) return;
    overlay = document.createElement('div');
    overlay.id = 'itOverlay';
    overlay.hidden = true;
    overlay.innerHTML =
      '<form class="gate-card" id="itGate" autocomplete="off">' +
        '<h3>内部工具 · 需要口令</h3>' +
        '<p>工牌生成器是内部使用。输入口令后解锁，本次会话有效。</p>' +
        '<input id="itPass" type="password" placeholder="口令" autocomplete="current-password" spellcheck="false">' +
        '<div id="itMsg"></div>' +
        '<button class="btn primary" type="submit" style="margin-top:14px;width:100%">解锁</button>' +
        '<button class="it-close" id="itClose" type="button">取消</button>' +
      '</form>' +
      '<div id="itPanel" hidden>' +
        '<div class="it-bar">' +
          '<span class="t">内部工具</span>' +
          '<span class="s">本地生成 · 不上传、不留存</span>' +
          '<button class="it-close" id="itBarClose" type="button">关闭 ×</button>' +
        '</div>' +
        '<div class="embed-card">' +
          '<div class="embed-hd"><span class="tag">01</span> 工牌生成器 <span class="hint">本地生成</span></div>' +
          '<iframe class="embed-frame" src="internal/badge-frame.html" title="工牌生成器" loading="lazy"></iframe>' +
        '</div>' +
        '<div class="embed-card">' +
          '<div class="embed-hd"><span class="tag">02</span> 裁员通知生成器 <span class="hint">本地生成</span></div>' +
          '<iframe class="embed-frame" src="internal/notice-frame.html" title="裁员通知生成器" loading="lazy"></iframe>' +
        '</div>' +
      '</div>';
    (document.body || document.documentElement).appendChild(overlay);
    gate      = document.getElementById('itGate');
    panel     = document.getElementById('itPanel');
    pass      = document.getElementById('itPass');
    msg       = document.getElementById('itMsg');
    closeGate = document.getElementById('itClose');
    bind();
  }

  /* ---- 拦截导航「内部工具」点击：不跳页，浮出小窗 ---- */
  function isToolLink(a) {
    if (!a) return false;
    var href = a.getAttribute('href') || '';
    var text = (a.textContent || '').trim();
    return href === '#internal-tools' || text === '内部工具' || text === '工牌';
  }
  document.addEventListener('click', function (e) {
    var a = e.target;
    while (a && a !== document && a.tagName !== 'A') a = a.parentNode;
    if (a && isToolLink(a)) { e.preventDefault(); open(); }
  });

  /* 组件就位，通知内联引导；并持续互相校验 */
  window.__HBMZZ_IT_OK__ = true;
  setInterval(function () {
    if (!integrity()) return;
    var o = document.getElementById('itOverlay');
    var g = document.getElementById('itGate');
    var pn = document.getElementById('itPanel');
    if (!o || !g || !pn || !pass || !msg) { destroy('浮层结构缺失'); return; }
    var u = false; try { u = sessionStorage.getItem(SKEY) === '1'; } catch (e) {}
    if (!u && pn && !pn.hidden) showGate();
  }, 800);
})();
