/*
 * HBMZZ 官网 — 网易云音乐同源代理 Worker
 *
 * 为什么需要它：
 *   music.163.com 的旧 API 没有 CORS 头、也不认 JSONP 回调，浏览器从 https 页面
 *   直连会被拦；而且取到的 mp3 直链是 http://，在 https 页面会被混合内容策略拦。
 *   这个 Worker 挂在官网同源路径 /music-api/* 下，服务端去请求网易云并把结果
 *   原样回投，音频端点直接流式代理 mp3，浏览器全程只看到同源 https 请求。
 *
 * 端点：
 *   GET /music-api/search?s=<关键词>&limit=<条数>   搜歌
 *   GET /music-api/url?id=<歌曲id>                  取可播放 mp3 直链
 *   GET /music-api/play?id=<歌曲id>                 解析并流式代理音频
 *   GET /music-api/audio?u=<直链(编码)>             流式代理音频（支持 Range）
 *   GET /music-api/img?u=<封面直链(编码)>           流式代理封面图（http→https）
 *
 * 部署：
 *   python tools/site/deploy_nmc_worker.py
 *   （读 CF_TOKEN 环境变量；路由 hbm-zz.ysbdwz.dpdns.org/music-api/*）
 */

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
const REFERER = 'https://music.163.com/';
const CN_IP = '211.161.244.70';
const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type, Range',
  'Access-Control-Expose-Headers': 'Content-Length, Content-Range, Accept-Ranges',
};
const LINK_CACHE_URL = 'https://hbmzz-link.invalid/';

const SEARCH_API = 'https://music.163.com/api/search/get';
const OUTER_URL = 'https://music.163.com/song/media/outer/url';
const DETAIL_API = 'https://music.163.com/api/song/detail';
const PLAY_API = 'https://music.163.com/api/song/enhance/player/url';
const METING = 'https://api.injahow.cn/meting/?server=netease&type=url&id=';
const BR = 128000;

function json(body, status) {
  return new Response(JSON.stringify(body), {
    status: status || 200,
    headers: Object.assign({ 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' }, CORS),
  });
}

function neteaseHeaders() {
  return {
    'User-Agent': UA,
    'Referer': REFERER,
    'Origin': 'https://music.163.com',
    'Accept': 'application/json, text/plain, */*',
    'Cookie': 'os=pc; appver=8.10.35',
    'X-Real-IP': CN_IP,
    'X-Forwarded-For': CN_IP,
  };
}

function isCdnUrl(loc) {
  if (!loc) return false;
  var u = String(loc).trim();
  if (u.indexOf('//') === 0) u = 'https:' + u;
  if (!/^https?:\/\//i.test(u)) return false;
  if (/music\.163\.com\/404/i.test(u)) return false;
  if (/\/404\/?(?:\?|$)/.test(u)) return false;
  return /music\.126\.net/i.test(u);
}

function pickPlay(data, via) {
  if (!data || !data.url || data.url === 'null') return null;
  if (!isCdnUrl(data.url)) return null;
  return {
    url: data.url,
    code: 200,
    br: data.br || 0,
    size: data.size || 0,
    via: via,
    trial: !!(data.freeTrialInfo),
  };
}

async function search(kw, limit) {
  const url = SEARCH_API + '?s=' + encodeURIComponent(kw) +
    '&type=1&limit=' + limit + '&offset=0';
  const r = await fetch(url, { headers: neteaseHeaders() });
  if (!r.ok) throw new Error('search HTTP ' + r.status);
  const root = await r.json();
  const list = (root.result && root.result.songs) || [];
  const songs = [];
  const ids = [];
  for (const s of list) {
    if (!s || !s.id) continue;
    const artists = (s.artists || []).map(a => a.name).filter(Boolean).join(' ');
    const song = {
      id: s.id,
      name: s.name || ('歌曲 ' + s.id),
      artist: artists,
      album: (s.album && s.album.name) || '',
      pic: (s.album && (s.album.picUrl || s.album.pic)) || '',
      duration: s.duration || 0,
    };
    songs.push(song);
    if (!song.pic) ids.push(s.id);
  }

  // 搜索接口的 album.picUrl 常为 null；用 song/detail 批量补封面（一次请求）
  if (ids.length) {
    try {
      const detailUrl = DETAIL_API + '?ids=[' + ids.join(',') + ']';
      const dr = await fetch(detailUrl, { headers: neteaseHeaders() });
      if (dr.ok) {
        const droot = await dr.json();
        const pics = {};
        for (const d of (droot.songs || [])) {
          const pic = d.album && (d.album.picUrl || d.album.pic);
          if (pic) pics[d.id] = pic;
        }
        for (const song of songs) if (!song.pic && pics[song.id]) song.pic = pics[song.id];
      }
    } catch (e) {
      // 封面是锦上添花，失败就用占位图
    }
  }
  return { songs };
}

function fetchOpts(headers, redirect) {
  var opts = { headers: headers || neteaseHeaders(), redirect: redirect || 'follow' };
  if (typeof AbortSignal !== 'undefined' && AbortSignal.timeout) {
    opts.signal = AbortSignal.timeout(8000);
  }
  return opts;
}

async function enhanceGet(id) {
  const url = PLAY_API + '?ids=[' + id + ']&id=' + id + '&br=' + BR;
  const r = await fetch(url, fetchOpts());
  if (!r.ok) return { url: null, code: r.status };
  const root = await r.json();
  const data = (root.data && root.data[0]) || {};
  const hit = pickPlay(data, 'api');
  if (hit) return hit;
  return { url: null, code: data.code == null ? (root.code == null ? -1 : root.code) : data.code };
}

async function metingUrl(id) {
  const r = await fetch(METING + id, fetchOpts({ 'User-Agent': UA, 'Accept': '*/*' }, 'manual'));
  const loc = r.headers.get('Location');
  if (isCdnUrl(loc)) return { url: loc, code: 200, via: 'meting' };
  if (r.ok) {
    const ct = r.headers.get('Content-Type') || '';
    if (/json/i.test(ct)) {
      const d = await r.json();
      const u = d.url || (typeof d.data === 'string' ? d.data : '') || '';
      if (isCdnUrl(u)) return { url: u, code: 200, via: 'meting' };
    }
  }
  return null;
}

async function playUrl(id) {
  // Cloudflare IP 上 outer/url 几乎总是 Location: http://music.163.com/404。
  // 绝不能把 404 当成成功。enhance 在 CF 上也常被网易按 IP 拒绝。
  // injahow meting 从国内源解析出 https 126.net 直链，再由本 Worker 流式代理。
  try {
    const viaMeting = await metingUrl(id);
    if (viaMeting && viaMeting.url) return viaMeting;
  } catch (e) {
    // fall through
  }

  try {
    const outer = await fetch(OUTER_URL + '?id=' + id + '.mp3', fetchOpts(neteaseHeaders(), 'manual'));
    const loc = outer.headers.get('Location');
    if (isCdnUrl(loc)) return { url: loc, code: 200, via: 'outer' };
  } catch (e) {
    // fall through
  }

  try {
    const got = await enhanceGet(id);
    if (got && got.url) return got;
    return { url: null, code: (got && got.code) || 404 };
  } catch (e) {
    return { url: null, code: 404 };
  }
}

async function stream(req, rawUrl, isAudio) {
  let link;
  try { link = decodeURIComponent(rawUrl); } catch (e) { link = rawUrl; }
  if (!/^https?:\/\//i.test(link)) return json({ error: 'bad url' }, 400);
  if (isAudio && !isCdnUrl(link)) return json({ error: 'not a cdn url' }, 400);

  const headers = { 'User-Agent': UA, 'Referer': REFERER };
  const range = req.headers.get('Range');
  if (range && isAudio) headers['Range'] = range;

  const upstream = await fetch(link, { headers, redirect: 'follow' });
  const ct = upstream.headers.get('Content-Type') || '';
  if (isAudio && (upstream.status >= 400 || /html/i.test(ct))) {
    return json({ error: 'upstream ' + upstream.status, type: ct }, 502);
  }

  const outHeaders = new Headers(CORS);
  if (isAudio) {
    outHeaders.set('Content-Type', ct.indexOf('audio') >= 0 ? ct : 'audio/mpeg');
    outHeaders.set('Accept-Ranges', 'bytes');
    outHeaders.set('Cache-Control', 'no-store');
    const cr = upstream.headers.get('Content-Range');
    if (cr) outHeaders.set('Content-Range', cr);
  } else {
    outHeaders.set('Content-Type', ct.indexOf('image') >= 0 ? ct : 'image/jpeg');
    outHeaders.set('Cache-Control', 'public, max-age=86400');
  }
  const cl = upstream.headers.get('Content-Length');
  if (cl) outHeaders.set('Content-Length', cl);

  return new Response(upstream.body, { status: upstream.status, headers: outHeaders });
}

addEventListener('fetch', function (event) {
  event.respondWith(handle(event.request));
});

async function handle(req) {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS });

  const url = new URL(req.url);
  const path = url.pathname.replace(/\/+$/, '');

  try {
    if (path.endsWith('/link')) {
      const room = (url.searchParams.get('room') || 'hbmzz').replace(/[^a-zA-Z0-9._:-]/g, '').slice(0, 64) || 'hbmzz';
      if (req.method === 'POST') {
        var msg = await req.json();
        if (!msg || typeof msg !== 'object') return json({ error: 'bad json' }, 400);
        if (msg.from !== 'tools' && msg.from !== 'music') return json({ error: 'bad from' }, 400);
        msg.ts = Date.now();
        msg.room = room;
        await caches.default.put(LINK_CACHE_URL + room + '/' + msg.from, new Response(JSON.stringify(msg), {
          headers: { 'Content-Type': 'application/json', 'Cache-Control': 'max-age=30' },
        }));
        return json({ ok: true, ts: msg.ts });
      }
      const from = url.searchParams.get('from') === 'tools' ? 'tools' : 'music';
      const hit = await caches.default.match(LINK_CACHE_URL + room + '/' + from);
      if (!hit) return json(null);
      return new Response(await hit.text(), {
        headers: Object.assign({ 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' }, CORS),
      });
    }
    if (path.endsWith('/search')) {
      const kw = (url.searchParams.get('s') || '').trim();
      if (!kw) return json({ songs: [] });
      let limit = parseInt(url.searchParams.get('limit') || '20', 10);
      if (!limit || limit < 1) limit = 20;
      if (limit > 40) limit = 40;
      return json(await search(kw, limit));
    }
    if (path.endsWith('/url')) {
      const id = (url.searchParams.get('id') || '').trim();
      if (!/^\d+$/.test(id)) return json({ url: null, code: -1 });
      return json(await playUrl(id));
    }
    if (path.endsWith('/play')) {
      const id = (url.searchParams.get('id') || '').trim();
      if (!/^\d+$/.test(id)) return json({ error: 'bad id' }, 400);
      const got = await playUrl(id);
      if (!got.url) return json({ error: 'no url', code: got.code }, 404);
      return await stream(req, got.url, true);
    }
    if (path.endsWith('/audio')) {
      const u = url.searchParams.get('u');
      if (!u) return json({ error: 'missing u' }, 400);
      return await stream(req, u, true);
    }
    if (path.endsWith('/img')) {
      const u = url.searchParams.get('u');
      if (!u) return json({ error: 'missing u' }, 400);
      return await stream(req, u, false);
    }
    return json({ error: 'not found' }, 404);
  } catch (e) {
    return json({ error: String((e && e.message) || e) }, 502);
  }
}
