// Pieces of the chat screens: the per-chat menu, the voice recorder and player.
import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { clearChat, isMuted, markRead, markUnread, setMute } from '../lib/chatActions.js';

// The "⋯" menu for a chat: read/unread, mute, delete. Used in the list and the chat header.
export function ChatMenu({ chatId, meId, unread, mutedUntil, onChanged, onDeleted, align = 'right' }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [muteOpen, setMuteOpen] = useState(false);
  const ref = useRef(null);
  const muted = isMuted(mutedUntil);

  useEffect(() => {
    if (!open) return;
    const close = (e) => !ref.current?.contains(e.target) && (setOpen(false), setMuteOpen(false));
    document.addEventListener('pointerdown', close);
    return () => document.removeEventListener('pointerdown', close);
  }, [open]);

  async function run(fn) {
    setOpen(false);
    setMuteOpen(false);
    const { error } = (await fn()) || {};
    if (error) return showError(error, /column|function|does not exist/i.test(error.message) ? t('needUpdate005') : null);
    onChanged?.();
  }

  return (
    <div className="menu-wrap" ref={ref} onClick={(e) => { e.preventDefault(); e.stopPropagation(); }}>
      <button className="icon-btn" aria-label={t('chatOptions')} onClick={(e) => { e.preventDefault(); e.stopPropagation(); setOpen(!open); }}>
        <Icon name="more" size={20} />
      </button>
      {open && (
        <div className={`menu ${align === 'left' ? 'menu-left' : ''}`} role="menu">
          {unread
            ? <button onClick={() => run(() => markRead(chatId, meId))}><Icon name="markRead" size={18} /> {t('markRead')}</button>
            : <button onClick={() => run(() => markUnread(chatId, meId))}><Icon name="markUnread" size={18} /> {t('markUnread')}</button>}
          {muted ? (
            <button onClick={() => run(() => setMute(chatId, meId, false))}><Icon name="bell" size={18} /> {t('unmute')}</button>
          ) : (
            <button onClick={(e) => { e.preventDefault(); e.stopPropagation(); setMuteOpen(!muteOpen); }}><Icon name="bellOff" size={18} /> {t('mute')}</button>
          )}
          {muteOpen && (
            <div className="submenu">
              <button onClick={() => run(() => setMute(chatId, meId, 1))}>{t('mute1h')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, 8))}>{t('mute8h')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, 24 * 7))}>{t('mute1w')}</button>
              <button onClick={() => run(() => setMute(chatId, meId, null))}>{t('muteForever')}</button>
            </div>
          )}
          <button
            className="danger-text"
            onClick={async () => {
              setOpen(false);
              if (!(await ask(t('confirmDeleteChat')))) return;
              const { error } = await clearChat(chatId);
              if (error) return showError(error, t('needUpdate005'));
              onDeleted?.();
            }}
          >
            <Icon name="trash" size={18} /> {t('deleteChat')}
          </button>
        </div>
      )}
    </div>
  );
}

const fmt = (ms) => {
  const s = Math.max(0, Math.round(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};

// A voice clip in a chat bubble: play/pause, a progress bar and the length.
export function VoicePlayer({ src, ms }) {
  const t = useT();
  const audio = useRef(null);
  const [playing, setPlaying] = useState(false);
  const [pos, setPos] = useState(0);
  const total = ms || 0;
  return (
    <div className="voice">
      <button
        type="button"
        className="voice-play"
        aria-label={playing ? 'Pause' : t('voiceMessage')}
        onClick={(e) => {
          e.stopPropagation();
          const a = audio.current;
          if (!a) return;
          if (a.paused) a.play().catch(() => toast(t('voiceMessage')));
          else a.pause();
        }}
      >
        <Icon name={playing ? 'pause' : 'play'} size={18} />
      </button>
      <div className="voice-bar"><span style={{ width: total ? `${Math.min(100, (pos / total) * 100)}%` : '0%' }} /></div>
      <span className="voice-time">{fmt(playing || pos ? pos : total)}</span>
      <audio
        ref={audio}
        src={src}
        preload="none"
        onPlay={() => setPlaying(true)}
        onPause={() => setPlaying(false)}
        onEnded={() => { setPlaying(false); setPos(0); }}
        onTimeUpdate={(e) => setPos(e.currentTarget.currentTime * 1000)}
      />
    </div>
  );
}

// Records from the microphone. Shows a red dot and the time; tap send or the bin.
export function useVoiceRecorder() {
  const [state, setState] = useState(null); // null | { started }
  const [now, setNow] = useState(0);
  const rec = useRef(null);

  useEffect(() => {
    if (!state) return;
    const id = setInterval(() => setNow(Date.now()), 250);
    return () => clearInterval(id);
  }, [state]);

  async function start() {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    const type = ['audio/webm;codecs=opus', 'audio/webm', 'audio/mp4', 'audio/ogg'].find((x) => window.MediaRecorder?.isTypeSupported?.(x));
    // 32 kbps is plenty for a voice: small files that upload fast on mobile data.
    const r = new MediaRecorder(stream, { ...(type ? { mimeType: type } : {}), audioBitsPerSecond: 32000 });
    const chunks = [];
    r.ondataavailable = (e) => e.data.size && chunks.push(e.data);
    r.start();
    rec.current = { r, stream, chunks, started: Date.now() };
    setState({ started: Date.now() });
    setNow(Date.now());
  }

  function stop(keep) {
    const cur = rec.current;
    rec.current = null;
    setState(null);
    if (!cur) return Promise.resolve(null);
    return new Promise((resolve) => {
      cur.r.onstop = () => {
        cur.stream.getTracks().forEach((tr) => tr.stop());
        if (!keep) return resolve(null);
        resolve({ blob: new Blob(cur.chunks, { type: cur.r.mimeType || 'audio/webm' }), ms: Date.now() - cur.started });
      };
      cur.r.stop();
    });
  }

  useEffect(() => () => rec.current && rec.current.stream.getTracks().forEach((tr) => tr.stop()), []);
  return { recording: Boolean(state), elapsed: state ? fmt(now - state.started) : '0:00', start, stop };
}
