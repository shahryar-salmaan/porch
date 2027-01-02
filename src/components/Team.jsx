import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { lookAgain } from '../lib/looks.js';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { Avatar, CompanyLogo, LoadFailed, NameBadges } from './Bits.jsx';

// A company's page has a team (update 211): it invites people, and when they say yes its logo stands beside
// their name. The Android app has the same (Team.kt).

/** On a page's own profile, while using it: the team, and inviting people. */
export function PageTeam({ page }) {
  const t = useT();
  const [team, setTeam] = useState(null);
  const [failed, setFailed] = useState(null);
  const [q, setQ] = useState('');
  const [found, setFound] = useState([]);
  const load = useCallback(() => supabase.rpc('page_team').then(({ data, error }) => { setFailed(error || null); if (!error) setTeam(data || []); }), []);
  useEffect(() => { load(); }, [load, page.id]);

  useEffect(() => {
    const text = q.trim().replace(/^@/, '').replace(/[%_,()."\\]/g, '');
    let on = true;
    const timer = setTimeout(async () => {
      if (!text) return setFound([]);
      const { data } = await supabase.from('profiles').select('id, username, display_name, avatar_url, verified')
        .eq('is_page', false).eq('is_bot', false).or(`username.ilike.${text}%,display_name.ilike.%${text}%`).limit(8);
      if (on) setFound(data || []);
    }, 250);
    return () => { on = false; clearTimeout(timer); };
  }, [q]);

  async function invite(p) {
    const { data, error } = await supabase.rpc('team_invite', { p_people: [p.id] });
    if (error) return showError(error);
    toast(t(data ? 'team_invited' : 'team_nobodyNew', { name: p.display_name }));
    setQ('');
    load();
  }
  async function remove(m) {
    if (!(await ask(t(m.joined ? 'team_removeAsk' : 'team_takeBackAsk', { name: m.display_name }), { danger: true, confirm: t(m.joined ? 'remove' : 'team_takeBack') }))) return;
    const { error } = await supabase.rpc('team_remove', { p_person: m.id });
    if (error) showError(error); else lookAgain(m.id);
    load();
  }

  const have = new Set((team || []).map((m) => m.id));
  const row = (p, end) => (
    <div key={p.id} className="person">
      <Avatar profile={{ ...p, id: null }} size={40} />
      <span className="grow"><a href={`#/u/${encodeURIComponent(p.username)}`}><strong>{p.display_name}</strong></a> <NameBadges profile={p.joined === false ? { ...p, id: null } : p} /><span className="muted small block">@{p.username}</span></span>
      {end}
    </div>
  );
  return (
    <section className="card">
      <h3>{t('team_title')}</h3>
      <p className="small muted">{t('team_hint')}</p>
      <input placeholder={t('team_search')} aria-label={t('team_search')} value={q} maxLength={40} onChange={(e) => setQ(e.target.value)} />
      {found.filter((p) => !have.has(p.id)).map((p) => row(p, <button className="btn small primary" onClick={() => invite(p)}>{t('team_invite')}</button>))}
      {!team && failed && <LoadFailed error={failed} onRetry={load} />}
      {team?.length === 0 && !q && <p className="small muted">{t('team_empty')}</p>}
      {(team || []).map((m) => row(m, <>
        {!m.joined && <span className="muted small">{t('team_waiting')}</span>}
        <button className="btn small ghost danger-text" onClick={() => remove(m)}>{t('remove')}</button>
      </>))}
    </section>
  );
}

/** On a company's page, for somebody it asked or who is on its team; nothing for everyone else. */
export function TeamAsk({ page }) {
  const { me } = useApp();
  const t = useT();
  const [state, setState] = useState(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    let on = true;
    setState(null);
    supabase.rpc('team_with', { p_page: page.id }).then(({ data }) => { if (on) setState(data || null); });
    return () => { on = false; };
  }, [page.id, me.id]);

  async function answer(yes) {
    if (state === 'member' && !(await ask(t('team_leaveAsk', { name: page.display_name }), { danger: true, confirm: t('team_leave') }))) return;
    setBusy(true);
    const { error } = await supabase.rpc('team_answer', { p_page: page.id, p_yes: yes });
    setBusy(false);
    if (error) return showError(error);
    lookAgain(me.id);
    setState(yes ? 'member' : null);
    if (yes) toast(t('team_shows', { name: page.display_name }));
  }
  if (state === 'member') return <button className="btn small team-member" disabled={busy} onClick={() => answer(false)}>{t('team_member')}</button>;
  if (state !== 'invited') return null;
  return (
    <section className="card team-ask">
      <h3>{t('team_says', { name: page.display_name })}</h3>
      <p className="small muted">{t('team_saysHint')}</p>
      <p className="team-look"><strong>{me.display_name}</strong><NameBadges profile={{ ...me, id: null }} /><CompanyLogo company={{ name: page.display_name, logo: page.avatar_url }} /></p>
      <div className="row gap">
        <button className="btn primary" disabled={busy} onClick={() => answer(true)}>{t('team_yes')}</button>
        <button className="btn" disabled={busy} onClick={() => answer(false)}>{t('team_no')}</button>
      </div>
    </section>
  );
}
