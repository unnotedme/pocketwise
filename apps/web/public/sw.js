/* Pocketwise service worker: browser notifications only (no offline caching of financial data). */
self.addEventListener('push', (event) => {
  let data = { title: 'Pocketwise', body: '', link: '/notifications', tag: undefined };
  try {
    data = { ...data, ...event.data.json() };
  } catch {
    /* keep defaults */
  }
  // Only app paths: never navigate somewhere a payload names outright.
  const link = typeof data.link === 'string' && data.link.startsWith('/') && !data.link.startsWith('//') ? data.link : '/notifications';
  event.waitUntil(
    self.registration.showNotification(data.title, {
      body: data.body,
      tag: data.tag,
      icon: '/icon.svg',
      data: { link },
    }),
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const url = new URL(event.notification.data?.link || '/notifications', self.location.origin).href;
  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((windows) => {
      for (const w of windows) {
        if (new URL(w.url).origin === self.location.origin && 'focus' in w) {
          w.navigate(url);
          return w.focus();
        }
      }
      return self.clients.openWindow(url);
    }),
  );
});
