import { useEffect, useState } from 'react';
import { firstLink, linkPreview } from '../lib/linkPreview.js';

/** A card for the first web link in the text: picture, title, short description and site. */
export function LinkCard({ text, compact = false }) {
  const url = firstLink(text);
  const [preview, setPreview] = useState(null);
  useEffect(() => {
    let live = true;
    setPreview(null);
    if (url) linkPreview(url).then((p) => { if (live) setPreview(p); });
    return () => { live = false; };
  }, [url]);
  if (!url || !preview) return null;
  return (
    <a className={`link-card ${compact ? 'compact' : ''}`} href={url} target="_blank" rel="noopener noreferrer nofollow ugc"
      onClick={(e) => e.stopPropagation()}>
      {preview.image && <img src={preview.image} alt="" loading="lazy" referrerPolicy="no-referrer" onError={(e) => { e.currentTarget.style.display = 'none'; }} />}
      <span className="link-card-text">
        {preview.site && <span className="link-card-site">{preview.site}</span>}
        <span className="link-card-title">{preview.title}</span>
        {preview.description && !compact && <span className="link-card-desc">{preview.description}</span>}
      </span>
    </a>
  );
}
