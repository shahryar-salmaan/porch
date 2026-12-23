import { useEffect, useState } from 'react';
import { supabase } from '../supabase.js';

// Only the reference is persisted. Refresh short-lived links while the message is mounted.
export function useAttachment(ref) {
  const [link, setLink] = useState(null);
  const privateFile = ref?.startsWith('chat-media/');
  useEffect(() => {
    if (!privateFile) return;
    let stopped = false, timer;
    async function sign() {
      const { data, error } = await supabase.storage.from('chat-media').createSignedUrl(ref.slice(11), 600);
      if (stopped) return;
      if (!error) setLink({ ref, url: data.signedUrl });
      timer = setTimeout(sign, error ? 30000 : 540000);
    }
    sign();
    return () => { stopped = true; clearTimeout(timer); };
  }, [ref, privateFile]);
  return privateFile ? (link?.ref === ref ? link.url : null) : ref;
}
