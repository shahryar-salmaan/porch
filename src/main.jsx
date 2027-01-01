import { createRoot } from 'react-dom/client';
import App from './App.jsx';
import { applyTheme } from './lib/theme.js';
import { watchPhotos } from './lib/photoHost.js';
import { readShared } from './lib/shared.js';
import { watchLeaving } from './lib/leaving.js';
import './styles.css';
import './motion.css';

// StrictMode is left off on purpose: in development it starts every effect
// twice, which makes the live-status channel join twice and fail.
applyTheme();
watchPhotos();
readShared();
watchLeaving();

// Coming back to the tab, phone browsers put focus back on the last link or
// button tapped and draw a focus box around it (e.g. the profile tab). Drop
// that focus; typing boxes keep theirs.
function dropStaleFocus() {
  // a moment later: the browser restores focus just after telling us we're back
  setTimeout(() => {
    const el = document.activeElement;
    if (el && el !== document.body && el.matches('a, button, [role="button"]')) el.blur();
  }, 50);
}
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') dropStaleFocus(); });
window.addEventListener('pageshow', dropStaleFocus);
window.addEventListener('focus', dropStaleFocus);
createRoot(document.getElementById('root')).render(<App />);
