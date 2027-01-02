// A song on a note, a post or a story (database update 212): which one it is, never the sound. Apple's rules for its
// 30-second previews: played straight from Apple and never kept, never under a video, with a link to the song.
// The Android app does the same (Songs.kt, same examples in both tests).

/** The words a song alone gets from the database, so older apps show something (public.song_words). */
export const songWords = (s, most) => [...`🎵 ${s.title} · ${s.artist}`].slice(0, most).join('');
/** `text` is nothing but those words: the song's card says it better. */
export const songOnly = (text, s) => Boolean(s && text?.trim() && [60, 220].some((n) => songWords(s, n).trim() === text.trim()));
export const songAddress = (typed) => `https://itunes.apple.com/search?${new URLSearchParams({ media: 'music', entity: 'song', limit: 30, country: 'us', term: typed.trim().slice(0, 80) })}`;

/** Apple's answer as songs: only those with a preview, each once. */
export function readSongs(answer) {
  const seen = new Set();
  return (Array.isArray(answer?.results) ? answer.results : []).map((o) => ({
    id: String(o.trackId || ''), title: (o.trackName || '').trim().slice(0, 100), artist: (o.artistName || '').trim().slice(0, 100),
    cover: (o.artworkUrl100 || '').replace('100x100bb', '300x300bb'), clip: o.previewUrl || '', link: o.trackViewUrl || '',
  })).filter((s) => {
    const same = `${s.title}\n${s.artist}`.toLowerCase();
    if (Object.values(s).some((v) => !v) || seen.has(same)) return false;
    return seen.add(same);
  });
}

/** Apple is asked straight from the browser; it allows about 20 questions a minute. */
export async function findSongs(typed, signal) {
  const r = await fetch(songAddress(typed), { signal, referrerPolicy: 'no-referrer' });
  if (r.status === 403 || r.status === 429) throw new Error('songs_busy');
  if (!r.ok) throw new Error('Failed to fetch');
  return readSongs(await r.json());
}
