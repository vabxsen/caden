// Stand-in for mtx-decompressor (MPL-2.0), left out of Caden's build. Uncompressed embedded fonts still
// load (undoing the EOT XOR obfuscation); MicroType Express compressed ones fall back to system fonts.
export function decompressMtx(bytes, options) {
  const compressed = options && options.compressed !== undefined ? options.compressed : true;
  if (compressed) throw new Error('Compressed embedded fonts are not supported');
  if (!options || !options.encrypted) return bytes.slice();
  const out = new Uint8Array(bytes.length);
  for (let i = 0; i < bytes.length; i++) out[i] = bytes[i] ^ 0x50;
  return out;
}
