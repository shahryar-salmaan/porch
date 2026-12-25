import { fastPhoto } from '../lib/photoHost.js';
import { useCallback, useEffect, useRef, useState } from 'react';
import { useAttachment } from '../lib/attachment.js';
import { createPortal } from 'react-dom';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';

// A photo full screen, with Save (downloads it) and Close. Esc or a tap outside closes it.
// list: more photos to slide through, starting with number `start`; each an address or a private chat file
// ({ ref, viewer, src }). Swipe, use the arrow keys, or the arrows on a computer.
export function PhotoViewer({ src, list, start = 0, onClose }) {
  const t = useT();
  const photos = list?.length ? list : [src];
  const [at, setAt] = useState(Math.min(Math.max(0, start), photos.length - 1));
  const [pull, setPull] = useState(null); // how far the finger has moved it, while it does
  const [busy, setBusy] = useState(false);
  const links = useRef({});
  const last = photos.length - 1;
  const go = useCallback((by) => setAt((i) => Math.min(last, Math.max(0, i + by))), [last]);
  useEffect(() => {
    const key = (e) => {
      if (e.key === 'Escape') onClose();
      else if (e.key === 'ArrowRight') go(1);
      else if (e.key === 'ArrowLeft') go(-1);
    };
    document.addEventListener('keydown', key);
    return () => document.removeEventListener('keydown', key);
  }, [onClose, go]);
  function letGo(dx, quick) {
    setPull(null);
    const enough = Math.abs(dx) > Math.min(120, window.innerWidth * 0.22) || (quick && Math.abs(dx) > 24);
    if (enough) go(dx < 0 ? 1 : -1);
  }
  async function save() {
    const url = links.current[at];
    if (!url) return;
    setBusy(true);
    try {
      // The photo is on another address (storage), so fetch it first; a plain link would just open it.
      const got = await fetch(fastPhoto(url)).catch(() => null);
      const blob = await (got?.ok ? got : await fetch(url)).blob();
      const name = typeof photos[at] === 'string' ? url : photos[at].ref;
      const ext = (name.split('?')[0].split('.').pop() || 'jpg').toLowerCase();
      const a = document.createElement('a');
      a.href = URL.createObjectURL(blob);
      a.download = `Porch_${Date.now()}.${/^(jpe?g|png|gif|webp)$/.test(ext) ? ext : 'jpg'}`;
      document.body.appendChild(a); a.click(); a.remove();
      setTimeout(() => URL.revokeObjectURL(a.href), 4000);
    } catch (e) {
      showError(e, t('savePhotoFailed'));
    } finally {
      setBusy(false);
    }
  }
  // the first and last photo give a little, then stop
  const shift = pull === null ? 0 : (at === 0 && pull > 0) || (at === last && pull < 0) ? pull * 0.3 : pull;
  return createPortal(
    <div className="photo-viewer" role="dialog" aria-label={t('photo')} onClick={onClose}>
      {/* only the one you see and its neighbours are loaded */}
      {photos.map((photo, i) => Math.abs(i - at) <= 1 && (
        <div key={i} className={`pv-slide ${pull === null ? 'glide' : ''}`} aria-hidden={i !== at}
          style={{ transform: `translateX(calc(${(i - at) * 100}% + ${(i - at) * 16 + shift}px))` }}>
          <Slide photo={photo} label={photos.length > 1 ? t('photoOf', { n: i + 1, all: photos.length }) : t('photo')} now={i === at}
            onLink={(url) => { links.current[i] = url; }}
            onPull={photos.length > 1 ? setPull : null} onLetGo={letGo} />
        </div>
      ))}
      <div className="pv-bar" onClick={(e) => e.stopPropagation()}>
        <button type="button" className="pv-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={22} /></button>
        {photos.length > 1 && <span className="pv-count" aria-live="polite">{t('photoOf', { n: at + 1, all: photos.length })}</span>}
        <button type="button" className="pv-btn" onClick={save} disabled={busy} aria-label={t('savePhoto')} title={t('savePhoto')}>
          <Icon name="download" size={22} />
        </button>
      </div>
      {at > 0 && <button type="button" className="pv-btn pv-side left" onClick={(e) => { e.stopPropagation(); go(-1); }} aria-label={t('photoBefore')}><Icon name="back" size={22} /></button>}
      {at < last && <button type="button" className="pv-btn pv-side right" onClick={(e) => { e.stopPropagation(); go(1); }} aria-label={t('photoNext')}><Icon name="back" size={22} /></button>}
    </div>,
    document.body,
  );
}

function Slide({ photo, onLink, ...rest }) {
  const file = typeof photo === 'string' ? { ref: photo } : photo;
  const url = useAttachment(file.ref, file.viewer) || file.src;
  useEffect(() => { onLink(url); }, [url]);
  return url ? <ZoomImage src={url} {...rest} /> : <span className="pv-wait" aria-hidden="true" />;
}

// A photo you can zoom: click (or double-tap) to zoom where you point, scroll or pinch,
// drag to move around. Kept on screen, like the app. Not zoomed: pulling sideways slides to the next one.
function ZoomImage({ src, label, now, onPull, onLetGo }) {
  const [z, setZ] = useState({ s: 1, x: 0, y: 0 });
  const ref = useRef(null);
  const pointers = useRef(new Map());
  const moved = useRef(false);
  const slide = useRef(null); // { x, at, dx } while one finger pulls sideways
  useEffect(() => { if (!now) setZ({ s: 1, x: 0, y: 0 }); }, [now]);
  function clamp(s, x, y) {
    const r = ref.current?.getBoundingClientRect();
    const w = r ? r.width / z.s : window.innerWidth;
    const h = r ? r.height / z.s : window.innerHeight;
    const mx = Math.max(0, (w * s - window.innerWidth) / 2 + 40);
    const my = Math.max(0, (h * s - window.innerHeight) / 2 + 40);
    return s <= 1 ? { s: 1, x: 0, y: 0 } : { s, x: Math.min(mx, Math.max(-mx, x)), y: Math.min(my, Math.max(-my, y)) };
  }
  // zoom to scale s, keeping the screen point (px, py) still
  function zoomAt(s, px, py) {
    setZ((o) => {
      const next = Math.min(5, Math.max(1, s));
      const cx = px - window.innerWidth / 2;
      const cy = py - window.innerHeight / 2;
      const k = next / o.s;
      return clamp(next, cx - (cx - o.x) * k, cy - (cy - o.y) * k);
    });
  }
  function down(e) {
    e.stopPropagation();
    e.currentTarget.setPointerCapture?.(e.pointerId);
    pointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    if (pointers.current.size === 1) { moved.current = false; slide.current = onPull && z.s === 1 ? { x: e.clientX, y: e.clientY, at: Date.now(), dx: 0 } : null; }
    else if (slide.current) { slide.current = null; onPull(null); } // a second finger: zooming
  }
  function move(e) {
    if (!pointers.current.has(e.pointerId)) return;
    const before = [...pointers.current.values()];
    pointers.current.set(e.pointerId, { x: e.clientX, y: e.clientY });
    const now = [...pointers.current.values()];
    if (now.length >= 2) {
      const d = (a) => Math.hypot(a[0].x - a[1].x, a[0].y - a[1].y);
      const mid = { x: (now[0].x + now[1].x) / 2, y: (now[0].y + now[1].y) / 2 };
      if (d(before) > 0) zoomAt(z.s * (d(now) / d(before)), mid.x, mid.y);
      moved.current = true;
    } else if (slide.current) {
      const g = slide.current;
      g.dx = e.clientX - g.x;
      if (!g.on && Math.abs(g.dx) > 8 && Math.abs(g.dx) > Math.abs(e.clientY - g.y)) g.on = true;
      if (g.on) { moved.current = true; onPull(g.dx); }
    } else if (z.s > 1) {
      const p = before[0];
      if (Math.abs(e.clientX - p.x) + Math.abs(e.clientY - p.y) > 0) moved.current = true;
      setZ((o) => clamp(o.s, o.x + e.clientX - p.x, o.y + e.clientY - p.y));
    }
  }
  function up(e) {
    pointers.current.delete(e.pointerId);
    const g = slide.current;
    slide.current = null;
    if (g?.on) { if (e.type === 'pointercancel') onPull(null); else onLetGo(g.dx, Date.now() - g.at < 260); }
  }
  function click(e) {
    if (moved.current) return e.stopPropagation();
    // beside the photo: the click goes on and closes the viewer
    const r = ref.current.getBoundingClientRect();
    if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) return;
    e.stopPropagation();
    if (z.s > 1) setZ({ s: 1, x: 0, y: 0 }); else zoomAt(2.5, e.clientX, e.clientY);
  }
  return (
    <div className="pv-touch" onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up}
      onWheel={(e) => { e.stopPropagation(); zoomAt(z.s * (e.deltaY < 0 ? 1.2 : 1 / 1.2), e.clientX, e.clientY); }}
      onClick={click}>
      <img ref={ref} src={src} alt={label} draggable="false" className={z.s > 1 ? 'zoomed' : ''}
        style={{ transform: `translate(${z.x}px, ${z.y}px) scale(${z.s})` }} />
    </div>
  );
}
