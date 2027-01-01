// How two sides of a call find each other and keep the call alive. The Android app does the same in CallTalk.kt.
// They talk over the live channel "call:<id>" (signal in, signal out); the voice itself goes from one to the other,
// encrypted, through Cloudflare. Nothing about the voice passes the database.
//
//   answering side: "ready" again and again until an offer comes; then "answer"
//   calling side:   on "ready": "offer" (the same one again when asked again)
//   both:           "ice" for each way that was found, "mute", "bye"

/** Little data: about 20 kbit/s for a voice, almost nothing while nobody speaks, and fewer, fuller packets. */
export function thrifty(sdp) {
  const opus = /a=rtpmap:(\d+) opus\/48000/i.exec(sdp)?.[1];
  if (!opus) return sdp;
  const line = `a=fmtp:${opus} minptime=10;useinbandfec=1;usedtx=1;stereo=0;maxaveragebitrate=20000`;
  const has = new RegExp(`a=fmtp:${opus} [^\r\n]*`);
  const out = has.test(sdp) ? sdp.replace(has, line) : sdp.replace(new RegExp(`(a=rtpmap:${opus} [^\r\n]*)`), `$1\r\n${line}`);
  return out.replace(/a=ptime:\d+\r?\n/g, '').replace(line, `${line}\r\na=ptime:40`);
}

const READY_MS = 1200;
const LOST_MS = 4000;      // no sound for this long: try to find a new way
const GIVE_UP_MS = 25000;

/**
 * [peer]: an RTCPeerConnection with the microphone already in it. [send]: puts a signal on the channel.
 * [onState]: 'connecting' | 'talking' | 'weak' | 'over'. [caller]: this side started the call.
 */
export function makeTalk({ peer, caller, send, onState, onMuted = () => {}, later = setTimeout, never = clearTimeout }) {
  let over = false;
  let offered = false;      // we have made an offer that is not answered yet
  let answeredTo = '';      // the offer we answered last
  let waiting = [];         // ways that came before their description
  let asking, lost, giveUp;
  let chain = Promise.resolve();
  const own = () => ({ type: peer.localDescription.type, sdp: thrifty(peer.localDescription.sdp) });
  const inTurn = (job) => { chain = chain.then(() => (over ? null : job())).catch((e) => console.warn('[Porch] call', e?.message)); return chain; };

  function stop() {
    if (over) return;
    over = true;
    [asking, lost, giveUp].forEach(never);
    peer.close();
  }
  const fail = () => { if (!over) { stop(); onState('over'); } };
  const watch = () => { never(giveUp); giveUp = later(fail, GIVE_UP_MS); };

  async function offer(fresh) {
    if (fresh || !offered) {
      await peer.setLocalDescription(await peer.createOffer(fresh ? { iceRestart: true } : undefined));
      offered = true;
    }
    send({ t: 'offer', sdp: own().sdp });
  }
  async function described(type, sdp) {
    await peer.setRemoteDescription({ type, sdp });
    const some = waiting; waiting = [];
    for (const c of some) await peer.addIceCandidate(c).catch(() => {});
  }
  function ready(again) {
    never(asking);
    if (over) return;
    send({ t: 'ready', ...(again && { again: true }) });
    asking = later(() => ready(again), READY_MS);
  }
  function findNewWay() {
    if (over) return;
    onState('weak');
    if (caller) inTurn(() => offer(true)); else ready(true);
  }

  peer.addEventListener('icecandidate', ({ candidate: c }) => {
    if (c?.candidate && !over) send({ t: 'ice', c: c.candidate, m: c.sdpMid, i: c.sdpMLineIndex });
  });
  peer.addEventListener('connectionstatechange', () => {
    if (over) return;
    never(lost);
    if (peer.connectionState === 'connected') { never(giveUp); giveUp = null; onState('talking'); return; }
    if (peer.connectionState === 'disconnected') { if (!giveUp) watch(); lost = later(findNewWay, LOST_MS); }
    if (peer.connectionState === 'failed') { if (!giveUp) watch(); findNewWay(); }
  });

  return {
    /** The other one picked up (or we did): find each other. */
    begin() { onState('connecting'); watch(); if (!caller) ready(false); },
    stop,
    hear(m) {
      if (over || !m) return;
      if (m.t === 'bye') { fail(); return; }
      if (m.t === 'mute') { onMuted(Boolean(m.on)); return; }
      if (m.t === 'ready' && caller) inTurn(() => offer(Boolean(m.again) && !offered));
      else if (m.t === 'offer' && !caller && typeof m.sdp === 'string') {
        never(asking);
        inTurn(async () => {
          if (answeredTo !== m.sdp) {
            await described('offer', m.sdp);
            await peer.setLocalDescription(await peer.createAnswer());
            answeredTo = m.sdp;
          }
          send({ t: 'answer', sdp: own().sdp });
        });
      } else if (m.t === 'answer' && caller && typeof m.sdp === 'string') {
        inTurn(async () => { if (peer.signalingState !== 'have-local-offer') return; await described('answer', m.sdp); offered = false; });
      } else if (m.t === 'ice' && typeof m.c === 'string') {
        const c = { candidate: m.c, sdpMid: m.m ?? null, sdpMLineIndex: m.i ?? null };
        inTurn(async () => { if (!peer.remoteDescription || peer.signalingState === 'have-local-offer') waiting.push(c); else await peer.addIceCandidate(c).catch(() => {}); });
      }
    },
  };
}

/** 0:07, 12:03, 1:02:03. The app says the same (`callTime`). */
export function callTime(seconds) {
  const s = Math.max(0, Math.floor(seconds));
  const two = (n) => String(n).padStart(2, '0');
  return s >= 3600 ? `${Math.floor(s / 3600)}:${two(Math.floor(s / 60) % 60)}:${two(s % 60)}` : `${Math.floor(s / 60)}:${two(s % 60)}`;
}
