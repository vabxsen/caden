// epub.js only falls back to xmldom where the browser has no DOMParser/XMLSerializer; the WebView has both.
export const DOMParser = globalThis.DOMParser;
export const XMLSerializer = globalThis.XMLSerializer;
