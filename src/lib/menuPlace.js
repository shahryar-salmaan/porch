// Where a menu goes: below its button if it fits, otherwise on the side with more room.
// All numbers are pixels from the top of the screen; top and bottom are the edges of the
// free space between the bars. maxHeight is null when the whole menu fits.
export function menuPlace({ menuTop, buttonTop, height, top, bottom }) {
  const below = bottom - menuTop - 8;
  const above = buttonTop - top - 12;
  const up = height > below && above > below;
  const room = Math.max(120, Math.floor(up ? above : below));
  return { up, maxHeight: height > room ? room : null };
}
