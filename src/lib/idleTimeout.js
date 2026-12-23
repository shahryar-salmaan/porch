import { useEffect, useRef } from 'react';

// Web read-only support sessions: count actual input, not background requests,
// and check elapsed time when a sleeping/hidden tab resumes.
export function useIdleTimeout(onIdle, durationMs, onActive) {
  const idleRef = useRef(onIdle);
  const activeRef = useRef(onActive);
  idleRef.current = onIdle;
  activeRef.current = onActive;

  useEffect(() => {
    let lastInput = Date.now();
    let lastPing = lastInput;
    let timer;
    let closed = false;

    function check() {
      if (closed) return;
      const remaining = durationMs - (Date.now() - lastInput);
      if (remaining <= 0) {
        closed = true;
        idleRef.current?.();
      } else {
        clearTimeout(timer);
        timer = setTimeout(check, remaining);
      }
    }

    function activity() {
      if (closed || document.visibilityState === 'hidden') return;
      const now = Date.now();
      lastInput = now;
      clearTimeout(timer);
      timer = setTimeout(check, durationMs);
      if (now - lastPing >= 60000) {
        lastPing = now;
        activeRef.current?.();
      }
    }

    function visibility() {
      if (document.visibilityState === 'visible') check();
    }

    timer = setTimeout(check, durationMs);
    for (const event of ['pointerdown', 'pointermove', 'keydown', 'wheel', 'touchstart']) {
      window.addEventListener(event, activity, { passive: true });
    }
    document.addEventListener('visibilitychange', visibility);
    return () => {
      closed = true;
      clearTimeout(timer);
      for (const event of ['pointerdown', 'pointermove', 'keydown', 'wheel', 'touchstart']) {
        window.removeEventListener(event, activity);
      }
      document.removeEventListener('visibilitychange', visibility);
    };
  }, [durationMs]);
}
