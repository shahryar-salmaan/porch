import { useState } from 'react';
import { APP } from '../config.js';
import { files } from '../lib/files.js';
import { useT } from '../lib/i18n.jsx';
import { isPostVideo, videoClock, videoEnded } from '../lib/videos.js';
import { showError, toast } from '../lib/feedback.jsx';
import { useAttachment } from '../lib/attachment.js';
import { Icon } from './Icons.jsx';

/** A video in a post or chat: the cover with a play sign. Nothing is downloaded before you press it. */
export function VideoCard({ video, cover, until = false }) {
  const t = useT();
  const [src, setSrc] = useState(null);
  const [busy, setBusy] = useState(false);
  const [gone, setGone] = useState(false);
  const ended = gone || videoEnded(video);
  const ratio = video.w && video.h ? Math.min(2.4, Math.max(0.6, video.w / video.h)) : 1;
  async function play(e) {
    e.stopPropagation();
    if (ended) return toast(t('videoEndedWhy'));
    if (isPostVideo(video)) return setSrc(`${APP.photosUrl}/videos/${video.name}`);
    setBusy(true);
    try { setSrc(await files.link(video.name)); } catch (error) { showError(error); } finally { setBusy(false); }
  }
  if (src) {
    return (
      <video className="video-box" style={{ '--shape': ratio }} src={src} poster={cover || undefined} controls autoPlay playsInline
        onClick={(e) => e.stopPropagation()} onError={() => { setSrc(null); setGone(true); toast(t('videoCant')); }} />
    );
  }
  const day = until && !ended && video.until ? new Date(video.until).toLocaleDateString('en-GB', { day: 'numeric', month: 'short' }) : null;
  return (
    <button type="button" className="video-box" style={{ '--shape': ratio }} onClick={play} disabled={busy} aria-label={ended ? t('videoEnded') : t('videoPlay')}>
      {cover && <img src={cover} alt="" loading="lazy" decoding="async" draggable="false" />}
      {!ended && <span className="video-play"><Icon name="play" size={26} /></span>}
      <span className="video-time">{ended ? t('videoEnded') : `${videoClock(video.seconds)}${day ? `  ·  ${t('videoUntil', { day })}` : ''}`}</span>
    </button>
  );
}

/** A chat's video: its cover is a private chat file. */
export function ChatVideo({ video, cover, viewer = null }) {
  return <VideoCard video={video} cover={useAttachment(cover, viewer)} />;
}
