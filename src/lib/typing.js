// Who is typing, in words. The app says the same (`typingWords` in Typing.kt).
export function typingWords(names, t) {
  if (names.length === 0) return '';
  if (names.length === 1) return t('typing1', { a: names[0] });
  if (names.length === 2) return t('typing2', { a: names[0], b: names[1] });
  return t('typingN', { a: names[0], n: names.length - 1 });
}

/** The dots carry on the last message: the same person, alone, wrote it within the last five minutes. */
export const dotsFollow = (newest, ids, now) => Boolean(newest && newest.kind !== 'system' && ids.length === 1 && ids[0] === newest.sender_id
  && now - new Date(newest.created_at) < 5 * 60000);
