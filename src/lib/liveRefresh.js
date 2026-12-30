// Match CounterRefresh.changesScreens. Unknown kinds may include account or safety notices.
const social = new Set(['like', 'repost', 'comment', 'comment_reply', 'comment_reaction', 'message_reaction', 'mention']);

export function notificationRefresh(event, row) {
  return {
    screens: event === 'INSERT' && !social.has(row?.kind),
    list: (event !== 'UPDATE' || row?.read !== true) && row?.chat_id == null,
    unread: row?.chat_id == null,
  };
}

// Always pass the row to the conversation. Only suppress a list check when we
// positively know that no setting, membership or read mark changed.
export function receiptOnly(previous, row) {
  return !!previous && !!row && Object.keys(previous).length === Object.keys(row).length
    && Object.keys(row).every((key) => key === 'last_delivered_id' || previous[key] === row[key]);
}
