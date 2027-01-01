import { useEffect, useRef } from 'react';

/** How long a menu opened by the mouse stays after the mouse left it. */
export const HOVER_STAY = 350;

/**
 * Opens something while the mouse is over it, for example the reactions above the heart.
 * On the way from the button to the menu the mouse crosses a small gap (or cuts a corner): the menu
 * waits a moment before it closes, so it is still there when the mouse arrives.
 * Give what it returns to the element that holds both the button and the menu.
 */
export function useHoverOpen(setOpen) {
  const timer = useRef(null);
  useEffect(() => () => clearTimeout(timer.current), []);
  return {
    onMouseEnter: () => {
      clearTimeout(timer.current);
      if (window.matchMedia('(hover: hover)').matches) setOpen(true);
    },
    onMouseLeave: () => {
      clearTimeout(timer.current);
      timer.current = setTimeout(() => setOpen(false), HOVER_STAY);
    },
  };
}
