// Pure helpers for the link-preview function, kept apart so they can be tested.

/** Is this address one a server must never be sent to (this machine, a home network, cloud metadata)? */
export function isPrivateAddress(ip: string): boolean {
  const v4 = ip.match(/^(\d+)\.(\d+)\.(\d+)\.(\d+)$/);
  if (v4) {
    const [a, b] = [Number(v4[1]), Number(v4[2])];
    return a === 0 || a === 10 || a === 127 || a >= 224 ||
      (a === 100 && b >= 64 && b <= 127) || (a === 169 && b === 254) ||
      (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168) ||
      (a === 192 && b === 0) || (a === 198 && (b === 18 || b === 19));
  }
  const x = ip.toLowerCase().replace(/^\[|\]$/g, "");
  if (!x.includes(":")) return true;                     // not an address we understand: refuse
  const mapped = x.match(/^::ffff:(\d+\.\d+\.\d+\.\d+)$/);
  if (mapped) return isPrivateAddress(mapped[1]);
  return x === "::" || x === "::1" || /^f[cd]/.test(x) || /^fe[89ab]/.test(x) || /^ff/.test(x) || x.startsWith("64:ff9b:") || x.startsWith("2001:db8");
}

/** The link tidied for keeping, or null if it may not be fetched at all. */
export function cleanUrl(raw: string): string | null {
  let u: URL;
  try { u = new URL(raw); } catch { return null; }
  if (u.protocol !== "https:" && u.protocol !== "http:") return null;
  if (u.username || u.password) return null;
  if (u.port && u.port !== "80" && u.port !== "443") return null;
  const host = u.hostname.toLowerCase();
  if (!host.includes(".") || host.endsWith(".local") || host.endsWith(".internal") || host === "localhost") return null;
  if (/^[\d.]+$/.test(host) || host.startsWith("[")) {
    if (isPrivateAddress(host)) return null;
  }
  u.hash = "";
  const s = u.toString();
  return s.length <= 2000 ? s : null;
}

const ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " " };
function decode(s: string): string {
  return s.replace(/&(#x[0-9a-f]+|#\d+|\w+);/gi, (m, e: string) => {
    if (e[0] === "#") {
      const n = e[1].toLowerCase() === "x" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10);
      return n > 0 && n < 0x110000 ? String.fromCodePoint(n) : "";
    }
    return ENTITIES[e.toLowerCase()] ?? m;
  }).replace(/\s+/g, " ").trim();
}

function attr(tag: string, name: string): string | null {
  const m = tag.match(new RegExp(`\\b${name}\\s*=\\s*("([^"]*)"|'([^']*)'|([^\\s>]+))`, "i"));
  return m ? (m[2] ?? m[3] ?? m[4] ?? "") : null;
}

export type Preview = { ok: boolean; title: string | null; description: string | null; image: string | null; site: string | null };

/** Title, description, picture and site name from a page's <head>. */
export function parsePreview(html: string, pageUrl: string): Preview {
  const head = html.slice(0, 300_000);
  const meta: Record<string, string> = {};
  for (const m of head.matchAll(/<meta\b[^>]*>/gi)) {
    const key = (attr(m[0], "property") ?? attr(m[0], "name") ?? "").toLowerCase();
    const content = attr(m[0], "content");
    if (key && content != null && !(key in meta)) meta[key] = decode(content);
  }
  const titleTag = head.match(/<title[^>]*>([^<]{1,500})<\/title>/i)?.[1];
  const title = (meta["og:title"] || meta["twitter:title"] || (titleTag ? decode(titleTag) : "")).slice(0, 300) || null;
  const description = (meta["og:description"] || meta["twitter:description"] || meta["description"] || "").slice(0, 500) || null;
  let image: string | null = null;
  const rawImage = meta["og:image:secure_url"] || meta["og:image"] || meta["twitter:image"] || meta["twitter:image:src"];
  if (rawImage) {
    try {
      const u = new URL(rawImage, pageUrl);
      if (u.protocol === "http:") u.protocol = "https:";
      if (u.protocol === "https:" && cleanUrl(u.toString())) image = u.toString().slice(0, 2000);
    } catch { /* no picture */ }
  }
  let site = meta["og:site_name"] || null;
  if (!site) { try { site = new URL(pageUrl).hostname.replace(/^www\./, ""); } catch { site = null; } }
  return { ok: Boolean(title), title, description, image, site: site ? site.slice(0, 100) : null };
}
