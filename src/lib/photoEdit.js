// Cropping and turning a photo before it is sent. A box is the part that stays, each side from 0 to 1.
// The app counts the same way (CropBox in PhotoEdit.kt); same examples in both tests.
export const WHOLE = 0; export const LEFT = 1; export const TOP = 2; export const RIGHT = 4; export const BOTTOM = 8;
const LEAST = 0.1;
export const ALL = { l: 0, t: 0, r: 1, b: 1 };
const within = (n, low, high) => Math.min(high, Math.max(low, n));

/** After a finger moved by dx, dy: the sides in `part` go with it, or the whole box; never out of the photo or too small. */
export function movedBox({ l, t, r, b }, part, dx, dy) {
  if (part === WHOLE) {
    const x = within(dx, -l, 1 - r); const y = within(dy, -t, 1 - b);
    return { l: l + x, t: t + y, r: r + x, b: b + y };
  }
  return {
    l: part & LEFT ? within(l + dx, 0, r - LEAST) : l, t: part & TOP ? within(t + dy, 0, b - LEAST) : t,
    r: part & RIGHT ? within(r + dx, l + LEAST, 1) : r, b: part & BOTTOM ? within(b + dy, t + LEAST, 1) : b,
  };
}

/** The same part once the photo is turned a quarter to the right. */
export const turnedBox = ({ l, t, r, b }) => ({ l: 1 - b, t: l, r: 1 - t, b: r });

/** Left, top, width and height in a photo of w × h. */
export function boxPixels({ l, t, r, b }, w, h) {
  const x = within(Math.round(l * w), 0, w - 1); const y = within(Math.round(t * h), 0, h - 1);
  return [x, y, within(Math.round(r * w) - x, 1, w - x), within(Math.round(b * h) - y, 1, h - y)];
}

/** What a finger at x, y takes hold of on a photo shown w × h big: the sides within `near`, else the whole box. */
export function partAt(box, x, y, w, h, near) {
  const left = Math.abs(x - box.l * w); const right = Math.abs(x - box.r * w);
  const top = Math.abs(y - box.t * h); const bottom = Math.abs(y - box.b * h);
  return (Math.min(left, right) <= near ? (left < right ? LEFT : RIGHT) : 0) | (Math.min(top, bottom) <= near ? (top < bottom ? TOP : BOTTOM) : 0);
}

export const isWhole = ({ l, t, r, b }) => l === 0 && t === 0 && r === 1 && b === 1;

// what was done to a file, so it can be changed again from the whole photo
const made = new WeakMap();
export const editOf = (file) => made.get(file) || { from: file, box: ALL, turns: 0 };
export const keepEdit = (file, edit) => { made.set(file, edit); return file; };
/** A GIF would stop moving. */
export const canEdit = (file) => file.type !== 'image/gif';
