// A crash report in a form people can look at and pass on. The app does the same (CrashText.kt, same examples in both tests).

/** Without the long number of the build that stands in every line; it is said once at the end, it finds the place in the code. */
export function tidyCrash(text) {
  const id = /r8-map-id-([0-9a-f]{16,})/.exec(text)?.[1];
  if (!id) return text;
  return `${text.replace(/r8-map-id-[0-9a-f]{16,}/g, '').trimEnd()}\nBuild ${id.slice(0, 12)}`;
}

/** The part everyone can read: what went wrong, without the lines of code. Null when it isn't a crash. */
export function crashInShort(text) {
  if (!text.startsWith('Porch closed unexpectedly')) return null;
  const [, rest = ''] = text.split(/\n\n([\s\S]*)/);
  return rest.split('\n')[0].replace(/^Caused by: /, '').trim() || null;
}

/** What Copy and Share give away: the words and the phone, never who sent it. */
export const problemText = (p) => [tidyCrash(p.body), p.device && !p.body.startsWith('Porch closed unexpectedly') ? p.device : ''].filter(Boolean).join('\n\n');
