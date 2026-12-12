import { inject, onBeforeUnmount, onMounted, ref } from 'vue';

// Loads a page's record, then again every intervalMillis after each load finishes (0 loads it
// once), skipping loads while the page is hidden and catching up as soon as it's shown again.
// A failed refresh keeps the last record on screen: the next one tries again; a 404 or a 401
// stops it.
//
// A page that has just changed something hands the record it loaded afterwards to `set`. A
// refresh that was already under way, and may have read the state from before the change, is
// then dropped when it lands, instead of putting the old state back on screen.
//
// Each load reports to the footer (App.vue provides 'refresh'), which says when the page was
// last updated and how often it refreshes.
export function usePoll(load, intervalMillis = 0) {
  const data = ref(null);
  const error = ref(null);
  const refresh = inject('refresh', null);

  let timer = null;
  let stopped = false;
  let running = false;
  let generation = 0;

  const run = async () => {
    if (stopped || running) {
      return;
    }
    clearTimeout(timer);
    if (document.hidden && data.value !== null) {
      schedule();
      return;
    }
    running = true;
    const mine = generation;
    try {
      const loaded = await load();
      if (mine === generation) {
        data.value = loaded;
        error.value = null;
        if (refresh) {
          refresh.updatedAt = new Date();
        }
      }
    } catch (e) {
      error.value = e;
      // Nothing there (a user who has been deleted, say): asking again won't bring it back. And
      // a 401 means the browser's login prompt was cancelled: asking again would only raise it
      // again, every few seconds.
      if (e.status === 404 || e.status === 401) {
        stopped = true;
        if (refresh) {
          refresh.intervalMillis = 0;
        }
      }
    } finally {
      running = false;
    }
    schedule();
  };

  const schedule = () => {
    if (!stopped && intervalMillis > 0) {
      timer = setTimeout(run, intervalMillis);
    }
  };

  const onVisible = () => {
    if (!document.hidden) {
      run();
    }
  };

  onMounted(() => {
    if (refresh) {
      refresh.intervalMillis = intervalMillis;
      refresh.updatedAt = null;
    }
    document.addEventListener('visibilitychange', onVisible);
    run();
  });

  onBeforeUnmount(() => {
    stopped = true;
    clearTimeout(timer);
    document.removeEventListener('visibilitychange', onVisible);
  });

  const set = (value) => {
    generation++;
    data.value = value;
    error.value = null;
    if (refresh) {
      refresh.updatedAt = new Date();
    }
  };

  return { data, error, set };
}

// How often the pages refresh themselves.
export const PAGE_REFRESH_MILLIS = 10_000;
