/*
 * PowerPoint viewer: renders the .pptx with pptx-renderer as white slides stacked down the screen, fitted
 * to its width. Slides are drawn as they come near the screen (and dropped when far away), so long decks
 * stay light. Restores the reading position and reports the slide under the middle of the screen, like
 * the Word page. Search runs over the renderer's own text index, so it finds text on slides not drawn yet.
 */
'use strict';

(async function () {
  const C = window.Caden;
  const config = C.config;
  const gap = +config.pageGap || 12;
  const deck = document.getElementById('deck');
  const container = document.getElementById('slides');
  document.documentElement.style.setProperty('--page-gap', gap + 'px');

  /** Big decks parse slide contents on demand instead of all at once. */
  const LAZY_BYTES = 8 * 1024 * 1024;

  let viewer = null;
  let items = [];
  let tops = [];
  let heights = [];
  let lastPosition = null;
  let pendingRestore = null;
  let frame = 0;
  let trailing = 0;
  let lastSent = 0;
  let lastPage = -1;
  const search = { query: '', results: [], index: -1, highlight: null, generation: 0 };

  // A tap shows or hides Caden's top bar. Links on slides don't navigate the viewer away.
  document.addEventListener('click', function (event) {
    const link = event.target.closest ? event.target.closest('a[href]') : null;
    if (link) {
      event.preventDefault();
      return;
    }
    if (items.length) C.post({ type: 'tap' });
  });

  try {
    const bytes = await C.fetchDocument();
    if (C.isCfb(bytes)) throw new C.Error(C.hasEncryptedPackage(bytes) ? 'password' : 'unsupported');
    if (!C.isZip(bytes)) throw new C.Error('corrupt');
    const lazy = bytes.length > LAZY_BYTES;
    viewer = new CadenPptx.PptxViewer(container, {
      fitMode: 'contain',
      zipLimits: CadenPptx.RECOMMENDED_ZIP_LIMITS,
      // Links to pictures or videos on the web can't load here anyway.
      externalMedia: 'block',
      lazyMedia: lazy,
      lazySlides: lazy,
    });
    viewer.addEventListener('renderstart', function () {
      // The renderer redraws every slide when the width changes; come back to the same spot after.
      if (items.length && !pendingRestore) pendingRestore = lastPosition;
    });
    viewer.addEventListener('rendercomplete', function () {
      if (!items.length) return;
      collect();
      if (pendingRestore) {
        scrollToPosition(pendingRestore);
        pendingRestore = null;
      }
      send();
    });
    await viewer.open(bytes, {
      renderMode: 'list',
      listOptions: { windowed: true, initialSlides: 3, batchSize: 4, overscanViewport: 1.5 },
    });
  } catch (e) {
    C.fail(e, reasonFor(e));
    return;
  }

  collect();
  if (!items.length) {
    C.fail(new C.Error('corrupt'));
    return;
  }
  scrollToPosition(config.restore);
  lastPosition = topPosition();
  C.post({ type: 'loaded', pages: items.length });
  send();

  window.addEventListener('scroll', onScroll, { passive: true });
  if (window.visualViewport) window.visualViewport.addEventListener('scroll', onScroll);
  window.addEventListener('resize', function () { measure(); });
  C.onInsets(function () {
    // The deck's padding changes its width; the renderer notices and redraws (see rendercomplete).
    pendingRestore = lastPosition;
  });
  if (window.ResizeObserver) new ResizeObserver(measure).observe(container);

  window.Caden.search = runSearch;
  window.Caden.searchStep = function (forward) {
    const total = search.results.length;
    if (!total) return;
    showMatch((search.index + (forward ? 1 : -1) + total) % total);
  };

  /** The renderer's errors, as the reasons Kotlin knows. */
  function reasonFor(error) {
    const message = String((error && error.message) || error);
    if (/encrypt|password/i.test(message)) return 'password';
    if (/limit|too (large|many|big)|exceed/i.test(message)) return 'toolarge';
    return 'corrupt';
  }

  /** The slide boxes, in order (they stay in place while slides are drawn and dropped). */
  function collect() {
    items = Array.prototype.slice.call(container.querySelectorAll(':scope > [data-slide-index]'));
    measure();
  }

  /** Each slide's top and height in document pixels. */
  function measure() {
    const y = window.scrollY;
    tops = new Array(items.length);
    heights = new Array(items.length);
    for (let i = 0; i < items.length; i++) {
      const rect = items[i].getBoundingClientRect();
      tops[i] = rect.top + y;
      heights[i] = rect.height;
    }
  }

  function viewport() {
    const vv = window.visualViewport;
    if (vv) return { top: vv.pageTop, height: vv.height, scale: vv.scale || 1 };
    return { top: window.scrollY, height: window.innerHeight, scale: 1 };
  }

  function pageAt(y) {
    let lo = 0;
    let hi = items.length - 1;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (tops[mid] <= y) lo = mid; else hi = mid - 1;
    }
    return lo;
  }

  function centerPage() {
    const v = viewport();
    if (v.top <= 1) return 0;
    if (v.top + v.height >= document.documentElement.scrollHeight - 1) return items.length - 1;
    return pageAt(v.top + v.height / 2);
  }

  function topPosition() {
    const v = viewport();
    const y = v.top + C.insets.top / v.scale;
    const page = pageAt(y);
    const fraction = heights[page] > 0 ? Math.min(1, Math.max(0, (y - tops[page]) / heights[page])) : 0;
    return { page: page, fraction: fraction };
  }

  function scrollToPosition(position) {
    if (!position || !items.length) return;
    const page = Math.min(Math.max(0, position.page | 0), items.length - 1);
    const fraction = +position.fraction || 0;
    const y = tops[page] + fraction * heights[page] - C.insets.top - (fraction > 0 ? 0 : gap);
    window.scrollTo(0, Math.max(0, y));
  }

  function onScroll() {
    if (frame) return;
    frame = requestAnimationFrame(function () {
      frame = 0;
      const page = centerPage();
      if (page !== lastPage || Date.now() - lastSent >= 120) send();
      clearTimeout(trailing);
      trailing = setTimeout(send, 150);
    });
  }

  function send() {
    if (!items.length) return;
    const page = centerPage();
    const top = topPosition();
    lastPage = page;
    lastSent = Date.now();
    lastPosition = top;
    C.post({ type: 'scroll', page: page, top: top.page, fraction: top.fraction });
  }

  function runSearch(query) {
    const generation = ++search.generation;
    clearHighlight();
    search.query = query || '';
    search.results = [];
    search.index = -1;
    if (search.query.trim()) {
      try {
        search.results = viewer.searchText(search.query, { snippetRadius: 0 });
      } catch (e) {
        search.results = [];
      }
    }
    if (!search.results.length) {
      reportSearch();
      return;
    }
    // Start from the slide being read.
    const from = centerPage();
    let first = search.results.findIndex(function (r) { return r.slideIndex >= from; });
    if (first < 0) first = 0;
    if (generation === search.generation) showMatch(first);
  }

  async function showMatch(index) {
    const generation = search.generation;
    search.index = index;
    reportSearch();
    clearHighlight();
    const colors = config.colors || {};
    try {
      const handle = await viewer.highlightSearchResult(search.results[index], {
        backgroundColor: colors.searchHitCurrent,
        borderColor: 'transparent',
        borderRadius: 4,
        padding: 4,
        scrollIntoView: { block: 'center' },
      });
      if (generation !== search.generation || search.index !== index) {
        if (handle) handle.dispose();
        return;
      }
      search.highlight = handle;
    } catch (e) {
      // The slide failed to draw; the count still stands.
    }
  }

  function clearHighlight() {
    if (search.highlight) search.highlight.dispose();
    search.highlight = null;
  }

  function reportSearch() {
    C.post({ type: 'search', current: search.index, total: search.results.length, capped: false });
  }
})();
