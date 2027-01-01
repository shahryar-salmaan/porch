import { WALLET_ICONS } from '../../lib/apps/walletIcons.js';

const iconOf = (emoji) => WALLET_ICONS[emoji.replaceAll('\uFE0F', '')];

/** Porch's icon for what is saved as an emoji; an emoji of somebody's own without an icon shows as it is. */
export function SmallSign({ emoji, size = 17, color }) {
  const paths = iconOf(emoji);
  if (!paths) return <span>{emoji}</span>;
  return (
    <svg className="icon" width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={1.9} strokeLinecap="round" strokeLinejoin="round" style={color && { color }} aria-hidden="true">
      {paths.map((d) => <path key={d} d={d} />)}
    </svg>
  );
}

/** A category's sign: its icon in white on its colour, an emoji of somebody's own on a pale one. */
export function WalletSign({ emoji, color, size = 40, faded }) {
  const own = !iconOf(emoji);
  return <span className="wallet-emoji" style={{ width: size, height: size, background: own ? `${color}33` : color, color: '#fff', opacity: faded ? 0.45 : undefined, fontSize: size * 0.5 }}><SmallSign emoji={emoji} size={Math.round(size * 0.54)} /></span>;
}
