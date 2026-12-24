import { supabase } from '../supabase.js';
// Pieces of the chat screens: the per-chat menu, the voice recorder and player.
import { useCallback, useEffect, useRef, useState } from 'react';
import { useDismiss } from '../lib/useDismiss.js';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { clearChat, isMuted, markRead, markUnread, setMute } from '../lib/chatActions.js';

// The "⋯" menu for a chat: read/unread, mute, delete. Used in the list and the chat header.
export function ChatMenu({ chatId, meId, unread, mutedUntil, ignored, onChanged, onDeleted, onCoins = null, align = 'right' }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [muteOpen, setMuteOpen] = useState(false);
  const ref = useDismiss(open, useCallback(() => { setOpen(false); setMuteOpen(false); }, []));
  const muted = isMuted(mutedUntil);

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
          {onCoins && <button onClick={() => { setOpen(false); onCoins(); }}><Icon name="coins" size={18} /> {t('coinsSend')}</button>}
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
          {ignored !== undefined && <button onClick={() => run(() => supabase.rpc('set_chat_ignored', {
            p_chat: chatId, p_ignored: !ignored,
          }))}>
            <Icon name="bellOff" size={18} /> {t(ignored ? 'moveChatToInbox' : 'ignoreChat')}
          </button>}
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

// One clip plays at a time, and the speed (1x, 1.5x, 2x) carries over to the next clip, like WhatsApp.
const SPEEDS = [1, 1.5, 2];
let voiceSpeed = 1;
let playingNow = null;

// A voice clip in a chat bubble: play/pause, a progress bar, the length and the speed.
export function VoicePlayer({ src, ms }) {
  const t = useT();
  const audio = useRef(null);
  const [speed, setSpeed] = useState(voiceSpeed);
  const [started, setStarted] = useState(false);
  const [playing, setPlaying] = useState(false);
  const [pos, setPos] = useState(0);
  const [duration, setDuration] = useState(0);
  const [waiting, setWaiting] = useState(false);
  const total = duration || ms || 0;
  useEffect(() => { setPos(0); setDuration(0); setPlaying(false); setWaiting(false); setStarted(false); }, [src]);
  return (
    <div className="voice">
      <button
        type="button"
        className="voice-play"
        aria-label={playing ? t('pauseVoice') : t('playVoice')}
        aria-busy={waiting}
        onClick={(e) => {
          e.stopPropagation();
          const a = audio.current;
          if (!a) return;
          if (a.paused) { setWaiting(true); a.play().catch(() => { setWaiting(false); toast(t('voicePlaybackError')); }); }
          else a.pause();
        }}
      >
        {waiting ? <span className="voice-spinner" aria-hidden="true" /> : <Icon name={playing ? 'pause' : 'play'} size={18} />}
      </button>
      <input className="voice-seek" type="range" min={0} max={total || 1} step={100} value={Math.min(pos, total)}
        disabled={!duration} aria-label={t('seekVoice')} onClick={(e) => e.stopPropagation()}
        onPointerDown={(e) => e.stopPropagation()} onDoubleClick={(e) => e.stopPropagation()}
        onChange={(e) => { const next = Number(e.target.value); if (audio.current && duration) { audio.current.currentTime = next / 1000; setPos(next); } }} />
      <span className="voice-time">{fmt(Math.max(0, total - pos))}</span>
      {started && (
        <button type="button" className="voice-speed" aria-label={t('voiceSpeed', { speed: `${speed}×` })}
          onClick={(e) => {
            e.stopPropagation();
            const next = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.length];
            voiceSpeed = next;
            setSpeed(next);
            if (audio.current) audio.current.playbackRate = next;
          }}>{speed}×</button>
      )}
      <audio
        ref={audio}
        src={src}
        preload="none"
        onPlay={(e) => {
          const a = e.currentTarget;
          if (playingNow && playingNow !== a) playingNow.pause();
          playingNow = a;
          a.playbackRate = voiceSpeed;
          setSpeed(voiceSpeed);
          setStarted(true);
          setPlaying(true);
        }}
        onPlaying={() => setWaiting(false)}
        onWaiting={() => setWaiting(true)}
        onLoadedMetadata={(e) => { const d = e.currentTarget.duration; if (Number.isFinite(d)) setDuration(d * 1000); }}
        onError={() => { setWaiting(false); setPlaying(false); }}
        onPause={() => { setPlaying(false); setWaiting(false); }}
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
