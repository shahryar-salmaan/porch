// The live connection: Porch says "there is something new" and the bot asks what. No words travel here.
// It saves a lot of internet. Without it (an old Node.js), the bot asks every few seconds instead.
import { log } from './log.js';

export class Live {
  constructor(api, onNews) { Object.assign(this, { api, onNews, on: false, wait: 2000, channel: null }); }

  open(channel) {
    if (typeof WebSocket === 'undefined' || !channel || this.channel === channel) return;
    clearTimeout(this.retry);
    clearInterval(this.beat);
    const old = this.socket;
    this.socket = null;
    this.on = false;
    this.wait = 2000;
    old?.close();
    this.channel = channel;
    this.#connect();
  }

  #connect() {
    const ws = new WebSocket(`${this.api.api.replace(/^http/, 'ws')}/realtime/v1/websocket?apikey=${encodeURIComponent(this.api.publicKey)}&vsn=1.0.0`);
    this.socket = ws;
    const topic = `realtime:${this.channel}`; let n = 1; let heard = true;
    const say = (t, event, payload) => { n += 1; ws.send(JSON.stringify({ topic: t, event, payload, ref: String(n), join_ref: '1' })); };
    ws.onopen = () => {
      if (this.socket !== ws) return;
      say(topic, 'phx_join', { config: { broadcast: { self: false, ack: false }, presence: { key: '' }, postgres_changes: [], private: false } });
      this.beat = setInterval(() => { if (!heard) return ws.close(); heard = false; say('phoenix', 'heartbeat', {}); }, 25000);
    };
    ws.onmessage = ({ data }) => {
      if (this.socket !== ws) return;
      heard = true;
      let m; try { m = JSON.parse(data); } catch { return; }
      if (m.topic !== topic) return;
      if (m.event === 'phx_reply' && m.payload?.status === 'ok') { if (!this.on) log('Connected: messages come at once.'); this.on = true; this.wait = 2000; this.onNews(); }
      else if (m.event === 'broadcast') this.onNews();
      else if (m.event === 'phx_error' || m.event === 'phx_close' || m.payload?.status === 'error') ws.close();
    };
    ws.onerror = () => {};
    ws.onclose = () => {
      if (this.socket !== ws) return;
      clearInterval(this.beat); this.socket = null; if (this.on) log('The live connection is gone. Trying again; until then answers can take some seconds.'); this.on = false;
      this.retry = setTimeout(() => this.#connect(), this.wait);
      this.wait = Math.min(this.wait * 2, 120000);
    };
  }
}
