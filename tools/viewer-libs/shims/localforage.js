// epub.js uses localforage only for its optional offline store (book.store()), which Caden never calls.
const unavailable = () => Promise.reject(new Error('Storage is not available in Caden'));
export default {
  createInstance() { return { getItem: unavailable, setItem: unavailable, removeItem: unavailable }; },
};
