import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { LangSwitch, useT } from '../lib/i18n.jsx';
import { ProfileLink } from './Bits.jsx';
import { ProfilesSection } from './Profiles.jsx';
import { AccountDetailsSection, AppearanceSection, DeveloperSection, DevicesSection, VerificationSection } from './SettingsMore.jsx';


export default function Settings() {
  const { me, refreshMe, refreshRel, version, profiles } = useApp();
  const t = useT();
  const CHOICES = [
    { value: 'auto', label: t('mode_auto'), hint: t('mode_auto_hint') },
    { value: 'dnd', label: t('st_dnd'), hint: t('mode_dnd_hint') },
    { value: 'playing', label: t('st_playing'), hint: t('mode_playing_hint') },
  ];
  const [status, setStatus] = useState(me.status);
  const [activity, setActivity] = useState(me.activity);
  const [saved, setSaved] = useState(false);
  const [blocked, setBlocked] = useState([]);

  useEffect(() => {
    (async () => {
      const { data } = await supabase
        .from('blocks')
        .select('blocked, profile:profiles!blocks_blocked_fkey(id, username, display_name)')
        .eq('blocker', me.id);
      setBlocked((data || []).filter((b) => b.profile));
    })();
  }, [me.id, version]);

  async function saveStatus(e) {
    e.preventDefault();
    const { error } = await supabase
      .from('profiles')
      .update({ status, activity: activity.trim().slice(0, 60) })
      .eq('id', me.id);
    if (error) return window.alert(error.message);
    await refreshMe();
    setSaved(true);
    setTimeout(() => setSaved(false), 2000);
  }

  async function unblock(id) {
    await supabase.from('blocks').delete().match({ blocker: me.id, blocked: id });
    setBlocked(blocked.filter((b) => b.blocked !== id));
    refreshRel();
  }

  async function deleteAccount() {
    const typed = window.prompt(
      t('deletePrompt'),
    );
    if (typed !== 'DELETE') return;
    // Remove your photo files first, then the account itself.
    for (const p of profiles) {
      const { data: files } = await supabase.storage.from('photos').list(p.id, { limit: 1000 });
      if (files?.length) await supabase.storage.from('photos').remove(files.map((f) => `${p.id}/${f.name}`));
    }
    const { error } = await supabase.rpc('delete_my_account');
    if (error) return window.alert(error.message);
    await supabase.auth.signOut();
  }

  return (
    <>
      <ProfilesSection />

      <form className="card form" onSubmit={saveStatus}>
        <h3>{t('yourStatus')}</h3>
        {CHOICES.map((c) => (
          <label key={c.value} className="radio">
            <input type="radio" name="status" checked={status === c.value} onChange={() => setStatus(c.value)} />
            <span>
              <strong>{c.label}</strong>
              <span className="muted small"> · {c.hint}</span>
            </span>
          </label>
        ))}
        <label>
          {t('activityLabel')} <span className="muted small">{t('activityHint')}</span>
          <input value={activity} onChange={(e) => setActivity(e.target.value)} maxLength={60} />
        </label>
        <div className="row">
          <button className="btn primary">{t('saveStatus')}</button>
          {saved && <span className="notice small">{t('saved')}</span>}
        </div>
      </form>

      <Privacy />
      <VerificationSection />
      <AppearanceSection />
      <DevicesSection />
      <AccountDetailsSection />

      <section className="card">
        <h3>{t('blockedPeople')}</h3>
        {blocked.length === 0 && <p className="muted small">{t('noBlocked')}</p>}
        {blocked.map((b) => (
          <div key={b.blocked} className="row between person">
            <ProfileLink profile={b.profile}>{b.profile.display_name} (@{b.profile.username})</ProfileLink>
            <button className="btn small" onClick={() => unblock(b.blocked)}>{t('unblock')}</button>
          </div>
        ))}
      </section>

      <section className="card">
        <h3>{t('language')}</h3>
        <div className="row">
          <span>{t.lang === 'bn' ? 'বাংলা' : 'English'}</span>
          <LangSwitch className="btn small" />
        </div>
      </section>

      <DeveloperSection />

      <section className="card">
        <h3>{t('account')}</h3>
        <div className="row wrap">
          <button className="btn" onClick={() => supabase.auth.signOut()}>{t('signOut')}</button>
          <button className="btn danger" onClick={deleteAccount}>{t('deleteAccount')}</button>
        </div>
      </section>
    </>
  );
}

// Who sees your status, and what Porch may share automatically.
function Privacy() {
  const { me, refreshMe } = useApp();
  const t = useT();
  const [busy, setBusy] = useState(false);

  async function change(fields) {
    setBusy(true);
    const { error } = await supabase.from('profiles').update(fields).eq('id', me.id);
    setBusy(false);
    if (error) return window.alert(error.message);
    refreshMe();
  }

  const options = [
    { value: 'everyone', label: t('vis_everyone') },
    { value: 'friends', label: t('vis_friends') },
    { value: 'nobody', label: t('vis_nobody') },
  ];

  return (
    <section className="card form">
      <h3>{t('privacy')}</h3>
      <p className="small muted">{t('whoSeesStatus')}</p>
      {options.map((o) => (
        <label key={o.value} className="radio">
          <input
            type="radio"
            name="visibility"
            disabled={busy}
            checked={me.status_visibility === o.value}
            onChange={() => change({ status_visibility: o.value })}
          />
          <span>{o.label}</span>
        </label>
      ))}

      <p className="small muted">{t('whoCanFollow')}</p>
      {['everyone', 'friends'].map((v) => (
        <label key={v} className="radio">
          <input
            type="radio"
            name="follow_privacy"
            disabled={busy}
            checked={me.follow_privacy === v}
            onChange={() => change({ follow_privacy: v })}
          />
          <span>{t(v === 'everyone' ? 'msg_everyone' : 'msg_friends')}</span>
        </label>
      ))}

      <p className="small muted">{t('whoCanMessage')}</p>
      {['everyone', 'friends'].map((v) => (
        <label key={v} className="radio">
          <input
            type="radio"
            name="message_privacy"
            disabled={busy}
            checked={me.message_privacy === v}
            onChange={() => change({ message_privacy: v })}
          />
          <span>{t(v === 'everyone' ? 'msg_everyone' : 'msg_friends')}</span>
        </label>
      ))}

      <label className="toggle">
        <input
          type="checkbox"
          disabled={busy}
          checked={me.share_app_activity}
          onChange={(e) => change({ share_app_activity: e.target.checked })}
        />
        <span>
          <strong>{t('shareApp')}</strong>
          <span className="muted small"> · {t('shareAppHint')}</span>
        </span>
      </label>
      <label className="toggle">
        <input
          type="checkbox"
          disabled={busy}
          checked={me.share_web_activity}
          onChange={(e) => change({ share_web_activity: e.target.checked })}
        />
        <span>
          <strong>{t('shareWeb')}</strong>
          <span className="muted small"> · {t('shareWebHint')}</span>
        </span>
      </label>
    </section>
  );
}
