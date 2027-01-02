import { useCallback, useEffect, useRef, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { files, publicUrl } from '../lib/files.js';
import { shrinkImage } from '../lib/util.js';
import { goodBotName, isPaused } from '../lib/botNumbers.js';
import { ask, askText, showError, toast } from '../lib/feedback.jsx';
import { Avatar, LoadFailed, NameBadges } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import { PhotoCrop } from './PhotoCrop.jsx';

const GUIDES = [['/bots/index.html', 'note', 'bg_guide', 'bg_guideHint'], ['/bots/api.html', 'code', 'bg_api', 'bg_apiHint'], ['/bots/porch-bot.zip', 'download', 'bg_kit', 'bg_kitHint']];
const ACCESS = { no: 'accessNo', requested: 'accessRequested', yes: 'accessYes', declined: 'accessDeclined' };

/** Settings, Developer: the guides, your bots, and making a new one. The same as MyBots.kt in the Android app. */
export function MyBots() {
  const t = useT();
  const { accountId } = useApp();
  const [bots, setBots] = useState(null);
  const [making, setMaking] = useState(false);
  const [key, setKey] = useState(null);
  const [editing, setEditing] = useState(null);

  const [room, setRoom] = useState(null);     // how many more they may make; null: not known, the server decides
  const [failed, setFailed] = useState(false);
  const turn = useRef(0);

  const load = useCallback(async () => {
    const mine = ++turn.current;   // an older answer that comes late never undoes a newer one
    const [{ data, error }, left] = await Promise.all([supabase
      .from('bots')
      .select('profile_id, can_post, can_read, created_at, paused_at, paused_until, pause_reason, profile:profiles(id, username, display_name, avatar_url, bio, is_bot)')
      .eq('owner_id', accountId)
      .order('created_at'), supabase.rpc('my_bot_room')]);
    if (mine !== turn.current) return;
    setFailed(Boolean(error));
    if (error) return;   // what was there stays: a failed look is not an empty list
    setBots(data.filter((b) => b.profile));
    setRoom(left.error ? null : left.data);
  }, [accountId]);
  useEffect(() => { setBots(null); load(); return () => { turn.current += 1; }; }, [load]);

  async function rotate(b) {
    if (!(await ask(t('confirmNewKey'), { danger: false, confirm: t('newKey') }))) return;
    const { data, error } = await supabase.rpc('new_bot_secret', { p_bot: b.profile_id });
    if (error) return showError(error);
    setKey({ username: b.profile.username, key: data });
  }
  async function askAccess(b, what) {
    const note = await askText(t('accessWhy'), { confirm: t(what === 'post' ? 'askPost' : 'askRead') });
    if (note === null) return;
    const { error } = await supabase.rpc('request_bot_access', { p_bot: b.profile_id, p_what: what, p_note: note });
    if (error) return showError(error);
    load();
  }
  async function remove(b) {
    const typed = await askText(t('confirmDeleteBot', { username: b.profile.username }), { danger: true, confirm: t('delete'), required: true });
    if (typed === null) return;
    if (typed.trim().replace(/^@/, '').toLowerCase() !== b.profile.username) return toast(t('bg_wrongName'), 'error');
    const { error } = await supabase.rpc('delete_bot', { p_bot: b.profile_id });
    if (error) return showError(error);
    load();
  }

  return (
    <>
      <h3 className="set-label">{t('bg_make')}</h3>
      <div className="set-list">
        {GUIDES.map(([href, icon, title, hint]) => (
          <a key={href} className="set-row" href={href} {...(href.endsWith('.zip') ? { download: true } : { target: '_blank', rel: 'noopener' })}>
            <span className="set-icon plain"><Icon name={icon} size={20} /></span>
            <span className="grow"><strong>{t(title)}</strong><small>{t(hint)}</small></span>
            <Icon name="chevron" size={18} />
          </a>
        ))}
      </div>

      <h3 className="set-label">{t('bg_yours')}</h3>
      {failed && <LoadFailed onRetry={load} />}
      {bots === null && !failed && <ListLoading />}
      {bots?.map((b) => {
        const access = (what, asked, label, askLabel) => ['no', 'declined'].includes(asked)
          ? <button type="button" className="bot-can ask" onClick={() => askAccess(b, what)}><Icon name="plus" size={14} /> {t(askLabel)}</button>
          : <span className={`bot-can ${asked === 'yes' ? 'yes' : ''}`}><Icon name={asked === 'yes' ? 'check' : 'clock'} size={14} /> {t(label)}{asked !== 'yes' && `: ${t(ACCESS[asked])}`}</span>;
        return (
          <section key={b.profile_id} className="bot-card">
            <a className="bot-head" href={`#/u/${b.profile.username}`}>
              <Avatar profile={{ ...b.profile, id: null }} size={52} />
              <span className="grow"><strong>{b.profile.display_name} <NameBadges profile={b.profile} /></strong><small>@{b.profile.username}</small></span>
              <Icon name="chevron" size={18} />
            </a>
            {isPaused(b) && <p className="small error">{t('bots_byPorch')} {b.pause_reason}</p>}
            <div className="bot-cans">
              <span className="bot-can yes"><Icon name="check" size={14} /> {t('chatAccess')}</span>
              {access('post', b.can_post, 'postAccess', 'askPost')}
              {access('read', b.can_read, 'readAccess', 'askRead')}
            </div>
            <BotApps b={b} />
            <div className="bot-acts">
              <button type="button" onClick={() => setEditing(b)}><Icon name="edit" size={18} /> {t('edit')}</button>
              <button type="button" onClick={() => rotate(b)}><Icon name="lock" size={18} /> {t('newKey')}</button>
              <button type="button" className="danger" onClick={() => remove(b)}><Icon name="trash" size={18} /> {t('delete')}</button>
            </div>
          </section>
        );
      })}
      {bots && (making || room !== 0) && (making
        ? <NewBot onCancel={() => setMaking(false)} onMade={(k) => { setMaking(false); setKey(k); load(); }} />
        : <button type="button" className="btn wide bot-new" onClick={() => setMaking(true)}><Icon name="plus" size={18} /> {t('newBot')}</button>)}

      {key && <KeyBox k={key} onClose={() => setKey(null)} />}
      {editing && <EditBot b={editing} onClose={() => setEditing(null)} onSaved={() => { setEditing(null); load(); }} />}
    </>
  );
}

const APPS = [['notes', 'note'], ['tasks', 'checklist'], ['calendar', 'calendar'], ['wallet', 'wallet'], ['voice', 'mic']];
/** Your own apps a bot can use (update 206), each only when you say so. */
function BotApps({ b }) {
  const t = useT();
  const [on, setOn] = useState(null);
  useEffect(() => {
    let here = true;
    supabase.rpc('my_bot_apps', { p_bot: b.profile_id }).then(({ data, error }) => { if (here && !error) setOn(data); });
    return () => { here = false; };
  }, [b.profile_id]);
  if (!on) return null;
  async function turn(app) {
    const yes = !on.includes(app);
    if (yes && !(await ask(t(app === 'voice' ? 'bg_voiceAsk' : 'bg_appAsk', { name: b.profile.display_name, app: t(`bg_app_${app}`) }), { danger: false, confirm: t('bg_allow') }))) return;
    const put = (is) => setOn((now) => (is ? [...now.filter((a) => a !== app), app] : now.filter((a) => a !== app)));
    put(yes);
    const { error } = await supabase.rpc('set_bot_app', { p_bot: b.profile_id, p_app: app, p_on: yes });
    if (error) { put(!yes); showError(error); }
  }
  return (
    <>
      <p className="bot-own">{t('bg_apps')}</p>
      <div className="bot-cans">
        {APPS.map(([app, icon]) => (
          <button key={app} type="button" role="switch" aria-checked={on.includes(app)} className={`bot-can ask ${on.includes(app) ? 'yes' : ''}`} onClick={() => turn(app)}>
            <Icon name={on.includes(app) ? 'check' : icon} size={14} /> {t(`bg_app_${app}`)}
          </button>
        ))}
      </div>
    </>
  );
}

function NewBot({ onCancel, onMade }) {
  const t = useT();
  const [name, setName] = useState('');
  const [username, setUsername] = useState('');
  const [busy, setBusy] = useState(false);
  async function create(e) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    const u = username.trim();
    if (!goodBotName(u)) { setBusy(false); return toast(t('bot_err_bad_username'), 'error'); }
    const { data, error } = await supabase.rpc('create_bot', { p_username: u, p_display_name: name });
    setBusy(false);
    if (!error) return onMade({ username: u, key: data.key });
    const code = ['bad_username', 'length', 'reserved', 'taken', 'limit'].find((c) => error.message.includes(c));
    showError(error, code ? t(`bot_err_${code}`) : null);
  }
  return (
    <form className="card form" onSubmit={create}>
      <h3>{t('newBot')}</h3>
      <label>{t('name')}<input autoFocus value={name} onChange={(e) => setName(e.target.value)} required maxLength={40} /></label>
      <label>{t('username')}
        <input value={username} placeholder="something_bot" onChange={(e) => setUsername(e.target.value.toLowerCase().replace(/\s+/g, ''))}
          required maxLength={20} pattern="([a-z0-9][a-z0-9._\-]{0,16})?bot" title={t('botUsernameRule')} autoCapitalize="none" />
        <span className="small muted">{t('botUsernameRule')}</span>
      </label>
      <div className="row"><button className="btn primary" disabled={busy}>{t('create')}</button><button type="button" className="btn" onClick={onCancel}>{t('cancel')}</button></div>
    </form>
  );
}

function KeyBox({ k, onClose }) {
  const t = useT();
  const [copied, setCopied] = useState(false);
  const words = useRef(null);
  async function copy() {
    try { await navigator.clipboard.writeText(k.key); setCopied(true); } catch {
      // the browser doesn't let us: mark the key, so that one press copies it
      const all = document.createRange(); all.selectNodeContents(words.current);
      const now = window.getSelection(); now.removeAllRanges(); now.addRange(all);
      toast(t('bg_copyYourself'), 'error');
    }
  }
  return (
    <div className="modal-back">
      <div className="card modal form" role="dialog" aria-modal="true" aria-label={t('botKeyFor', { username: k.username })}>
        <h3>{t('botKeyFor', { username: k.username })}</h3>
        <code className="key" ref={words}>{k.key}</code>
        <p className="small muted">{t('botKeyOnce')}</p>
        <div className="row">
          <button type="button" className="btn primary" onClick={copy}>{t(copied ? 'bg_copied' : 'copy')}</button>
          <button type="button" className="btn" onClick={onClose}>{t('done')}</button>
        </div>
      </div>
    </div>
  );
}

function EditBot({ b, onClose, onSaved }) {
  const t = useT();
  const [name, setName] = useState(b.profile.display_name);
  const [bio, setBio] = useState(b.profile.bio || '');
  const [photo, setPhoto] = useState(null);
  const [cover, setCover] = useState(null);
  const [crop, setCrop] = useState(null); // { file, cover }
  const [busy, setBusy] = useState(false);
  const sent = useRef(new Map());   // pictures already uploaded: saving again doesn't send them a second time
  async function save(e) {
    e.preventDefault();
    if (!name.trim() || busy) return;
    setBusy(true);
    try {
      const upload = async (file, square) => {
        if (!file) return null;
        if (sent.current.has(file)) return sent.current.get(file);
        const path = `${b.profile_id}/${crypto.randomUUID()}.jpg`;
        await files.upload('bot-avatars', path, await shrinkImage(file, square ? 512 : 1200, 0.8, square), 'image/jpeg');
        sent.current.set(file, publicUrl('bot-avatars', path));
        return sent.current.get(file);
      };
      const { error } = await supabase.rpc('save_bot_profile_media', {
        p_bot: b.profile_id, p_display_name: name.trim(), p_bio: bio, p_avatar_url: await upload(photo, true), p_cover_url: await upload(cover, false),
      });
      if (error) throw error;
      toast(t('saved'));
      onSaved();
    } catch (error) { showError(error); setBusy(false); }
  }
  const pick = (isCover) => (e) => { const file = e.target.files?.[0]; e.target.value = ''; if (file) setCrop({ file, cover: isCover }); };
  const file = (label, chosen, isCover) => (
    <label className="btn">{chosen && <Icon name="check" size={16} />} {t(label)}<input type="file" accept="image/jpeg,image/png,image/webp" hidden disabled={busy} onChange={pick(isCover)} /></label>
  );
  return (
    <div className="modal-back">
      <form className="card modal form" role="dialog" aria-modal="true" aria-label={t('editProfile')} onSubmit={save}>
        <h3>{t('editProfile')}</h3>
        <label>{t('name')}<input value={name} maxLength={40} required disabled={busy} onChange={(e) => setName(e.target.value)} /></label>
        <label>{t('bio')}<textarea value={bio} maxLength={160} rows={3} disabled={busy} onChange={(e) => setBio(e.target.value)} /></label>
        <div className="row wrap">{file('profilePhoto', photo, false)}{file('coverPhoto', cover, true)}</div>
        <div className="row"><button className="btn primary" disabled={busy || !name.trim()}>{t('save')}</button><button type="button" className="btn" disabled={busy} onClick={onClose}>{t('cancel')}</button></div>
      </form>
      {crop && <PhotoCrop cover={crop.cover} file={crop.file} onCancel={() => setCrop(null)} onDone={(f) => { (crop.cover ? setCover : setPhoto)(f); setCrop(null); }} />}
    </div>
  );
}
