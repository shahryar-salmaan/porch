// A failed save requires a fresh look, but reading between writes would undo later taps.
export function styleQueue() {
  let tail = Promise.resolve();
  let pending = 0;
  let version = 0;
  let refresh = false;
  return {
    beginRead() {
      const start = ++version;
      return () => pending === 0 && version === start;
    },
    save(write, failed, reload) {
      version++;
      pending++;
      tail = tail.then(async () => {
        try {
          const { error } = await write();
          if (error) throw error;
        } catch (error) {
          refresh = true;
          failed(error);
        } finally {
          pending--;
          if (!pending && refresh) {
            refresh = false;
            // Don't hold up new writes while fetching. beginRead fences off stale results.
            reload();
          }
        }
      });
      return tail;
    },
  };
}
