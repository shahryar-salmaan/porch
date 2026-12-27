import { useCallback, useEffect, useMemo, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { REACTIONS } from '../lib/posts.js';
import { useAttachment } from '../lib/attachment.js';
import { PhotoViewer } from './PhotoViewer.jsx';
import { ChatVideo } from './Video.jsx';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { spent } from '../lib/spent.js';

// The owner's own tools. Every power is checked by the database; hiding a button here protects nothing.

const REASONS = ['invWhyScam', 'invWhyThreat', 'invWhyChild', 'invWhyHacked', 'invWhySpam', 'invWhyPolice'];
const reactionEmoji = (kind) => REACTIONS.find(([k]) => k === kind)?.[1] || kind;
const MESSAGES = 100, MEDIA = 60;
const call = async (fn, args) => {
  const { data, error } = await supabase.rpc(fn, args);
  if (error) { showError(error); return null; }
  return data ?? [];
};

/** A fresh code from the owner's authenticator app. The database asks for one too, before every look. */
export function OwnerCheck({ onVerified, help = 'ownerAuthHelp' }) {
  const t = useT();
  const [factor, setFactor] = useState(null);
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  async function check(setup = false) {
    setBusy(true);
    try {
      const { data, error } = await supabase.auth.mfa.listFactors();
      if (error) throw error;
      if (data.totp.length) return setFactor(data.totp[0]);
      if (!setup) return setFactor({ needsSetup: true });
      const enrolled = await supabase.auth.mfa.enroll({ factorType: 'totp' });
      if (enrolled.error) throw enrolled.error;
      setFactor({ id: enrolled.data.id, qr: enrolled.data.totp.qr_code });
    } catch (error) { showError(error); }
    finally { setBusy(false); }
  }
  async function verify(event) {
    event.preventDefault();
    setBusy(true);
    try {
      const { error } = await supabase.auth.mfa.challengeAndVerify({ factorId: factor.id, code });
      if (error) throw error;
      onVerified();
    } catch { toast(t('ownerBadCode'), 'error'); }
    finally { setCode(''); setBusy(false); }
  }
  return <div className="staff-block">
    <p>{t(help)}</p>
    {(factor?.needsSetup || factor?.qr) && <p>{t('ownerSetupInfo')}</p>}
    {!factor?.id ? <button className="btn small" disabled={busy} onClick={() => check(!!factor?.needsSetup)}>
      {t(factor?.needsSetup ? 'ownerSetup' : 'ownerCheck')}
    </button> : <form onSubmit={verify}>
      {factor.qr && <img src={factor.qr} width="192" alt={t('ownerSetup')} />}
      <label>{t('ownerCode')}<input inputMode="numeric" autoComplete="one-time-code" value={code}
        maxLength={6} onChange={e => setCode(e.target.value.replace(/[^0-9]/g, ''))} /></label>
      <button className="btn small" disabled={busy || code.length !== 6}>{t('ownerConfirm')}</button>
    </form>}
  </div>;
}

/**
 * The owner's investigation, the same as in the Android app (migrations 013, 067, 096): a code, a written
 * reason, then activity, chats, photos and voice messages. Every look is written to the audit log.
 */
export function Investigate({ profile }) {
  const t = useT();
  const [verified, setVerified] = useState(false);
  const [reason, setReason] = useState(null);
  useEffect(() => {
    if (!verified) return undefined;
    const timer = setTimeout(() => { setVerified(false); setReason(null); toast(t('invLocked')); }, 570000);
    return () => clearTimeout(timer);
  }, [verified, t]);
  if (!verified) return <OwnerCheck onVerified={() => setVerified(true)} />;
  return (
    <div className="staff-block investigate">
      <h4><Icon name="eye" size={16} /> {t('adm_invTitle')}</h4>
      {reason === null ? <ReasonStep onReason={setReason} /> : <Findings profile={profile} reason={reason} />}
    </div>
  );
}

function ReasonStep({ onReason }) {
  const t = useT();
  const [own, setOwn] = useState('');
  return (
    <>
      <p className="muted small">{t('adm_invHelp')}</p>
      <div className="chip-row">{REASONS.map((k) => <button key={k} className="btn small" onClick={() => onReason(t(k))}>{t(k)}</button>)}</div>
      <form className="row gap" onSubmit={(e) => { e.preventDefault(); if (own.trim().length >= 10) onReason(own.trim()); }}>
        <input className="input grow" maxLength={500} placeholder={t('invWhyOther')} value={own} onChange={(e) => setOwn(e.target.value)} />
        <button className="btn small primary" disabled={own.trim().length < 10}>{t('adm_invStart')}</button>
      </form>
    </>
  );
}

function Findings({ profile, reason }) {
  const t = useT();
  const [activity, setActivity] = useState(null);
  const [chats, setChats] = useState(null);
  const [removed, setRemoved] = useState([]);
  const [open, setOpen] = useState(null);
  const loadRemoved = useCallback(() => call('owner_removed_messages', { p_profile: profile.id, p_reason: reason }).then((d) => d && setRemoved(d)), [profile.id, reason]);
  useEffect(() => {
    call('owner_account_activity', { p_profile: profile.id, p_reason: reason }).then((d) => d && setActivity(d));
    call('owner_investigate_chats', { p_profile: profile.id, p_reason: reason }).then((d) => setChats(d || []));
    loadRemoved();
  }, [profile.id, reason, loadRemoved]);
  if (open) return <ChatReader chat={open} reason={reason} onBack={() => { setOpen(null); loadRemoved(); }} />;
  return (
    <>
      {activity && <Activity a={activity} />}
      <h5>{t('invChats')}</h5>
      {chats === null && <p className="muted small">{t('loading')}</p>}
      {chats?.length === 0 && <p className="muted small">{t('adm_invNone')}</p>}
      {chats?.map((c) => (
        <button key={c.chat_id} className="admin-post inv-chat" onClick={() => setOpen(c)}>
          <span className="grow">
            <span className="clamp2">{c.kind === 'group' ? `${c.name || t('group')} · ${c.members}` : c.members}</span>
            <span className="muted small">{t('adm_invCount', { n: c.message_count })} · {t.ago(c.last_message_at)}</span>
          </span>
        </button>
      ))}
      {removed.length > 0 && <h5>{t('invRemoved')}</h5>}
      {removed.map((m) => (
        <div key={m.message_id} className="inv-msg">
          <p>{m.body || t(m.had_media ? 'invPhotoOrVoice' : 'invEmpty')}</p>
          <span className="muted small">{t.ago(m.removed_at)} · {m.reason}</span>
        </div>
      ))}
    </>
  );
}

function Activity({ a }) {
  const t = useT();
  const days = a.messages_by_day || [];
  const most = Math.max(1, ...days.map((d) => d.n));
  const numbers = ['messages_1d', 'messages_7d', 'messages_30d', 'posts_30d', 'comments_30d', 'friend_requests_7d', 'friends', 'chats', 'reports_about', 'reports_made'];
  return (
    <>
      <p className="muted small">{[a.email, t('invMade', { when: t.ago(a.account_created_at) }), a.last_sign_in_at && t('invSignIn', { when: t.ago(a.last_sign_in_at) })].filter(Boolean).join(' · ')}</p>
      {a.profiles?.length > 1 && <p className="small">{t('invProfiles')} {a.profiles.map((p) => `@${p.username}`).join(', ')}</p>}
      <div className="inv-numbers">
        {numbers.map((k) => <div key={k} className={k === 'reports_about' && a[k] > 0 ? 'hot' : ''}><strong>{Number(a[k] || 0).toLocaleString()}</strong><span className="muted small">{t(`inv_${k}`)}</span></div>)}
      </div>
      {days.length > 0 && (
        <>
          <p className="muted small">{t('invPerDay')}</p>
          <div className="inv-days" role="img" aria-label={days.map((d) => `${d.day}: ${d.n}`).join(', ')}>
            {days.map((d) => <span key={d.day} title={`${d.day}: ${d.n}`} style={{ height: d.n ? `${Math.max(6, (d.n / most) * 100)}%` : 0 }} />)}
          </div>
        </>
      )}
      {a.top_contacts?.length > 0 && <TopChats title={t('invMost')} rows={a.top_contacts} />}
      {a.top_calls?.length > 0 && <TopChats title={t('invMostCalls')} rows={a.top_calls.map((r) => ({ ...r, sent: Number(r.seconds), said: `${spent(Number(r.seconds))} · ${t('invCallsOf', { n: r.calls, m: r.missed })}` }))} />}
      {a.top_groups?.length > 0 && <TopChats title={t('invMostGroups')} rows={a.top_groups.map((g) => ({ ...g, display_name: g.name, avatar_url: null }))} />}
    </>
  );
}

/** The people or groups of the last 30 days, each with a bar against the first one. */
function TopChats({ title, rows }) {
  const t = useT();
  const most = Math.max(1, ...rows.map((r) => Number(r.sent)));
  return (
    <>
      <p className="muted small">{title}</p>
      {rows.map((r) => (
        <div key={r.id || r.username} className="rank-row static">
          <Avatar profile={{ ...r, id: null }} size={34} />
          <span className="grow">
            <span className="rank-line"><strong className="ellipsis">{r.display_name}</strong>
              <span className="small nowrap">{r.said || t('invSent', { n: r.sent })}{r.got != null && <span className="muted"> · {t('invGot', { n: r.got })}</span>}</span></span>
            <span className="most-active-bar" style={{ width: `${Math.max(2, (r.sent / most) * 100)}%` }} />
          </span>
        </div>
      ))}
    </>
  );
}

function ChatReader({ chat, reason, onBack }) {
  const t = useT();
  const [tab, setTab] = useState('messages');
  const [messages, setMessages] = useState(null);
  const [done, setDone] = useState(true);
  const [reactions, setReactions] = useState([]);
  const [media, setMedia] = useState(null);
  const [mediaDone, setMediaDone] = useState(true);
  const [photo, setPhoto] = useState(null);
  const read = useCallback(async (before = null) => {
    const rows = await call('owner_investigate_messages', { p_chat: chat.chat_id, p_reason: reason, p_before: before, p_limit: MESSAGES });
    setMessages((m) => (before ? [...(m || []), ...(rows || [])] : rows || []));
    if (rows) setDone(rows.length < MESSAGES);
  }, [chat.chat_id, reason]);
  const look = useCallback(async (before = null) => {
    const rows = await call('owner_investigate_files', { p_chat: chat.chat_id, p_reason: reason, ...(before ? { p_before: before } : {}) });
    setMedia((m) => (before ? [...(m || []), ...(rows || [])] : rows || []));
    if (rows) setMediaDone(rows.length < MEDIA);
  }, [chat.chat_id, reason]);
  useEffect(() => {
    read();
    call('owner_investigate_reactions', { p_chat: chat.chat_id, p_reason: reason }).then((d) => d && setReactions(d));
  }, [read, chat.chat_id, reason]);
  useEffect(() => { if (tab === 'media' && media === null) look(); }, [tab, media, look]);

  async function remove(m) {
    if (!(await ask(t('invRemoveAsk', { name: m.sender_username || '' }), { confirm: t('remove') }))) return;
    if ((await call('owner_remove_message', { p_message: m.id, p_reason: reason })) === null) return;
    setMessages((l) => l.map((x) => (x.id === m.id ? { ...x, body: '', image_url: null, audio_url: null, deleted_at: 'now' } : x)));
    setMedia((l) => l && l.filter((x) => x.id !== m.id));
    setReactions((l) => l.filter((x) => x.message_id !== m.id));
    toast(t('invRemovedToast'));
  }
  async function unreact(x) {
    if (!(await ask(t('invUnreactAsk', { emoji: reactionEmoji(x.emoji), name: x.username || '' }), { confirm: t('remove') }))) return;
    if ((await call('owner_remove_reaction', { p_message: x.message_id, p_profile: x.profile_id, p_reason: reason })) !== null) setReactions((l) => l.filter((y) => y !== x));
  }

  return (
    <>
      <div className="row gap">
        <button className="btn small" onClick={onBack}><Icon name="back" size={16} /> {t('adm_invBack')}</button>
        <button className={`btn small ${tab === 'messages' ? 'primary' : ''}`} onClick={() => setTab('messages')}>{t('invMessages')}</button>
        <button className={`btn small ${tab === 'media' ? 'primary' : ''}`} onClick={() => setTab('media')}>{t('invMedia')}</button>
      </div>
      <p className="small muted">{chat.members}</p>
      {tab === 'messages' ? (
        <>
          <div className="inv-messages">
            {messages === null && <p className="muted small">{t('loading')}</p>}
            {messages && [...messages].reverse().map((m) => (
              <div key={m.id} className="inv-msg">
                <span className="small inv-top">
                  <span className="grow"><strong>{m.sender_name || t('deletedUser')}</strong> <span className="muted">@{m.sender_username} · {new Date(m.created_at).toLocaleString()}</span></span>
                  {!m.deleted_at && <button className="icon-btn" onClick={() => remove(m)} aria-label={t('remove')} title={t('remove')}><Icon name="trash" size={15} /></button>}
                </span>
                {m.deleted_at && <em className="muted small"> {t('adm_invDeleted')}</em>}
                {m.body && <p>{m.body}</p>}
                {m.image_url && <Photo at={m.image_url} onOpen={setPhoto} />}
                {m.audio_url && <Voice at={m.audio_url} />}
                <span className="chip-row">
                  {reactions.filter((x) => x.message_id === m.id).map((x) => (
                    <button key={x.profile_id} className="btn small" title={t('remove')} onClick={() => unreact(x)}>{reactionEmoji(x.emoji)} @{x.username} <Icon name="close" size={12} /></button>
                  ))}
                </span>
              </div>
            ))}
          </div>
          {!done && <button className="btn small" onClick={() => read(messages[messages.length - 1].id)}>{t('adm_invOlder')}</button>}
        </>
      ) : (
        <>
          {media === null && <p className="muted small">{t('loading')}</p>}
          {media?.length === 0 && <p className="muted small">{t('invNoMedia')}</p>}
          <div className="inv-photos">{media?.flatMap((m) => m.video ? [<ChatVideo key={m.id} video={m.video} cover={m.photos?.[0]} />] : (m.photos || []).map((p) => <Photo key={p} at={p} name={m.sender_name} onOpen={setPhoto} />))}</div>
          {media?.filter((m) => m.audio_url).map((m) => (
            <div key={m.id} className="inv-msg"><span className="muted small">{m.sender_name || t('deletedUser')} · {t.ago(m.created_at)}</span><Voice at={m.audio_url} /></div>
          ))}
          {!mediaDone && <button className="btn small" onClick={() => look(media[media.length - 1].id)}>{t('adm_invOlder')}</button>}
        </>
      )}
      {photo && <PhotoViewer src={photo} onClose={() => setPhoto(null)} />}
    </>
  );
}

function Photo({ at, name = '', onOpen }) {
  const t = useT();
  const url = useAttachment(at);
  return <button className="inv-photo" disabled={!url} onClick={() => onOpen(url)}>{url && <img src={url} alt={`${t('photo')} ${name || ''}`} loading="lazy" />}</button>;
}
function Voice({ at }) {
  const url = useAttachment(at);
  return url ? <audio controls preload="none" src={url} /> : null;
}

/**
 * The people who use Porch the most: by time, messages, calls (143) or posts (131). Only numbers; who someone writes to is in an
 * investigation, with a reason. `chart` draws everyone's time together.
 */
export function TopPeople({ onOpen, chart }) {
  const t = useT();
  const [by, setBy] = useState('time');
  const [span, setSpan] = useState(7);
  const [got, setGot] = useState(null); // { key, rows, days }
  const key = `${by}/${span}`;
  useEffect(() => {
    let alive = true;
    const fn = { time: 'owner_most_active', messages: 'owner_top_chatters', calls: 'owner_top_callers', posts: 'owner_top_posters' }[by];
    supabase.rpc(fn, { p_days: span }).then(({ data, error }) => {
      if (!alive || error) return;
      const n = (x) => Number(x).toLocaleString();
      const rows = by === 'time' ? data.people.map((p) => ({ ...p, amount: p.seconds, shown: spent(p.seconds) }))
        : by === 'messages' ? (data || []).map((p) => ({ ...p, amount: Number(p.sent), shown: `${n(p.sent)} · ${t('adm_inChats', { n: p.chats })}` }))
          : by === 'calls' ? (data || []).map((p) => ({ ...p, amount: Number(p.seconds), shown: `${spent(Number(p.seconds))} · ${t('adm_callsOf', { n: p.calls, m: p.started })}` }))
          : (data || []).map((p) => ({ ...p, amount: Number(p.posts) + Number(p.comments), shown: t('adm_postsAnd', { p: n(p.posts), c: n(p.comments) }) }));
      setGot((old) => ({ key: `${by}/${span}`, rows, days: by === 'time' ? data.days : old?.days }));
    }, () => {});
    return () => { alive = false; };
  }, [by, span, t]);
  const rows = got?.key === key ? got.rows : null;
  const most = Math.max(1, rows?.[0]?.amount || 0);
  const choices = (list, value, set) => (
    <div className="segmented" role="group">
      {list.map(([k, label]) => <button key={k} type="button" className={k === value ? 'on' : ''} aria-pressed={k === value} onClick={() => set(k)}>{t(label)}</button>)}
    </div>
  );
  return (
    <>
      <section className="card">
        <div className="top-people-head">
          <h3>{t('adm_topPeople')}</h3>
          {choices([['time', 'adm_byTime'], ['messages', 'invMessages'], ['calls', 'calls'], ['posts', 'adm_stat_posts']], by, setBy)}
          {choices([[1, 'adm_spanDay'], [7, 'adm_spanWeek'], [30, 'adm_spanMonth'], [36500, 'adm_spanAll']], span, setSpan)}
        </div>
        {!rows && <p className="muted small">{t('loading')}</p>}
        {rows?.length === 0 && <p className="muted small">{t('adm_nothingYet')}</p>}
        {rows?.slice(0, 10).map((p, i) => (
          <button key={p.id} className="rank-row" onClick={() => onOpen(p.id)}>
            <span className="muted rank-n">{i + 1}</span>
            <Avatar profile={p} size={38} />
            <span className="grow">
              <span className="rank-line"><strong className="ellipsis">{p.display_name}</strong><span className="small nowrap">{p.shown}</span></span>
              <span className="most-active-bar" style={{ width: `${Math.max(2, (p.amount / most) * 100)}%` }} />
            </span>
          </button>
        ))}
      </section>
      {by === 'calls' && rows?.length > 0 && <p className="muted small">{t('adm_callsNote')}</p>}
      {by === 'time' && got?.days?.length > 0 && chart(got.days)}
    </>
  );
}

/** The owner corrects a group's name, description or rules (095). Its admins are told why. */
export function OwnerEditGroup({ group, onDone }) {
  const t = useT();
  const [f, setF] = useState(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    supabase.from('communities').select('name, description, rules, cover_url').eq('id', group.id).single()
      .then(({ data, error }) => { if (error) { showError(error); onDone(false); } else setF({ was: data, name: data.name, description: data.description || '', rules: data.rules || '', cover: false, reason: '' }); });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [group.id]);
  if (!f) return <p className="muted small">{t('loading')}</p>;
  const changed = (k) => (f[k].trim() === (f.was[k] || '').trim() ? null : f[k].trim());
  const args = { p_name: changed('name'), p_description: changed('description'), p_rules: changed('rules'), p_remove_cover: f.cover };
  const any = f.name.trim() && (args.p_name !== null || args.p_description !== null || args.p_rules !== null || f.cover);
  async function save(e) {
    e.preventDefault();
    setBusy(true);
    const { error } = await supabase.rpc('owner_edit_group', { p_group: group.id, p_reason: f.reason.trim().length >= 3 ? f.reason.trim() : 'No reason given', ...args });
    setBusy(false);
    if (error) return showError(error);
    toast(t('saved'));
    onDone(true);
  }
  const field = (k) => ({ value: f[k], onChange: (e) => setF({ ...f, [k]: e.target.value }), className: 'input' });
  return (
    <form className="staff-block" onSubmit={save}>
      <label className="small">{t('name')}<input maxLength={60} {...field('name')} /></label>
      <label className="small">{t('adm_groupAbout')}<textarea rows={3} maxLength={1000} {...field('description')} /></label>
      <label className="small">{t('adm_groupRules')}<textarea rows={4} maxLength={4000} {...field('rules')} /></label>
      {f.was.cover_url && <label className="radio"><input type="checkbox" checked={f.cover} onChange={(e) => setF({ ...f, cover: e.target.checked })} /> {t('ownerRemoveCover')}</label>}
      <input maxLength={300} placeholder={t('ownerEditReason')} {...field('reason')} />
      <div className="row gap">
        <button className="btn small primary" disabled={busy || !any}>{t('save')}</button>
        <button type="button" className="btn small ghost" onClick={() => onDone(false)}>{t('cancel')}</button>
      </div>
    </form>
  );
}

// ------------------------------------------------------------------ audit log
const AUDIT_GROUPS = ['all', 'look', 'people', 'content', 'badges', 'app'];
export function auditGroup(action) {
  if (/^(chat\.investigate|account\.(investigate|view_as))/.test(action)) return 'look';
  if (/^(content|group|post|report)\.|^chat\.|^user\.content_removed/.test(action)) return 'content';
  if (/^(user|profile|staff|account|notice|bot|problem)\./.test(action)) return 'people';
  if (/^(verification|badge)\./.test(action)) return 'badges';
  return 'app';
}
/** The same thing done again and again (reading page after page) is one line with a count. */
export function auditFold(rows) {
  const out = [];
  for (const r of rows) {
    const last = out[out.length - 1];
    const same = last && ['action', 'actor_profile', 'target_profile', 'result'].every((k) => last[k] === r[k])
      && last.details?.reason === r.details?.reason && /investigate|view_as/.test(r.action) && last.created_at.slice(0, 10) === r.created_at.slice(0, 10);
    if (same) last.times += 1; else out.push({ ...r, times: 1 });
  }
  return out;
}
export function AuditFilter({ value, onChange, rows }) {
  const t = useT();
  const has = useMemo(() => new Set((rows || []).map((r) => auditGroup(r.action))), [rows]);
  return <div className="chip-row">{AUDIT_GROUPS.filter((g) => g === 'all' || has.has(g)).map((g) => (
    <button key={g} className={`btn small ${g === value ? 'primary' : ''}`} aria-pressed={g === value} onClick={() => onChange(g)}>{t(`auditGroup_${g}`)}</button>
  ))}</div>;
}
