# Rebuilding the slide and EPUB libraries

`app/src/main/assets/viewer/pptx-renderer.min.js` and `epub.min.js` are not the files their projects publish.
They are rebuilt from the published sources with esbuild, so that:

- the slide renderer leaves out `mtx-decompressor` (MPL-2.0), which only decodes compressed embedded fonts;
  every file Caden bundles stays under MIT, Apache-2.0, BSD or ISC terms;
- epub.js leaves out its old `@xmldom/xmldom` (flagged by npm) and `localforage`, which a browser never needs;
- both use the single copy of JSZip Caden already ships (`jszip.min.js`) instead of bundling their own.

The shims in `shims/` stand in for the parts that are left out. Nothing here runs inside the app except the
two output files.

## Inputs (Dec 15, 2026)

| Package | Version | Licence | From |
|---|---|---|---|
| @aiden0z/pptx-renderer | 1.4.0 | Apache-2.0 | git tag `v1.4.0` of github.com/aiden0z/pptx-renderer (commit 8cd925a) |
| echarts / zrender | 6.1.0 / 6.1.0 | Apache-2.0 / BSD-3-Clause | npm, as dependencies of the renderer |
| tslib | 2.3.0 | 0BSD | npm |
| epubjs | 0.3.93 | BSD-2-Clause | npm (`src/`) |
| lodash, marks-pane, path-webpack | 4.18.1, 1.0.9, 0.0.3 | MIT | npm, as dependencies of epubjs |
| event-emitter, d, es5-ext, type | 0.3.7, 1.0.2, 0.10.64, 2.7.3 | ISC | npm, as dependencies of epubjs |
| esbuild (build tool only) | 0.28.2 | MIT | npm |

## Steps

In an empty folder outside the repo (install scripts off, optional peers such as pdfjs-dist skipped):

```sh
npm init -y
npm install --ignore-scripts --legacy-peer-deps @aiden0z/pptx-renderer@1.4.0 epubjs@0.3.93 esbuild@0.28.2
git clone --depth 1 --branch v1.4.0 https://github.com/aiden0z/pptx-renderer.git pptx-src
SHIMS=<repo>/tools/viewer-libs/shims

./node_modules/.bin/esbuild pptx-src/src/index.ts --bundle --minify --format=iife \
  --global-name=CadenPptx --target=chrome100 --legal-comments=eof \
  --alias:jszip=$SHIMS/jszip.js --alias:mtx-decompressor=$SHIMS/mtx.js \
  --external:pdfjs-dist --tsconfig=pptx-src/tsconfig.json --outfile=pptx-renderer.min.js

./node_modules/.bin/esbuild node_modules/epubjs/src/index.js --bundle --minify --format=iife \
  --global-name=CadenEpub --target=chrome100 --legal-comments=eof \
  --alias:@xmldom/xmldom=$SHIMS/xmldom.js --alias:localforage=$SHIMS/localforage.js \
  --alias:jszip/dist/jszip=$SHIMS/jszip.js --alias:path=path-webpack \
  --define:global=globalThis --outfile=epub.min.js
```

`pdfjs-dist` stays external: the renderer only loads it when given PDF.js options (to preview PDFs embedded
in EMF pictures), and Caden never passes them.

## Outputs

| File | Size | sha256 |
|---|---|---|
| pptx-renderer.min.js | 1,351,839 bytes | `05aa038a01312ff29833f3bd91e6dc5ba93f72a36a013a870a5ab121c8dc8bbc` |
| epub.min.js | 162,995 bytes | `43a3c16440bdeccfa456c056fbf0d41046018156799d8beb6b0766c33899d148` |

Licence texts are in `app/src/main/assets/licenses/` and on the licences screen.
