import { useCallback, useEffect, useState } from 'react';
import { useApp } from '../lib/live.js';
import { useT } from '../lib/i18n.jsx';
import { loadMyChats } from '../lib/util.js';
import { HOME_PARTS, callName, greeting, homeChats, homeToday, readOff, saveOff } from '../lib/homePage.js';
import { useRows } from '../lib/apps/store.js';
import { happensOn } from '../lib/apps/planner.js';
import { clock, isoDay, showDay } from '../lib/apps/dates.js';
import { cityNow, nextPrayer, readCity, readShafi } from '../lib/apps/prayer.js';
import { startIn } from '../lib/apps/start.js';
import { untilText, useMinute } from './apps/Prayer.jsx';
import { Sheet } from './apps/Shared.jsx';
import { Avatar } from './Bits.jsx';
import { Icon } from './Icons.jsx';
import StoriesRow from './Stories.jsx';
import Birthdays from './Birthdays.jsx';

const LOOK = { tasks: ['circleCheck', '#2f80ed'], calendar: ['calendar', '#e5484d'], wallet: ['wallet', '#1fa35b'], prayer: ['prayer', '#0e8c8c'] };
const ADD = [['notes', '#/apps/notes/new', '#f5b700'], ['tasks', '#/apps/tasks', '#2f80ed'], ['calendar', '#/apps/calendar', '#e5484d'], ['wallet', '#/apps/wallet', '#1fa35b']];

/** Your own Home, the first of the pills: stories, who wrote, and the day in numbers. */
export default function MyHome({ onFeed }) {
  const t = useT();
  const { me } = useApp();
  const now = useMinute();
  const [off, setOff] = useState(() => readOff(me.id));
  const [choosing, setChoosing] = useState(false);
  const close = useCallback(() => setChoosing(false), []);
  const has = (part) => !off.includes(part);
  const flip = (part) => { const next = has(part) ? [...off, part] : off.filter((x) => x !== part); setOff(next); saveOff(me.id, next); };
  return (
    <>
      <div className="home-hello">
        <div className="grow">
          <h2>{t(greeting(new Date(now).getHours()), { name: callName(me.display_name) })}</h2>
          <p className="muted">{showDay(isoDay(new Date(now)), { weekday: 'long', day: 'numeric', month: 'long' }, t.lang)}</p>
        </div>
        <button type="button" className="icon-btn" aria-label={t('home_choose')} title={t('home_choose')} onClick={() => setChoosing(true)}><Icon name="settings" size={21} /></button>
      </div>
      {has('stories') && <StoriesRow />}
      <Birthdays />
      {has('chats') && <HomeChats />}
      {(has('today') || has('prayer')) && (
        <section className="home-card">
          <a className="home-title" href="#/apps/calendar"><h3>{t('home_today')}</h3><Icon name="chevron" size={18} /></a>
          {has('prayer') && <NextPrayer now={now} />}
          {has('today') && <Day now={now} />}
        </section>
      )}
      {has('add') && <div className="home-add">{ADD.map(([k, href, tint]) => <a key={k} href={href} style={{ '--tint': tint }} onClick={() => { if (k !== 'notes') startIn(k); }}><Icon name="plus" size={16} /> {t(`home_add_${k}`)}</a>)}</div>}
      <button type="button" className="home-card home-feed" onClick={onFeed}><span className="grow"><strong>{t('home_feed')}</strong><small>{t('home_feedHint')}</small></span><Icon name="chevron" size={18} /></button>
      {choosing && (
        <Sheet title={t('home_yours')} onClose={close}>
          <p className="muted small">{t('home_pick')}</p>
          {HOME_PARTS.map((p) => <label key={p} className="home-pick"><span className="grow"><strong>{t(`home_part_${p}`)}</strong><small>{t(`home_part_${p}_hint`)}</small></span><input type="checkbox" checked={has(p)} onChange={() => flip(p)} /></label>)}
        </Sheet>
      )}
    </>
  );
}

const Line = ({ app, children }) => <a className="home-line" href={`#/apps/${app}`} style={{ '--tint': LOOK[app][1] }}><i><Icon name={LOOK[app][0]} size={17} /></i><span>{children}</span></a>;

function NextPrayer({ now }) {
  const t = useT();
  const city = readCity(), there = cityNow(city.zone, now), next = nextPrayer(there, city, readShafi());
  return <Line app="prayer">{next.name} {untilText(next.start - there.wall, t)}</Line>;
}

function Day({ now }) {
  const t = useT();
  const { me } = useApp();
  const tasks = useRows('mini_tasks', me.id), events = useRows('mini_events', me.id), plans = useRows('wallet_plans', me.id);
  const today = isoDay(new Date(now)), d = new Date(now), hm = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
  const due = tasks.rows.filter((x) => !x.done && x.due_on && x.due_on <= today);
  const lines = homeToday(due.length, due.filter((x) => x.due_on < today).length, events.rows.filter((e) => happensOn(e, today)).map((e) => e.start_time), hm,
    plans.rows.filter((p) => p.kind === 'bill' && p.flow === 'expense' && !p.done && !p.auto && p.next_on && p.next_on <= today).length);
  if (!lines.length) return tasks.ready && events.ready && <a className="home-quiet" href="#/apps/tasks">{t('home_nothing')}</a>;
  return lines.map(([app, key, x]) => <Line key={app} app={app}>{t(key, { ...x, at: x.at ? clock(x.at) : '' })}</Line>);
}

function HomeChats() {
  const t = useT();
  const { me, chatVersion } = useApp();
  const [chats, setChats] = useState(null);
  useEffect(() => {
    let on = true;
    loadMyChats(`${me.id}:${chatVersion}`).then(({ data, error }) => { if (on && !error) setChats(data || []); });
    return () => { on = false; };
  }, [me.id, chatVersion]);
  const { news, more, recent } = homeChats(chats || []);
  const who = (c) => (c.kind === 'group' ? { id: null, display_name: c.name, avatar_url: c.avatar_url } : { id: c.other_id, display_name: c.other_nickname || c.other_name, avatar_url: c.other_avatar });
  return (
    <section className="home-card">
      <a className="home-title" href="#/chats"><h3>{t('chats')}</h3><Icon name="chevron" size={18} /></a>
      {news.map((c) => (
        <a key={c.id} className="home-line" href={`#/c/${c.id}`}>
          <Avatar profile={who(c)} size={42} />
          <span className="grow"><strong>{who(c).display_name}</strong><small>{t(Number(c.unread) === 1 ? 'home_newOne' : 'home_newMany', { n: c.unread })}</small></span>
          <span className="count">{t.num(c.unread)}</span>
        </a>
      ))}
      {more > 0 && <a className="home-quiet" href="#/chats">{t('home_more', { n: more })}</a>}
      {chats && !news.length && <a className="home-quiet" href="#/chats">{t(recent.length ? 'home_noNew' : 'home_sayHello')}</a>}
      {recent.length > 0 && <div className="home-recent">{recent.map((c) => <a key={c.id} href={`#/c/${c.id}`}><Avatar profile={who(c)} size={48} /><span>{callName(who(c).display_name)}</span></a>)}</div>}
    </section>
  );
}
