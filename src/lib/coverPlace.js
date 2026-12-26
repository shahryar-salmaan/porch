// Which part of a moving (GIF) cover shows. Cutting a GIF would stop it, so the whole one is kept and its place is
// written behind the cover's address: `….gif?at=50,20,1.5` is how far across and down (0-100) and how much closer.
// The app does the same in CoverPlace.kt.
const AT = /[?&]at=([0-9.]{1,6}),([0-9.]{1,6}),([0-9.]{1,6})$/;
const MIDDLE = { x: 50, y: 50, zoom: 1 };
const short = (n) => String(Number(n.toFixed(2)));
const between = (n, a, b) => Math.min(b, Math.max(a, n));

export function coverPlace(url) {
  const n = (AT.exec(url || '') || []).slice(1).map(Number);
  if (n.length !== 3 || n.some(Number.isNaN)) return MIDDLE;
  return { x: between(n[0], 0, 100), y: between(n[1], 0, 100), zoom: between(n[2], 1, 4) };
}
export const plainCover = (url) => url.split('?')[0];
export const coverMoves = (url) => Boolean(url) && /\.gif$/i.test(plainCover(url));
/** What goes behind the address; nothing for the middle. */
export const placeWords = ({ x, y, zoom }) => (x === 50 && y === 50 && zoom === 1 ? '' : `?at=${[x, y, zoom].map(short).join(',')}`);

/** From "Position your cover": a w x h picture that fills the frame at zoom 1, moved by pan px. */
export function placeFrom(w, h, zoom, pan, frameW, frameH) {
  const s = Math.max(frameW / w, frameH / h) * zoom;
  const part = (frame, picture, by) => (picture - frame < 0.5 ? 50 : Math.round(between((0.5 - by / (picture - frame)) * 100, 0, 100) * 100) / 100);
  return { x: part(frameW, w * s, pan.x), y: part(frameH, h * s, pan.y), zoom: Math.round(zoom * 100) / 100 };
}
/** The other way round, to start that screen where it was. */
export function placePan({ x, y, zoom }, w, h, frameW, frameH) {
  const s = Math.max(frameW / w, frameH / h) * zoom;
  return { x: (0.5 - x / 100) * (w * s - frameW), y: (0.5 - y / 100) * (h * s - frameH) };
}
/** How the picture is shown there, filling its box. */
export const placeStyle = ({ x, y, zoom }) => ({ objectPosition: `${x}% ${y}%`, transform: zoom > 1 ? `scale(${zoom})` : undefined, transformOrigin: `${x}% ${y}%` });
