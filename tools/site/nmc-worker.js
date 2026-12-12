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
 *   GET /music-api/audio?u=<直链(编码)>             流式代理音频（支持 Range）
 *   GET /music-api/img?u=<封面直链(编码)>           流式代理封面图（http→https）
 *
 * 部署：
 *   python tools/site/deploy_nmc_worker.py
 *   （读 CF_TOKEN 环境变量；路由 hbm-zz.ysbdwz.dpdns.org/music-api/*）
 */

const UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';
const REFERER = 'https://music.163.com/';
const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type, Range',
  'Access-Control-Expose-Headers': 'Content-Length, Content-Range, Accept-Ranges',
};

const SEARCH_API = 'https://music.163.com/api/search/get';
const PLAY_API = 'https://music.163.com/api/song/enhance/player/url';
const OUTER_URL = 'https://music.163.com/song/media/outer/url';
const DETAIL_API = 'https://music.163.com/api/song/detail';
const BR = 128000;

function json(body, status) {
  return new Response(JSON.stringify(body), {
    status: status || 200,
    headers: Object.assign({ 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' }, CORS),
  });
}

function neteaseHeaders() {
  return { 'User-Agent': UA, 'Referer': REFERER, 'Accept': 'application/json, text/plain, */*' };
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

async function playUrl(id) {
  // 主路径：outer/url 是一个 302，NetEase 会把免费歌曲直接重定向到 mp3 CDN。
  // 它不依赖登录 cookie，比 enhance/player/url 在服务器 IP 上稳定得多。
  try {
    const outer = await fetch(OUTER_URL + '?id=' + id + '.mp3', {
      headers: neteaseHeaders(),
      redirect: 'manual',
    });
    const loc = outer.headers.get('Location');
    if (loc && /^https?:\/\//i.test(loc)) {
      return { url: loc, code: 200, via: 'outer' };
    }
  } catch (e) {
    // fall through
  }

  // 回退：enhance/player/url（部分歌曲 outer 不给直链时可试）
  try {
    const url = PLAY_API + '?ids=[' + id + ']&br=' + BR;
    const r = await fetch(url, { headers: neteaseHeaders() });
    if (r.ok) {
      const root = await r.json();
      const data = (root.data && root.data[0]) || {};
      if (data.code === 200 && data.url && data.url !== 'null') {
        return { url: data.url, code: 200, br: data.br || 0, size: data.size || 0, via: 'api' };
      }
      return { url: null, code: data.code == null ? -1 : data.code };
    }
  } catch (e) {
    // fall through
  }
  return { url: null, code: 404 };
}

async function stream(req, rawUrl, isAudio) {
  let link;
  try { link = decodeURIComponent(rawUrl); } catch (e) { link = rawUrl; }
  if (!/^https?:\/\//i.test(link)) return json({ error: 'bad url' }, 400);

  const headers = { 'User-Agent': UA, 'Referer': REFERER };
  const range = req.headers.get('Range');
  if (range && isAudio) headers['Range'] = range;

  const upstream = await fetch(link, { headers, redirect: 'follow' });
  const outHeaders = new Headers(CORS);
  const ct = upstream.headers.get('Content-Type') || '';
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
