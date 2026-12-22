import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError, ask } from '../lib/feedback.jsx';
import { pollShown, tappedLocally, chosenOf } from '../lib/polls.js';
import { Icon } from './Icons.jsx';

// A poll inside a post. Tap a choice to vote, tap it again to take the vote back.
// Votes are private: everyone sees only the counts.
export default function Poll({ postId, poll: start }) {
  const t = useT();
  const [poll, setPoll] = useState(start);
  const [busy, setBusy] = useState(false);
  useEffect(() => setPoll(start), [start]);
  if (!poll?.options) return null;

  const ended = poll.ended || new Date(poll.ends_at) <= new Date();
  const chosen = chosenOf(poll);
  const showResults = ended || chosen.length > 0;
  const pct = pollShown(poll);
  const top = Math.max(...poll.counts);

  async function vote(i) {
    if (busy || ended) return;
    const choice = poll.multi ? i : poll.mine === i ? null : i;
    const before = poll;
    setPoll(tappedLocally(poll, i));
    setBusy(true);
    const { data, error } = await supabase.rpc('vote_poll', { p_post: postId, p_choice: choice });
    setBusy(false);
    if (error) { setPoll(before); return showError(error); }
    if (data) setPoll(data);
  }

  async function endNow() {
    if (!(await ask(t('pollEndConfirm'), { confirm: t('pollEnd') }))) return;
    const { data, error } = await supabase.rpc('end_poll', { p_post: postId });
    if (error) return showError(error);
    if (data) setPoll(data);
  }

  return (
    <div className="poll" role="group" aria-label={t('pollLabel')}>
      {poll.options.map((o, i) => (
        <button key={i} type="button" className={`poll-choice ${chosen.includes(i) ? 'mine' : ''} ${showResults ? 'shown' : ''}`}
          disabled={ended} aria-pressed={chosen.includes(i)} onClick={() => vote(i)}>
          {showResults && <span className={`poll-bar ${poll.counts[i] === top && top > 0 ? 'top' : ''}`} style={{ width: `${pct[i]}%` }} />}
          <span className="poll-text">
            {chosen.includes(i) && <Icon name="checkCircle" size={16} />} {o}
          </span>
          {showResults && <span className="poll-pct">{t.num(pct[i])}%</span>}
        </button>
      ))}
      <p className="muted small row between">
        <span>
          {poll.multi ? t('pollPeople', { n: poll.total }) : t('pollVotes', { n: poll.total })}
          {poll.multi && <> · {t('pollPickSeveral')}</>} · {ended ? t('pollEnded') : timeLeft(t, poll.ends_at)}
        </span>
        {poll.is_author && !ended && <button type="button" className="link-btn small" onClick={endNow}>{t('pollEnd')}</button>}
      </p>
    </div>
  );
}

function timeLeft(t, iso) {
  const s = Math.max(0, (new Date(iso).getTime() - Date.now()) / 1000);
  if (s < 3600) return t('pollLeftMinutes', { n: Math.max(1, Math.ceil(s / 60)) });
  if (s < 86400) return t('pollLeftHours', { n: Math.ceil(s / 3600) });
  return t('pollLeftDays', { n: Math.ceil(s / 86400) });
}
