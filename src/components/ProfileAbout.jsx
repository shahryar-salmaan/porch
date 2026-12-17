import { useCallback, useEffect, useState } from 'react';
import { Icon } from './Icons.jsx';
import { friendlyError } from '../lib/util.js';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError } from '../lib/feedback.jsx';

const STATUSES = ['single', 'in_relationship', 'engaged', 'married', 'civil_union', 'domestic_partnership',
  'open', 'complicated', 'separated', 'divorced', 'widowed'];
const SOLO = ['single', 'divorced', 'widowed', 'separated'];

// The "About" box on a profile. Shows only what the database lets you see.
export function About({ profileId }) {
  const { version } = useApp();
  const t = useT();
  const [d, setD] = useState(undefined);
  const [partner, setPartner] = useState(null);

  useEffect(() => {
    (async () => {
      const { data } = await supabase.from('profile_details').select('*').eq('profile_id', profileId).maybeSingle();
      setD(data || null);
      if (data?.partner) {
        const { data: p } = await supabase.from('profiles').select('username, display_name').eq('id', data.partner).maybeSingle();
        setPartner(p || null);
      } else setPartner(null);
    })();
  }, [profileId, version]);

  if (!d) return null;
  const rows = [];
  if (d.relationship_status) {
    rows.push(['heart', (
      <>
        {t(`rel_${d.relationship_status}`)}
        {partner && !SOLO.includes(d.relationship_status) && (
          <> {t('relWith')} <a className="link" href={`#/u/${encodeURIComponent(partner.username)}`}>{partner.display_name}</a></>
        )}
      </>
    )]);
  }
  if (d.current_city) rows.push(['home', t('livesIn', { place: d.current_city })]);
  if (d.hometown) rows.push(['pin', t('fromPlace', { place: d.hometown })]);
  if (d.work) rows.push(['work', d.work]);
  if (d.education) rows.push(['school', d.education]);
  if (d.birthday) rows.push(['cake', new Date(`${d.birthday}T00:00:00`).toLocaleDateString(t.lang === 'bn' ? 'bn-BD' : 'en-GB', { day: 'numeric', month: 'long' })]);
  if (d.website) rows.push(['link', <a className="link" href={d.website} target="_blank" rel="noreferrer noopener nofollow">{d.website.replace(/^https?:\/\//, '')}</a>]);
  if (d.places?.length) rows.push(['map', t('placesLived', { list: d.places.join(', ') })]);
  if (rows.length === 0 && !d.hobbies?.length) return null;

  return (
    <section className="card about">
      <h3>{t('about')}</h3>
      {rows.map(([icon, text], i) => (
        <p key={i} className="about-row"><Icon name={icon} size={20} className="muted" /><span>{text}</span></p>
      ))}
      {d.hobbies?.length > 0 && (
        <div className="badge-list">
          {d.hobbies.map((h) => <span key={h} className="badge-chip">{h}</span>)}
        </div>
      )}
    </section>
  );
}

const listToText = (a) => (a || []).join(', ');
const textToList = (s, max) => [...new Set(s.split(',').map((x) => x.trim()).filter(Boolean))].slice(0, max);

// Editing your About details, and asking your partner to confirm.
export function AboutEditor() {
  const { me, rel } = useApp();
  const t = useT();
  const [form, setForm] = useState(null);
  const [exists, setExists] = useState(false);
  const [partner, setPartner] = useState(null);
  const [request, setRequest] = useState(null);
  const [friends, setFriends] = useState([]);
  const [pick, setPick] = useState('');
  const [note, setNote] = useState('');

  const load = useCallback(async () => {
    const [{ data: d }, { data: req }] = await Promise.all([
      supabase.from('profile_details').select('*').eq('profile_id', me.id).maybeSingle(),
      supabase.from('relationship_requests').select('id, to_profile, to:profiles!relationship_requests_to_profile_fkey(display_name)').eq('from_profile', me.id).maybeSingle(),
    ]);
    setExists(Boolean(d));
    setForm({
      visibility: d?.visibility || 'friends',
      current_city: d?.current_city || '',
      hometown: d?.hometown || '',
      places: listToText(d?.places),
      work: d?.work || '',
      education: d?.education || '',
      hobbies: listToText(d?.hobbies),
      website: d?.website || '',
      birthday: d?.birthday || '',
      relationship_status: d?.relationship_status || '',
    });
    setRequest(req || null);
    if (d?.partner) {
      const { data: p } = await supabase.from('profiles').select('display_name').eq('id', d.partner).maybeSingle();
      setPartner(p?.display_name || null);
    } else setPartner(null);
  }, [me.id]);

  useEffect(() => {
    load();
    const ids = [...rel.friends];
    if (ids.length) supabase.from('profiles').select('id, display_name, username').in('id', ids).order('display_name').then(({ data }) => setFriends(data || []));
  }, [load, rel]);

  if (!form) return null;
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  async function save(e) {
    e.preventDefault();
    setNote('');
    const row = {
      profile_id: me.id,
      visibility: form.visibility,
      current_city: form.current_city.trim(),
      hometown: form.hometown.trim(),
      places: textToList(form.places, 10),
      work: form.work.trim(),
      education: form.education.trim(),
      hobbies: textToList(form.hobbies, 15),
      website: form.website.trim() && !/^https?:\/\//.test(form.website.trim()) ? `https://${form.website.trim()}` : form.website.trim(),
      birthday: form.birthday || null,
      relationship_status: form.relationship_status || null,
    };
    const { profile_id, ...changes } = row;
    const { error } = exists
      ? await supabase.from('profile_details').update(changes).eq('profile_id', profile_id)
      : await supabase.from('profile_details').insert(row);
    if (error) return setNote(friendlyError(error));
    if (pick && !SOLO.includes(form.relationship_status)) {
      await supabase.from('relationship_requests').delete().eq('from_profile', me.id);
      const { error: err } = await supabase.from('relationship_requests').insert({ from_profile: me.id, to_profile: pick });
      if (err) return setNote(friendlyError(err));
      setPick('');
    }
    setNote(t('saved'));
    load();
  }

  async function endIt() {
    if (!(await ask(t('confirmEndRelationship')))) return;
    await supabase.rpc('end_relationship');
    load();
  }

  async function cancelRequest() {
    await supabase.from('relationship_requests').delete().eq('from_profile', me.id);
    load();
  }

  const withSomeone = form.relationship_status && !SOLO.includes(form.relationship_status);

  return (
    <form className="card form" onSubmit={save}>
      <h3>{t('aboutYou')}</h3>
      <label>
        {t('whoSeesDetails')}
        <select value={form.visibility} onChange={set('visibility')}>
          <option value="everyone">{t('vis_everyone')}</option>
          <option value="friends">{t('vis_friends')}</option>
          <option value="only_me">{t('onlyMe')}</option>
        </select>
      </label>
      <label>
        {t('relationship')}
        <select value={form.relationship_status} onChange={set('relationship_status')}>
          <option value="">{t('notSaying')}</option>
          {STATUSES.map((s) => <option key={s} value={s}>{t(`rel_${s}`)}</option>)}
        </select>
      </label>
      {withSomeone && (
        <div className="partner-box">
          {partner ? (
            <p className="small">
              {t('withPartner', { name: partner })} <button type="button" className="link" onClick={endIt}>{t('remove')}</button>
            </p>
          ) : request ? (
            <p className="small muted">
              {t('waitingForPartner', { name: request.to?.display_name || '' })}{' '}
              <button type="button" className="link" onClick={cancelRequest}>{t('cancel')}</button>
            </p>
          ) : (
            <label>
              {t('withWhom')}
              <select value={pick} onChange={(e) => setPick(e.target.value)}>
                <option value="">{t('noOneNamed')}</option>
                {friends.map((f) => <option key={f.id} value={f.id}>{f.display_name} (@{f.username})</option>)}
              </select>
              <span className="small muted">{t('partnerConfirmHint')}</span>
            </label>
          )}
        </div>
      )}
      <label>{t('currentCity')}<input value={form.current_city} onChange={set('current_city')} maxLength={60} placeholder="Dhaka" /></label>
      <label>{t('hometown')}<input value={form.hometown} onChange={set('hometown')} maxLength={60} placeholder="Chattogram" /></label>
      <label>{t('placesLivedLabel')}<input value={form.places} onChange={set('places')} placeholder="Sylhet, Kuala Lumpur" /></label>
      <label>{t('work')}<input value={form.work} onChange={set('work')} maxLength={80} placeholder={t('workPlaceholder')} /></label>
      <label>{t('education')}<input value={form.education} onChange={set('education')} maxLength={80} placeholder={t('educationPlaceholder')} /></label>
      <label>{t('hobbies')}<input value={form.hobbies} onChange={set('hobbies')} placeholder={t('hobbiesPlaceholder')} /></label>
      <label>{t('website')}<input value={form.website} onChange={set('website')} maxLength={200} placeholder="https://" /></label>
      <label>{t('birthday')}<input type="date" value={form.birthday} onChange={set('birthday')} max={new Date().toISOString().slice(0, 10)} /></label>
      {note && <p className="notice small">{note}</p>}
      <button className="btn primary">{t('save')}</button>
    </form>
  );
}

// In Notifications: confirm or decline being named as someone's partner.
export function RelationshipRequest({ fromId }) {
  const { me } = useApp();
  const t = useT();
  const [req, setReq] = useState(undefined);

  useEffect(() => {
    supabase.from('relationship_requests').select('id').eq('from_profile', fromId).eq('to_profile', me.id).maybeSingle()
      .then(({ data }) => setReq(data || null));
  }, [fromId, me.id]);

  if (!req) return null;
  return (
    <div className="row">
      <button className="btn small primary" onClick={async () => {
        const { error } = await supabase.rpc('confirm_relationship', { p_request: req.id });
        if (error) showError(error);
        setReq(null);
      }}>{t('confirm')}</button>
      <button className="btn small" onClick={async () => {
        await supabase.from('relationship_requests').delete().eq('id', req.id);
        setReq(null);
      }}>{t('decline')}</button>
    </div>
  );
}
