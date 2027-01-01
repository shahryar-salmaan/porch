import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { useApp } from '../lib/live.js';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { friendlyError } from '../lib/util.js';
import { Avatar, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import ListLoading from './ListLoading.jsx';
import { Sheet } from './apps/Shared.jsx';
import { Answer } from './Requests.jsx';

// Invitations to groups (database update 193; the Android app: GroupInvites.kt). Somebody who isn't a friend of who adds them is
// asked first, among their message requests. Until they say yes they can't read anything and aren't counted. The group sees
// "Invited", the same whether they said no or haven't looked.

/** In a group's info: who was invited, and who waits for an admin's yes. */
export function GroupInvited({ people, admin, onAnswer }) {
  const t = useT();
  if (!people.length) return null;
  return [[true, admin ? 'inv_waitingYou' : 'inv_waitingAdmin'], [false, 'inv_invited']].map(([asked, title]) => {
    const list = people.filter((p) => p.asked === asked);
    if (!list.length) return null;
    return (
      <div key={title}>
        <p className="small muted">{t(title)}</p>
        {list.map((p) => (
          <div key={p.id} className="person member-row">
            <Avatar profile={p} size={40} />
            <span className="grow"><strong>{p.display_name} <NameBadges profile={p} /></strong><span className="muted small">{p.by_name === '' ? t('inv_withLink') : t(asked ? 'inv_askedBy' : 'inv_by', { name: p.by_name || t('adm_someone') })}</span></span>
            {admin && asked && <button type="button" className="btn small primary" onClick={() => onAnswer(p, true)}>{t('inv_approve')}</button>}
            {admin && <button type="button" className="icon-btn" aria-label={t(asked ? 'inv_refuse' : 'inv_takeBack', { name: p.display_name })} onClick={() => onAnswer(p, false)}><Icon name="close" size={18} /></button>}
          </div>
        ))}
      </div>
    );
  });
}

/** An invitation, opened: who asks and who is in the group, before you answer. */
export function InvitationSheet({ chat, onClose, onAnswer, onBlocked }) {
  const t = useT();
  const { me } = useApp();
  const [invite, setInvite] = useState(null);
  const [failed, setFailed] = useState(null);
  useEffect(() => {
    let here = true;
    supabase.rpc('group_invite', { p_chat: chat }).then(({ data, error }) => { if (here) { if (data) setInvite(data); else setFailed(error ? friendlyError(error) : t('err_invite_gone')); } });
    return () => { here = false; };
  }, [chat, t]);
  async function block() {
    if (!(await ask(t('inv_blockAsk', { name: invite.by.display_name }), { confirm: t('block') }))) return;
    const { error } = await supabase.from('blocks').insert({ blocker: me.id, blocked: invite.by.id });
    if (error) return showError(error);
    toast(t('done'));
    onClose(); onBlocked();
  }
  const friends = invite?.members.filter((m) => m.friend).slice(0, 2).map((m) => m.display_name) || [];
  return (
    <Sheet title={t('inv_title')} onClose={onClose} className="invitation">
      {failed && <p className="muted center">{failed}</p>}
      {!invite && !failed && <ListLoading />}
      {invite && (
        <>
          <Avatar profile={{ display_name: invite.name, avatar_url: invite.avatar_url }} size={76} />
          <h3>{invite.name}</h3>
          <p className="muted">{invite.by ? `${t('inv_from', { name: invite.by.display_name })} · ` : ''}{t('membersCount', { n: invite.count })}</p>
          <div className="invitation-faces">{invite.members.slice(0, 6).map((m) => <Avatar key={m.id} profile={m} size={40} />)}</div>
          {friends.length > 0 && <p className="small muted">{t('inv_youKnow', { names: friends.join(` ${t('inv_and')} `) })}</p>}
          <p className="small muted">{t('inv_quiet')}</p>
          <Answer onAnswer={async (yes) => { onClose(); await onAnswer(yes); }} />
          {invite.by && <button type="button" className="link-btn danger" onClick={block}>{t('blockName', { name: invite.by.display_name })}</button>}
        </>
      )}
    </Sheet>
  );
}
