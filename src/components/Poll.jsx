import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';
import { useT } from '../lib/i18n.jsx';
import { showError } from '../lib/feedback.jsx';
import { pollPercents, votedLocally } from '../lib/polls.js';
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
  const showResults = ended || poll.mine != null;
  const pct = pollPercents(poll.counts);
  const top = Math.max(...poll.counts);

  async function vote(i) {
    if (busy || ended) return;
    const choice = poll.mine === i ? null : i;
    const before = poll;
    setPoll(votedLocally(poll, choice));
    setBusy(true);
    const { data, error } = await supabase.rpc('vote_poll', { p_post: postId, p_choice: choice });
    setBusy(false);
    if (error) { setPoll(before); return showError(error); }
    if (data) setPoll(data);
  }

  return (
    <div className="poll" role="group" aria-label={t('pollLabel')}>
      {poll.options.map((o, i) => (
        <button key={i} type="button" className={`poll-choice ${poll.mine === i ? 'mine' : ''} ${showResults ? 'shown' : ''}`}
          disabled={ended} aria-pressed={poll.mine === i} onClick={() => vote(i)}>
          {showResults && <span className={`poll-bar ${poll.counts[i] === top && top > 0 ? 'top' : ''}`} style={{ width: `${pct[i]}%` }} />}
          <span className="poll-text">
            {poll.mine === i && <Icon name="checkCircle" size={16} />} {o}
          </span>
          {showResults && <span className="poll-pct">{t.num(pct[i])}%</span>}
        </button>
      ))}
      <p className="muted small">
        {t('pollVotes', { n: poll.total })} · {ended ? t('pollEnded') : timeLeft(t, poll.ends_at)}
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
