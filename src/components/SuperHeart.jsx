// The super heart's own sign on a notification: the flowing heart with two sparkles (the app draws the same: `SuperHeart` in StoryHearts.kt).
const HEART = 'M2 9.5a5.5 5.5 0 0 1 9.591-3.676.56.56 0 0 0 .818 0A5.49 5.49 0 0 1 22 9.5c0 2.29-1.5 4-3 5.5l-5.492 5.313a2 2 0 0 1-3 .019L5 15c-1.5-1.5-3-3.2-3-5.5Z';
const spark = (x, y, r) => `M${x} ${y - r}Q${x} ${y} ${x + r} ${y}Q${x} ${y} ${x} ${y + r}Q${x} ${y} ${x - r} ${y}Q${x} ${y} ${x} ${y - r}Z`;

export function SuperHeart() {
  return (
    <svg className="note-super" viewBox="0 0 30 30" width="32" height="32" aria-hidden="true">
      <defs><linearGradient id="super-heart" x1="3" y1="3" x2="21" y2="21" gradientUnits="userSpaceOnUse"><stop stopColor="#ffa63d" /><stop offset=".5" stopColor="#ff3d7f" /><stop offset="1" stopColor="#9b4dff" /></linearGradient></defs>
      <path d={HEART} transform="translate(-.5 2) scale(1.1667)" fill="var(--bg)" />
      <path d={HEART} transform="translate(2.5 5) scale(.9167)" fill="url(#super-heart)" />
      <path d={spark(24.5, 6.5, 6.5)} fill="var(--bg)" /><path d={spark(24.5, 6.5, 5)} fill="#ffd21f" />
      <path d={spark(4.5, 24.5, 4.6)} fill="var(--bg)" /><path d={spark(4.5, 24.5, 3.4)} fill="#ffd21f" />
    </svg>
  );
}
