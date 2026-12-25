import { useCallback, useEffect, useRef, useState } from 'react';
import { waveOf } from './voiceWave.js';
import { stopVoice } from './voicePlayback.js';

const MAX_MS = 10 * 60 * 1000;
export const SHORTEST_MS = 700;
const EVERY = 70;

/** Records from the microphone, with pause, listening before sending, and the moving wave. */
export function useVoiceRecorder() {
  const [state, setState] = useState(null); // null | { paused, ms, levels, review }
  const rec = useRef(null);
  const starting = useRef(false);
  const gone = useRef(false);

  const length = (c) => c.before + (c.since ? Date.now() - c.since : 0);
  const close = (c) => {
    clearInterval(c.timer);
    c.stream.getTracks().forEach((tr) => tr.stop());
    c.context?.close().catch(() => {});
    if (c.review) URL.revokeObjectURL(c.review);
  };

  const pause = useCallback(() => {
    const c = rec.current;
    if (!c?.since) return;
    c.before = length(c);
    c.since = 0;
    c.r.pause();
    setState((s) => s && { ...s, paused: true, ms: c.before });
  }, []);

  function listen(c) {
    if (!c.since) return;
    let level = 0;
    if (c.analyser) {
      c.analyser.getFloatTimeDomainData(c.samples);
      for (const v of c.samples) level = Math.max(level, Math.abs(v));
    }
    // a hidden tab is asked less often: the wave still has to fit the time
    const want = Math.floor(length(c) / EVERY);
    do c.levels.push(Math.min(1, level)); while (c.levels.length < want);
    setState((s) => s && { ...s, ms: length(c), levels: c.levels.slice(-120) });
    if (length(c) >= MAX_MS) pause();
  }

  /** True once it records. */
  async function start() {
    if (rec.current || starting.current) return Boolean(rec.current);
    starting.current = true;
    try { await open(); } finally { starting.current = false; }
    return true;
  }

  async function open() {
    stopVoice();
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    if (gone.current) { stream.getTracks().forEach((tr) => tr.stop()); return; } // the chat was closed meanwhile
    const type = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg'].find((x) => window.MediaRecorder?.isTypeSupported?.(x));
    // 32 kbps is plenty for a voice: small files that upload fast on mobile data.
    const r = new MediaRecorder(stream, { ...(type ? { mimeType: type } : {}), audioBitsPerSecond: 32000 });
    const c = { r, stream, chunks: [], levels: [], before: 0, since: Date.now() };
    try {
      c.context = new AudioContext();
      c.analyser = c.context.createAnalyser();
      c.analyser.fftSize = 2048;
      c.samples = new Float32Array(2048);
      c.context.createMediaStreamSource(stream).connect(c.analyser);
    } catch { c.analyser = null; } // no wave, but the recording works
    r.ondataavailable = (e) => { if (e.data.size) c.chunks.push(e.data); };
    r.start();
    c.timer = setInterval(() => listen(c), EVERY);
    rec.current = c;
    setState({ paused: false, ms: 0, levels: [], review: null });
  }

  function carryOn() {
    const c = rec.current;
    if (!c || c.since || c.before >= MAX_MS) return;
    stopVoice();
    c.r.resume();
    c.since = Date.now();
    if (c.review) { URL.revokeObjectURL(c.review); c.review = null; }
    setState((s) => s && { ...s, paused: false, review: null });
  }

  /** The address of what was recorded so far, to listen to it. Only while paused. */
  async function listenBack() {
    const c = rec.current;
    if (!c || c.since) return null;
    if (!c.review) {
      await new Promise((done) => { c.r.addEventListener('dataavailable', () => setTimeout(done), { once: true }); c.r.requestData(); });
      if (rec.current !== c || c.since) return null;
      c.review = URL.createObjectURL(new Blob(c.chunks, { type: c.r.mimeType || 'audio/webm' }));
      setState((s) => s && { ...s, review: c.review });
    }
    return c.review;
  }

  /** Ends it. Gives { blob, ms, wave }, or null when it is thrown away or too short. */
  function stop(keep) {
    const c = rec.current;
    rec.current = null;
    setState(null);
    if (!c) return Promise.resolve(null);
    const ms = length(c);
    if (c.review) stopVoice();
    return new Promise((resolve) => {
      c.r.onstop = () => {
        close(c);
        resolve(keep && ms >= SHORTEST_MS ? { blob: new Blob(c.chunks, { type: c.r.mimeType || 'audio/webm' }), ms, wave: c.analyser ? waveOf(c.levels) : null } : null);
      };
      c.r.stop();
    });
  }

  useEffect(() => { gone.current = false; return () => { gone.current = true; if (rec.current) { close(rec.current); rec.current = null; } }; }, []);
  return { on: Boolean(state), ...(state || {}), start, pause, carryOn, listenBack, stop };
}
