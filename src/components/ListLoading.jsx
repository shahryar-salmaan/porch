import { useT } from '../lib/i18n.jsx';

// A list that is on its way: grey rows, softly pulsing, instead of the word "Loading". The Android app does the same.
export default function ListLoading({ rows = 4 }) {
  const t = useT();
  return (
    <div className="list-loading" role="status" aria-busy="true" aria-label={t('loading')}>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="skel-chat"><span className="skel skel-circle" /><span className="skel skel-line" style={{ width: `${[52, 38, 60, 45][i % 4]}%` }} /></div>
      ))}
    </div>
  );
}
