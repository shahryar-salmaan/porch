import { useSyncExternalStore } from 'react';
import { money } from './wallet.js';

// Amounts in the Wallet can be hidden, for when someone sits beside you. Kept in this browser only.
const KEY = 'porch_wallet_hidden', heard = new Set();
let hidden = false;
try { hidden = localStorage.getItem(KEY) === '1'; } catch { /* no storage: shown */ }
export function hideAmounts(v) {
  hidden = v;
  try { localStorage.setItem(KEY, v ? '1' : '0'); } catch { /* until this page closes */ }
  heard.forEach((f) => f());
}
export const useHidden = () => useSyncExternalStore((f) => { heard.add(f); return () => heard.delete(f); }, () => hidden);
/** An amount to read, or dots while amounts are hidden. */
export const seen = (v) => (hidden ? '•••' : money(v));
