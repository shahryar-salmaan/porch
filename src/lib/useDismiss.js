import { useEffect, useRef } from 'react';

// For menus and pop-ups: closes when you click or tap anywhere outside, or press Escape,
// like menus in other apps. Put the returned ref on the element that holds the button
// and the menu, so clicking the button itself still toggles it.
export function useDismiss(open, close) {
  const ref = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    const outside = (e) => { if (!ref.current?.contains(e.target)) close(); };
    const esc = (e) => { if (e.key === 'Escape') close(); };
    document.addEventListener('pointerdown', outside);
    document.addEventListener('keydown', esc);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('keydown', esc);
    };
  }, [open, close]);
  return ref;
}
