import { useCallback, useEffect, useState } from 'react';
import { Icon } from './Icons.jsx';
import { supabase } from '../supabase.js';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError } from '../lib/feedback.jsx';

const STATUSES = ['single', 'in_relationship', 'engaged', 'married', 'civil_union', 'domestic_partnership',
  'open', 'complicated', 'separated', 'divorced', 'widowed'];
const SOLO = ['single', 'divorced', 'widowed', 'separated'];

const AUDIENCES = ['everyone', 'friends', 'only_me'];
const audLabel = (t, a) => (a === 'only_me' ? t('onlyMe') : t(`vis_${a}`));
const audIcon = (a) => (a === 'everyone' ? 'globe' : a === 'only_me' ? 'lock' : 'friends');

// Bangladesh's 64 districts and a few cities people often live in abroad.
export const PLACE_SUGGESTIONS = ['Dhaka', 'Chattogram', 'Sylhet', 'Rajshahi', 'Khulna', 'Barishal', 'Rangpur', 'Mymensingh',
  'Cumilla', 'Gazipur', 'Narayanganj', 'Bogura', "Cox's Bazar", 'Jashore', 'Noakhali', 'Feni', 'Brahmanbaria', 'Tangail',
  'Dinajpur', 'Pabna', 'Kushtia', 'Faridpur', 'Narsingdi', 'Sirajganj', 'Habiganj', 'Moulvibazar', 'Sunamganj',
  'Kishoreganj', 'Jamalpur', 'Sherpur', 'Netrokona', 'Manikganj', 'Munshiganj', 'Madaripur', 'Gopalganj', 'Shariatpur',
  'Rajbari', 'Chandpur', 'Lakshmipur', 'Khagrachhari', 'Rangamati', 'Bandarban', 'Naogaon', 'Natore', 'Chapai Nawabganj',
  'Joypurhat', 'Gaibandha', 'Kurigram', 'Lalmonirhat', 'Nilphamari', 'Panchagarh', 'Thakurgaon', 'Satkhira', 'Bagerhat',
  'Magura', 'Narail', 'Jhenaidah', 'Chuadanga', 'Meherpur', 'Patuakhali', 'Pirojpur', 'Jhalokati', 'Bhola', 'Barguna',
  'London', 'New York', 'Toronto', 'Sydney', 'Dubai', 'Riyadh', 'Doha', 'Kuala Lumpur', 'Singapore', 'Tokyo', 'Kolkata'];
const LANGUAGES = ['Bangla', 'English', 'Hindi', 'Urdu', 'Arabic', 'Chittagonian', 'Sylheti', 'Chinese', 'Japanese', 'Korean', 'French', 'German', 'Spanish', 'Malay'];
const HOBBIES = ['Cricket', 'Football', 'Cooking', 'Reading', 'Travel', 'Photography', 'Music', 'Gaming', 'Drawing', 'Gardening'];
const PRONOUNS = ['he/him', 'she/her', 'they/them'];

export const cleanLink = (s) => {
  const v = (s || '').trim();
  return !v || /^https?:\/\//i.test(v) ? v : `https://${v}`;
};
export const looksLikeLink = (s) => /^https?:\/\/[^\s/]+\.[^\s]+$/i.test(cleanLink(s));
const shortLink = (u) => u.replace(/^https?:\/\//, '').replace(/^www\./, '').replace(/\/$/, '');
// "Instagram", "YouTube"… or the site's own name.
export function linkName(url) {
  let host = '';
  try { host = new URL(cleanLink(url)).hostname.replace(/^(www|m)\./, '').toLowerCase(); } catch { return url; }
  const names = [['facebook.com', 'Facebook'], ['fb.com', 'Facebook'], ['instagram.com', 'Instagram'], ['youtube.com', 'YouTube'],
    ['youtu.be', 'YouTube'], ['tiktok.com', 'TikTok'], ['x.com', 'X'], ['twitter.com', 'X'], ['linkedin.com', 'LinkedIn'],
    ['github.com', 'GitHub'], ['behance.net', 'Behance'], ['threads.net', 'Threads'], ['snapchat.com', 'Snapchat'],
    ['spotify.com', 'Spotify'], ['t.me', 'Telegram']];
  return names.find(([h]) => host === h || host.endsWith(`.${h}`))?.[1] || host;
}
const joinAnd = (t, list) => (list.length < 2 ? list.join('') : `${list.slice(0, -1).join(', ')} ${t('andWord')} ${list[list.length - 1]}`);

// The "About" box on a profile. The database leaves out every item you may not see (084).
export function About({ profileId }) {
  const { version } = useApp();
  const t = useT();
  const [d, setD] = useState(undefined);
  const [partner, setPartner] = useState(null);

  useEffect(() => {
    (async () => {
      let { data, error } = await supabase.rpc('profile_about', { p_profile: profileId });
      // before database update 084
      if (error) ({ data } = await supabase.from('profile_details').select('*').eq('profile_id', profileId));
      const row = (Array.isArray(data) ? data[0] : data) || null;
      setD(row);
      if (row?.partner) {
        const { data: p } = await supabase.from('profiles').select('username, display_name').eq('id', row.partner).maybeSingle();
        setPartner(p || null);
      } else setPartner(null);
    })();
  }, [profileId, version]);

  if (!d) return null;
  const rows = [];
  if (d.pronouns) rows.push(['person', d.pronouns]);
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
  if (d.work) rows.push(['work', d.work]);
  if (d.education) rows.push(['school', t('ab_studiedAt', { place: d.education })]);
  if (d.current_city) rows.push(['home', t('livesIn', { place: d.current_city })]);
  if (d.hometown) rows.push(['pin', t('fromPlace', { place: d.hometown })]);
  if (d.birthday) {
    // the year only when they chose to show it (their own view gets their settings back: visibility is set)
    const withYear = d.birth_year_hidden === false && (d.visibility == null || d.show_birth_year);
    const opts = withYear ? { day: 'numeric', month: 'long', year: 'numeric' } : { day: 'numeric', month: 'long' };
    rows.push(['cake', t('ab_birthday', { date: new Date(`${d.birthday}T00:00:00`).toLocaleDateString(t.lang === 'bn' ? 'bn-BD' : 'en-GB', opts) })]);
  }
  if (d.languages?.length) rows.push(['globe', t('ab_speaks', { list: joinAnd(t, d.languages) })]);
  if (d.website) rows.push(['link', <a className="link" href={d.website} target="_blank" rel="noreferrer noopener nofollow">{shortLink(d.website)}</a>]);
  for (const url of d.links || []) {
    rows.push(['link', <><span className="muted">{linkName(url)} · </span><a className="link" href={url} target="_blank" rel="noreferrer noopener nofollow">{shortLink(url)}</a></>]);
  }
  if (d.places?.length) rows.push(['map', t('placesLived', { list: joinAnd(t, d.places) })]);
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

const snapshot = (f) => JSON.stringify(f);

// Your About details while you edit them. Edit profile owns this, so its one Save button
// saves everything together.
export function useAboutForm(profileId, enabled = true) {
  const { rel } = useApp();
  const [form, setForm] = useState(null);
  const [savedAs, setSavedAs] = useState('');
  const [exists, setExists] = useState(false);
  const [partner, setPartner] = useState(null);
  const [request, setRequest] = useState(null);
  const [friends, setFriends] = useState([]);
  const [pick, setPick] = useState('');

  const load = useCallback(async () => {
    const [{ data: d }, { data: req }] = await Promise.all([
      supabase.from('profile_details').select('*').eq('profile_id', profileId).maybeSingle(),
      supabase.from('relationship_requests').select('id, to_profile, to:profiles!relationship_requests_to_profile_fkey(display_name)').eq('from_profile', profileId).maybeSingle(),
    ]);
    setExists(Boolean(d));
    const f = {
      visibility: d?.visibility || 'friends',
      field_visibility: d?.field_visibility || {},
      current_city: d?.current_city || '',
      hometown: d?.hometown || '',
      places: d?.places || [],
      work: d?.work || '',
      education: d?.education || '',
      hobbies: d?.hobbies || [],
      languages: d?.languages || [],
      pronouns: d?.pronouns || '',
      website: d?.website || '',
      links: d?.links || [],
      birthday: d?.birthday || '',
      show_birth_year: Boolean(d?.show_birth_year),
      relationship_status: d?.relationship_status || '',
    };
    setForm(f);
    setSavedAs(snapshot(f));
    setRequest(req || null);
    if (d?.partner) {
      const { data: p } = await supabase.from('profiles').select('display_name').eq('id', d.partner).maybeSingle();
      setPartner(p?.display_name || null);
    } else setPartner(null);
  }, [profileId]);

  useEffect(() => {
    if (!enabled) return;
    load();
    const ids = [...rel.friends];
    if (ids.length) supabase.from('profiles').select('id, display_name, username').in('id', ids).order('display_name').then(({ data }) => setFriends(data || []));
  }, [load, rel, enabled]);

  const changed = Boolean(form) && (snapshot(form) !== savedAs || Boolean(pick));
  const problem = () => {
    if (!form) return '';
    if (form.website.trim() && !looksLikeLink(form.website)) return 'ab_badWebsite';
    if (form.links.some((l) => l.trim() && !looksLikeLink(l))) return 'ab_badLink';
    return '';
  };

  async function save() {
    if (!form || !changed) return;
    const row = {
      visibility: form.visibility,
      field_visibility: form.field_visibility,
      current_city: form.current_city.trim(),
      hometown: form.hometown.trim(),
      places: form.places,
      work: form.work.trim(),
      education: form.education.trim(),
      hobbies: form.hobbies,
      languages: form.languages,
      pronouns: form.pronouns.trim(),
      website: cleanLink(form.website),
      links: form.links.map(cleanLink).filter(Boolean),
      birthday: form.birthday || null,
      show_birth_year: form.show_birth_year,
      relationship_status: form.relationship_status || null,
    };
    const { error } = exists
      ? await supabase.from('profile_details').update(row).eq('profile_id', profileId)
      : await supabase.from('profile_details').insert({ profile_id: profileId, ...row });
    if (error) throw error;
    if (pick && form.relationship_status && !SOLO.includes(form.relationship_status)) {
      await supabase.from('relationship_requests').delete().eq('from_profile', profileId);
      const { error: err } = await supabase.from('relationship_requests').insert({ from_profile: profileId, to_profile: pick });
      if (err) throw err;
    }
    setPick('');
    await load();
  }

  return { form, setForm, changed, problem, save, load, partner, request, friends, pick, setPick, profileId };
}

// How much of the profile is filled in, and the next thing worth adding.
export function profileCompletion({ hasPhoto, hasCover, bio, form }) {
  if (!form) return null;
  const steps = [
    [hasPhoto, 'ab_step_photo'], [hasCover, 'ab_step_cover'], [Boolean(bio.trim()), 'ab_step_bio'],
    [Boolean(form.current_city.trim()), 'ab_step_city'], [Boolean(form.work.trim() || form.education.trim()), 'ab_step_work'],
    [Boolean(form.birthday), 'ab_step_birthday'], [form.hobbies.length > 0, 'ab_step_hobbies'], [form.languages.length > 0, 'ab_step_languages'],
  ];
  return { percent: Math.round((steps.filter(([ok]) => ok).length / steps.length) * 100), next: steps.find(([ok]) => !ok)?.[1] || null };
}

// "Who can see this" for one section of About.
function Audience({ about, items }) {
  const t = useT();
  const { form, setForm } = about;
  const own = form.field_visibility[items[0]];
  const value = own || '';
  return (
    <label className="ab-aud" title={t('ab_whoSees')}>
      <Icon name={audIcon(own || form.visibility)} size={14} />
      <select value={value} aria-label={t('ab_whoSees')} onChange={(e) => {
        const next = { ...form.field_visibility };
        for (const k of items) { if (e.target.value) next[k] = e.target.value; else delete next[k]; }
        setForm({ ...form, field_visibility: next });
      }}>
        <option value="">{t('ab_sameAsAbout', { aud: audLabel(t, form.visibility) })}</option>
        {AUDIENCES.map((a) => <option key={a} value={a}>{audLabel(t, a)}</option>)}
      </select>
    </label>
  );
}

function Section({ about, title, items, children }) {
  return (
    <fieldset className="ab-section">
      <div className="ab-section-head"><legend>{title}</legend><Audience about={about} items={items} /></div>
      {children}
    </fieldset>
  );
}

// Typed values become chips; × removes one; suggestions fill it quickly.
function Chips({ label, values, onChange, max, maxLength = 30, suggestions = [] }) {
  const t = useT();
  const [text, setText] = useState('');
  const add = (v) => {
    const s = v.trim().replace(/,$/, '').trim().slice(0, maxLength);
    if (s && values.length < max && !values.some((x) => x.toLowerCase() === s.toLowerCase())) onChange([...values, s]);
    setText('');
  };
  const shown = suggestions.filter((s) => !values.some((x) => x.toLowerCase() === s.toLowerCase())
    && (!text.trim() || s.toLowerCase().startsWith(text.trim().toLowerCase()))).slice(0, 6);
  return (
    <div className="ab-chips">
      <span className="ep-label">{label}</span>
      {values.length > 0 && (
        <div className="badge-list">
          {values.map((v) => (
            <button key={v} type="button" className="badge-chip ab-chip" onClick={() => onChange(values.filter((x) => x !== v))} aria-label={t('ab_removeItem', { item: v })}>
              {v} <Icon name="close" size={12} />
            </button>
          ))}
        </div>
      )}
      {values.length < max && (
        <>
          <input value={text} placeholder={t('ab_typeAndEnter')} maxLength={maxLength + 1}
            onChange={(e) => (e.target.value.endsWith(',') ? add(e.target.value) : setText(e.target.value))}
            onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); add(text); } }}
            onBlur={() => text.trim() && add(text)} />
          {shown.length > 0 && (
            <div className="ab-suggest">
              {shown.map((s) => <button key={s} type="button" className="chip-btn" onClick={() => add(s)}>+ {s}</button>)}
            </div>
          )}
        </>
      )}
    </div>
  );
}

// The About part of Edit profile (no Save of its own).
export function AboutFields({ about }) {
  const t = useT();
  const { form, setForm, partner, request, friends, pick, setPick, profileId, load } = about;
  if (!form) return null;
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });
  const withSomeone = form.relationship_status && !SOLO.includes(form.relationship_status);

  async function endIt() {
    if (!(await ask(t('confirmEndRelationship')))) return;
    await supabase.rpc('end_relationship');
    load();
  }
  async function cancelRequest() {
    await supabase.from('relationship_requests').delete().eq('from_profile', profileId);
    load();
  }

  return (
    <div className="ab-fields">
      <h3>{t('aboutYou')}</h3>
      <p className="small muted">{t('ab_intro')}</p>
      <label className="ep-field">
        <span className="ep-label">{t('whoSeesDetails')}</span>
        <select value={form.visibility} onChange={set('visibility')}>
          {AUDIENCES.map((a) => <option key={a} value={a}>{audLabel(t, a)}</option>)}
        </select>
      </label>

      <Section about={about} title={t('ab_basics')} items={['pronouns']}>
        <label className="ep-field">
          <span className="ep-label">{t('ab_pronouns')}</span>
          <input value={form.pronouns} onChange={set('pronouns')} maxLength={24} list="ab-pronouns" />
          <datalist id="ab-pronouns">{PRONOUNS.map((p) => <option key={p} value={p} />)}</datalist>
        </label>
      </Section>

      <Section about={about} title={t('relationship')} items={['relationship']}>
        <select value={form.relationship_status} onChange={set('relationship_status')} aria-label={t('relationship')}>
          <option value="">{t('notSaying')}</option>
          {STATUSES.map((s) => <option key={s} value={s}>{t(`rel_${s}`)}</option>)}
        </select>
        {withSomeone && (
          <div className="partner-box">
            {partner ? (
              <p className="small">{t('withPartner', { name: partner })} <button type="button" className="link" onClick={endIt}>{t('remove')}</button></p>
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
      </Section>

      <Section about={about} title={t('ab_workEdu')} items={['work', 'education']}>
        <label className="ep-field"><span className="ep-label">{t('work')}</span><input value={form.work} onChange={set('work')} maxLength={80} placeholder={t('workPlaceholder')} /></label>
        <label className="ep-field"><span className="ep-label">{t('education')}</span><input value={form.education} onChange={set('education')} maxLength={80} placeholder={t('educationPlaceholder')} /></label>
      </Section>

      <Section about={about} title={t('ab_places')} items={['places']}>
        <datalist id="ab-places">{PLACE_SUGGESTIONS.map((p) => <option key={p} value={p} />)}</datalist>
        <label className="ep-field"><span className="ep-label">{t('currentCity')}</span><input value={form.current_city} onChange={set('current_city')} maxLength={60} list="ab-places" /></label>
        <label className="ep-field"><span className="ep-label">{t('hometown')}</span><input value={form.hometown} onChange={set('hometown')} maxLength={60} list="ab-places" /></label>
        <Chips label={t('placesLivedLabel')} values={form.places} onChange={(v) => setForm({ ...form, places: v })} max={10} maxLength={60} />
      </Section>

      <Section about={about} title={t('birthday')} items={['birthday']}>
        <input type="date" value={form.birthday} onChange={set('birthday')} min="1900-01-01" max={new Date().toISOString().slice(0, 10)} aria-label={t('birthday')} />
        {form.birthday && (
          <label className="toggle">
            <input type="checkbox" checked={form.show_birth_year} onChange={(e) => setForm({ ...form, show_birth_year: e.target.checked })} />
            <span><strong>{t('ab_showYear')}</strong><span className="muted small" style={{ display: 'block', marginTop: 4 }}>{t('ab_showYearHint')}</span></span>
          </label>
        )}
      </Section>

      <Section about={about} title={t('hobbies')} items={['hobbies']}>
        <Chips label={t('ab_addHobby')} values={form.hobbies} onChange={(v) => setForm({ ...form, hobbies: v })} max={15} suggestions={HOBBIES} />
      </Section>

      <Section about={about} title={t('ab_languages')} items={['languages']}>
        <Chips label={t('ab_addLanguage')} values={form.languages} onChange={(v) => setForm({ ...form, languages: v })} max={10} suggestions={LANGUAGES} />
      </Section>

      <Section about={about} title={t('ab_links')} items={['website', 'links']}>
        <label className="ep-field">
          <span className="ep-label">{t('website')}</span>
          <input value={form.website} onChange={set('website')} maxLength={200} placeholder="example.com" inputMode="url"
            aria-invalid={Boolean(form.website.trim()) && !looksLikeLink(form.website)} />
        </label>
        {form.links.map((l, i) => (
          <div key={i} className="ab-link-row">
            <label className="ep-field grow">
              <span className="ep-label">{looksLikeLink(l) ? linkName(l) : t('ab_link')}</span>
              <input value={l} maxLength={200} inputMode="url" placeholder={t('ab_linkPlaceholder')} aria-invalid={Boolean(l.trim()) && !looksLikeLink(l)}
                onChange={(e) => setForm({ ...form, links: form.links.map((x, j) => (j === i ? e.target.value.trim() : x)) })} />
            </label>
            <button type="button" className="icon-btn" aria-label={t('remove')} onClick={() => setForm({ ...form, links: form.links.filter((_, j) => j !== i) })}><Icon name="close" size={18} /></button>
          </div>
        ))}
        {form.links.length < 6 && (
          <button type="button" className="btn small ghost" onClick={() => setForm({ ...form, links: [...form.links, ''] })}>+ {t('ab_addLink')}</button>
        )}
      </Section>
    </div>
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
