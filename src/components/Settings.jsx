import { forgetPhotos } from '../lib/photoHost.js';
import { deleteMyIds } from '../lib/verification.js';
import CloseFriendsEditor from './CloseFriends.jsx';
import { addMutedWord, cleanMutedWord, removeMutedWord, useMutedWords } from '../lib/mutedWords.js';
import { Icon } from './Icons.jsx';
import { useEffect, useState } from 'react';
import { browserNotifyOn, browserNotifySupported, setBrowserNotify } from '../lib/browserNotify.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { LangSwitch, useT } from '../lib/i18n.jsx';
import { LoadFailed, ProfileLink } from './Bits.jsx';
import { ProfilesSection } from './Profiles.jsx';
import { AccountDetailsSection, AppearanceSection, DeveloperSection, DevicesSection, VerificationSection } from './SettingsMore.jsx';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { APP } from '../config.js';
import { DEFAULT_SET, EMOJI_CHOICES, MAX_SET, firstEmoji, saveReactionSet, useReactionSet } from '../lib/reactions.js';
import { Emoji } from '../lib/emoji.jsx';


const SECTIONS = ['account', 'profile', 'privacy', 'notifications', 'appearance', 'security', 'verification', 'activity', 'developer'];

// Settings, split into categories: #/settings/<category>
export default function Settings({ section }) {
  const t = useT();
  const current = SECTIONS.includes(section) ? section : 'account';
  return (
    <>
      <nav className="card settings-nav" aria-label={t('settings')}>
        {SECTIONS.map((key) => (
          <a key={key} href={`#/settings/${key}`} className={`btn small ${current === key ? 'primary' : ''}`}
             aria-current={current === key ? 'page' : undefined}>
            {t(`set_${key}`)}
          </a>
        ))}
      </nav>
      {current === 'account' && <AccountCategory />}
      {current === 'profile' && <ProfileCategory />}
      {current === 'privacy' && <><Privacy /><MutedWordsSection /><BlockedSection /></>}
      {current === 'notifications' && <NotificationPrefsSection />}
      {current === 'appearance' && <><AppearanceSection /><ReactionsSection /><LanguageSection /></>}
      {current === 'security' && <DevicesSection />}
      {current === 'verification' && <VerificationSection />}
      {current === 'activity' && <ActivitySection />}
      {current === 'developer' && <><DeveloperSection /><AndroidAppSection /></>}
    </>
  );
}

function AccountCategory() {
  const { profiles } = useApp();
  const t = useT();
  async function deleteAccount() {
    const typed = await askText(t('deletePrompt'), { danger: true, confirm: t('deleteAccount'), required: true });
    if (typed !== 'DELETE') return;
    // Remove your photo files first, then the account itself.
    for (const p of profiles) {
      const { data: files } = await supabase.storage.from('photos').list(p.id, { limit: 1000 });
      if (files?.length) {
        const paths = files.map((f) => `${p.id}/${f.name}`);
        await supabase.storage.from('photos').remove(paths);
        forgetPhotos(paths.map((x) => `photos/${x}`));
      }
      await deleteMyIds(p.id);
    }
    const { error } = await supabase.rpc('delete_my_account');
    if (error) return showError(error);
    await supabase.auth.signOut({ scope: 'global' }).catch(() => {});
  }
  return (
    <>
      <AccountDetailsSection />
      <section className="card">
        <h3>{t('account')}</h3>
        <div className="row wrap">
          <button className="btn" onClick={() => supabase.auth.signOut({ scope: 'local' })}>{t('signOut')}</button>
          <button className="btn danger" onClick={deleteAccount}>{t('deleteAccount')}</button>
        </div>
        <p className="small muted"><a href="#/terms">{t('termsTitle')}</a> · <a href="#/privacy">{t('privacyTitle')}</a></p>
      </section>
    </>
  );
}

function ProfileCategory() {
  const { me, refreshMe } = useApp();
  const t = useT();
  const CHOICES = [
    { value: 'auto', label: t('mode_auto'), hint: t('mode_auto_hint') },
    { value: 'away', label: t('st_away'), hint: t('mode_idle_hint') },
    { value: 'dnd', label: t('st_dnd'), hint: t('mode_dnd_hint') },
    { value: 'playing', label: t('st_playing'), hint: t('mode_playing_hint') },
    { value: 'invisible', label: t('st_invisible'), hint: t('mode_invisible_hint') },
  ];
  const [status, setStatus] = useState(me.status);
  const [activity, setActivity] = useState(me.activity);

  async function saveStatus(e) {
    e.preventDefault();
    const { error } = await supabase
      .from('profiles')
      .update({ status, activity: activity.trim().slice(0, 60) })
      .eq('id', me.id);
    if (error) return showError(error);
    await refreshMe();
    toast(t('saved'));
  }

  return (
    <>
      <section className="card">
        <h3>{t('yourProfile')}</h3>
        <a className="btn" href={`#/u/${me.username}`}>{t('editProfile')}</a>
      </section>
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
        </div>
      </form>
    </>
  );
}

// Muted words: posts and comments with them are folded away for you (nobody else is affected).
function MutedWordsSection() {
  const { me } = useApp();
  const t = useT();
  const words = useMutedWords(me.id);
  const [word, setWord] = useState('');
  const [busy, setBusy] = useState(false);
  async function add(e) {
    e.preventDefault();
    if (cleanMutedWord(word).length < 2) return;
    setBusy(true);
    const error = await addMutedWord(me.id, word);
    setBusy(false);
    if (error) return showError(error, error.code === '42P01' ? t('needUpdate060') : /row-level/.test(error.message || '') ? t('mutedTooMany') : null);
    setWord('');
  }
  async function remove(w) {
    const error = await removeMutedWord(me.id, w);
    if (error) showError(error);
  }
  return (
    <section className="card">
      <h3>{t('mutedWords')}</h3>
      <p className="muted small">{t('mutedWordsHelp')}</p>
      <form className="row tight" onSubmit={add}>
        <input className="input grow" value={word} maxLength={40} placeholder={t('mutedWordPlaceholder')} onChange={(e) => setWord(e.target.value)} />
        <button className="btn small primary" disabled={busy || cleanMutedWord(word).length < 2}>{t('mute')}</button>
      </form>
      <div className="muted-word-list">
        {words.map((w) => (
          <span key={w} className="muted-word">
            {w} <button type="button" className="icon-btn small" aria-label={t('unmuteWord', { word: w })} onClick={() => remove(w)}><Icon name="close" size={14} /></button>
          </span>
        ))}
      </div>
    </section>
  );
}

function BlockedSection() {
  const { me, refreshRel, version } = useApp();
  const t = useT();
  const [blocked, setBlocked] = useState(null);
  const [failed, setFailed] = useState(null);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    (async () => {
      const { data, error } = await supabase
        .from('blocks')
        .select('blocked, profile:profiles!blocks_blocked_fkey(id, username, display_name)')
        .eq('blocker', me.id);
      setFailed(error || null);
      if (!error) setBlocked((data || []).filter((b) => b.profile));
    })();
  }, [me.id, version, attempt]);
  async function unblock(id) {
    const { error } = await supabase.from('blocks').delete().match({ blocker: me.id, blocked: id });
    if (error) return showError(error);
    setBlocked(blocked.filter((b) => b.blocked !== id));
    refreshRel();
  }
  return (
    <section className="card">
      <h3>{t('blockedPeople')}</h3>
      {!blocked && failed && <LoadFailed error={failed} onRetry={() => setAttempt((n) => n + 1)} />}
      {blocked?.length === 0 && <p className="muted small">{t('noBlocked')}</p>}
      {blocked?.map((b) => (
        <div key={b.blocked} className="row between person">
          <ProfileLink profile={b.profile}>{b.profile.display_name} (@{b.profile.username})</ProfileLink>
          <button className="btn small" onClick={() => unblock(b.blocked)}>{t('unblock')}</button>
        </div>
      ))}
    </section>
  );
}

// Your reactions, like Messenger: the emojis in your picker. The first is your quick one.
function ReactionsSection() {
  const { me } = useApp();
  const t = useT();
  const saved = useReactionSet(me?.id).map((r) => r.emoji);
  const [list, setList] = useState(null);
  const [typed, setTyped] = useState('');
  const [busy, setBusy] = useState(false);
  const shown = list || saved;
  const changed = list && list.join() !== saved.join();

  function toggle(e) {
    if (shown.includes(e)) {
      if (shown.length > 1) setList(shown.filter((x) => x !== e));
    } else if (shown.length >= MAX_SET) toast(t('rx_full', { n: MAX_SET }));
    else setList([...shown, e]);
  }
  function addTyped(ev) {
    ev.preventDefault();
    const e = firstEmoji(typed);
    if (!e) return toast(t('rx_notEmoji'));
    setTyped('');
    if (!shown.includes(e)) toggle(e);
  }
  async function save(next) {
    setBusy(true);
    const error = await saveReactionSet(me.id, next);
    setBusy(false);
    if (error) return showError(error);
    setList(null);
    toast(t('rx_saved'));
  }

  return (
    <section className="card form">
      <h3>{t('rx_title')}</h3>
      <p className="muted small">{t('rx_hint')}</p>
      <div className="rx-set" role="list">
        {shown.map((e, i) => (
          <span key={e} className={`rx-slot ${i === 0 ? 'quick' : ''}`} role="listitem">
            <button type="button" className="rx-emoji" title={i === 0 ? t('rx_quick') : t('rx_makeQuick')}
              onClick={() => i > 0 && setList([e, ...shown.filter((x) => x !== e)])}><Emoji e={e} /></button>
            {i === 0 && <span className="rx-tag">{t('rx_quick')}</span>}
            {shown.length > 1 && (
              <button type="button" className="rx-remove" aria-label={t('remove')} onClick={() => toggle(e)}>×</button>
            )}
          </span>
        ))}
      </div>
      <p className="muted small">{t('rx_pickHint', { n: MAX_SET })}</p>
      <div className="rx-grid">
        {EMOJI_CHOICES.map((e) => (
          <button key={e} type="button" className={shown.includes(e) ? 'on' : ''} aria-pressed={shown.includes(e)} onClick={() => toggle(e)}><Emoji e={e} /></button>
        ))}
      </div>
      <form className="row" onSubmit={addTyped}>
        <input className="grow" value={typed} maxLength={32} placeholder={t('rx_typePlaceholder')} onChange={(e) => setTyped(e.target.value)} />
        <button className="btn small" disabled={!typed.trim()}>{t('rx_add')}</button>
      </form>
      <div className="row">
        <button type="button" className="btn small primary" disabled={!changed || busy} onClick={() => save(list)}>{t('save')}</button>
        <button type="button" className="btn small" disabled={busy || shown.join() === DEFAULT_SET.join()} onClick={() => save(DEFAULT_SET)}>{t('rx_reset')}</button>
      </div>
    </section>
  );
}

function LanguageSection() {
  const t = useT();
  return (
    <section className="card">
      <h3>{t('language')}</h3>
      <div className="row">
        <span>{t.lang === 'bn' ? 'বাংলা' : 'English'}</span>
        <LangSwitch className="btn small" />
      </div>
    </section>
  );
}

const PREFS = [
  ['messages', 'np_messages'], ['group_messages', 'np_group_messages'], ['friend_requests', 'np_friend_requests'],
  ['mentions', 'np_mentions'], ['comments', 'np_comments'], ['reactions', 'np_reactions'], ['follows', 'np_follows'],
  ['account', 'np_account'],
];

// What this profile is told about (in the app and as push on Android).
function BrowserNotifyToggle() {
  const t = useT();
  const [on, setOn] = useState(browserNotifyOn());
  if (!browserNotifySupported()) return null;
  return (
    <label className="toggle">
      <input
        type="checkbox"
        checked={on}
        onChange={async (e) => {
          const ok = await setBrowserNotify(e.target.checked);
          setOn(ok);
          if (e.target.checked && !ok) toast(t('np_browser_blocked'));
        }}
      />
      <span><strong>{t('np_browser')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('np_browser_hint')}</span></span>
    </label>
  );
}

function NotificationPrefsSection() {
  const { me } = useApp();
  const t = useT();
  const [prefs, setPrefs] = useState(null);
  const [failed, setFailed] = useState(false);
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    let active = true;
    setPrefs(null);
    setFailed(false);
    supabase.from('notification_prefs').select('*').eq('profile_id', me.id).maybeSingle().then(({ data, error }) => {
      if (!active) return;
      if (error) { showError(error); setFailed(true); return; }
      setPrefs(data || { profile_id: me.id, push_enabled: true, ...Object.fromEntries(PREFS.map(([k]) => [k, true])) });
    }).catch(error => { if (active) { showError(error); setFailed(true); } });
    return () => { active = false; };
  }, [me.id, attempt]);
  async function change(key, value) {
    const next = { ...prefs, [key]: value };
    setPrefs(next);
    const { error } = await supabase.from('notification_prefs').upsert(next, { onConflict: 'profile_id' });
    if (error) { showError(error); setPrefs(prefs); }
  }
  if (failed) return <section className="card center"><button className="btn" onClick={() => setAttempt(n => n + 1)}>{t('tryAgain')}</button></section>;
  if (!prefs || prefs.profile_id !== me.id) return (
    <section className="card form" role="status" aria-label={t('loading')} aria-busy="true">
      <h3>{t('set_notifications')}</h3>
      <div aria-hidden="true" style={{ display: 'grid', gap: 8 }}>
        <div style={{ height: 12, width: '85%', borderRadius: 6, background: 'currentColor', opacity: 0.09 }} />
        {Array.from({ length: PREFS.length + 2 }, (_, i) => (
          <div key={i} style={{ display: 'flex', alignItems: 'center', gap: 12, minHeight: 44 }}>
            <div style={{ width: 36, height: 20, flexShrink: 0, borderRadius: 12, background: 'currentColor', opacity: 0.09 }} />
            <div style={{ height: 12, width: i % 2 ? '55%' : '72%', borderRadius: 6, background: 'currentColor', opacity: 0.09 }} />
          </div>
        ))}
      </div>
    </section>
  );
  return (
    <section className="card form">
      <h3>{t('set_notifications')}</h3>
      <p className="small muted">{t('np_help', { name: me.display_name })}</p>
      <BrowserNotifyToggle />
      <label className="toggle">
        <input type="checkbox" checked={prefs.push_enabled} onChange={(e) => change('push_enabled', e.target.checked)} />
        <span><strong>{t('np_push')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('np_push_hint')}</span></span>
      </label>
      {PREFS.map(([key, label]) => (
        <label key={key} className="toggle">
          <input type="checkbox" checked={prefs[key]} onChange={(e) => change(key, e.target.checked)} />
          <span>{t(label)}</span>
        </label>
      ))}
    </section>
  );
}

// Experimental: showing what you're listening to or playing. The sharing
// itself happens in the Android app, which is the only place that can see it.
function ActivitySection() {
  const { me, refreshMe } = useApp();
  const t = useT();
  async function change(fields) {
    const { error } = await supabase.from('profiles').update(fields).eq('id', me.id);
    if (error) return showError(error);
    if (fields.share_app_activity === false) await supabase.from('shared_activity').delete().eq('profile_id', me.id);
    refreshMe();
  }
  async function clear() {
    const { error } = await supabase.from('shared_activity').delete().eq('profile_id', me.id);
    if (error) return showError(error);
    toast(t('act_cleared'));
  }
  return (
    <section className="card form">
      <h3>{t('set_activity')}</h3>
      <p className="small muted">{t('act_help')}</p>
      <label className="toggle">
        <input type="checkbox" checked={me.share_app_activity} onChange={(e) => change({ share_app_activity: e.target.checked })} />
        <span><strong>{t('shareApp')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('act_android_hint')}</span></span>
      </label>
      <label className="toggle">
        <input type="checkbox" checked={me.share_web_activity} onChange={(e) => change({ share_web_activity: e.target.checked })} />
        <span><strong>{t('shareWeb')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('shareWebHint')}</span></span>
      </label>
      <div className="row">
        <button type="button" className="btn small" onClick={clear}>{t('act_clear')}</button>
      </div>
    </section>
  );
}

function AndroidAppSection() {
  const t = useT();
  return (
    <section className="card">
      <h3>{t('androidApp')}</h3>
      <p className="small muted">{t('androidAppHelp')}</p>
      <a className="btn primary" href="#/download">{t('androidDownload')}</a>
    </section>
  );
}

// Who sees your status, and what Porch may share automatically.
function Privacy() {
  const [closeFriends, setCloseFriends] = useState(false);
  const { me, refreshMe } = useApp();
  const t = useT();
  const [busy, setBusy] = useState(false);

  async function change(fields) {
    setBusy(true);
    const { error } = await supabase.from('profiles').update(fields).eq('id', me.id);
    setBusy(false);
    if (error) return showError(error, /list_visibility/.test(error.message || '') ? t('needUpdate020') : /default_audience/.test(error.message || '') ? t('needUpdate021') : null);
    refreshMe();
  }

  const options = [
    { value: 'friends', label: t('vis_friends') },
    { value: 'nobody', label: t('vis_nobody') },
  ];

  return (
    <section className="card form">
      <h3>{t('privacy')}</h3>
      {!me.is_page && !me.is_bot && (
        <label className="radio private-toggle">
          <input
            type="checkbox"
            disabled={busy}
            checked={!!me.is_private}
            onChange={async (e) => {
              const on = e.target.checked;
              if (!on && !(await ask(t('privateOffConfirm'), { danger: false }))) return;
              change({ is_private: on });
            }}
          />
          <span>
            <strong>{t('privateProfile')}</strong>
            <span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('privateProfileHint')}</span>
          </span>
        </label>
      )}
      <p className="small muted">{t('whoSeesStatus')}</p>
      {options.map((o) => (
        <label key={o.value} className="radio">
          <input
            type="radio"
            name="visibility"
            disabled={busy}
            checked={(me.status_visibility === 'everyone' ? 'friends' : me.status_visibility) === o.value}
            onChange={() => change({ status_visibility: o.value })}
          />
          <span>{o.label}</span>
        </label>
      ))}

      <p className="small muted">{t('tagsHeading')}</p>
      <label className="radio">
        <input
          type="checkbox"
          disabled={busy}
          checked={!!me.review_tags}
          onChange={(e) => change({ review_tags: e.target.checked })}
        />
        <span>
          <strong>{t('reviewTags')}</strong>
          <span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('reviewTagsHint')}</span>
        </span>
      </label>

      <label className="radio">
        <input
          type="checkbox"
          disabled={busy}
          checked={me.share_tags !== false}
          onChange={(e) => change({ share_tags: e.target.checked })}
        />
        <span>
          <strong>{t('shareTags')}</strong>
          <span className="muted small" style={{ display: 'block', marginTop: 4, lineHeight: 1.4 }}>{t('shareTagsHint')}</span>
        </span>
      </label>

      <p className="small muted">{t('whoCanFollow')}</p>
      {['everyone', 'following', 'friends'].map((v) => (
        <label key={v} className="radio">
          <input
            type="radio"
            name="follow_privacy"
            disabled={busy}
            checked={me.follow_privacy === v}
            onChange={() => change({ follow_privacy: v })}
          />
          <span>{t(v === 'everyone' ? 'vis_everyone' : v === 'following' ? 'followedPeopleOnly' : 'vis_friends')}</span>
        </label>
      ))}

      {!me.is_page && (
        <>
          <p className="small muted">{t('closeFriends')}</p>
          <button type="button" className="btn small" onClick={() => setCloseFriends(true)}><Icon name="star" size={16} /> {t('editCloseFriends')}</button>
          {closeFriends && <CloseFriendsEditor onClose={() => setCloseFriends(false)} />}
        </>
      )}
      {!me.is_page && <p className="small muted">{t('defaultAudience')}</p>}
      {!me.is_page && ['public', 'friends', 'fof', 'only_me'].map((v) => (
        <label key={v} className="radio">
          <input type="radio" name="default_audience" disabled={busy}
            checked={(me.default_audience || 'public') === v}
            onChange={() => change({ default_audience: v })} />
          <span>{t(`aud_${v}`)}</span>
        </label>
      ))}

      {!me.is_page && <p className="small muted">{t('whoSeesFriends')}</p>}
      {!me.is_page && ['everyone', 'friends', 'only_me'].map((v) => (
        <label key={v} className="radio">
          <input type="radio" name="friends_list_visibility" disabled={busy}
            checked={(me.friends_list_visibility || 'everyone') === v}
            onChange={() => change({ friends_list_visibility: v })} />
          <span>{t(v === 'everyone' ? 'vis_everyone' : v === 'friends' ? 'vis_friends' : 'onlyMe')}</span>
        </label>
      ))}

      <p className="small muted">{t('whoSeesFollows')}</p>
      {['everyone', 'friends', 'only_me'].map((v) => (
        <label key={v} className="radio">
          <input type="radio" name="follows_list_visibility" disabled={busy}
            checked={(me.follows_list_visibility || 'everyone') === v}
            onChange={() => change({ follows_list_visibility: v })} />
          <span>{t(v === 'everyone' ? 'vis_everyone' : v === 'friends' ? 'vis_friends' : 'onlyMe')}</span>
        </label>
      ))}

      <p className="small muted">{t('whoCanMessage')}</p>
      {['everyone', 'friends', 'nobody'].map((v) => (
        <label key={v} className="radio">
          <input
            type="radio"
            name="message_privacy"
            disabled={busy}
            checked={me.message_privacy === v}
            onChange={() => change({ message_privacy: v })}
          />
          <span>{t(v === 'nobody' ? 'vis_nobody' : v === 'everyone' ? 'msg_everyone' : 'msg_friends')}</span>
        </label>
      ))}

    </section>
  );
}
