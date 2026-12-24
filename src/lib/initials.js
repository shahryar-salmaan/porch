/** The letters shown when there is no picture: "Nadia 🔥 Rahman" is NR. A name with only emoji shows its first one. The same as Names.kt. */
export function initialsOf(name, most = 2) {
  const words = (name || '').trim().split(/\s+/).filter(Boolean);
  const letters = words.filter((w) => /^[\p{L}\p{N}]/u.test(w)).slice(0, most).map((w) => [...w][0].toUpperCase()).join('');
  return letters || (words[0] ? [...words[0]][0] : '?');
}
