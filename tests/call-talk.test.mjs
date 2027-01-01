import test from 'node:test';
import assert from 'node:assert/strict';
import { callTime, makeTalk, thrifty } from '../src/lib/callTalk.js';

test('the time of a call', () => {
  assert.deepEqual([0, 7.9, 723, 3723].map(callTime), ['0:00', '0:07', '12:03', '1:02:03']);
});
test('a call asks for little data', () => {
  const sdp = 'v=0\r\na=rtpmap:111 opus/48000/2\r\na=fmtp:111 minptime=10;useinbandfec=1\r\na=ptime:20\r\na=rtpmap:0 PCMU/8000\r\n';
  const out = thrifty(sdp);
  assert.match(out, /a=fmtp:111 minptime=10;useinbandfec=1;usedtx=1;stereo=0;maxaveragebitrate=20000\r\na=ptime:40\r\n/);
  assert.equal(out.match(/ptime:40/g).length, 1);
  assert.equal(thrifty(out), out);
  assert.match(thrifty('a=rtpmap:96 opus/48000/2\r\n'), /a=rtpmap:96 opus\/48000\/2\r\na=fmtp:96 /);
  assert.equal(thrifty('nothing'), 'nothing');
});

/** A pretend connection: connected as soon as both sides are described. */
class Peer extends EventTarget {
  signalingState = 'stable'; connectionState = 'new'; localDescription = null; remoteDescription = null; ice = []; n = 0;
  async createOffer(o) { this.n += 1; return { type: 'offer', sdp: `offer${this.n}${o?.iceRestart ? 'r' : ''}` }; }
  async createAnswer() { return { type: 'answer', sdp: `answer to ${this.remoteDescription.sdp}` }; }
  async setLocalDescription(d) { this.localDescription = d; this.signalingState = d.type === 'offer' ? 'have-local-offer' : 'stable'; if (d.type === 'answer') this.to('connected'); }
  async setRemoteDescription(d) { this.remoteDescription = d; if (d.type === 'answer') { this.signalingState = 'stable'; this.to('connected'); } }
  async addIceCandidate(c) { assert.ok(this.remoteDescription); this.ice.push(c.candidate); }
  to(s) { this.connectionState = s; this.dispatchEvent(new Event('connectionstatechange')); }
  close() { this.closed = true; }
}
function pair(lose = () => false) {
  const log = [];
  const side = {};
  const make = (name, other) => {
    const peer = new Peer(); const states = [];
    const talk = makeTalk({ peer, caller: name === 'a', onState: (s) => states.push(s),
      send: (m) => { log.push(`${name}:${m.t}`); if (!lose(name, m)) setTimeout(() => side[other].talk.hear(m)); },
      later: (f, ms) => setTimeout(f, ms / 100), never: clearTimeout });
    side[name] = { peer, states, talk };
  };
  make('a', 'b'); make('b', 'a');
  return { ...side, log };
}
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

test('two sides find each other, also when a signal is lost', async () => {
  let dropped = 0;
  const { a, b, log } = pair((who, m) => m.t === 'offer' && dropped++ === 0);
  a.talk.hear({ t: 'ice', c: 'early' });
  a.talk.begin(); b.talk.begin();
  await wait(80);
  assert.equal(a.states.at(-1), 'talking'); assert.equal(b.states.at(-1), 'talking');
  assert.deepEqual(a.peer.ice, ['early']);
  assert.equal(b.peer.remoteDescription.sdp, 'offer1');   // the same offer, not a new one
  const sent = log.length; await wait(40); assert.equal(log.length, sent);   // quiet once they talk
  a.talk.stop(); b.talk.stop();
});
test('when the way is lost, a new one is found from either side', async () => {
  const { a, b } = pair();
  a.talk.begin(); b.talk.begin(); await wait(60);
  b.peer.to('failed'); await wait(60);
  assert.deepEqual(b.states.slice(-2), ['weak', 'talking']);
  assert.match(b.peer.remoteDescription.sdp, /r$/);
  a.peer.to('disconnected'); await wait(120);
  assert.deepEqual(a.states.slice(-2), ['weak', 'talking']);
  a.talk.stop(); b.talk.stop();
});
test('bye ends it at once, and nobody waits for ever', async () => {
  const { a, b } = pair();
  a.talk.begin(); b.talk.begin(); await wait(60);
  b.talk.stop(); a.talk.hear({ t: 'bye' });
  assert.equal(a.states.at(-1), 'over'); assert.ok(a.peer.closed);
  const lone = pair(() => true); lone.b.talk.begin(); await wait(320);
  assert.equal(lone.b.states.at(-1), 'over'); assert.ok(lone.b.peer.closed);
});
