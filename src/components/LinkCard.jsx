import { useEffect, useState } from 'react';
import { Globe } from 'lucide-react';
import { useT } from '../lib/i18n.jsx';
import { firstGroupLink } from '../lib/groupCard.js';
import { GroupCard } from './GroupCard.jsx';
import { firstLink, linkPreview, shortLink, siteOf, usefulTitle } from '../lib/linkPreview.js';

/**
 * A card for the first web link in the text: picture, title, short description and site.
 * `chat`: there from the first moment with the address, so a chat doesn't jump, and it keeps the
 * address when the page only shows a sign-in screen. In a post such a page gets no card.
 */
export function LinkCard({ text, chat = false }) {
  const t = useT();
  const url = firstLink(text);
  const [preview, setPreview] = useState(null);
  const [noPicture, setNoPicture] = useState(false);
  useEffect(() => {
    let live = true;
    setPreview(null);
    setNoPicture(false);
    if (url) linkPreview(url).then((p) => { if (live) setPreview(p); });
    return () => { live = false; };
  }, [url]);
  const title = usefulTitle(preview);
  const group = chat ? null : firstGroupLink(text);
  if (group) return <GroupCard group={group} post />;
  if (!url || (!title && !chat)) return null;
  const picture = title && !noPicture ? preview.image : null;
  return (
    <a className={`link-card ${chat ? 'in-chat' : ''}`} href={url} target="_blank" rel="noopener noreferrer nofollow ugc"
      onClick={(e) => e.stopPropagation()}>
      {picture && <img src={picture} alt="" loading="lazy" referrerPolicy="no-referrer" onError={() => setNoPicture(true)} />}
      <span className="link-card-body">
        {chat && !picture && <span className="link-card-tile" aria-hidden="true"><Globe size={20} /></span>}
        <span className="link-card-text">
          {!chat && preview.site && <span className="link-card-site">{preview.site}</span>}
          <span className="link-card-title">{title || shortLink(url, 60)}</span>
          {preview?.description && (picture || !chat) && <span className="link-card-desc">{preview.description}</span>}
          {chat && <span className="link-card-site">{title ? siteOf(url) : t('tapToOpen')}</span>}
        </span>
      </span>
    </a>
  );
}
