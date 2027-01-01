import { useEffect, useRef } from 'react';
import { createPortal } from 'react-dom';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { viewAs } from '../lib/viewAs.js';
import { groupPowers } from '../lib/groupPowers.js';
import { callsWork, startCall } from '../lib/calls.js';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';

// each power: its sign, its words, what is asked first, and the change itself
const POWERS = {
  makeAdmin: ['shield', 'makeAdmin', null, 'set_group_admin', { p_admin: true }],
  takeAdmin: ['shield', 'removeAdmin', 'removeAdminAsk', 'set_group_admin', { p_admin: false }],
  stepDown: ['shield', 'stepDown', 'stepDownAsk', 'set_group_admin', { p_admin: false }],
  makeCreator: ['star', 'makeCreator', 'makeCreatorAsk', 'make_group_creator', {}],
  remove: ['leave', 'removeFromGroup', 'confirmRemoveMember', 'remove_group_member', {}],
};
const sure = async (t, power, name) => {
  const [, label, words] = POWERS[power];
  return !words || ask(t(words, { name }), { danger: power === 'remove', confirm: t(power === 'remove' ? 'remove' : label) });
};

/**
 * What clicking someone's picture in a group opens: who they are, and what you can do (Android: PersonCard.kt).
 * The group's admins make them an admin or take them out from here; the database checks it again.
 */
export function PersonCard({ chat, member, members, onChanged, onEvent, onClose }) {
  const { me } = useApp();
  const t = useT();
  const box = useRef(null);
  useEffect(() => {
    const before = document.activeElement;
    box.current?.focus({ preventScroll: true });
    const key = (e) => { if (e.key === 'Escape') onClose(); };
    window.addEventListener('keydown', key);
    return () => { window.removeEventListener('keydown', key); before?.focus?.({ preventScroll: true }); };
  }, [onClose]);
  const p = member.profile;
  const name = p.display_name;
  const other = p.id !== me.id && !viewAs;
  const go = (hash) => { onClose(); window.location.hash = hash; };
  async function chatWith() {
    const { data, error } = await supabase.rpc('start_direct_chat', { p_other: p.id });
    if (error) showError(error, /not_allowed/.test(error.message) ? t('cantMessage') : null);
    return data;
  }
  async function change(fn, args, line = null) {
    onClose();
    const done = onEvent(line);
    const { error } = await supabase.rpc(fn, { p_chat: chat.id, p_profile: p.id, ...args });
    if (error) showError(error);
    done(!error);
    onChanged();
    return !error;
  }
  const quick = [
    other && ['chat', t('message'), async () => { const id = await chatWith(); if (id) go(`#/c/${id}`); }],
    other && callsWork() && !p.is_bot && ['call', t('callShort'), async () => { const id = await chatWith(); if (id) { onClose(); startCall(id, p); } }],
    ['person', t('viewProfile'), () => go(`#/u/${encodeURIComponent(p.username)}`)],
  ].filter(Boolean);
  const more = [
    ...(viewAs ? [] : groupPowers(me.id, member, members)).map((power) => [POWERS[power][0], t(POWERS[power][1]), async () => {
      if (!(await sure(t, power, name))) return;
      const ok = await change(POWERS[power][3], POWERS[power][4], power === 'remove' ? t('evRemoved', { a: me.display_name, b: p.real_name || name }) : null);
      if (ok && power === 'makeAdmin') toast(t('adminNow', { name }));
    }, power === 'remove']),
    other && ['ban', t('block'), async () => {
      if (!(await ask(t('confirmBlockProfile', { name }), { danger: true, confirm: t('block') }))) return;
      const { error } = await supabase.from('blocks').insert({ blocker: me.id, blocked: p.id });
      if (error && error.code !== '23505') return showError(error);
      toast(t('blockedDone')); onClose();
    }, true],
  ].filter(Boolean);
  return createPortal(
    <div className="sheet-backdrop person-card-back" onClick={onClose}>
      <div ref={box} tabIndex={-1} className="sheet card person-card" role="dialog" aria-label={name} onClick={(e) => e.stopPropagation()}>
        <div className="person-card-top">
          <Avatar profile={p} size={64} />
          <div className="grow"><strong>{name} <NameBadges profile={p} /></strong><span className="muted">@{p.username}</span></div>
          {member.role === 'admin' && <span className={`pill${member.creator ? ' creator-pill' : ''}`}>{member.creator && <Icon name="star" size={12} />}{t(member.creator ? 'groupCreator' : 'groupAdmin')}</span>}
        </div>
        <div className="person-card-quick">{quick.map(([icon, label, run]) => <button key={icon} type="button" onClick={run}><Icon name={icon} size={22} />{label}</button>)}</div>
        {more.length > 0 && <div className="person-card-more">{more.map(([icon, label, run, danger]) => <button key={label} type="button" className={danger ? 'danger' : ''} onClick={run}><Icon name={icon} size={20} />{label}</button>)}</div>}
      </div>
    </div>, document.body);
}
