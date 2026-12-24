// Friendship streaks: days in a row you both wrote in a one-to-one chat (database update 064).
import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useApp } from './live.js';
import { useT } from './i18n.jsx';
import { viewAs } from './viewAs.js';

const AGAIN = 2 * 60_000; // they hardly ever change: not asked for with every message
let memory = { owner: null, at: 0, byChat: {} };

export function useStreaks() {
  const { me, chatVersion } = useApp();
  const [byChat, setByChat] = useState(memory.owner === me.id ? memory.byChat : {});
  useEffect(() => {
    if (viewAs || (memory.owner === me.id && Date.now() - memory.at < AGAIN)) return undefined;
    let active = true;
    memory = { owner: me.id, at: Date.now(), byChat: memory.owner === me.id ? memory.byChat : {} };
    supabase.rpc('my_streaks').then(({ data }) => {
      if (!data) return;
      const next = Object.fromEntries(data.map((s) => [s.chat_id, s]));
      if (memory.owner === me.id) memory.byChat = next;
      if (active) setByChat(next);
    });
    return () => { active = false; };
  }, [me.id, chatVersion]);
  return byChat;
}

/** 🔥 and the days; ⌛ after 8 pm when you haven't both written today. */
export function StreakDays({ streak }) {
  const t = useT();
  if (!streak) return null;
  const hour = Number(new Intl.DateTimeFormat('en-GB', { timeZone: 'Asia/Dhaka', hour: '2-digit', hourCycle: 'h23' }).format(new Date()));
  const ending = !streak.today_done && hour >= 20;
  const words = t(ending ? 'streakEnding' : 'streakDays', { n: streak.days });
  return <span className="streak-days" title={words} aria-label={words}>{ending ? '⌛' : '🔥'}{streak.days}</span>;
}
