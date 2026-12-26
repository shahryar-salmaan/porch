import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { placeFrom, placePan } from '../lib/coverPlace.js';

// "Position your photo", like Facebook: drag the picture and zoom so the right part
// sits in the circle. Gives back a square JPEG file (512×512), ready to upload.
// Animated GIFs are not cropped (they would stop moving). A GIF cover is only placed: with `onPlace` nothing is
// cut, it gives back where the picture sits (coverPlace.js), starting from `place`.
const OUT = 512;
// A cover's width for a height of 1. The app uses the same (`COVER_RATIO` in PhotoCrop.kt).
const COVER_RATIO = 2.7;

export function PhotoCrop({ file, cover = false, place, onPlace, onDone, onCancel }) {
  const t = useT();
  const [img, setImg] = useState(null);
  const [url, setUrl] = useState(null);
  const [zoom, setZoom] = useState(1);
  const [pos, setPos] = useState({ x: 0, y: 0 });
  const [busy, setBusy] = useState(false);
  const view = useRef(null);
  const [size, setSize] = useState(280);
  const drag = useRef(null);

  useEffect(() => {
    const u = URL.createObjectURL(file);
    setUrl(u);
    const i = new Image();
    i.onload = () => setImg(i);
    i.onerror = onCancel;
    i.src = u;
    return () => URL.revokeObjectURL(u);
  }, [file]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    const fit = () => setSize(Math.min(cover ? 560 : 300, Math.round(window.innerWidth * (cover ? 0.9 : 0.78))));
    fit();
    window.addEventListener('resize', fit);
    return () => window.removeEventListener('resize', fit);
  }, [cover]);

  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onCancel(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onCancel]);

  const w = img?.naturalWidth || 1;
  const h = img?.naturalHeight || 1;
  // the frame the photo is cut to, and the view around it (a cover shows, dimmed, what is left out)
  const tall = cover ? size / COVER_RATIO : size;
  const viewH = cover ? Math.round(tall * 1.7) : size;
  const fill = Math.max(size / w, tall / h);
  const scale = fill * zoom;
  // keep the photo covering the whole circle
  const clamp = (p, s = scale) => {
    const mx = Math.max(0, (w * s - size) / 2);
    const my = Math.max(0, (h * s - tall) / 2);
    return { x: Math.min(mx, Math.max(-mx, p.x)), y: Math.min(my, Math.max(-my, p.y)) };
  };

  // the one you have starts where it was
  useEffect(() => {
    if (!img || !place) return;
    setZoom(place.zoom);
    setPos(placePan(place, w, h, size, tall));
  }, [img]); // eslint-disable-line react-hooks/exhaustive-deps

  function setZoomKeep(z) {
    const next = Math.min(4, Math.max(1, z));
    const s = fill * next;
    setZoom(next);
    setPos((p) => clamp({ x: (p.x * next) / zoom, y: (p.y * next) / zoom }, s));
  }

  function down(e) {
    e.currentTarget.setPointerCapture(e.pointerId);
    drag.current = { x: e.clientX, y: e.clientY, start: pos };
  }
  function move(e) {
    const d = drag.current;
    if (!d) return;
    setPos(clamp({ x: d.start.x + e.clientX - d.x, y: d.start.y + e.clientY - d.y }));
  }
  function up() { drag.current = null; }
  function key(e) {
    const step = e.shiftKey ? 20 : 6;
    const moves = { ArrowLeft: [step, 0], ArrowRight: [-step, 0], ArrowUp: [0, step], ArrowDown: [0, -step] };
    if (moves[e.key]) { e.preventDefault(); setPos((p) => clamp({ x: p.x + moves[e.key][0], y: p.y + moves[e.key][1] })); }
    if (e.key === '+' || e.key === '=') setZoomKeep(zoom + 0.1);
    if (e.key === '-') setZoomKeep(zoom - 0.1);
  }

  async function use() {
    if (!img) return;
    if (onPlace) return onPlace(placeFrom(w, h, zoom, pos, size, tall));
    setBusy(true);
    const left = size / 2 - (w * scale) / 2 + pos.x;
    const top = tall / 2 - (h * scale) / 2 + pos.y;
    // a cover is never made bigger than the part of the photo it shows
    const outW = cover ? Math.round(Math.min(1600, Math.max(540, size / scale))) : OUT;
    const outH = cover ? Math.round(outW / COVER_RATIO) : OUT;
    const canvas = document.createElement('canvas');
    canvas.width = outW;
    canvas.height = outH;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#fff'; // see-through PNGs get a white background, not black
    ctx.fillRect(0, 0, outW, outH);
    ctx.drawImage(img, -left / scale, -top / scale, size / scale, tall / scale, 0, 0, outW, outH);
    canvas.toBlob((b) => {
      setBusy(false);
      if (b) onDone(new File([b], 'photo.jpg', { type: 'image/jpeg' }));
      else onCancel();
    }, 'image/jpeg', 0.88);
  }

  return (
    <div className="sheet-backdrop crop-backdrop" onClick={onCancel}>
      <div className={`sheet card crop-sheet${cover ? ' wide' : ''}`} role="dialog" aria-label={t(cover ? 'crop_coverTitle' : 'crop_title')} onClick={(e) => e.stopPropagation()}>
        <h3>{t(cover ? 'crop_coverTitle' : 'crop_title')}</h3>
        <p className="muted small">{t(cover ? 'crop_coverHint' : 'crop_hint')}</p>
        <div
          ref={view}
          className="crop-view"
          style={{ width: size, height: viewH }}
          tabIndex={0}
          role="application"
          aria-label={t(cover ? 'crop_coverHint' : 'crop_hint')}
          onPointerDown={down}
          onPointerMove={move}
          onPointerUp={up}
          onPointerCancel={up}
          onKeyDown={key}
          onWheel={(e) => setZoomKeep(zoom - e.deltaY * 0.002)}
        >
          {img && (
            <img
              src={url}
              alt=""
              draggable="false"
              style={{
                width: w * scale,
                height: h * scale,
                left: size / 2 - (w * scale) / 2 + pos.x,
                top: viewH / 2 - (h * scale) / 2 + pos.y,
              }}
            />
          )}
          <span className={cover ? 'crop-ring crop-wide' : 'crop-ring'} style={cover ? { inset: `${(viewH - tall) / 2}px 0` } : undefined} aria-hidden="true" />
        </div>
        <label className="crop-zoom">
          <span className="muted small">{t('crop_zoom')}</span>
          <input type="range" min="1" max="4" step="0.01" value={zoom} onChange={(e) => setZoomKeep(Number(e.target.value))} />
        </label>
        <div className="row crop-actions">
          <button type="button" className="btn small" onClick={onCancel}>{t('cancel')}</button>
          <button type="button" className="btn small primary" disabled={!img || busy} onClick={use}>{t(cover ? 'crop_coverUse' : 'crop_use')}</button>
        </div>
      </div>
    </div>
  );
}
