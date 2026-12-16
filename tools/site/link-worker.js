/*
 * Cross-origin Reasim ↔ NetEase hello bus.
 * BroadcastChannel and localStorage never leave one origin
 * (127.0.0.1 ≠ localhost ≠ DESKTOP-U8G30SL ≠ file:// ≠ live Pages).
 *
 *   POST /link?room=hbmzz   { from: "tools"|"music", type, ... }
 *   GET  /link?room=hbmzz&from=tools|music
 *
 * Deployed as workers.dev script hbmzz-link (CORS *).
 */
const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
  'Access-Control-Allow-Headers': 'Content-Type',
};
const LINK_CACHE_URL = 'https://hbmzz-link.invalid/';

function json(body, status) {
  return new Response(JSON.stringify(body), {
    status: status || 200,
    headers: Object.assign({ 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' }, CORS),
  });
}

addEventListener('fetch', function (event) {
  event.respondWith(handle(event.request));
});

async function handle(req) {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS });
  const url = new URL(req.url);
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
