/*
 * Shared by every viewer page (docx, sheet, slides, epub). Runs in Caden's locked-down WebView: no network, no storage,
 * no file access. The page gets its settings from the URL fragment (JSON, written by Kotlin) and the
 * file from /doc/current, and reports back through cadenHost.postMessage (JSON strings).
 */
'use strict';

(function () {
  /** Thrown with one of the reasons Kotlin knows: notfound, permission, corrupt, password, unsupported, toolarge. */
  class CadenError extends Error {
    constructor(reason) {
      super(reason);
      this.reason = reason;
    }
  }

  function readConfig() {
    try {
      return JSON.parse(decodeURIComponent(location.hash.slice(1))) || {};
    } catch (e) {
      return {};
    }
  }

  const config = readConfig();

  function post(message) {
    if (window.cadenHost) window.cadenHost.postMessage(JSON.stringify(message));
  }

  /** Reports a failure once; later calls are ignored. */
  let failed = false;
  function fail(error, fallback) {
    if (failed) return;
    failed = true;
    const reason = error instanceof CadenError ? error.reason : fallback;
    if (!(error instanceof CadenError)) console.error(error && error.stack ? error.stack : String(error));
    post({ type: 'error', reason: reason });
  }

  /** Theme colours from Kotlin become CSS variables: background -> --background, onPaper -> --on-paper. */
  function applyColors(colors) {
    const style = document.documentElement.style;
    Object.keys(colors || {}).forEach(function (key) {
      const name = key.replace(/[A-Z]/g, function (c) { return '-' + c.toLowerCase(); });
      style.setProperty('--' + name, colors[key]);
    });
  }

  /**
   * A theme change while the page is open. WebView doesn't repaint the page's root background when only its
   * colour changes (the old colour stays between pages until something else re-layers the page), so the body is
   * put on a layer of its own for two frames, which repaints it.
   */
  function setColors(colors) {
    applyColors(colors);
    const body = document.body;
    if (!body) return;
    body.style.transform = 'translateZ(0)';
    requestAnimationFrame(function () {
      requestAnimationFrame(function () { body.style.transform = ''; });
    });
  }

  let insets = { top: 0, right: 0, bottom: 0, left: 0 };
  const insetListeners = [];

  /** Space (in CSS px, which are dp) the page keeps clear for the system bars and Caden's top bar. */
  function setInsets(next) {
    insets = {
      top: +next.top || 0,
      right: +next.right || 0,
      bottom: +next.bottom || 0,
      left: +next.left || 0,
    };
    const style = document.documentElement.style;
    style.setProperty('--inset-top', insets.top + 'px');
    style.setProperty('--inset-right', insets.right + 'px');
    style.setProperty('--inset-bottom', insets.bottom + 'px');
    style.setProperty('--inset-left', insets.left + 'px');
    insetListeners.forEach(function (listener) { listener(insets); });
  }

  /** Reads the open file as bytes. HTTP errors from Caden's handler mean "gone" or "no permission". */
  async function readDocument() {
    let response;
    try {
      response = await fetch('/doc/current', { cache: 'no-store' });
    } catch (e) {
      throw new CadenError('notfound');
    }
    if (response.status === 403) throw new CadenError('permission');
    if (!response.ok) throw new CadenError('notfound');
    try {
      return new Uint8Array(await response.arrayBuffer());
    } catch (e) {
      // The read failed part way, or the file doesn't fit in memory.
      throw new CadenError('toolarge');
    }
  }

  // Every page needs the file, so it is read from the start, while the page's own scripts (some over 1 MB) load.
  // A failure is reported where the page asks for the bytes, not here.
  const documentBytes = readDocument();
  documentBytes.catch(function () {});

  /** The open file as bytes (read once, as the page started). */
  function fetchDocument() {
    return documentBytes;
  }

  function startsWith(bytes, prefix) {
    if (bytes.length < prefix.length) return false;
    for (let i = 0; i < prefix.length; i++) if (bytes[i] !== prefix[i]) return false;
    return true;
  }

  /** .docx and .xlsx are ZIP files. */
  function isZip(bytes) {
    return startsWith(bytes, [0x50, 0x4b, 0x03, 0x04]);
  }

  /** Old Office files (.doc, .xls), and Word or Excel files saved with a password, are CFB containers. */
  function isCfb(bytes) {
    return startsWith(bytes, [0xd0, 0xcf, 0x11, 0xe0, 0xa1, 0xb1, 0x1a, 0xe1]);
  }

  /** A password-protected .docx or .xlsx keeps its content in a CFB stream named "EncryptedPackage". */
  function hasEncryptedPackage(bytes) {
    const name = 'EncryptedPackage';
    const needle = new Uint8Array(name.length * 2);
    for (let i = 0; i < name.length; i++) needle[i * 2] = name.charCodeAt(i); // UTF-16LE
    const first = needle[0];
    const last = bytes.length - needle.length;
    outer: for (let i = 0; i <= last; i++) {
      if (bytes[i] !== first) continue;
      for (let j = 1; j < needle.length; j++) if (bytes[i + j] !== needle[j]) continue outer;
      return true;
    }
    return false;
  }

  /** UTF-8 (strict), or UTF-16 with a byte-order mark; otherwise Windows-1252, the usual Excel export. */
  function decodeText(bytes) {
    if (startsWith(bytes, [0xff, 0xfe])) return new TextDecoder('utf-16le').decode(bytes);
    if (startsWith(bytes, [0xfe, 0xff])) return new TextDecoder('utf-16be').decode(bytes);
    try {
      return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
    } catch (e) {
      return new TextDecoder('windows-1252').decode(bytes);
    }
  }

  applyColors(config.colors);
  if (config.insets) setInsets(config.insets);

  window.Caden = {
    config: config,
    Error: CadenError,
    post: post,
    fail: fail,
    fetchDocument: fetchDocument,
    isZip: isZip,
    isCfb: isCfb,
    hasEncryptedPackage: hasEncryptedPackage,
    decodeText: decodeText,
    get insets() { return insets; },
    setInsets: setInsets,
    /** The theme changed while the document was open. */
    setColors: setColors,
    onInsets: function (listener) { insetListeners.push(listener); },
  };
})();
