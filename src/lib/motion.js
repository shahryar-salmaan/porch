export const tilt = (delta, ms) => delta === 0 ? 0 : Math.max(-3, Math.min(3, -delta / Math.max(8, ms) * 1.8));
export const purchaseStep = (price, review, elapsed) =>
  !price || review || elapsed >= 700 ? 'buy' : 'review';
