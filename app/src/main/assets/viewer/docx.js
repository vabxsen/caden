/*
 * Word viewer: renders the .docx with docx-preview as white pages, scales them to the screen width,
 * restores the reading position, and reports the page under the middle of the screen while scrolling.
 * Headings (Heading 1 to 9 and other outline-level styles) make the table of contents.
 */
'use strict';

(async function () {
  const C = window.Caden;
  /** CSS pixels in an inch, for paper sizes. */
  const CSS_PX_PER_INCH = 96;
  /** Pages print this hair under an exact fit. */
  const PRINT_FIT = 0.995;
  /** A page up to this much longer than its size shrinks onto one sheet; a longer one runs on. */
  const MAX_PRINT_SQUEEZE = 1.15;
  const config = C.config;
  const gap = +config.pageGap || 12;
  const container = document.getElementById('document');
  document.documentElement.style.setProperty('--page-gap', gap + 'px');

  let wrapper = null;
  let pages = [];
  let tops = [];
  let heights = [];
  let headings = [];
  let headingTops = [];
  let lastHeading = -2;
  let layoutWidth = 0;
  let lastPosition = null;
  // Declared before the first await, like everything else the code below uses.
  const MAX_HEADINGS = 2000;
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

  let parsed = null;
  try {
    const bytes = await C.fetchDocument();
    if (C.isCfb(bytes)) throw new C.Error(C.hasEncryptedPackage(bytes) ? 'password' : 'unsupported');
    if (!C.isZip(bytes)) throw new C.Error('corrupt');
    parsed = await docx.renderAsync(bytes, container, null, {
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

  headings = findHeadings(parsed);
  addPrintStyle('@page { margin: 0; }');

  // Embedded fonts change line breaks, so lay out after they load (but don't wait forever).
  try {
    await Promise.race([document.fonts.ready, wait(1500)]);
  } catch (e) {
    // Fonts are a nicety.
  }
  fit();
  scrollToPosition(config.restore);
  lastPosition = topPosition();
  C.post({
    type: 'loaded',
    pages: pages.length,
    chapters: headings.map(function (h) { return { label: h.label, level: h.level }; }),
  });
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

  /** Opens heading [index] of the table of contents, just under the top bar. */
  window.Caden.goToChapter = function (index) {
    if (!(index >= 0 && index < headings.length)) return;
    measure();
    const v = viewport();
    window.scrollTo(0, Math.max(0, headingTops[index] - C.insets.top / v.scale - gap));
    send();
  };

  /** Word pages carry their own margins, so the paper gets none. */
  function addPrintStyle(css) {
    const style = document.createElement('style');
    style.textContent = css;
    document.head.appendChild(style);
  }

  /**
   * Printing, called just before the pages are drawn for the paper chosen ([widthMils] by [heightMils],
   * thousandths of an inch): shrinks each page that is larger than the paper so it fits one sheet. (WebView
   * prints on the chosen paper whatever size the CSS asks for, so an A4 page would spill off Letter paper.)
   * Smaller pages print at their real size.
   *
   * docx-preview's pages don't always end where Word's do. A page a little longer than its size also shrinks
   * to stay on one sheet; a much longer one (no page breaks saved in the file) runs on over several sheets.
   */
  window.Caden.setPrintPaper = function (widthMils, heightMils) {
    const paperWidth = widthMils / 1000 * CSS_PX_PER_INCH;
    const paperHeight = heightMils / 1000 * CSS_PX_PER_INCH;
    pages.forEach(function (page) {
      const size = declaredSize(page);
      let zoom = 1;
      if (size.width > 0 && size.height > 0 && paperWidth > 0 && paperHeight > 0) {
        zoom = Math.min(1, paperWidth / size.width, paperHeight / size.height);
        // The page as laid out, measured at its own width so the screen's zoom doesn't matter.
        const box = page.getBoundingClientRect();
        const height = box.width > 0 ? box.height * size.width / box.width : size.height;
        if (height > size.height && height <= size.height * MAX_PRINT_SQUEEZE) {
          zoom = Math.min(zoom, paperHeight / height);
        }
      }
      // A hair under the exact fit, so rounding never pushes a page onto a second sheet.
      page.style.setProperty('--print-zoom', String(zoom * PRINT_FIT));
    });
  };

  /** A page's size as the document gives it, in CSS pixels, whatever the screen's zoom. */
  function declaredSize(page) {
    const probe = document.createElement('div');
    probe.style.position = 'absolute';
    probe.style.visibility = 'hidden';
    probe.style.width = page.style.width;
    probe.style.height = page.style.minHeight || page.style.height;
    document.body.appendChild(probe);
    const size = { width: probe.offsetWidth, height: probe.offsetHeight };
    probe.remove();
    return size;
  }

  /**
   * The document's headings, in order: paragraphs whose style is a built-in heading ("heading 1" to "heading 9",
   * named in English whatever the language of Word) or has an outline level, the way Word's navigation pane
   * finds them. Levels start at 0 for the highest heading used.
   */
  function findHeadings(doc) {
    const levels = {};
    const styles = (doc && doc.stylesPart && doc.stylesPart.styles) || [];
    for (let i = 0; i < styles.length; i++) {
      const style = styles[i];
      if (!style || !style.id || style.target !== 'p') continue;
      let level = style.paragraphProps && style.paragraphProps.outlineLevel;
      if (!(level >= 0 && level <= 8)) {
        const match = /^heading\s*([1-9])$/i.exec((style.name || '').trim());
        level = match ? +match[1] - 1 : -1;
      }
      if (level >= 0) levels[cssName(style.id)] = level;
    }
    const found = [];
    const paragraphs = container.querySelectorAll('section.docx p');
    for (let i = 0; i < paragraphs.length && found.length < MAX_HEADINGS; i++) {
      const p = paragraphs[i];
      let level = -1;
      for (let j = 0; j < p.classList.length; j++) {
        const value = levels[p.classList[j]];
        if (value !== undefined) level = value;
      }
      if (level < 0) continue;
      const label = (p.textContent || '').replace(/\s+/g, ' ').trim();
      if (label) found.push({ el: p, label: label.slice(0, 200), level: level });
    }
    let top = 9;
    for (let i = 0; i < found.length; i++) top = Math.min(top, found[i].level);
    for (let i = 0; i < found.length; i++) found[i].level -= top;
    return found;
  }

  /** The class docx-preview gives paragraphs of style [id]. */
  function cssName(id) {
    return 'docx_' + id.replace(/[ .]+/g, '-').replace(/[&]+/g, 'and').toLowerCase();
  }

  /** The last heading at or above the top of the reading area, or -1 before the first. */
  function currentHeading() {
    if (!headings.length) return -1;
    const v = viewport();
    const y = v.top + C.insets.top / v.scale + gap;
    let lo = -1;
    let hi = headingTops.length - 1;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (headingTops[mid] <= y) lo = mid; else hi = mid - 1;
    }
    return lo;
  }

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
    headingTops = new Array(headings.length);
    for (let i = 0; i < headings.length; i++) headingTops[i] = headings[i].el.getBoundingClientRect().top + y;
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
    const message = { type: 'scroll', page: page, top: top.page, fraction: top.fraction };
    const heading = currentHeading();
    if (heading !== lastHeading) {
      lastHeading = heading;
      message.heading = heading;
    }
    C.post(message);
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
