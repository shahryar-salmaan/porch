// Each photo's shape (width ÷ height), remembered in this browser after it first loads,
// so photos take their real size straight away and pages don't jump while they load.
const SHAPES_KEY = 'porch.photoShapes';
let photoShapes = null;
export function shapeOf(src) {
  // Private chat photos don't have a URL until their signed link arrives.
  if (typeof src !== 'string' || !src) return undefined;
  if (!photoShapes) { try { photoShapes = JSON.parse(localStorage.getItem(SHAPES_KEY) || '{}'); } catch { photoShapes = {}; } }
  return photoShapes[src.split('?')[0]];
}
export function rememberShape(src, r) {
  if (typeof src !== 'string' || !src) return;
  shapeOf(src); // makes sure the saved shapes are loaded
  const k = src.split('?')[0];
  if (!r || photoShapes?.[k] === r || k.startsWith('blob:')) return;
  photoShapes[k] = r;
  const keys = Object.keys(photoShapes);
  if (keys.length > 500) delete photoShapes[keys[0]]; // keep it small
  try { localStorage.setItem(SHAPES_KEY, JSON.stringify(photoShapes)); } catch { /* full: fine */ }
}
