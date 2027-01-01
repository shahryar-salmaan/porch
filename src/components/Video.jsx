import { useEffect, useRef, useState } from 'react';
import { APP } from '../config.js';
import { files } from '../lib/files.js';
import { useT } from '../lib/i18n.jsx';
import { stopsOutOfSight, watchVideo } from '../lib/autoPlay.js';
import { isPostVideo, videoClock, videoEnded } from '../lib/videos.js';
import { showError, toast } from '../lib/feedback.jsx';
import { useAttachment } from '../lib/attachment.js';
import { Icon } from './Icons.jsx';

/**
 * A video in a post or chat: the cover with a play sign. `auto`: when its turn comes it plays by itself, without sound
 * and once (lib/autoPlay.js); everywhere else nothing is downloaded before you press it.
 */
export function VideoCard({ video, cover, until = false, auto = false }) {
  const t = useT();
  const [src, setSrc] = useState(null);
  const [alone, setAlone] = useState(false);   // it started by itself and nobody touched it yet
  const [busy, setBusy] = useState(false);
  const [gone, setGone] = useState(false);
  const box = useRef(null); const film = useRef(null); const played = useRef(false); const now = useRef({});
  const ended = gone || videoEnded(video);
  const ratio = video.w && video.h ? Math.min(2.4, Math.max(0.6, video.w / video.h)) : 1;
  const address = () => `${APP.photosUrl}/videos/${video.name}`;
  now.current = { src, alone };
  function stop() {
    // without this the browser goes on downloading
    const v = film.current; if (v) { v.pause(); v.removeAttribute('src'); v.load(); }
    setSrc(null); setAlone(false);
  }
  useEffect(() => {
    if (!auto || ended || !box.current) return undefined;
    return watchVideo(box.current, (turn) => {
      if (turn && !now.current.src && !played.current) { setAlone(true); setSrc(address()); }
      else if (!turn && now.current.alone) stop();
    });
  }, [auto, ended, video.name]);
  useEffect(() => (src && !alone && film.current ? stopsOutOfSight(film.current) : undefined), [src, alone]);
  async function play(e) {
    e.stopPropagation();
    if (ended) return toast(t('videoEndedWhy'));
    if (isPostVideo(video)) return setSrc(address());
    setBusy(true);
    try { setSrc(await files.link(video.name)); } catch (error) { showError(error); } finally { setBusy(false); }
  }
  function listen(e) {
    e.stopPropagation();
    if (!alone) return;
    e.preventDefault();
    setAlone(false); film.current.muted = false; film.current.play().catch(() => {});
  }
  function over() { if (alone) { played.current = true; stop(); } }
  function failed() {
    if (!film.current?.getAttribute('src')) return;
    if (alone) { played.current = true; stop(); return; }
    setSrc(null); setGone(true); toast(t('videoCant'));
  }
  const day = until && !ended && video.until ? new Date(video.until).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) : null;
  return (
    <div ref={box} className="video-box" style={{ '--shape': ratio }}>
      {src ? (
        <>
          <video ref={film} className={alone ? 'alone' : ''} src={src} poster={cover || undefined} controls={!alone} muted={alone} autoPlay playsInline
            onClick={listen} onEnded={over} onError={failed} />
          {alone && <button type="button" className="video-sound" onClick={listen} aria-label={t('videoSound')}><Icon name="soundOff" size={16} /></button>}
        </>
      ) : (
        <button type="button" className="video-cover" onClick={play} disabled={busy} aria-label={ended ? t('videoEnded') : t('videoPlay')}>
          {cover && <img src={cover} alt="" loading="lazy" decoding="async" draggable="false" />}
          {!ended && <span className="video-play"><Icon name="play" size={26} /></span>}
          <span className="video-time">{ended ? t('videoEnded') : `${videoClock(video.seconds)}${day ? `  ·  ${t('videoUntil', { day })}` : ''}`}</span>
        </button>
      )}
    </div>
  );
}

/** A chat's video: its cover is a private chat file. */
export function ChatVideo({ video, cover, viewer = null }) {
  return <VideoCard video={video} cover={useAttachment(cover, viewer)} />;
}
