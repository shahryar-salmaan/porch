// Porch's small service worker: it only shows notifications and opens the
// right page when one is tapped. It doesn't cache anything.
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('notificationclick', (e) => {
  e.notification.close();
  const link = e.notification.data?.link || '#/';
  const profileId = e.notification.data?.profileId;
  e.waitUntil((async () => {
    const all = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    for (const c of all) {
      if ('focus' in c) {
        await c.focus();
        c.postMessage({ type: 'open', link, profileId });
        return;
      }
    }
    // A cold start must verify the profile before routing to a chat.
    await self.clients.openWindow(profileId ? `/#/notice/${profileId}/${encodeURIComponent(link)}` : '/');
  })());
});
