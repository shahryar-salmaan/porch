import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { useT } from '../lib/i18n.jsx';
import { friendlyError } from '../lib/util.js';
import { toast } from '../lib/feedback.jsx';
import { findSongs } from '../lib/songs.js';
import { Icon } from './Icons.jsx';

// One song at a time, played straight from Apple; nothing of it is kept.
let now = { key: null, playing: false, loading: false, part: 0 };
let audio = null;
const watching = new Set();
const say = (more) => { now = { ...now, ...more }; watching.forEach((f) => f()); };
const useNow = () => useSyncExternalStore((f) => { watching.add(f); return () => watching.delete(f); }, () => now);

export function stopSong(key) {
  if (key && now.key !== key) return;
  const a = audio; audio = null;
  if (a) { a.pause(); a.removeAttribute('src'); a.load(); }
  if (now.key) say({ key: null, playing: false, loading: false, part: 0 });
}
function resume(a, loud) {
  a.play().catch((e) => { if (audio === a && e.name !== 'AbortError') { stopSong(); if (loud) toast(loud); } });
}
/** `loud`: what to say when it can't be played; nothing for a story, which goes on without it. */
function playSong(key, song, loud) {
  if (now.key === key && audio) { resume(audio, loud); return; }
  stopSong();
  document.querySelectorAll('video, audio').forEach((m) => { if (!m.muted) m.pause(); });
  const a = new Audio(song.clip);
  audio = a;
  say({ key, playing: false, loading: true, part: 0 });
  const mine = (f) => () => { if (audio === a) f(); };
  a.onplaying = mine(() => say({ playing: true, loading: false }));
  a.onpause = mine(() => say({ playing: false }));
  a.ontimeupdate = mine(() => say({ part: a.duration ? a.currentTime / a.duration : 0 }));
  a.onended = mine(() => stopSong());
  resume(a, loud);
}
// a video with sound or a voice message starts: the song waits
if (typeof document !== 'undefined') document.addEventListener('play', (e) => { if (!e.target.muted) audio?.pause(); }, true);

/** Ends what played here when this goes away or is scrolled out of sight. */
function useEnds(key, box) {
  useEffect(() => {
    const see = box?.current ? new IntersectionObserver(([x]) => { if (!x.isIntersecting) stopSong(key); }) : null;
    if (see) see.observe(box.current);
    return () => { see?.disconnect(); stopSong(key); };
  }, [key, box]);
}

function SongCover({ id, song, size = 48 }) {
  const t = useT();
  const at = useNow();
  const mine = at.key === id;
  const on = mine && at.playing;
  return (
    <button type="button" className="song-cover" style={{ width: size, height: size }} aria-label={t(on ? 'songPause' : 'songPlay', { title: song.title })}
      onClick={(e) => { e.preventDefault(); e.stopPropagation(); if (mine && at.loading) stopSong(); else if (on) audio?.pause(); else playSong(id, song, t('songNoPlay')); }}>
      <img src={song.cover} alt="" loading="lazy" referrerPolicy="no-referrer" />
      <span className={`song-dot ${mine && at.loading ? 'loading' : ''}`} style={mine ? { '--part': `${at.part * 360}deg` } : undefined}><Icon name={on ? 'pause' : 'play'} size={13} /></span>
    </button>
  );
}

/** A song: its cover plays it, "Apple Music" opens it there (Apple asks for that link). With `onRemove` a cross takes its place. */
export function SongCard({ song, id, onRemove }) {
  const t = useT();
  const box = useRef(null);
  useEnds(id, box);
  return (
    <div className="song-card" ref={box}>
      <SongCover id={id} song={song} />
      <span className="song-words"><strong className="ellipsis">{song.title}</strong><small className="ellipsis muted">{song.artist}</small></span>
      {onRemove
        ? <button type="button" className="icon-btn" aria-label={t('songRemove')} onClick={onRemove}><Icon name="close" size={18} /></button>
        : <a className="song-link" href={song.link} target="_blank" rel="noopener noreferrer">Apple Music</a>}
    </div>
  );
}

/** Looks for a song at Apple. The cover plays a bit of it, the rest of the row takes it. */
export function SongPicker({ onPick }) {
  const t = useT();
  const [typed, setTyped] = useState('');
  const [found, setFound] = useState(null);
  const [trouble, setTrouble] = useState('');
  const words = typed.trim();
  useEffect(() => {
    setTrouble('');
    if (words.length < 2) { setFound(null); return undefined; }
    const c = new AbortController();
    // not for every letter: Apple answers about 20 times a minute
    const wait = setTimeout(() => findSongs(words, c.signal).then(setFound).catch((e) => { if (e.name !== 'AbortError') { setFound(null); setTrouble(e.message === 'songs_busy' ? t('songsBusy') : friendlyError(e)); } }), 600);
    return () => { clearTimeout(wait); c.abort(); };
  }, [words, t]);
  useEffect(() => () => { if (now.key?.startsWith('pick/')) stopSong(); }, []);
  return (
    <div className="place-picker song-picker">
      <input autoFocus maxLength={80} placeholder={t('songSearch')} aria-label={t('songSearch')} value={typed} onChange={(e) => setTyped(e.target.value)} onKeyDown={(e) => { if (e.key === 'Enter') e.preventDefault(); }} />
      <div className="place-list">
        {(found || []).map((s) => (
          <div key={s.id} className="song-row">
            <SongCover id={`pick/${s.id}`} song={s} size={44} />
            <button type="button" className="song-words" onClick={() => { stopSong(); onPick(s); }}><strong className="ellipsis">{s.title}</strong><small className="ellipsis muted">{s.artist}</small></button>
          </div>
        ))}
      </div>
      <p className="muted small">{trouble || (!found ? t('songNote') : found.length ? t('songThanks') : t('songNone', { words }))}</p>
    </div>
  );
}

const SOUND = 'porch-story-songs';
const soundOn = () => { try { return localStorage.getItem(SOUND) !== 'off'; } catch { return true; } };

/** Which song is on a story; the story in front plays it by itself, and the speaker turns songs in stories off and on. */
export function StorySong({ story, paused, front }) {
  const t = useT();
  const [sound, setSound] = useState(soundOn);
  const { song } = story;
  const id = `story/${story.id}`;
  useEffect(() => {
    if (!front) return;
    if (sound && !paused) playSong(id, song, null); else if (now.key === id) audio?.pause();
  }, [front, sound, paused, id, song]);
  useEffect(() => () => { if (front) stopSong(id); }, [front, id]);
  return (
    <div className="story-song" onPointerDown={(e) => e.stopPropagation()}>
      <a href={song.link} target="_blank" rel="noopener noreferrer" title={t('songThanks')}><Icon name="music" size={14} /> <span className="ellipsis">{song.title} · {song.artist}</span></a>
      {front && <button type="button" aria-label={t(sound ? 'songOff' : 'songOn')} onClick={() => { try { localStorage.setItem(SOUND, sound ? 'off' : 'on'); } catch { /* private window */ } setSound(!sound); }}><Icon name={sound ? 'sound' : 'soundOff'} size={16} /></button>}
    </div>
  );
}
