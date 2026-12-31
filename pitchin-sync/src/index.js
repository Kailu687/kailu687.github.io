// PitchIn live sync. Stores one end-to-end encrypted blob per trip room and
// relays updates to connected devices. The server never sees trip contents:
// clients encrypt with a key that only lives in the trip's share code.
const ORIGINS = ['https://kailashamarnath.me', 'https://app.tripsplitter.local', 'http://127.0.0.1:8099', 'http://localhost:8099'];
const MAX = 400000; // bytes per room

function cors(req) {
  const o = req.headers.get('Origin') || '';
  return {
    'Access-Control-Allow-Origin': ORIGINS.includes(o) || o.endsWith('.claudeusercontent.com') ? o : ORIGINS[0],
    'Access-Control-Allow-Methods': 'GET,PUT,OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type,X-Auth',
    'Vary': 'Origin',
  };
}

export default {
  async fetch(req, env) {
    if (req.method === 'OPTIONS') return new Response(null, { headers: cors(req) });
    const path = new URL(req.url).pathname;
    const inv = path.match(/^\/i\/([a-f0-9]{24})$/);
    const m = path.match(/^\/r\/([A-Za-z0-9_-]{16,64})(\/ws)?$/);
    if (!m && !inv) return new Response('PitchIn sync', { status: 404, headers: cors(req) });
    // Limit wrong room-code guesses: 30 misses per IP per 10 minutes.
    const rl = inv && req.method === 'GET' ? env.ROOMS.get(env.ROOMS.idFromName('rl:' + (req.headers.get('CF-Connecting-IP') || 'x'))) : null;
    if (rl && (await rl.fetch('https://rl/rl/check')).status === 429) return new Response(JSON.stringify({ data: null, error: 'Too many tries. Wait a few minutes.' }), { status: 429, headers: { ...cors(req), 'Content-Type': 'application/json' } });
    const stub = env.ROOMS.get(env.ROOMS.idFromName(inv ? 'i:' + inv[1] : m[1]));
    const res = await stub.fetch(req);
    if (rl && res.status === 404) await rl.fetch('https://rl/rl/miss');
    if (res.webSocket) return res;
    const h = new Headers(res.headers);
    for (const [k, v] of Object.entries(cors(req))) h.set(k, v);
    return new Response(res.body, { status: res.status, headers: h });
  },
};

export class Room {
  constructor(state) { this.state = state; }
  async fetch(req) {
    const url = new URL(req.url);
    if (url.pathname.startsWith('/i/')) return this.invite(req);
    if (url.pathname.startsWith('/rl/')) {
      const now = Date.now(), win = 600000;
      let h = ((await this.state.storage.get('h')) || []).filter(t => now - t < win);
      if (url.pathname === '/rl/miss') { h.push(now); await this.state.storage.put('h', h); return new Response('ok'); }
      return new Response(h.length >= 30 ? 'slow' : 'ok', { status: h.length >= 30 ? 429 : 200 });
    }
    if (url.pathname.endsWith('/ws')) {
      if (req.headers.get('Upgrade') !== 'websocket') return new Response('Expected websocket', { status: 426 });
      const pair = new WebSocketPair();
      this.state.acceptWebSocket(pair[1]);
      return new Response(null, { status: 101, webSocket: pair[0] });
    }
    if (req.method === 'GET') {
      const doc = await this.state.storage.get('doc');
      return Response.json(doc ? { v: doc.v, data: doc.data } : { v: 0, data: null });
    }
    if (req.method === 'PUT') {
      const auth = req.headers.get('X-Auth') || '';
      if (auth.length < 32 || auth.length > 128) return new Response('Bad auth', { status: 401 });
      const body = await req.text();
      if (body.length > MAX) return new Response('Too big', { status: 413 });
      let data; try { data = JSON.parse(body).data } catch (e) { return new Response('Bad JSON', { status: 400 }) }
      if (typeof data !== 'string') return new Response('Bad data', { status: 400 });
      const owner = await this.state.storage.get('auth');
      if (owner && owner !== auth) return new Response('Wrong key', { status: 403 });
      const old = await this.state.storage.get('doc');
      const v = (old ? old.v : 0) + 1;
      await this.state.storage.put({ auth, doc: { v, data, at: Date.now() } });
      const msg = JSON.stringify({ v, data });
      for (const ws of this.state.getWebSockets()) { try { ws.send(msg) } catch (e) {} }
      return Response.json({ v });
    }
    return new Response('Method not allowed', { status: 405 });
  }
  // Short room codes: an invite holds the trip's share code, encrypted with a key
  // derived from the room code, which the server never receives. Kept until the trip owner replaces it.
  async invite(req) {
    if (req.method === 'GET') {
      const inv = await this.state.storage.get('inv');
      if (!inv) return Response.json({ data: null }, { status: 404 });
      return Response.json({ data: inv.data });
    }
    if (req.method === 'PUT') {
      const auth = req.headers.get('X-Auth') || '';
      if (auth.length < 32 || auth.length > 128) return new Response('Bad auth', { status: 401 });
      const body = await req.text();
      if (body.length > MAX) return new Response('Too big', { status: 413 });
      let data; try { data = JSON.parse(body).data } catch (e) { return new Response('Bad JSON', { status: 400 }) }
      if (typeof data !== 'string') return new Response('Bad data', { status: 400 });
      const old = await this.state.storage.get('inv');
      if (old && old.auth !== auth) return new Response('Code taken', { status: 409 });
      await this.state.storage.put('inv', { auth, data, at: Date.now() });
      return Response.json({ ok: true });
    }
    return new Response('Method not allowed', { status: 405 });
  }
  webSocketMessage(ws, m) { if (m === 'ping') ws.send('pong'); }
  webSocketClose(ws) { try { ws.close() } catch (e) {} }
}
