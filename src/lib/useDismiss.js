import { useEffect, useLayoutEffect, useRef } from 'react';
import { menuPlace } from './menuPlace.js';

// Keeps an open menu where you can see all of it: it opens upwards when there is more room
// there, and scrolls inside when it is taller than the space, instead of hiding behind the
// bottom bar.
function fit(wrap, menu) {
  menu.style.cssText = '';
  const bar = document.querySelector('.tabs');
  // inside a chat the bar is hidden, and has no height
  const barAtBottom = bar && getComputedStyle(bar).position === 'fixed' && bar.getBoundingClientRect().height > 0;
  const place = menuPlace({
    menuTop: menu.getBoundingClientRect().top,
    buttonTop: wrap.getBoundingClientRect().top,
    height: menu.scrollHeight + 2,
    top: Math.max(0, document.querySelector('.topbar')?.getBoundingClientRect().bottom || 0),
    bottom: barAtBottom ? bar.getBoundingClientRect().top : window.innerHeight,
  });
  // a button at the left edge: open to the right instead of off the screen
  if (menu.getBoundingClientRect().left < 8) { menu.style.left = '0'; menu.style.right = 'auto'; }
  if (place.up) { menu.style.top = 'auto'; menu.style.bottom = 'calc(100% + 4px)'; }
  if (place.maxHeight) { menu.style.maxHeight = `${place.maxHeight}px`; menu.style.overflowY = 'auto'; }
}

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
  useLayoutEffect(() => {
    const wrap = ref.current;
    const menu = open && wrap?.querySelector('.menu');
    if (!menu) return undefined;
    fit(wrap, menu);
    // Again when its contents change (Mute opens a list of times) or the screen turns.
    const refit = () => fit(wrap, menu);
    const changes = new MutationObserver(refit);
    changes.observe(menu, { childList: true, subtree: true });
    window.addEventListener('resize', refit);
    return () => { changes.disconnect(); window.removeEventListener('resize', refit); };
  }, [open]);
  return ref;
}
