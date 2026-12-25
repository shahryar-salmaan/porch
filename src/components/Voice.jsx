import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { toast } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';
import { liveHeight, voiceTime, waveBars } from '../lib/voiceWave.js';
import { nextVoiceSpeed, seekVoice, toggleVoice, useVoice, useVoiceSpeed } from '../lib/voicePlayback.js';

const stop = (e) => e.stopPropagation();

function Bars({ levels, className = '', style }) {
  return <span className={`wave ${className}`} style={style} aria-hidden="true">{levels.map((l, i) => <i key={i} style={{ height: `${12 + 88 * l}%` }} />)}</span>;
}

/** A voice clip: play or pause, its wave (drag it to move), the time and, once started, the speed. Longer clips are a little wider. */
export function VoicePlayer({ at, ms, wave, id = 0, unheard = false, wide = false }) {
  const t = useT();
  const now = useVoice(at);
  const speed = useVoiceSpeed();
  const on = now.ref === at;
  const long = Math.min(1, (ms || 0) / 40000);
  const levels = waveBars(wave, wide ? 28 : Math.round(24 + 14 * long));
  const total = now.length || ms || 0;
  const part = on && total ? Math.min(1, now.at / total) : 0;
  const how = { id, ms: ms || 0, onFail: () => toast(t('voicePlaybackError')) };
  return (
    <div className={`voice ${on ? 'on' : ''}`} style={wide ? { width: '100%' } : { width: Math.round(200 + 74 * long), maxWidth: '100%' }}>
      <button type="button" className="voice-play" aria-label={now.playing ? t('pauseVoice') : t('playVoice')} aria-busy={now.loading}
        onClick={(e) => { e.stopPropagation(); toggleVoice(at, how); }} onDoubleClick={stop}>
        {now.loading ? <span className="voice-spinner" aria-hidden="true" /> : <Icon name={now.playing ? 'pause' : 'play'} size={18} />}
      </button>
      <span className="voice-wave">
        <Bars levels={levels} className={on ? 'dim' : ''} />
        {on && <Bars levels={levels} className="done" style={{ clipPath: `inset(0 ${100 - part * 100}% 0 0)` }} />}
        {on && !now.loading && <span className="voice-knob" style={{ left: `${part * 100}%` }} />}
        <input type="range" min={0} max={1000} step={1} value={Math.round(part * 1000)} aria-label={t('seekVoice')} aria-valuetext={voiceTime(part * total)}
          onClick={stop} onPointerDown={stop} onDoubleClick={stop} onChange={(e) => seekVoice(at, Number(e.target.value) / 1000, how)} />
      </span>
      <span className="voice-side">
        <span className="voice-time">{on && !now.loading ? voiceTime(now.at) : total ? voiceTime(total) : '–'}</span>
        {on ? <button type="button" className="voice-speed" aria-label={t('voiceSpeed', { speed: `${speed}×` })}
          onClick={(e) => { e.stopPropagation(); nextVoiceSpeed(); }} onDoubleClick={stop}>{speed}×</button>
          : unheard && <span className="voice-new" role="img" aria-label={t('voiceNew')} />}
      </span>
    </div>
  );
}

// The voice as it comes in: the newest on the right, moving left. Dots where nothing was said yet.
function LiveWave({ levels }) {
  const room = 60;
  const some = levels.slice(-room);
  return (
    <span className="wave live" aria-hidden="true">
      {Array.from({ length: room - some.length }, (_, i) => <i key={`e${i}`} className="empty" />)}
      {some.map((l, i) => <i key={i} style={{ height: `${10 + 90 * liveHeight(l)}%` }} />)}
    </span>
  );
}

/** Over the message box while recording. held: null when hands are free, else how close the finger is to throwing it away (0 to 1). */
export function VoiceBar({ voice, held, onDiscard, onSend }) {
  const t = useT();
  const holding = held !== null;
  return (
    <div className="row composer-row recording-row" role="group" aria-label={t('recordVoice')}>
      {!holding && <button type="button" className="icon-btn" onClick={onDiscard} aria-label={t('voiceDelete')} title={t('voiceDelete')}><Icon name="trash" size={20} /></button>}
      <div className="voice-pill grow">
        {holding ? <span className="rec-dot" /> : !voice.paused && (
          <button type="button" className="voice-round" onClick={voice.pause} aria-label={t('voicePause')} title={t('voicePause')}><Icon name="pause" size={17} /></button>)}
        {voice.paused && voice.review ? <VoicePlayer at={voice.review} ms={voice.ms} wide />
          : (
            <>
              {voice.paused && <button type="button" className="voice-round" onClick={async () => { const at = await voice.listenBack(); if (at) toggleVoice(at, { ms: voice.ms }); }}
                aria-label={t('voiceListen')} title={t('voiceListen')}><Icon name="play" size={17} /></button>}
              <span className="voice-live" style={{ opacity: Math.max(0, 1 - 2.2 * (held || 0)) }}><LiveWave levels={voice.levels} /></span>
              {holding && <span className={`voice-slide ${held >= 1 ? 'gone' : ''}`} style={{ transform: `translateX(${-28 * held}px)` }}>{held >= 1 ? t('voiceLetGo') : t('voiceSlide')}</span>}
              <span className="voice-time" role="timer">{voiceTime(voice.ms)}</span>
            </>
          )}
        {voice.paused && <button type="button" className="voice-round red" onClick={voice.carryOn} aria-label={t('voiceCarryOn')} title={t('voiceCarryOn')}><Icon name="mic" size={18} /></button>}
      </div>
      <button type="button" className="send-btn" onClick={onSend} disabled={holding && held >= 1} aria-label={t('sendVoice')}><Icon name="send" size={20} /></button>
    </div>
  );
}

const HOLD_MS = 260;
const CANCEL_AT = 110;

/** The microphone: click to record with free hands, or hold to talk (let go to send, slide left to throw it away). */
export function MicButton({ onStart, onHeld, onRelease }) {
  const t = useT();
  const hold = useRef(null);
  const [down, setDown] = useState(false);
  useEffect(() => () => clearTimeout(hold.current?.timer), []);
  function end(how) {
    const h = hold.current;
    hold.current = null;
    setDown(false);
    if (!h) return;
    clearTimeout(h.timer);
    if (!h.held) { if (how === 'send') onStart(); return; }
    onHeld(null);
    // let go while the browser was still asking for the microphone: it records with free hands
    h.ready.then((ok) => { if (ok) onRelease(h.released === 'early' ? 'keep' : h.released); });
    h.released = h.started ? how : 'early';
  }
  return (
    <button type="button" className={`icon-btn accent mic ${down ? 'down' : ''}`} aria-label={t('recordVoice')} title={t('voiceHint')}
      onContextMenu={(e) => e.preventDefault()}
      onClick={(e) => { if (e.detail === 0) onStart(); /* the keyboard */ }}
      onPointerDown={(e) => {
        if (e.button) return;
        e.preventDefault();
        e.currentTarget.setPointerCapture?.(e.pointerId);
        setDown(true);
        const h = { x: e.clientX, held: false, started: false };
        h.timer = setTimeout(() => {
          h.held = true;
          h.ready = onStart().then((ok) => { h.started = ok; if (ok && hold.current === h) onHeld(0); return ok; });
        }, HOLD_MS);
        hold.current = h;
      }}
      onPointerMove={(e) => { const h = hold.current; if (h?.started) onHeld(Math.min(1, Math.max(0, (h.x - e.clientX) / CANCEL_AT))); }}
      onPointerUp={(e) => end(hold.current && hold.current.x - e.clientX >= CANCEL_AT ? 'cancel' : 'send')}
      onPointerCancel={() => end('keep')}>
      <Icon name="mic" size={22} />
    </button>
  );
}
