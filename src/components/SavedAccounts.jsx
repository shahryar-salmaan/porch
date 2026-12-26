// The accounts kept in this browser (lib/accounts.js): switching needs no password.
import { useState } from 'react';
import { accounts } from '../supabase.js';
import { callFirst } from '../lib/callFirst.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError } from '../lib/feedback.jsx';
import { friendlyError } from '../lib/util.js';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';

const face = (a) => ({ display_name: a.name, username: a.username, avatar_url: a.avatar });

/** The other accounts, and what to do with them. [me]: your profile, kept with your sign-in when you switch. */
export function useSavedAccounts(accountId, me) {
  const t = useT();
  const [list, setList] = useState(() => accounts?.others(accountId) || []);
  const [busy, setBusy] = useState(null); // which one is being opened
  const look = () => setList(accounts.others(accountId));
  async function open(a) {
    if (busy || !(await callFirst())) return;
    setBusy(a.id);
    // when it works the whole page starts again as that account (App.jsx)
    try { await accounts.use(a.id, me); if (!accountId) window.location.hash = '#/'; } catch (e) { showError(e, friendlyError(e)); look(); setBusy(null); }
  }
  async function remove(a) {
    if (!(await ask(t('acc_removeAsk', { username: a.username })))) return;
    await accounts.forget(a.id);
    look();
  }
  return { list, busy, open, remove };
}

/** Signing out asks this: with other accounts kept here, it says that those stay. */
export const signOutText = (accountId) => (accounts?.others(accountId).length ? 'acc_signOutKeeps' : 'signOutConfirm');

/** In a menu: your other profiles, the accounts kept here, and adding one. */
export function SwitchTo({ onDone }) {
  const { me, accountId, profiles, switchProfile } = useApp();
  const t = useT();
  const { list, busy, open } = useSavedAccounts(accountId, me);
  return (
    <>
      {profiles.filter((p) => p.id !== me.id).map((p) => (
        <button key={p.id} type="button" className="menu-account" onClick={() => switchProfile(p.id)}>
          <Avatar profile={p} size={28} />
          <span className="saved-name"><span>{p.display_name}</span><span className="muted small">{p.is_page ? t('pageWord') : `@${p.username}`}</span></span>
        </button>
      ))}
      {list.map((a) => (
        <button key={a.id} type="button" className="menu-account" disabled={!!busy} onClick={() => open(a)}>
          <Avatar profile={face(a)} size={28} />
          <span className="saved-name"><span>{a.name}</span><span className="muted small">{busy === a.id ? t('pleaseWait') : `@${a.username}`}</span></span>
        </button>
      ))}
      {accounts && <a href="#/add-account" onClick={onDone} className="menu-icon-row"><Icon name="plus" size={18} /> {t('acc_add')}</a>}
    </>
  );
}

/** The page people sign in on: "Continue as". */
export function SavedAccounts() {
  const t = useT();
  const { list, busy, open, remove } = useSavedAccounts(null, null);
  if (!list.length) return null;
  return (
    <div className="saved-accounts">
      <h2>{t('acc_continue')}</h2>
      {list.map((a) => (
        <div key={a.id} className="saved-account">
          <button type="button" className="saved-open" disabled={!!busy} onClick={() => open(a)}>
            <Avatar profile={face(a)} size={40} />
            <span className="saved-name"><strong>{a.name}</strong><span className="muted small">{busy === a.id ? t('pleaseWait') : `@${a.username}`}</span></span>
          </button>
          <button type="button" className="icon-btn" aria-label={t('acc_remove', { username: a.username })} onClick={() => remove(a)}><Icon name="close" size={18} /></button>
        </div>
      ))}
      <p className="small muted">{t('acc_other')}</p>
    </div>
  );
}

/** In Settings, under your profiles. */
export function AccountsSection({ accountId, me }) {
  const t = useT();
  const { list, busy, open, remove } = useSavedAccounts(accountId, me);
  if (!accounts) return null; // the owner's read-only view
  return (
    <section className="card">
      <h3>{t('acc_title')}</h3>
      <p className="small muted">{t('acc_hint')}</p>
      {list.map((a) => (
        <div key={a.id} className="person">
          <Avatar profile={face(a)} />
          <div className="grow"><strong>{a.name}</strong> <span className="muted small">@{a.username}</span></div>
          <div className="row">
            <button className="btn small primary" disabled={!!busy} onClick={() => open(a)}>{busy === a.id ? t('pleaseWait') : t('acc_switch')}</button>
            <button className="icon-btn" aria-label={t('acc_remove', { username: a.username })} onClick={() => remove(a)}><Icon name="close" size={18} /></button>
          </div>
        </div>
      ))}
      <a className="btn" href="#/add-account"><Icon name="plus" size={16} /> {t('acc_add')}</a>
    </section>
  );
}
