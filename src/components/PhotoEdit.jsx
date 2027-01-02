import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useT } from '../lib/i18n.jsx';
import { toast } from '../lib/feedback.jsx';
import { ALL, BOTTOM, RIGHT, WHOLE, boxPixels, canEdit, editOf, isWhole, keepEdit, movedBox, partAt, turnedBox } from '../lib/photoEdit.js';
import { Icon } from './Icons.jsx';

const MOST = 2048; // as big as it would be sent, and a phone's browser can still draw it

/** The photo turned by quarters, as a canvas. */
function turnedPhoto(img, turns) {
  const s = Math.min(1, MOST / Math.max(img.naturalWidth, img.naturalHeight));
  const w = Math.max(1, Math.round(img.naturalWidth * s)); const h = Math.max(1, Math.round(img.naturalHeight * s));
  const c = document.createElement('canvas');
  c.width = turns % 2 ? h : w; c.height = turns % 2 ? w : h;
  const x = c.getContext('2d');
  x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height); // see-through pictures get white, not black
  x.translate(c.width / 2, c.height / 2); x.rotate((turns * Math.PI) / 2);
  x.drawImage(img, -w / 2, -h / 2, w, h);
  return c;
}

/** Crop and rotate before sending. Gives back a new file, or the first photo if nothing is changed. */
function PhotoEdit({ file, onDone, onCancel }) {
  const t = useT();
  const [before] = useState(() => editOf(file));
  const [box, setBox] = useState(before.box);
  const [turns, setTurns] = useState(before.turns);
  const [img, setImg] = useState(null);
  const [room, setRoom] = useState(null);
  const [busy, setBusy] = useState(false);
  const stage = useRef(null); const view = useRef(null); const held = useRef(null);
  const close = useRef(onCancel); close.current = onCancel;
  useEffect(() => {
    const url = URL.createObjectURL(before.from);
    const i = new Image();
    i.onload = () => setImg(i);
    i.onerror = () => { toast(t('editPhotoFailed')); close.current(); };
    i.src = url;
    return () => { i.onload = null; i.onerror = null; URL.revokeObjectURL(url); };
  }, [before, t]);
  useEffect(() => {
    const fit = new ResizeObserver(([e]) => setRoom(e.contentRect));
    fit.observe(stage.current);
    const esc = (e) => { if (e.key === 'Escape') { e.stopPropagation(); close.current(); } };
    document.addEventListener('keydown', esc, true);
    return () => { fit.disconnect(); document.removeEventListener('keydown', esc, true); };
  }, []);
  const iw = img ? (turns % 2 ? img.naturalHeight : img.naturalWidth) : 1;
  const ih = img ? (turns % 2 ? img.naturalWidth : img.naturalHeight) : 1;
  const s = room ? Math.min((room.width - 48) / iw, (room.height - 48) / ih) : 0;
  const w = Math.max(1, iw * s); const h = Math.max(1, ih * s);
  useEffect(() => {
    if (!img || !view.current) return;
    const from = turnedPhoto(img, turns); const c = view.current;
    c.width = from.width; c.height = from.height;
    c.getContext('2d').drawImage(from, 0, 0);
  }, [img, turns]);

  function down(e) {
    const at = view.current?.getBoundingClientRect();
    if (!at) return;
    e.currentTarget.setPointerCapture(e.pointerId);
    held.current = { part: partAt(box, e.clientX - at.left, e.clientY - at.top, at.width, at.height, 28), x: e.clientX, y: e.clientY, box };
  }
  const move = (e) => { const d = held.current; if (d) setBox(movedBox(d.box, d.part, (e.clientX - d.x) / w, (e.clientY - d.y) / h)); };
  const up = () => { held.current = null; };
  // with the keyboard: arrows move the frame, with Shift they change its size
  function key(e) {
    const by = { ArrowLeft: [-0.02, 0], ArrowRight: [0.02, 0], ArrowUp: [0, -0.02], ArrowDown: [0, 0.02] }[e.key];
    if (by) { e.preventDefault(); setBox((b) => movedBox(b, e.shiftKey ? RIGHT | BOTTOM : WHOLE, ...by)); }
  }
  async function done() {
    if (isWhole(box) && !turns) return onDone(before.from);
    setBusy(true);
    const whole = turnedPhoto(img, turns);
    const [x, y, cw, ch] = boxPixels(box, whole.width, whole.height);
    const c = document.createElement('canvas'); c.width = cw; c.height = ch;
    c.getContext('2d').drawImage(whole, x, y, cw, ch, 0, 0, cw, ch);
    const blob = await new Promise((r) => { c.toBlob(r, 'image/jpeg', 0.92); });
    setBusy(false);
    if (!blob) return toast(t('editPhotoFailed'));
    onDone(keepEdit(new File([blob], 'photo.jpg', { type: 'image/jpeg' }), { from: before.from, box, turns }));
  }
  const pc = (n) => `${n * 100}%`;
  return createPortal(
    <div className="sheet-backdrop photo-edit" role="dialog" aria-modal="true" aria-label={t('editPhoto')}>
      <div className="photo-edit-stage" ref={stage} tabIndex={0} aria-label={t('editPhotoHint')} onPointerDown={down} onPointerMove={move} onPointerUp={up} onPointerCancel={up} onKeyDown={key}>
        {img && room && (
          <div className="photo-edit-photo" style={{ width: w, height: h }}>
            <canvas ref={view} />
            <span className="photo-edit-frame" style={{ left: pc(box.l), top: pc(box.t), width: pc(box.r - box.l), height: pc(box.b - box.t) }}><i /><i /><i /><i /></span>
          </div>
        )}
      </div>
      <div className="photo-edit-tools">
        <button type="button" disabled={!img} onClick={() => { setTurns((turns + 1) % 4); setBox(turnedBox(box)); }}><Icon name="rotate" size={18} /> {t('editPhotoRotate')}</button>
        <button type="button" disabled={isWhole(box) && !turns} onClick={() => { setTurns(0); setBox(ALL); }}>{t('editPhotoReset')}</button>
      </div>
      <div className="photo-edit-end">
        <button type="button" onClick={onCancel}>{t('cancel')}</button>
        <button type="button" className="go" disabled={!img || busy} onClick={done}>{t('done')}</button>
      </div>
    </div>, document.body);
}

/** The button on a waiting photo that opens the editor; not on a GIF. */
export function EditPhotoButton({ file, className, children, onEdited }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  if (!canEdit(file)) return null;
  return (
    <>
      <button type="button" className={className} title={t('editPhoto')} aria-label={t('editPhoto')} onClick={() => setOpen(true)}><Icon name="crop" size={14} />{children}</button>
      {open && <PhotoEdit file={file} onCancel={() => setOpen(false)} onDone={(f) => { setOpen(false); onEdited(f); }} />}
    </>
  );
}
