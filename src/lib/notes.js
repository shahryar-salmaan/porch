// How a reply to a note is written in a message: a first line naming the note,
// then the reply. This is stored text that both apps read, so it stays in English
// (what people see comes from i18n). Older versions wrote `Re your note "…": …`.
const NEW = /^Replied to your note: \u201c([\s\S]*?)\u201d\n([\s\S]+)$/;
const OLD = /^Re your note "([\s\S]*?)": ([\s\S]+)$/;

export function writeNoteReply(note, reply) {
  return `Replied to your note: \u201c${note.trim()}\u201d\n${reply.trim()}`;
}

export function parseNoteReply(body) {
  if (!body) return null;
  const g = NEW.exec(body) || OLD.exec(body);
  return g ? { note: g[1], reply: g[2] } : null;
}
