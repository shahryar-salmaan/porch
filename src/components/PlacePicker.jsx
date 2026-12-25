import { useEffect, useState } from 'react';
import { useT } from '../lib/i18n.jsx';
import { FIRST, loadPlaces, placeLabel, recentPlaces, rememberPlace, searchPlaces } from '../lib/places.js';
import { Icon } from './Icons.jsx';

/**
 * Search towns, areas and stations and pick one, or use your own words. Your real position is never asked for.
 * For a post `profile` says whose last places to show; in your profile it is left out: no stations, and nothing remembered.
 */
export function PlacePicker({ profile = null, value, onPick }) {
  const t = useT();
  const [typed, setTyped] = useState('');
  const [all, setAll] = useState([]);
  const [recent] = useState(() => (profile ? recentPlaces(profile) : []));
  useEffect(() => { let on = true; loadPlaces().then((list) => on && setAll(profile ? list : list.filter((p) => !'abrf'.includes(p.kind)))); return () => { on = false; }; }, [profile]);
  const words = typed.trim();
  const found = searchPlaces(all, words);
  const pick = (name) => { if (profile) rememberPlace(profile, name); onPick(name); };
  const row = (icon, name, note, label) => (
    <button key={`${icon}${name}${note}`} type="button" className="place-row" onClick={() => pick(label)}>
      <Icon name={icon} size={18} />
      <span><span className="ellipsis">{name}</span>{note && <small className="ellipsis muted">{note}</small>}</span>
    </button>
  );
  return (
    <div className="place-picker">
      <input autoFocus maxLength={80} placeholder={t(profile ? 'placeSearch' : 'placeSearchProfile')} aria-label={t(profile ? 'placeSearch' : 'placeSearchProfile')} value={typed} onChange={(e) => setTyped(e.target.value)}
        onKeyDown={(e) => { if (e.key === 'Enter') { e.preventDefault(); if (words) pick(found.length ? placeLabel(found[0]) : words); } }} />
      <div className="place-list">
        {!words && recent.map((r) => row('clock', r, '', r))}
        {!words && FIRST.filter((n) => !recent.includes(n)).slice(0, 6).map((n) => row('map', n, '', n))}
        {found.map((p) => row('map', p.name, p.area, placeLabel(p)))}
        {words && !found.some((p) => placeLabel(p).toLowerCase() === words.toLowerCase()) && row('pen', t('placeOwn', { words }), t('placeOwnNote'), words)}
      </div>
      <p className="muted small">{t(profile ? 'placeNote' : 'placeNoteProfile')}</p>
      {value && <button type="button" className="link-btn small" onClick={() => onPick('')}>{t('placeRemove')}</button>}
    </div>
  );
}

/** A place in your profile: press it to search. */
export function PlaceField({ label, value, onChange }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  return (
    <div className="ep-field place-field">
      <span className="ep-label">{label}</span>
      <div className="place-field-row">
        <button type="button" className="place-field-main" aria-expanded={open} aria-label={`${label}: ${value || t('placeSearchProfile')}`} onClick={() => setOpen(!open)}>
          <Icon name={value ? 'map' : 'search'} size={18} /> <span className={value ? 'ellipsis' : 'ellipsis muted'}>{value || t('placeSearchProfile')}</span>
        </button>
        {value && <button type="button" className="icon-btn" aria-label={t('ab_removeItem', { item: value })} onClick={() => { onChange(''); setOpen(false); }}><Icon name="close" size={18} /></button>}
      </div>
      {open && <PlacePicker onPick={(name) => { onChange(name.slice(0, 60)); setOpen(false); }} />}
    </div>
  );
}

/** Other places you've lived: each one a chip, up to ten. */
export function LivedPlaces({ label, values, onChange }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const add = (name) => {
    const s = name.slice(0, 60);
    if (!values.some((x) => x.toLowerCase() === s.toLowerCase())) onChange([...values, s]);
    setOpen(false);
  };
  return (
    <div className="ab-chips">
      <span className="ep-label">{label}</span>
      <div className="badge-list">
        {values.map((v) => (
          <button key={v} type="button" className="badge-chip ab-chip" onClick={() => onChange(values.filter((x) => x !== v))} aria-label={t('ab_removeItem', { item: v })}>{v} <Icon name="close" size={12} /></button>
        ))}
        {values.length < 10 && <button type="button" className="btn small" aria-expanded={open} onClick={() => setOpen(!open)}>+ {t('placeAdd')}</button>}
      </div>
      {open && <PlacePicker onPick={add} />}
    </div>
  );
}
