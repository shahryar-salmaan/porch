import { useCallback, useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError } from '../lib/feedback.jsx';
import { readResult } from '../lib/personality.js';
import { readBrain, readEq, testChange, testParts } from '../lib/tests.js';
import { Icon } from './Icons.jsx';

const FIRST = 4;
const POINTS = 12; // how many times the small lines go back

export const testDay = (iso) => new Date(iso).toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });

/** Your own results with their days (database update 180), newest first: the database gives them to nobody else. */
export function useTestResults(again) {
  const [all, setAll] = useState(null);
  const load = useCallback(() => supabase.from('test_results').select('id, test, result, taken_at')
    .order('taken_at', { ascending: false }).order('id', { ascending: false }).limit(600).then(({ data }) => setAll((x) => data || x)), []);
  useEffect(() => { load(); }, [load, again]);
  return [all, load];
}

function nameOf(t, test, code) {
  if (test === 'personality') { const r = readResult(code); return r && `${r.name} · ${r.letters}`; }
  if (test === 'brain') { const r = readBrain(code); return r && `${r.name} · ${t('bt_of', { n: r.right, all: r.all })}`; }
  return readEq(code)?.name;
}

/** Under your own result: when you took it, and how you changed since the first time. Only you see it. */
export function OverTime({ test, color }) {
  const t = useT();
  const [all, load] = useTestResults();
  const [open, setOpen] = useState(false);
  const mine = (all || []).filter((r) => r.test === test);
  if (!mine.length) return null;
  const lines = mine.slice(0, POINTS).reverse().map((r) => testParts(test, r.result)).filter((p) => p.length);
  async function forget(r) {
    if (!(await ask(t('ot_sure', { day: testDay(r.taken_at) }), { confirm: t('delete') }))) return;
    const { error } = await supabase.from('test_results').delete().eq('id', r.id);
    if (error) showError(error); else load();
  }
  return (
    <div className="ot" style={{ '--pt': color }}>
      <h4>{t('ot_title')}</h4>
      {lines.length > 1 && lines.at(-1).map((p, i) => (
        <div key={p.name} className="ot-part"><span>{p.name}</span><Line points={lines.map((l) => l[i].percent)} /><b>{lines[0][i].says} → {p.says}</b></div>
      ))}
      {(open ? mine : mine.slice(0, FIRST)).map((r, i) => {
        const c = mine[i + 1] && testChange(test, mine[i + 1].result, r.result);
        return (
          <div key={r.id} className="ot-row">
            <span className="grow"><strong>{testDay(r.taken_at)}</strong><small>{[nameOf(t, test, r.result), c && t(c.words, c)].filter(Boolean).join(' · ')}</small></span>
            <button type="button" className="icon-btn" aria-label={t('ot_delete', { day: testDay(r.taken_at) })} onClick={() => forget(r)}><Icon name="trash" size={18} /></button>
          </div>
        );
      })}
      {!open && mine.length > FIRST && <button type="button" className="link" onClick={() => setOpen(true)}>{t('ot_all', { n: mine.length })}</button>}
      <p className="small muted">{t(mine.length > 1 ? 'ot_only' : 'ot_again')}</p>
    </div>
  );
}

function Line({ points }) {
  const at = points.map((p, i) => [4 + (68 * i) / (points.length - 1), 4 + (18 * (100 - p)) / 100]);
  return (
    <svg viewBox="0 0 76 26" width="76" height="26" aria-hidden="true">
      <polyline points={at.map((x) => x.join(',')).join(' ')} /><circle cx={at.at(-1)[0]} cy={at.at(-1)[1]} r="3.5" />
    </svg>
  );
}
