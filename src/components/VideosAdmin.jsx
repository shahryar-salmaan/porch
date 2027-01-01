import { useCallback, useEffect, useState } from 'react';
import ListLoading from './ListLoading.jsx';
import { supabase } from '../supabase.js';
import { files } from '../lib/files.js';
import { useT } from '../lib/i18n.jsx';
import { ask, showError, toast } from '../lib/feedback.jsx';
import { fileSize, videoClock } from '../lib/videos.js';
import { Icon } from './Icons.jsx';

const AGES = [60, 30, 7, 0];

/** The owner's Videos page (139): how much room videos take, and cleaning up. From chats only totals are shown. */
export function VideosAdmin() {
  const t = useT();
  const [d, setD] = useState(null);
  const [place, setPlace] = useState('all');
  const load = useCallback(async () => {
    const { data, error } = await supabase.rpc('owner_videos');
    if (error) return showError(error);
    setD(data);
  }, []);
  useEffect(() => { load(); }, [load]);
  // counted first, then asked, then deleted
  async function clean(args, words) {
    const count = await supabase.rpc('owner_videos_clean', { ...args, p_do: false });
    if (count.error) return showError(count.error);
    if (!count.data.count) return toast(t('vidNone'));
    if (!(await ask(t('vidAsk', { what: words, n: count.data.count, size: fileSize(count.data.bytes) }), { confirm: t('remove') }))) return;
    const { data, error } = await supabase.rpc('owner_videos_clean', { ...args, p_do: true });
    if (error) return showError(error);
    await files.videosEnded(data.names);
    toast(t('vidFreed', { size: fileSize(data.bytes) }));
    load();
  }
  if (!d) return <ListLoading />;
  const used = Object.values(d.places || {}).reduce((sum, p) => sum + Number(p.bytes), 0);
  return (
    <>
      <section className="card form">
        <h3>{t('vidUsed', { used: fileSize(used), all: fileSize(d.room) })}</h3>
        <progress className="vid-meter" max={d.room} value={used} aria-label={t('adm_tab_videos')} />
        {['posts', 'chats', 'stories'].map((key) => {
          const p = d.places?.[key] || { count: 0, bytes: 0, ending: 0 };
          return <p key={key} className="small">{t('vidPlace', { place: t(`vid_${key}`), n: p.count, size: fileSize(p.bytes) })}{p.ending > 0 && `, ${t('vidEnding', { n: p.ending })}`}</p>;
        })}
        <p className="muted small">{t('vidAllFiles', { used: fileSize(d.all_bytes), all: fileSize(d.all_room) })}</p>
        <a className="small" href="#/admin/rules">{t('vidLimits')}</a>
      </section>
      <section className="card form">
        <h3>{t('vidClean')}</h3>
        <div className="row gap">
          {['all', 'posts', 'chats', 'stories'].map((key) => <button key={key} type="button" className={`btn small ${place === key ? 'primary' : ''}`} onClick={() => setPlace(key)}>{t(`vid_${key}`)}</button>)}
        </div>
        {AGES.map((days) => {
          const words = days ? t('vidOlder', { n: days }) : t('vidEvery');
          return (
            <div key={days} className="rule-row">
              <span className="grow">{words}</span>
              <button type="button" className="btn small danger" onClick={() => clean({ p_place: place, p_days: days }, `${words} (${t(`vid_${place}`)})`)}>{t('remove')}</button>
            </div>
          );
        })}
      </section>
      {d.people?.length > 0 && (
        <section className="card form">
          <h3>{t('vidPeople')}</h3>
          {d.people.map((p) => (
            <div key={p.id} className="rule-row">
              <span className="grow">{p.display_name} <span className="muted small">@{p.username} · {p.count}</span></span>
              <strong className="small">{fileSize(p.bytes)}</strong>
              <button type="button" className="icon-btn" aria-label={t('remove')} onClick={() => clean({ p_place: 'all', p_days: 0, p_person: p.id }, `@${p.username}`)}><Icon name="trash" size={16} /></button>
            </div>
          ))}
        </section>
      )}
      {d.biggest?.length > 0 && (
        <section className="card form">
          <h3>{t('vidBiggest')}</h3>
          {d.biggest.map((v) => (
            <div key={v.name} className="rule-row">
              <a className="grow" href={`#/p/${v.post_id}`}>{v.display_name} <span className="muted small">{videoClock(v.seconds)}</span></a>
              <strong className="small">{fileSize(v.bytes)}</strong>
              <button type="button" className="icon-btn" aria-label={t('remove')} onClick={() => clean({ p_place: 'posts', p_days: 0, p_name: v.name }, `@${v.username}`)}><Icon name="trash" size={16} /></button>
            </div>
          ))}
        </section>
      )}
    </>
  );
}
