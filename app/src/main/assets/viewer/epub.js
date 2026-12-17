/*
 * EPUB reader: epub.js lays the book out in pages that turn sideways. A swipe or a tap near either edge
 * turns the page; a tap in the middle shows or hides Caden's bars. Reports the chapter list once, then the
 * position (a CFI, which survives a different screen size) and how far through the book it is.
 *
 * Colours follow Caden's page mode: dark text on white paper, or light text on Caden's dark background.
 */
'use strict';

(async function () {
  const C = window.Caden;
  const config = C.config;
  const colors = config.colors || {};
  const element = document.getElementById('book');

  /** A swipe must move this far sideways (CSS px), and more sideways than down. */
  const SWIPE_MIN = 40;
  /** Taps in this share of the width at either edge turn the page. */
  const EDGE_SHARE = 0.25;
  /** A press longer than this is a long press (selecting text), not a tap. */
  const TAP_MAX_MS = 400;

  let book = null;
  let rendition = null;
  let dark = !!config.dark;
  let chapters = [];
  let weights = null;
  let started = false;
  /** Set by a swipe or edge tap, so the next position report says the reader turned the page. */
  let turning = false;

  applyInsets(C.insets);
  applyPageColors();

  try {
    const bytes = await C.fetchDocument();
    if (C.isCfb(bytes)) throw new C.Error('unsupported');
    if (!C.isZip(bytes)) throw new C.Error('corrupt');
    if (await hasDrm(bytes)) throw new C.Error('unsupported');
    book = CadenEpub.default(bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength));
    // epub.js reports a book it can't open with an event; its "opened" promise then never settles.
    await new Promise(function (resolve, reject) {
      book.opened.then(resolve, reject);
      book.on('openFailed', function () { reject(new C.Error('corrupt')); });
    });
    if (!book.spine || !book.spine.length) throw new C.Error('corrupt');
    rendition = book.renderTo(element, {
      width: '100%',
      height: '100%',
      flow: 'paginated',
      spread: 'none',
      allowScriptedContent: false,
    });
    registerThemes();
    rendition.hooks.content.register(onChapterShown);
    rendition.on('relocated', onRelocated);
    await display(config.restore && config.restore.cfi);
    await book.loaded.navigation.catch(function () { return null; });
    chapters = flattenToc();
    weights = sectionWeights();
  } catch (e) {
    C.fail(e, 'corrupt');
    return;
  }

  started = true;
  C.post({
    type: 'loaded',
    chapters: chapters.map(function (c) { return { label: c.label, level: c.level }; }),
  });
  // The first "relocated" came before the chapters were known; send the position again with them.
  if (rendition.location) onRelocated(rendition.location);
  listenForGestures(document, null);

  C.onInsets(function (insets) {
    applyInsets(insets);
    resize();
  });
  window.addEventListener('resize', resize);

  window.Caden.goToChapter = function (index) {
    const chapter = chapters[index];
    if (chapter) display(chapter.href);
  };
  window.Caden.setDark = function (value) {
    dark = !!value;
    applyPageColors();
    rendition.themes.select(dark ? 'dark' : 'paper');
  };

  /** Shows [target] (a CFI or a chapter link), else the start of the book. */
  async function display(target) {
    if (target) {
      try {
        await rendition.display(target);
        return;
      } catch (e) {
        // A position saved from a different edition of the file: start at the beginning.
      }
    }
    await rendition.display();
  }

  /** Books sold with DRM keep their chapters encrypted; only font obfuscation can be read. */
  async function hasDrm(bytes) {
    try {
      const zip = await JSZip.loadAsync(bytes);
      if (zip.file('META-INF/rights.xml')) return true;
      const file = zip.file('META-INF/encryption.xml');
      if (!file) return false;
      const xml = await file.async('string');
      const algorithms = xml.match(/Algorithm\s*=\s*"[^"]*"/g) || [];
      return algorithms.some(function (a) {
        return !/idpf\.org\/2008\/embedding|ns\.adobe\.com\/pdf\/enc#RC/.test(a);
      });
    } catch (e) {
      throw new C.Error('corrupt');
    }
  }

  function applyInsets(insets) {
    element.style.top = insets.top + 'px';
    element.style.right = insets.right + 'px';
    element.style.bottom = insets.bottom + 'px';
    element.style.left = insets.left + 'px';
  }

  function resize() {
    if (!rendition) return;
    try {
      rendition.resize();
    } catch (e) {
      // Not laid out yet.
    }
  }

  /** The page around the book matches the book's own background. */
  function applyPageColors() {
    const style = document.documentElement.style;
    style.setProperty('--book-background', dark ? colors.darkBackground : colors.paper);
  }

  function registerThemes() {
    rendition.themes.register('paper', {
      'html, body': { background: colors.paper + ' !important', color: colors.onPaper },
    });
    // Dark page: the book's own text colours would be dark on dark, so they all follow Caden's dark colours
    // (in the light theme too: dark page is a reading mode).
    rendition.themes.register('dark', {
      'html, body': { background: colors.darkBackground + ' !important', color: colors.darkText + ' !important' },
      'body *': { color: 'inherit !important', 'background-color': 'transparent !important', 'border-color': colors.darkTextSecondary + ' !important' },
      'a, a *': { color: colors.darkAccent + ' !important' },
    });
    rendition.themes.select(dark ? 'dark' : 'paper');
  }

  function onChapterShown(contents) {
    listenForGestures(contents.document, contents);
  }

  /**
   * Turns swipes and edge taps into page turns and middle taps into "tap". Works the same inside a chapter's
   * frame ([contents]) and on the page around it.
   */
  function listenForGestures(doc, contents) {
    let start = null;
    doc.addEventListener('touchstart', function (event) {
      if (event.touches.length !== 1) {
        start = null;
        return;
      }
      const touch = event.touches[0];
      start = { x: touch.clientX, y: touch.clientY, time: Date.now(), target: event.target };
    }, { passive: true });
    doc.addEventListener('touchend', function (event) {
      if (!start || !started) return;
      const touch = event.changedTouches[0];
      const dx = touch.clientX - start.x;
      const dy = touch.clientY - start.y;
      const begun = start;
      start = null;
      if (Math.abs(dx) >= SWIPE_MIN && Math.abs(dx) > Math.abs(dy)) {
        turn(dx < 0);
        return;
      }
      if (Math.abs(dx) > 10 || Math.abs(dy) > 10 || Date.now() - begun.time > TAP_MAX_MS) return;
      // Links (notes, the book's own contents page) are followed by epub.js.
      if (begun.target && begun.target.closest && begun.target.closest('a[href]')) return;
      const selection = doc.getSelection && doc.getSelection();
      if (selection && !selection.isCollapsed) return;
      const x = screenX(touch.clientX, contents);
      const width = window.innerWidth;
      if (x < width * EDGE_SHARE) turn(false);
      else if (x > width * (1 - EDGE_SHARE)) turn(true);
      else C.post({ type: 'tap' });
    }, { passive: true });
  }

  function turn(forward) {
    turning = true;
    if (forward) rendition.next(); else rendition.prev();
  }

  /** A touch's x on the screen: a chapter's frame is as wide as all its pages and slides along. */
  function screenX(clientX, contents) {
    if (!contents) return clientX;
    const frame = contents.window && contents.window.frameElement;
    return frame ? frame.getBoundingClientRect().left + clientX : clientX;
  }

  /** The table of contents as one list, each entry with its depth and the chapter (spine item) it opens. */
  function flattenToc() {
    const navPath = (book.packaging && (book.packaging.navPath || book.packaging.ncxPath)) || '';
    const out = [];
    function walk(items, level) {
      (items || []).forEach(function (item) {
        const href = resolveHref(navPath, item.href || '');
        const section = href ? findSection(href) : null;
        const label = String(item.label || '').replace(/\s+/g, ' ').trim();
        if (section && label) out.push({ label: label, level: level, href: href, spine: section.index });
        walk(item.subitems, level + 1);
      });
    }
    walk(book.navigation && book.navigation.toc, 0);
    return out;
  }

  function findSection(href) {
    try {
      return book.spine.get(href) || book.spine.get(decodeURI(href));
    } catch (e) {
      return null;
    }
  }

  /** [href] from the contents file at [base], as a path from the package file (as the spine names them). */
  function resolveHref(base, href) {
    const hashAt = href.indexOf('#');
    const fragment = hashAt >= 0 ? href.slice(hashAt) : '';
    const path = hashAt >= 0 ? href.slice(0, hashAt) : href;
    if (/^[a-z][a-z0-9+.-]*:/i.test(path)) return null;
    if (!path) return base + fragment;
    const parts = base.split('/');
    parts.pop();
    path.split('/').forEach(function (segment) {
      if (segment === '..') parts.pop();
      else if (segment !== '.' && segment !== '') parts.push(segment);
    });
    return parts.join('/') + fragment;
  }

  /**
   * How much of the book each chapter file holds (its unpacked size), so progress moves at about the speed
   * of reading. Equal shares if the sizes can't be read.
   */
  function sectionWeights() {
    const sizes = [];
    let total = 0;
    book.spine.each(function (section) {
      let size = 1;
      try {
        const name = decodeURI(String(section.url || section.href || '')).replace(/^\//, '');
        const file = book.archive.zip.file(name);
        const bytes = file && file._data && file._data.uncompressedSize;
        if (bytes > 0) size = bytes;
      } catch (e) {
        size = 1;
      }
      sizes.push(size);
      total += size;
    });
    const before = [];
    let sum = 0;
    sizes.forEach(function (size) {
      before.push(sum);
      sum += size;
    });
    return { sizes: sizes, before: before, total: total || 1 };
  }

  /**
   * Whether an entry in the chapter file on screen starts on or before [page] of it. An entry for the whole
   * file starts on its first page; one for a heading inside it (a #fragment) where that heading is.
   */
  function reached(entry, spine, page) {
    const hashAt = entry.href.indexOf('#');
    if (hashAt < 0) return true;
    try {
      const contents = rendition.getContents().find(function (c) { return c.sectionIndex === spine; });
      const target = contents && contents.document.getElementById(decodeURIComponent(entry.href.slice(hashAt + 1)));
      const pageWidth = rendition.manager && rendition.manager.layout && rendition.manager.layout.delta;
      if (!target || !pageWidth) return true;
      // The chapter's frame holds all its pages side by side.
      return target.getBoundingClientRect().left < page * pageWidth;
    } catch (e) {
      return true;
    }
  }

  function onRelocated(location) {
    if (!started || !location || !location.start) return;
    const startPoint = location.start;
    const spine = startPoint.index | 0;
    const displayed = startPoint.displayed || { page: 1, total: 1 };
    let fraction = 0;
    if (location.atEnd) {
      fraction = 1;
    } else if (weights && spine < weights.sizes.length) {
      const within = displayed.total > 0 ? (displayed.page - 1) / displayed.total : 0;
      fraction = (weights.before[spine] + weights.sizes[spine] * within) / weights.total;
    }
    // The last contents entry that starts on or before this page.
    let chapter = -1;
    for (let i = 0; i < chapters.length; i++) {
      if (chapters[i].spine > spine) break;
      if (chapters[i].spine < spine || reached(chapters[i], spine, displayed.page)) chapter = i;
    }
    C.post({
      type: 'location',
      cfi: startPoint.cfi || '',
      fraction: Math.min(1, Math.max(0, fraction)),
      chapter: chapter,
      turned: turning,
    });
    turning = false;
  }
})();
