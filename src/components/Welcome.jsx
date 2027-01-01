import { useEffect, useRef, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { viewAs } from '../lib/viewAs.js';
import { useT } from '../lib/i18n.jsx';
import { showError, toast } from '../lib/feedback.jsx';
import { uploadPhoto } from '../lib/util.js';
import { suggestionReason } from '../lib/feedExtras.js';
import { followedNow, sendRequest } from '../lib/friends.js';
import { isNewPerson, welcomeSteps } from '../lib/welcome.js';
import { Avatar, NameBadges } from './Bits.jsx';
import { PhotoCrop } from './PhotoCrop.jsx';
import { Icon } from './Icons.jsx';
import { Emoji } from '../lib/emoji.jsx';

// Somebody's first minutes: a picture, then a few people, each can be skipped. The same as Welcome.kt in the Android app.
const stored = (key) => { try { return localStorage.getItem(key) === '1'; } catch { return true; } };
const store = (key) => { try { localStorage.setItem(key, '1'); } catch { /* private window: asked again next time */ } };

export function Welcome() {
  const { me, profiles } = useApp();
  const key = `porch.welcome.${me.id}`;
  const [closed, setClosed] = useState(() => viewAs || !isNewPerson(me, profiles) || stored(key));
  const [steps, setSteps] = useState(null);
  const [at, setAt] = useState(0);
  const picture = useRef(Boolean(me.avatar_url));
  useEffect(() => {
    if (closed) return undefined;
    let active = true;
    supabase.rpc('follow_counts', { p: me.id }).then(({ data }) => {
      if (!active) return;
      const list = welcomeSteps(picture.current, Number(data?.following || 0));
      if (list.length) setSteps(list); else { store(key); setClosed(true); }
    });
    return () => { active = false; };
  }, [closed, me.id, key]);
  if (closed || !steps) return null;
  const next = () => { if (at < steps.length - 1) setAt(at + 1); else { store(key); setClosed(true); } };
  const Step = steps[at] === 'picture' ? PictureStep : PeopleStep;
  return (
    <div className="welcome" role="dialog" aria-modal="true">
      <div className="welcome-in"><Step at={at} of={steps.length} onNext={next} /></div>
    </div>
  );
}

function Top({ at, of, title, text, onSkip }) {
  const t = useT();
  return (
    <>
      <div className="welcome-top">
        <span className="welcome-dots" aria-hidden="true">{of > 1 && Array.from({ length: of }, (_, n) => <i key={n} className={n === at ? 'on' : ''} />)}</span>
        {onSkip && <button type="button" className="link-btn" onClick={onSkip}>{t('wel_skip')}</button>}
      </div>
      <h1>{title}</h1>
      <p className="muted">{text}</p>
    </>
  );
}

function PictureStep({ at, of, onNext }) {
  const { me, refreshMe } = useApp();
  const t = useT();
  const input = useRef(null);
  const [busy, setBusy] = useState(false);
  const [cropping, setCropping] = useState(null);
  const save = async (file) => {
    setBusy(true);
    try {
      const url = await uploadPhoto(me.id, file, 512, { square: true });
      const { error } = await supabase.from('profiles').update({ avatar_url: url }).eq('id', me.id);
      if (error) throw error;
      await refreshMe();
    } catch (err) { showError(err); } finally { setBusy(false); }
  };
  const choose = () => input.current?.click();
  return (
    <>
      {cropping && <PhotoCrop file={cropping} onCancel={() => setCropping(null)} onDone={(f) => { setCropping(null); save(f); }} />}
      <Top at={at} of={of} title={t('wel_hi', { name: me.display_name.trim().split(' ')[0] })} text={t('wel_picture')} onSkip={me.avatar_url ? null : onNext} />
      <div className="welcome-body center">
        <button type="button" className="welcome-face" disabled={busy} onClick={choose} aria-label={t('wel_choose')}><Avatar profile={{ ...me, id: null }} size={148} /></button>
        {me.avatar_url && <button type="button" className="link-btn" disabled={busy} onClick={choose}>{t('wel_another')}</button>}
      </div>
      <button type="button" className="btn primary wide" disabled={busy} onClick={me.avatar_url ? onNext : choose}>{busy ? t('saving') : t(me.avatar_url ? 'wel_continue' : 'wel_choose')}</button>
      <input ref={input} type="file" accept="image/*" hidden onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ''; if (f) (f.type === 'image/gif' ? save(f) : setCropping(f)); }} />
    </>
  );
}

function PeopleStep({ at, of, onNext }) {
  const { me, refreshRel } = useApp();
  const t = useT();
  const [people, setPeople] = useState(null);
  const [found, setFound] = useState(null);
  const [typed, setTyped] = useState('');
  const [sent, setSent] = useState({});
  useEffect(() => {
    let active = true;
    (async () => {
      let { data, error } = await supabase.rpc('people_to_start', { p_limit: 15 });
      if (error?.code === 'PGRST202') ({ data, error } = await supabase.rpc('people_suggestions', { p_limit: 15 })); // before update 184
      if (!active) return;
      if (error) showError(error);
      setPeople(data || []);
    })();
    return () => { active = false; };
  }, []);
  useEffect(() => {
    const q = typed.trim();
    if (q.length < 2) { setFound(null); return undefined; }
    let active = true;
    const timer = setTimeout(async () => {
      const { data } = await supabase.rpc('search_all', { p_query: q, p_kind: 'people', p_limit: 20, p_offset: 0 });
      if (active && data) setFound(data.filter((r) => r.id !== me.id && !r.extra?.is_bot).map((r) => ({ id: r.id, username: (r.subtitle || '').replace(/^@/, ''), display_name: r.title, avatar_url: r.image_url, verified: r.verified })));
    }, 350);
    return () => { active = false; clearTimeout(timer); };
  }, [typed, me.id]);
  async function follow(p) {
    setSent((old) => ({ ...old, [p.id]: 'busy' }));
    const { data, error } = await sendRequest(me.id, p.id);
    if (error) showError(error); else refreshRel();
    setSent((old) => ({ ...old, [p.id]: error ? undefined : data === 'requested' ? 'requested' : 'following' }));
  }
  async function invite() {
    const text = t('wel_inviteWords', { link: `${window.location.origin}/@${me.username}` });
    try {
      if (navigator.share) await navigator.share({ text });
      else { await navigator.clipboard.writeText(text); toast(t('wel_copied')); }
    } catch { /* closed again */ }
  }
  const shown = found || people;
  const some = Object.values(sent).some((s) => s && s !== 'busy');
  return (
    <>
      <Top at={at} of={of} title={t('wel_people')} text={t('wel_peopleText')} onSkip={some ? null : onNext} />
      <input type="search" value={typed} onChange={(e) => setTyped(e.target.value)} placeholder={t('wel_search')} aria-label={t('wel_search')} />
      <div className="welcome-body">
        {!shown && <p className="muted">{t('loading')}</p>}
        {found?.length === 0 && <p className="muted">{t('wel_nobody')}</p>}
        {!found && people?.length > 0 && <strong className="welcome-on">{t('wel_on')}</strong>}
        {shown?.map((p) => {
          const now = sent[p.id] || followedNow(p.id);
          return (
            <div key={p.id} className="person">
              <Avatar profile={p} size={46} />
              <div className="grow">
                <strong>{p.display_name}</strong> <NameBadges profile={p} />
                <div className="muted small ellipsis">{suggestionReason(p, t) || `@${p.username}`}</div>
              </div>
              {now && now !== 'busy' ? <span className="btn small static">{t(now === 'requested' ? 'requestedBtn' : 'followingBtn')}</span>
                : <button type="button" className="btn small primary" disabled={now === 'busy'} onClick={() => follow(p)}>{t(p.reason === 'follows_you' ? 'followBack' : 'follow')}</button>}
            </div>
          );
        })}
        {!found && people && (
          <button type="button" className="person welcome-invite" onClick={invite}>
            <span className="welcome-sign"><Icon name="share" size={20} /></span>
            <span className="grow"><strong>{t('wel_invite')}</strong><span className="muted small">{t('wel_inviteText')}</span></span>
          </button>
        )}
      </div>
      <button type="button" className="btn primary wide" onClick={onNext}>{t('wel_continue')}</button>
    </>
  );
}

// Home, the first days: one small thing to do, until the first post.
export function SayHello() {
  const { me, profiles, feedVersion } = useApp();
  const t = useT();
  const key = `porch.hello.${me.id}`;
  const ask = !viewAs && isNewPerson(me, profiles);
  const [show, setShow] = useState(false);
  useEffect(() => {
    if (!ask || stored(key)) return undefined;
    let active = true;
    supabase.from('posts').select('id').eq('author_id', me.id).limit(1).then(({ data }) => { if (active) setShow(data?.length === 0); });
    return () => { active = false; };
  }, [ask, key, me.id, feedVersion]);
  if (!ask || !show) return null;
  return (
    <section className="card say-hello">
      <button type="button" className="say-hello-go" onClick={() => document.querySelector('.composer textarea, .composer input')?.focus()}>
        <span className="say-hello-hand"><Emoji e="👋" /></span>
        <span className="grow"><strong>{t('wel_hello')}</strong><span className="muted small">{t('wel_helloText')}</span></span>
      </button>
      <button type="button" className="icon-btn small" aria-label={t('notNow')} onClick={() => { store(key); setShow(false); }}><Icon name="close" size={16} /></button>
    </section>
  );
}
