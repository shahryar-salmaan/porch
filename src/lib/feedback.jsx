import { useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { friendlyError } from './util.js';
import { useT } from './i18n.jsx';
import { signOf, staysFor } from './shortSign.js';
import { Icon } from '../components/Icons.jsx';

// Small messages ("toasts") and yes/no questions shown inside the app,
// instead of the browser's alert() and confirm() boxes.

let toasts = [];
let question = null;
const listeners = new Set();
const emit = () => listeners.forEach((l) => l());
const subscribe = (l) => { listeners.add(l); return () => listeners.delete(l); };

/** Shows a short message for a few seconds. */
export function toast(text, kind = 'info', action = null) {
  if (!text) return;
  const id = Math.random().toString(36).slice(2);
  toasts = [{ id, text: String(text), kind, action }];   // the newest takes the place of the one before
  emit();
  setTimeout(() => { toasts = toasts.filter((x) => x.id !== id); emit(); }, staysFor(String(text), Boolean(action)));
}

/** A message with a button, e.g. toastAction('Post hidden', 'Undo', undo). */
export function toastAction(text, label, onAction) { toast(text, 'info', { label, onAction }); }

/**
 * Shows an error in plain words. The technical details go to the browser's
 * developer console only (never to the person).
 * `override` is used instead when given (for a specific known case).
 */
export function showError(err, override) {
  if (!err) return;
  console.error('[Porch]', err);
  toast(override || friendlyError(err), 'error');
}

/** Asks a yes/no question. Use: if (!(await ask(t('confirmX')))) return; */
export function ask(text, { confirm, danger = true } = {}) {
  return new Promise((resolve) => {
    question = { text: String(text), confirm, danger, resolve };
    emit();
  });
}

/** Asks for a short text (e.g. a reason). Resolves to the text, or null if cancelled. */
export function askText(text, { confirm, value = '', placeholder = '', danger = false, required = false } = {}) {
  return new Promise((resolve) => {
    question = { text: String(text), confirm, danger, placeholder, required, value, input: true, resolve };
    emit();
  });
}

function answer(value) {
  const q = question;
  question = null;
  emit();
  q?.resolve(q.input ? (value === false ? null : value) : value);
}

const snapshot = () => ({ toasts, question });
let last = snapshot();
const getSnapshot = () => {
  if (last.toasts !== toasts || last.question !== question) last = snapshot();
  return last;
};

/** Put once near the top of the app. */
export function FeedbackHost() {
  const t = useT();
  const { toasts: list, question: q } = useSyncExternalStore(subscribe, getSnapshot, getSnapshot);
  const yes = useRef(null);
  const field = useRef(null);
  const [value, setValue] = useState('');
  const [, force] = useState(0);
  useEffect(() => {
    if (!q) return;
    setValue(q?.value || '');
    (q.input ? field.current : yes.current)?.focus();
    const onKey = (e) => { if (e.key === 'Escape') answer(false); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [q]);
  useEffect(() => force((n) => n + 1), [t.lang]);
  return (
    <>
      <div className="toasts" role="status" aria-live="polite">
        {list.map((x) => { const sign = x.kind === 'error' ? 'trouble' : signOf(x.text); return (
          <div key={x.id} className={`toast ${sign || ''}`} onClick={() => { toasts = toasts.filter((y) => y.id !== x.id); emit(); }}>
            {sign && <i className="toast-sign" aria-hidden="true"><Icon name={sign === 'done' ? 'check' : 'alert'} size={sign === 'done' ? 14 : 24} /></i>}
            <span>{x.text}</span>
            {x.action && (
              <button type="button" className="toast-action" onClick={() => {
                toasts = toasts.filter((y) => y.id !== x.id); emit(); x.action.onAction();
              }}>{x.action.label}</button>
            )}
          </div>
        ); })}
      </div>
      {q && (
        <div className="modal-backdrop" onClick={() => answer(false)}>
          <div className="modal card" role="alertdialog" aria-modal="true" onClick={(e) => e.stopPropagation()}>
            <p style={{ whiteSpace: 'pre-line' }}>{q.text}</p>
            {q.input && (
              <textarea ref={field} rows={3} maxLength={500} value={value} placeholder={q.placeholder}
                onChange={(e) => setValue(e.target.value)} style={{ width: '100%', marginBottom: 12 }} />
            )}
            <div className="row end gap">
              <button className="btn" onClick={() => answer(false)}>{t('cancel')}</button>
              <button ref={yes} className={`btn ${q.danger ? 'danger' : 'primary'}`}
                disabled={q.input && q.required && !value.trim()}
                onClick={() => answer(q.input ? value.trim() : true)}>
                {q.confirm || t('ok')}
              </button>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
