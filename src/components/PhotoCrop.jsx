import { useEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';

// "Position your photo", like Facebook: drag the picture and zoom so the right part
// sits in the circle. Gives back a square JPEG file (512×512), ready to upload.
// Animated GIFs are not cropped (they would stop moving); callers skip this for them.
const OUT = 512;

export function PhotoCrop({ file, onDone, onCancel }) {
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
    const fit = () => setSize(Math.min(300, Math.round(window.innerWidth * 0.78)));
    fit();
    window.addEventListener('resize', fit);
    return () => window.removeEventListener('resize', fit);
  }, []);

  useEffect(() => {
    const esc = (e) => { if (e.key === 'Escape') onCancel(); };
    document.addEventListener('keydown', esc);
    return () => document.removeEventListener('keydown', esc);
  }, [onCancel]);

  const w = img?.naturalWidth || 1;
  const h = img?.naturalHeight || 1;
  const scale = (size / Math.min(w, h)) * zoom;
  // keep the photo covering the whole circle
  const clamp = (p, s = scale) => {
    const mx = Math.max(0, (w * s - size) / 2);
    const my = Math.max(0, (h * s - size) / 2);
    return { x: Math.min(mx, Math.max(-mx, p.x)), y: Math.min(my, Math.max(-my, p.y)) };
  };

  function setZoomKeep(z) {
    const next = Math.min(4, Math.max(1, z));
    const s = (size / Math.min(w, h)) * next;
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
    setBusy(true);
    const left = size / 2 - (w * scale) / 2 + pos.x;
    const top = size / 2 - (h * scale) / 2 + pos.y;
    const canvas = document.createElement('canvas');
    canvas.width = OUT;
    canvas.height = OUT;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#fff'; // see-through PNGs get a white background, not black
    ctx.fillRect(0, 0, OUT, OUT);
    ctx.drawImage(img, -left / scale, -top / scale, size / scale, size / scale, 0, 0, OUT, OUT);
    canvas.toBlob((b) => {
      setBusy(false);
      if (b) onDone(new File([b], 'photo.jpg', { type: 'image/jpeg' }));
      else onCancel();
    }, 'image/jpeg', 0.88);
  }

  return (
    <div className="sheet-backdrop crop-backdrop" onClick={onCancel}>
      <div className="sheet card crop-sheet" role="dialog" aria-label={t('crop_title')} onClick={(e) => e.stopPropagation()}>
        <h3>{t('crop_title')}</h3>
        <p className="muted small">{t('crop_hint')}</p>
        <div
          ref={view}
          className="crop-view"
          style={{ width: size, height: size }}
          tabIndex={0}
          role="application"
          aria-label={t('crop_hint')}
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
                top: size / 2 - (h * scale) / 2 + pos.y,
              }}
            />
          )}
          <span className="crop-ring" aria-hidden="true" />
        </div>
        <label className="crop-zoom">
          <span className="muted small">{t('crop_zoom')}</span>
          <input type="range" min="1" max="4" step="0.01" value={zoom} onChange={(e) => setZoomKeep(Number(e.target.value))} />
        </label>
        <div className="row crop-actions">
          <button type="button" className="btn small" onClick={onCancel}>{t('cancel')}</button>
          <button type="button" className="btn small primary" disabled={!img || busy} onClick={use}>{t('crop_use')}</button>
        </div>
      </div>
    </div>
  );
}
