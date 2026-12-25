import { fastPhoto } from '../lib/photoHost.js';
import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { Icon } from './Icons.jsx';

// A photo full screen, with Save (downloads it) and Close. Esc or a tap outside closes it.
export function PhotoViewer({ src, onClose }) {
  const t = useT();
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onClose(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onClose]);
  async function save() {
    setBusy(true);
    try {
      // The photo is on another address (storage), so fetch it first; a plain link would just open it.
      const got = await fetch(fastPhoto(src)).catch(() => null);
      const blob = await (got?.ok ? got : await fetch(src)).blob();
      const ext = (src.split('?')[0].split('.').pop() || 'jpg').toLowerCase();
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
  return createPortal(
    <div className="photo-viewer" role="dialog" aria-label={t('photo')} onClick={onClose}>
      <ZoomImage src={src} />
      <div className="pv-bar" onClick={(e) => e.stopPropagation()}>
        <button type="button" className="pv-btn" onClick={onClose} aria-label={t('close')}><Icon name="close" size={22} /></button>
        <button type="button" className="pv-btn" onClick={save} disabled={busy} aria-label={t('savePhoto')} title={t('savePhoto')}>
          <Icon name="download" size={22} />
        </button>
      </div>
    </div>,
    document.body,
  );
}

// A photo you can zoom: click (or double-tap) to zoom where you point, scroll or pinch,
// drag to move around. Kept on screen, like the app.
function ZoomImage({ src }) {
  const [z, setZ] = useState({ s: 1, x: 0, y: 0 });
  const ref = useRef(null);
  const pointers = useRef(new Map());
  const last = useRef(null);
  const moved = useRef(false);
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
    last.current = null; moved.current = false;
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
    } else if (z.s > 1) {
      const p = before[0];
      if (Math.abs(e.clientX - p.x) + Math.abs(e.clientY - p.y) > 0) moved.current = true;
      setZ((o) => clamp(o.s, o.x + e.clientX - p.x, o.y + e.clientY - p.y));
    }
  }
  function up(e) {
    pointers.current.delete(e.pointerId);
  }
  function click(e) {
    e.stopPropagation();
    if (moved.current) return;
    if (z.s > 1) setZ({ s: 1, x: 0, y: 0 }); else zoomAt(2.5, e.clientX, e.clientY);
  }
  return (
    <img ref={ref} src={src} alt="" draggable="false" className={z.s > 1 ? 'zoomed' : ''}
      style={{ transform: `translate(${z.x}px, ${z.y}px) scale(${z.s})` }}
      onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up}
      onWheel={(e) => { e.stopPropagation(); zoomAt(z.s * (e.deltaY < 0 ? 1.2 : 1 / 1.2), e.clientX, e.clientY); }}
      onClick={click} />
  );
}
