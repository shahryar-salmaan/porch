// Data saver: on mobile data, feed photos wait for a tap (kept on this device only).
// Browsers that can't tell mobile data from Wi-Fi only hold photos when the phone's own
// data saver is on.
const KEY = 'porch_data_saver';

export const dataSaverOn = () => { try { return localStorage.getItem(KEY) === 'on'; } catch { return false; } };
export const setDataSaver = (on) => { try { localStorage.setItem(KEY, on ? 'on' : 'off'); } catch { /* private mode */ } };

export function holdPhotos() {
  if (!dataSaverOn()) return false;
  const c = typeof navigator !== 'undefined' ? navigator.connection : null;
  return !!c && (c.saveData === true || c.type === 'cellular');
}
