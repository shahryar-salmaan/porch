import { useEffect, useState } from 'react';
import { useApp } from './live.js';
import { supabase } from '../supabase.js';
import { giftFriends } from './giftRequests.js';

// Realtime can replace the friends Set with the same IDs. Only restart for a different list.
export function useGiftFriends(enabled, fields) {
  const { rel, refreshRel } = useApp();
  const ids = enabled && rel.loaded ? [...rel.friends].slice(0, 1000).join(',') : null;
  const [round, setRound] = useState(0);
  const [state, setState] = useState(null);
  useEffect(() => {
    if (ids === null) return;
    const controller = new AbortController();
    const read = (part, signal) => supabase.from('profiles').select(fields).in('id', part).abortSignal(signal);
    giftFriends(ids ? ids.split(',') : [], read, controller.signal).then(
      rows => { if (!controller.signal.aborted) setState({ ids, round, rows }); },
      error => { if (!controller.signal.aborted) setState({ ids, round, error }); },
    );
    return () => controller.abort();
  }, [ids, fields, round]);
  const current = state?.ids === ids && state.round === round ? state : null;
  return {
    rows: current?.rows,
    error: enabled && (rel.error || current?.error),
    retry: rel.error ? refreshRel : () => setRound(n => n + 1),
  };
}
