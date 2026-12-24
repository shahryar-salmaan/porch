// While a chat loads for the first time: the outline of a conversation, softly pulsing.
export default function ChatSkeleton({ label }) {
  const rows = [['', 62], ['mine', 44], ['mine', 70], ['', 38], ['', 56], ['mine', 50]];
  return (
    <div className="chat chat-skeleton" aria-busy="true" aria-label={label}>
      <div className="chat-head"><span className="skel skel-circle" /><span className="skel skel-line" style={{ width: 120 }} /></div>
      <div className="skel-msgs">
        {rows.map(([side, w], i) => <div key={i} className={`skel-row ${side}`}><span className="skel skel-bubble" style={{ width: `${w}%` }} /></div>)}
      </div>
    </div>
  );
}

