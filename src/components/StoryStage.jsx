import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { Icon } from './Icons.jsx';
import { WIDTH, HEIGHT, stagePoint, fingers, gesture, hit, paint, paintLayer, transform, snapped, drawStroke } from '../lib/storyMaker.js';

function point(canvas, e) {
  return stagePoint(canvas.getBoundingClientRect(), e.clientX, e.clientY);
}

export function Stage({ canvas, background, layers, selected, select, update, remove, edit, fit, locked, children }) {
  const t = useT();
  const drag = useRef(null);
  const tap = useRef(null);
  const [guide, setGuide] = useState(null);
  useLayoutEffect(() => { paint(canvas.current, background, layers); }, [canvas, background, layers]);
  const target = p => layers.findLast(layer => hit(layer, p)) || layers.find(l => l.kind === 'photo');

  function down(e) {
    if (locked || e.button !== 0) return;
    const p = point(canvas.current, e);
    const d = drag.current;
    if (d && d.points.size >= 2) return;
    const layer = d?.last || target(p);
    if (!layer) { select(null); return; }
    canvas.current.setPointerCapture(e.pointerId);
    const points = d?.points || new Map();
    points.set(e.pointerId, p);
    drag.current = { points, start: fingers([...points.values()]), layer, last: layer, moved: !!d };
    select(layer.id);
  }

  function move(e) {
    const d = drag.current;
    if (!d?.points.has(e.pointerId)) return;
    const p = point(canvas.current, e);
    d.points.set(e.pointerId, p);
    const current = fingers([...d.points.values()]);
    if (!d.moved && Math.hypot(current.x-d.start.x, current.y-d.start.y) < 10) return;
    d.moved = true;
    d.last = gesture(d.layer, d.start, current);
    d.over = d.points.size === 1 && Math.hypot(p.x-WIDTH/2, p.y-(HEIGHT-135)) < 120;
    setGuide({ x: d.last.x === WIDTH/2, y: d.last.y === HEIGHT/2, over: d.over });
    update(d.last);
  }

  function up(e) {
    const d = drag.current;
    if (!d?.points.delete(e.pointerId)) return;
    if (d.points.size) {
      d.layer = d.last;
      d.start = fingers([...d.points.values()]);
      return;
    }
    drag.current = null;
    setGuide(null);
    if (e.type === 'pointercancel') return;
    if (d.moved) {
      tap.current = null;
      if (d.over) remove(d.last.id);
    } else if (d.layer.kind === 'text') edit(d.layer);
    else if (d.layer.kind === 'photo') {
      const prev = tap.current;
      if (prev && e.timeStamp-prev.time < 350 && Math.hypot(prev.x-e.clientX, prev.y-e.clientY) < 40) {
        fit(!d.layer.fill);
        tap.current = null;
      } else tap.current = { time: e.timeStamp, x: e.clientX, y: e.clientY };
    }
  }

  useEffect(() => {
    const el = canvas.current;
    function wheel(e) {
      if (locked) return;
      e.preventDefault();
      const p = point(el, e);
      const layer = target(p);
      if (!layer) return;
      select(layer.id);
      const delta = e.deltaY || e.deltaX;
      const next = e.shiftKey ? transform(layer, layer, layer, 1, Math.sign(delta)*Math.PI/24)
        : transform(layer, p, p, Math.exp(-delta*.002));
      update({ ...next, ...snapped(next, 0) });
    }
    el.addEventListener('wheel', wheel, { passive: false });
    return () => el.removeEventListener('wheel', wheel);
  });

  function key(e) {
    if (locked || !layers.length) return;
    const layer = selected || layers.at(-1);
    const step = e.shiftKey ? 36 : 6;
    const arrows = { ArrowLeft: [-step,0], ArrowRight: [step,0], ArrowUp: [0,-step], ArrowDown: [0,step] };
    if (arrows[e.key]) {
      const [x,y] = arrows[e.key];
      update({ ...layer, ...snapped({ x: layer.x+x, y: layer.y+y }, 0) });
    } else if (e.key === 'Delete' || e.key === 'Backspace') remove(layer.id);
    else if (e.key === 'Enter' && layer.kind === 'text') edit(layer);
    else if (e.key === 'Enter' && layer.kind === 'photo') fit(!layer.fill);
    else if (e.key === ' ') select(layers[(layers.indexOf(layer)+1)%layers.length].id);
    else if (['+', '=', '-', '[', ']'].includes(e.key)) {
      const turn = e.key === '[' ? -1 : e.key === ']' ? 1 : 0;
      update(transform(layer, layer, layer, turn ? 1 : e.key === '-' ? .9 : 1.1, turn*Math.PI/36));
    } else return;
    e.preventDefault();
  }

  return <div className="sm-stage">
    <canvas ref={canvas} width={WIDTH} height={HEIGHT} tabIndex={locked ? -1 : 0}
      aria-label={t('sm_keys')} onKeyDown={key} onPointerDown={down} onPointerMove={move}
      onPointerUp={up} onPointerCancel={up} />
    {guide && <>
      {guide.x && <i className="sm-vertical" />}{guide.y && <i className="sm-horizontal" />}
      <div className={'sm-bin' + (guide.over ? ' over' : '')}><Icon name="trash" size={23} /></div>
    </>}
    {children}
  </div>;
}

// Keep ink separate so destination-out can never erase the photo or labels.
export function Drawing({ canvas, base, pen, strokes, setStrokes }) {
  const active = useRef(null);
  const cursor = useRef({ x: WIDTH/2, y: HEIGHT/2 });
  const t = useT();
  function redraw() {
    const ctx = canvas.current.getContext('2d');
    ctx.clearRect(0,0,WIDTH,HEIGHT);
    if (base) paintLayer(ctx, base);
    for (const stroke of strokes) drawStroke(ctx, stroke);
    if (active.current) drawStroke(ctx, active.current);
  }
  useLayoutEffect(redraw, [base, strokes]);
  function start(e) {
    if (active.current || e.button !== 0) return;
    canvas.current.setPointerCapture(e.pointerId);
    active.current = { ...pen, points: [point(canvas.current, e)] };
    redraw();
  }
  function move(e) {
    if (!active.current || !canvas.current.hasPointerCapture(e.pointerId)) return;
    active.current.points.push(point(canvas.current, e));
    redraw();
  }
  function finish(e) {
    if (!active.current || !canvas.current.hasPointerCapture(e.pointerId)) return;
    setStrokes([...strokes, active.current]);
    active.current = null;
  }
  function key(e) {
    const p = cursor.current;
    const arrows = { ArrowLeft: [-18,0], ArrowRight: [18,0], ArrowUp: [0,-18], ArrowDown: [0,18] };
    if (arrows[e.key]) {
      const [dx,dy] = arrows[e.key];
      cursor.current = snapped({ x: p.x+dx, y: p.y+dy }, 0);
      if (!e.shiftKey) setStrokes([...strokes, { ...pen, points: [p,cursor.current] }]);
      e.preventDefault();
    }
  }
  return <canvas ref={canvas} className="sm-ink" width={WIDTH} height={HEIGHT} tabIndex={0} aria-label={t('sm_drawKeys')}
    onKeyDown={key} onPointerDown={start} onPointerMove={move} onPointerUp={finish} onPointerCancel={finish} />;
}
