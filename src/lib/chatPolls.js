// Polls in group chats (update 107): the message's words are the question, `poll` holds the choices and votes.
// Unlike polls on posts, everyone in the group sees who picked what.
export const POLL_MARK = '📊 '; // in front of the question, for the chat list and notifications
export const POLL_CHOICES_MAX = 10;

export const pollQuestion = (body) => (body.startsWith(POLL_MARK) ? body.slice(POLL_MARK.length) : body);

export const votersOf = (poll, choice) => Object.keys(poll.votes || {}).filter((id) => poll.votes[id].includes(choice));

/** What someone has picked after tapping a choice. */
export function tapped(poll, who, choice) {
  const now = poll.votes?.[who] || [];
  if (now.includes(choice)) return now.filter((c) => c !== choice);
  return poll.multi ? [...now, choice].sort((a, b) => a - b) : [choice];
}

export function withVote(poll, who, choices) {
  const votes = { ...poll.votes };
  if (choices.length) votes[who] = choices;
  else delete votes[who];
  return { ...poll, votes };
}

/** The choices ready to send, or null when the poll isn't finished. */
export function pollReady(question, choices) {
  const filled = choices.map((c) => c.trim()).filter(Boolean);
  const different = new Set(filled.map((c) => c.toLowerCase())).size === filled.length;
  return question.trim() && filled.length >= 2 && different ? filled : null;
}
