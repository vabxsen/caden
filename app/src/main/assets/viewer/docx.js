/*
 * Word viewer: renders the .docx with docx-preview as white pages, scales them to the screen width,
 * restores the reading position, and reports the page under the middle of the screen while scrolling.
 */
'use strict';

(async function () {
  const C = window.Caden;
  const config = C.config;
  const gap = +config.pageGap || 12;
  const container = document.getElementById('document');
  document.documentElement.style.setProperty('--page-gap', gap + 'px');

  let wrapper = null;
  let pages = [];
  let tops = [];
  let heights = [];
  let layoutWidth = 0;
  let lastPosition = null;
  // Declared before the first await, like everything else the code below uses.
  let frame = 0;
  let trailing = 0;
  let lastSent = 0;
  let lastPage = -1;

  // A tap shows or hides Caden's top bar. Links inside the document don't navigate the viewer away;
  // in-page links (#bookmark, a table of contents) still scroll.
  document.addEventListener('click', function (event) {
    const link = event.target.closest ? event.target.closest('a[href]') : null;
    if (link) {
      if ((link.getAttribute('href') || '').charAt(0) !== '#') event.preventDefault();
      return;
    }
    if (pages.length) C.post({ type: 'tap' });
  });

  try {
    const bytes = await C.fetchDocument();
    if (C.isCfb(bytes)) throw new C.Error(C.hasEncryptedPackage(bytes) ? 'password' : 'unsupported');
    if (!C.isZip(bytes)) throw new C.Error('corrupt');
    await docx.renderAsync(bytes, container, null, {
      inWrapper: true,
      breakPages: true,
      ignoreLastRenderedPageBreak: false,
      // Embedded HTML chunks would need frames; comments aren't part of the reading view.
      renderAltChunks: false,
      renderComments: false,
      useBase64URL: false,
      experimental: false,
    });
  } catch (e) {
    C.fail(e, 'corrupt');
    return;
  }

  wrapper = container.querySelector('.docx-wrapper');
  pages = Array.prototype.slice.call(container.querySelectorAll('.docx-wrapper > section.docx'));
  if (!wrapper || !pages.length) {
    C.fail(new C.Error('corrupt'));
    return;
  }

  // Embedded fonts change line breaks, so lay out after they load (but don't wait forever).
  try {
    await Promise.race([document.fonts.ready, wait(1500)]);
  } catch (e) {
    // Fonts are a nicety.
  }
  fit();
  scrollToPosition(config.restore);
  lastPosition = topPosition();
  C.post({ type: 'loaded', pages: pages.length });
  send();

  window.addEventListener('scroll', onScroll, { passive: true });
  if (window.visualViewport) window.visualViewport.addEventListener('scroll', onScroll);
  window.addEventListener('resize', onResize);
  C.onInsets(function () {
    const position = lastPosition;
    fit();
    scrollToPosition(position);
  });
  // Images and late fonts can still change page heights.
  if (window.ResizeObserver) new ResizeObserver(measure).observe(wrapper);

  function wait(ms) {
    return new Promise(function (resolve) { setTimeout(resolve, ms); });
  }

  /** The width of the screen in CSS pixels, before any pinch zoom. */
  function screenWidth() {
    const width = document.documentElement.clientWidth;
    const vv = window.visualViewport;
    // Before the pages are scaled, the browser can widen the layout to fit them; the visible width is the truth.
    return vv ? Math.min(width, Math.round(vv.width * vv.scale)) : width;
  }

  /** Scales the pages so the widest one fills the width between the insets (pinch zoom goes further). */
  function fit() {
    const available = screenWidth() - C.insets.left - C.insets.right;
    wrapper.style.zoom = '1';
    let widest = 0;
    for (let i = 0; i < pages.length; i++) widest = Math.max(widest, pages[i].offsetWidth);
    const zoom = widest > 0 && available > 0 ? available / widest : 1;
    wrapper.style.zoom = String(zoom);
    // The gap between pages is in screen pixels, so it is divided by the zoom it sits inside.
    document.documentElement.style.setProperty('--page-gap-zoomed', (gap / zoom) + 'px');
    layoutWidth = screenWidth();
    measure();
  }

  /** Each page's top and height in document pixels. */
  function measure() {
    const y = window.scrollY;
    tops = new Array(pages.length);
    heights = new Array(pages.length);
    for (let i = 0; i < pages.length; i++) {
      const rect = pages[i].getBoundingClientRect();
      tops[i] = rect.top + y;
      heights[i] = rect.height;
    }
  }

  /** The visible area, including pinch zoom. */
  function viewport() {
    const vv = window.visualViewport;
    if (vv) return { top: vv.pageTop, height: vv.height, scale: vv.scale || 1 };
    return { top: window.scrollY, height: window.innerHeight, scale: 1 };
  }

  /** The last page that starts at or above [y]. */
  function pageAt(y) {
    let lo = 0;
    let hi = pages.length - 1;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (tops[mid] <= y) lo = mid; else hi = mid - 1;
    }
    return lo;
  }

  /** The page under the middle of the screen; the first or last page at either end, like the PDF viewer. */
  function centerPage() {
    const v = viewport();
    if (v.top <= 1) return 0;
    if (v.top + v.height >= document.documentElement.scrollHeight - 1) return pages.length - 1;
    return pageAt(v.top + v.height / 2);
  }

  /** The page at the top of the reading area (just under the top bar) and how far into it, 0 to 1. */
  function topPosition() {
    const v = viewport();
    const y = v.top + C.insets.top / v.scale;
    const page = pageAt(y);
    const fraction = heights[page] > 0 ? Math.min(1, Math.max(0, (y - tops[page]) / heights[page])) : 0;
    return { page: page, fraction: fraction };
  }

  function scrollToPosition(position) {
    if (!position || !pages.length) return;
    const page = Math.min(Math.max(0, position.page | 0), pages.length - 1);
    const fraction = +position.fraction || 0;
    // A page start sits one gap below the top bar, like the first page does.
    const y = tops[page] + fraction * heights[page] - C.insets.top - (fraction > 0 ? 0 : gap);
    window.scrollTo(0, Math.max(0, y));
  }

  function onScroll() {
    if (frame) return;
    frame = requestAnimationFrame(function () {
      frame = 0;
      const page = centerPage();
      if (page !== lastPage || Date.now() - lastSent >= 120) send();
      // One more report once scrolling settles, so the saved spot is exact.
      clearTimeout(trailing);
      trailing = setTimeout(send, 150);
    });
  }

  function send() {
    const page = centerPage();
    const top = topPosition();
    lastPage = page;
    lastSent = Date.now();
    lastPosition = top;
    C.post({ type: 'scroll', page: page, top: top.page, fraction: top.fraction });
  }

  function onResize() {
    // Height-only changes (the keyboard, the system bars) keep the same layout.
    if (screenWidth() === layoutWidth) {
      measure();
      return;
    }
    const position = lastPosition;
    fit();
    scrollToPosition(position);
    send();
  }
})();
