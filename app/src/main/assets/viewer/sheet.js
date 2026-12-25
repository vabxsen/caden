/*
 * Spreadsheet viewer (.xlsx and .csv): reads the file with SheetJS and shows one sheet at a time as a
 * light "paper" table with sticky column letters and row numbers.
 *
 * Big sheets stay light: rows are rendered in chunks (two at first, then more near the end),
 * and at most MAX_CHUNKS chunks are in the page at once. Chunks scrolled far above are swapped for a
 * spacer of the same height, and rendered again on the way back up.
 */
'use strict';

(async function () {
  const C = window.Caden;
  const config = C.config;
  const strings = config.strings || {};
  const root = document.getElementById('sheet');

  /** Colours and column widths are read for files up to this size; bigger files skip them to save memory. */
  const STYLE_LIMIT = 15 * 1024 * 1024;
  /** Columns past this are not shown. */
  const MAX_COLS = 1024;
  /** Cells per chunk; rows per chunk follow from the column count (250 rows for a 20-column sheet). */
  const CELLS_PER_CHUNK = 5000;
  const MIN_CHUNK_ROWS = 20;
  const MAX_CHUNK_ROWS = 1000;
  const INITIAL_CHUNKS = 2;
  const MAX_CHUNKS = 6;
  const DEFAULT_COL_PX = 64;
  const DEFAULT_ROW_PX = 20;
  const MIN_ROW_PX = 18;
  const MAX_MATCHES = 10000;
  /** Sheets with more cells than this (rows times columns, about 250 pages) are not printed. */
  const MAX_PRINT_CELLS = 200000;
  /** CSS pixels in an inch, and the paper's margins (10 mm a side, as in viewer.css). */
  const CSS_PX_PER_INCH = 96;
  const PRINT_MARGINS_PX = 2 * 10 / 25.4 * CSS_PX_PER_INCH;
  /** A wide sheet shrinks to fit the paper's width, but not below this; wider ones lose columns on the right. */
  const MIN_PRINT_ZOOM = 0.4;
  /** Text runs on over at most this many empty cells to its right. */
  const MAX_OVERFLOW_CELLS = 8;
  /** Cell keys: row * KEY + column (Excel has at most 16,384 columns). */
  const KEY = 16384;
  const NUMERIC = /^[-+]?[$€£¥]?\s?\d[\d,. ]*%?$/;
  const csv = config.format === 'csv';

  const ESCAPES = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' };

  // Everything the code below uses is declared before the first await, so it is ready when the file arrives.
  let sheets = [];
  /** The open file, kept until every sheet's cells have been read (see loadSheet). */
  let fileBytes = null;
  let first = 0;
  let active = -1;
  let view = null;
  let frame = 0;
  const search = { matches: [], index: -1, capped: false, sets: [] };

  try {
    fileBytes = await C.fetchDocument();
    sheets = visibleSheets(read(fileBytes));
    first = Math.min(Math.max(0, config.sheet | 0), sheets.length - 1);
    // The sheet on show is read now, so a file whose cells can't be read still fails here.
    if (sheets.length) loadSheet(sheets[first]);
  } catch (e) {
    C.fail(e, 'corrupt');
    return;
  }
  if (!sheets.length) {
    C.fail(new C.Error('corrupt'));
    return;
  }
  show(first);
  C.post({ type: 'loaded', sheets: sheets.map(function (s) { return s.name; }), active: first });

  window.addEventListener('scroll', onScroll, { passive: true });
  if (window.visualViewport) window.visualViewport.addEventListener('scroll', onScroll);
  window.addEventListener('resize', onScroll);
  prepareOtherSheets();

  /** Kotlin calls these (sheet tabs and search). */
  window.Caden.showSheet = function (index) {
    if (index === active || !sheets[index]) return;
    show(index);
  };
  window.Caden.preparePrint = preparePrint;
  window.Caden.finishPrint = finishPrint;
  window.Caden.setPrintPaper = setPrintPaper;
  window.Caden.search = runSearch;
  window.Caden.searchStep = function (forward) {
    const total = search.matches.length;
    if (!total) return;
    goTo((search.index + (forward ? 1 : -1) + total) % total);
  };

  function read(bytes) {
    if (csv) {
      // Decoded here so accents come out right; raw keeps values exactly as written (leading zeros, dates).
      return XLSX.read(csvText(C.decodeText(bytes)), { type: 'string', raw: true, dense: true });
    }
    if (C.isCfb(bytes) && C.hasEncryptedPackage(bytes)) throw new C.Error('password');
    // Many ".xls" downloads are really web pages or tab-separated text, which SheetJS also reads.
    if (!C.isZip(bytes) && !C.isCfb(bytes) && config.format !== 'xls') throw new C.Error('corrupt');
    // Only the list of sheets here. Formats SheetJS reads in one go (old .xls, .ods, web pages) come back whole.
    return parse(bytes, []);
  }

  /** SheetJS's read of [sheetNames] only, with its errors turned into the reasons Kotlin knows. */
  function parse(bytes, sheetNames) {
    try {
      return XLSX.read(bytes, {
        type: 'array',
        dense: true,
        cellDates: true,
        cellStyles: bytes.length <= STYLE_LIMIT,
        cellFormula: false,
        cellHTML: false,
        bookVBA: false,
        sheets: sheetNames,
      });
    } catch (e) {
      const message = String((e && e.message) || e);
      throw new C.Error(/password/i.test(message) ? 'password' : 'corrupt');
    }
  }

  /**
   * Sheet [sheet]'s cells. A sheet's cells are read the first time it is shown, printed or searched, so a big
   * sheet behind another tab doesn't hold up opening the file (a 4,000-row sheet took 10 times as long as the
   * 47-row one on show). Throws if they can't be read.
   */
  function loadSheet(sheet) {
    if (!sheet.ws) sheet.ws = cellsOf(parse(fileBytes, [sheet.name]), sheet.name) || {};
    // Every sheet read (a CSV, or a workbook SheetJS read whole, at once): the file itself is no longer needed.
    if (fileBytes && sheets.every(function (s) { return s.ws; })) fileBytes = null;
    return sheet.ws;
  }

  /**
   * Reads and lays out the other sheets one at a time once the page is idle, so their tabs open at once, as they
   * did when every sheet was read before the first was shown. Scrolling isn't held up meanwhile: the page has no
   * touch handlers and its scroll listener is passive, so WebView scrolls without waiting for the script. A tab
   * tapped before its turn reads its sheet right then.
   */
  function prepareOtherSheets() {
    const next = sheets.find(function (s) { return !s.model; });
    if (!next) return;
    const whenIdle = window.requestIdleCallback || function (task) { return setTimeout(task, 200); };
    whenIdle(function () {
      model(next);
      prepareOtherSheets();
    }, { timeout: 500 });
  }

  /** As loadSheet, for a sheet after the first: one that can't be read shows as empty, not as a broken file. */
  function sheetCells(sheet) {
    try {
      return loadSheet(sheet);
    } catch (e) {
      console.error(e && e.stack ? e.stack : String(e));
      sheet.ws = {};
      return sheet.ws;
    }
  }

  /**
   * SheetJS guesses the format from the first characters, so a CSV that starts like XML ("<") or like
   * another format ("ID", "TABLE") is given its separator on a "sep=" line, which makes it read as CSV.
   */
  function csvText(text) {
    if (text.charCodeAt(0) === 0xfeff) text = text.slice(1);
    if (!/^\s*<|^ID|^TABLE/.test(text)) return text;
    const end = text.search(/[\r\n]/);
    const firstLine = end < 0 ? text : text.slice(0, end);
    let best = ',';
    let bestCount = 0;
    [',', ';', '\t', '|'].forEach(function (sep) {
      let count = 0;
      let quoted = false;
      for (let i = 0; i < firstLine.length; i++) {
        const ch = firstLine.charAt(i);
        if (ch === '"') quoted = !quoted;
        else if (!quoted && ch === sep) count++;
      }
      if (count > bestCount) { best = sep; bestCount = count; }
    });
    return 'sep=' + best + '\n' + text;
  }

  /**
   * The cells SheetJS read for the sheet called [name], or null if it hasn't read that one. It keeps them in a plain
   * object, where a sheet called "constructor" or "toString" would otherwise find a part of JavaScript instead,
   * and one called "__proto__" becomes the object's prototype.
   */
  function cellsOf(workbook, name) {
    const all = workbook.Sheets;
    if (Object.prototype.hasOwnProperty.call(all, name)) return all[name];
    const proto = Object.getPrototypeOf(all);
    return name === '__proto__' && proto !== Object.prototype ? proto : null;
  }

  /** The tabs Excel would show: hidden sheets are left out. */
  function visibleSheets(workbook) {
    const info = (workbook.Workbook && workbook.Workbook.Sheets) || [];
    const all = workbook.SheetNames.map(function (name, i) {
      // ws is null for a sheet whose cells haven't been read yet (see loadSheet).
      return { name: name, ws: cellsOf(workbook, name), hidden: !!(info[i] && info[i].Hidden), model: null, place: null };
    });
    const shown = all.filter(function (s) { return !s.hidden; });
    return shown.length ? shown : all;
  }

  function hasValue(cell) {
    return !!cell && cell.t !== 'z' && cell.v != null && cell.v !== '';
  }

  function fillOf(cell) {
    const s = cell && cell.s;
    if (!s || s.patternType !== 'solid' || !s.fgColor) return '';
    const rgb = s.fgColor.rgb;
    return typeof rgb === 'string' && /^[0-9A-Fa-f]{6}$/.test(rgb) ? rgb : '';
  }

  function cellText(cell) {
    if (!cell || cell.t === 'z') return '';
    if (cell.w != null) return String(cell.w);
    if (cell.v == null) return '';
    try {
      return XLSX.utils.format_cell(cell);
    } catch (e) {
      return String(cell.v);
    }
  }

  function escapeHtml(text) {
    return text.replace(/[&<>"]/g, function (ch) { return ESCAPES[ch]; });
  }

  /**
   * What to draw for a sheet: the rows and columns in use (hidden ones left out), their sizes, merged
   * cells in row/column positions, and how rows split into chunks. Worked out once per sheet.
   */
  function model(sheet) {
    if (sheet.model) return sheet.model;
    const ws = sheetCells(sheet);
    const data = ws['!data'] || [];
    const rowInfo = ws['!rows'] || [];
    const colInfo = ws['!cols'] || [];
    const merges = ws['!merges'] || [];

    let maxR = -1;
    let maxC = -1;
    // Text in a row's last cell runs on to the right, so the grid keeps a few empty columns for it.
    let runOnC = -1;
    for (let r = 0; r < data.length; r++) {
      const row = data[r];
      if (!row) continue;
      for (let c = row.length - 1; c >= 0; c--) {
        const cell = row[c];
        if (hasValue(cell) || fillOf(cell)) {
          if (c > maxC) maxC = c;
          maxR = r;
          if (cell.t === 's' && hasValue(cell)) {
            const width = colInfo[c] && colInfo[c].wpx > 0 ? colInfo[c].wpx : DEFAULT_COL_PX;
            const spill = Math.ceil((String(cell.v).length * 7 + 8 - width) / DEFAULT_COL_PX);
            if (spill > 0) runOnC = Math.max(runOnC, c + Math.min(spill, MAX_OVERFLOW_CELLS));
          }
          break;
        }
      }
    }
    if (maxR >= 0) maxC = Math.max(maxC, runOnC);
    merges.forEach(function (m) {
      if (m.e.r > maxR) maxR = m.e.r;
      if (m.e.c > maxC) maxC = m.e.c;
    });
    maxC = Math.min(maxC, MAX_COLS - 1);

    const cols = [];
    const colPos = new Int32Array(maxC + 2).fill(-1);
    for (let c = 0; c <= maxC; c++) {
      if (colInfo[c] && colInfo[c].hidden) continue;
      colPos[c] = cols.length;
      cols.push(c);
    }
    const rows = [];
    const rowPos = new Int32Array(maxR + 2).fill(-1);
    for (let r = 0; r <= maxR; r++) {
      if (rowInfo[r] && rowInfo[r].hidden) continue;
      rowPos[r] = rows.length;
      rows.push(r);
    }

    const widths = cols.map(function (c) {
      const info = colInfo[c];
      return info && info.wpx > 0 ? Math.round(info.wpx) : DEFAULT_COL_PX;
    });
    // CSV files have no stored widths: size columns to their text (from the first rows).
    if (csv) {
      for (let i = 0; i < cols.length; i++) {
        let longest = 0;
        for (let p = 0; p < Math.min(rows.length, 500); p++) {
          const row = data[rows[p]];
          const cell = row && row[cols[i]];
          if (cell) longest = Math.max(longest, cellText(cell).length);
        }
        widths[i] = Math.min(400, Math.max(48, Math.round(longest * 7.5 + 12)));
      }
    }
    const heights = rows.map(function (r) {
      const info = rowInfo[r];
      return info && info.hpx > 0 ? Math.max(MIN_ROW_PX, Math.round(info.hpx)) : DEFAULT_ROW_PX;
    });

    // Merged ranges in row and column positions (hidden rows and columns don't count).
    const placed = [];
    const rowSpan = visibleSpan(rowPos, maxR);
    const colSpan = visibleSpan(colPos, maxC);
    merges.forEach(function (m) {
      const down = rowSpan(m.s.r, m.e.r);
      const across = colSpan(m.s.c, m.e.c);
      if (!down || !across || (down[0] === down[1] && across[0] === across[1])) return;
      placed.push({ r0: down[0], r1: down[1], c0: across[0], c1: across[1], anchorR: m.s.r, anchorC: m.s.c });
    });

    const perChunk = Math.min(MAX_CHUNK_ROWS, Math.max(MIN_CHUNK_ROWS, Math.floor(CELLS_PER_CHUNK / Math.max(1, cols.length))));
    const chunkCount = Math.ceil(rows.length / perChunk);
    const estimates = new Float64Array(chunkCount);
    for (let p = 0; p < rows.length; p++) estimates[Math.floor(p / perChunk)] += heights[p];

    sheet.model = {
      data: data,
      rows: rows,
      cols: cols,
      rowPos: rowPos,
      widths: widths,
      heights: heights,
      merges: placed,
      perChunk: perChunk,
      chunkCount: chunkCount,
      estimates: estimates,
      measured: new Array(chunkCount),
      maxR: maxR,
    };
    return sheet.model;
  }

  /**
   * For rows or columns 0 to [max] and their positions on show ([pos], -1 when hidden): a function giving the first
   * and last position shown between two of them, or null if all are hidden. Looked up, not counted, so thousands
   * of merges over whole columns cost no more than small ones.
   */
  function visibleSpan(pos, max) {
    // How many are shown before each one; the first shown at or after it has that same position.
    const before = new Int32Array(max + 2);
    for (let i = 0; i <= max; i++) before[i + 1] = before[i] + (pos[i] >= 0 ? 1 : 0);
    return function (from, to) {
      const start = Math.max(0, from);
      const end = Math.min(to, max);
      if (start > end || before[start] === before[end + 1]) return null;
      return [before[start], before[end + 1] - 1];
    };
  }

  function chunkHeight(m, k) {
    return m.measured[k] != null ? m.measured[k] : m.estimates[k];
  }

  /** Shows sheet [index]: back where it was left, or at the top. */
  function show(index) {
    if (active >= 0 && view) sheets[active].place = currentPlace();
    active = index;
    const sheet = sheets[index];
    const m = model(sheet);
    root.textContent = '';
    view = null;
    window.scrollTo(0, 0);

    if (!m.rows.length || !m.cols.length) {
      const message = document.createElement('p');
      message.className = 'message';
      message.textContent = strings.emptySheet || '';
      root.appendChild(message);
      return;
    }

    const table = gridTable(m, '<tbody class="spacer"><tr><td colspan="' + (m.cols.length + 1) + '"></td></tr></tbody>');
    root.appendChild(table);

    view = {
      sheet: sheet,
      m: m,
      table: table,
      head: table.tHead,
      spacerCell: table.tBodies[0].rows[0].cells[0],
      spacer: 0,
      first: 0,
      last: -1,
    };
    const place = sheet.place;
    if (place && place.row > 0) {
      scrollToRow(place.row, place.x);
    } else {
      for (let k = 0; k < Math.min(INITIAL_CHUNKS, m.chunkCount); k++) append();
      if (place && place.x > 0) window.scrollTo(place.x, 0);
    }
  }

  /** An empty grid for [m]: column widths, the row of column letters, then [bodies]. */
  function gridTable(m, bodies) {
    const headerWidth = Math.max(32, String(m.maxR + 1).length * 8 + 14);
    let total = headerWidth;
    let html = '<colgroup><col style="width:' + headerWidth + 'px">';
    for (let i = 0; i < m.cols.length; i++) {
      html += '<col style="width:' + m.widths[i] + 'px">';
      total += m.widths[i];
    }
    html += '</colgroup><thead><tr><th class="corner"></th>';
    for (let i = 0; i < m.cols.length; i++) html += '<th>' + XLSX.utils.encode_col(m.cols[i]) + '</th>';
    html += '</tr></thead>' + bodies;

    const table = document.createElement('table');
    table.className = 'grid';
    table.style.width = total + 'px';
    table.innerHTML = html;
    return table;
  }

  /**
   * Builds a print copy of the sheet showing: every row, without search highlights, shown only on paper.
   * False if the sheet is too big to print.
   */
  function preparePrint() {
    finishPrint();
    if (active < 0) return false;
    const m = model(sheets[active]);
    const box = document.createElement('div');
    box.id = 'print';
    box.className = 'print-only';
    if (!m.rows.length || !m.cols.length) {
      const message = document.createElement('p');
      message.className = 'message';
      message.textContent = strings.emptySheet || '';
      box.appendChild(message);
    } else {
      if (m.rows.length * m.cols.length > MAX_PRINT_CELLS) return false;
      let bodies = '';
      for (let k = 0; k < m.chunkCount; k++) bodies += '<tbody>' + chunkHtml(m, k, true) + '</tbody>';
      box.appendChild(gridTable(m, bodies));
    }
    document.body.appendChild(box);
    document.body.classList.add('printing');
    return true;
  }

  /**
   * Called just before the print copy is drawn for the paper chosen ([widthMils] by [heightMils], thousandths
   * of an inch): a sheet wider than the paper shrinks to fit (see [MIN_PRINT_ZOOM]). Long sheets run on to
   * more pages, with the column letters repeated at the top of each.
   */
  function setPrintPaper(widthMils, heightMils) {
    const table = document.querySelector('#print table.grid');
    let zoom = 1;
    if (table) {
      const available = widthMils / 1000 * CSS_PX_PER_INCH - PRINT_MARGINS_PX;
      const width = parseFloat(table.style.width);
      if (width > available && available > 0) zoom = Math.max(MIN_PRINT_ZOOM, available / width);
    }
    document.documentElement.style.setProperty('--print-zoom', String(zoom));
  }

  /** Removes the print copy once the print screen has closed. */
  function finishPrint() {
    const box = document.getElementById('print');
    if (box) box.remove();
    document.body.classList.remove('printing');
  }

  /** The HTML for chunk [k]: its rows, with merges, fills and (unless [plain]) search highlights. */
  function chunkHtml(m, k, plain) {
    const start = k * m.perChunk;
    const end = Math.min(m.rows.length, start + m.perChunk);
    const ncols = m.cols.length;
    const matchSet = plain ? null : search.sets[active];
    const current = search.matches[search.index];

    // Merged cells in this chunk: the first cell of each merge spans it; the rest are skipped. A merge
    // that crosses a chunk boundary is drawn in each chunk, with its value in the first part. Merges can't overlap
    // in Excel; in a broken file the first one listed wins, so no cell is ever merged twice.
    const covered = new Uint8Array((end - start) * ncols);
    const isCovered = function (rp, cp) { return covered[(rp - start) * ncols + cp] === 1; };
    const spans = new Map();
    for (let i = 0; i < m.merges.length; i++) {
      const g = m.merges[i];
      if (g.r1 < start || g.r0 >= end) continue;
      const top = Math.max(g.r0, start);
      const bottom = Math.min(g.r1, end - 1);
      let free = true;
      for (let rp = top; free && rp <= bottom; rp++) {
        for (let cp = g.c0; free && cp <= g.c1; cp++) free = !isCovered(rp, cp);
      }
      if (!free) continue;
      for (let rp = top; rp <= bottom; rp++) {
        const line = (rp - start) * ncols;
        covered.fill(1, line + g.c0, line + g.c1 + 1);
      }
      spans.set(top * KEY + g.c0, {
        rowspan: bottom - top + 1,
        colspan: g.c1 - g.c0 + 1,
        anchorR: g.anchorR,
        anchorC: g.anchorC,
        first: top === g.r0,
      });
    }

    let html = '';
    for (let p = start; p < end; p++) {
      const r = m.rows[p];
      const row = m.data[r];
      html += '<tr data-r="' + r + '" style="height:' + m.heights[p] + 'px"><th>' + (r + 1) + '</th>';
      for (let cp = 0; cp < ncols; cp++) {
        let span = '';
        let cell;
        let r0 = r;
        let c0 = m.cols[cp];
        if (isCovered(p, cp)) {
          const merge = spans.get(p * KEY + cp);
          if (!merge) continue;
          span = (merge.rowspan > 1 ? ' rowspan="' + merge.rowspan + '"' : '') +
            (merge.colspan > 1 ? ' colspan="' + merge.colspan + '"' : '');
          if (merge.first) {
            r0 = merge.anchorR;
            c0 = merge.anchorC;
            const anchorRow = m.data[r0];
            cell = anchorRow && anchorRow[c0];
          } else {
            html += '<td' + span + '></td>';
            continue;
          }
        } else {
          cell = row && row[c0];
        }
        if (!cell) {
          html += '<td' + span + '></td>';
          continue;
        }
        const text = cellText(cell);
        let cls = '';
        switch (cell.t) {
          case 'n': case 'd': cls = 'r'; break;
          case 'b': case 'e': cls = 'c'; break;
          default: if (csv && NUMERIC.test(text)) cls = 'r';
        }
        // Text runs on into empty cells to its right, as in Excel, up to the next filled cell.
        let runOn = 0;
        if (!cls && text && !span) {
          for (let n = cp + 1; n < ncols && n - cp <= MAX_OVERFLOW_CELLS; n++) {
            if (isCovered(p, n) || hasValue(row && row[m.cols[n]])) break;
            runOn += m.widths[n];
          }
          if (runOn > 0) cls = 'ov';
        }
        if (matchSet && matchSet.has(r0 * KEY + c0)) {
          cls += ' hit';
          if (current && current.s === active && current.r === r0 && current.c === c0) cls += ' cur';
        }
        const fill = fillOf(cell);
        html += '<td id="c' + r0 + '_' + c0 + '"' + span +
          (cls ? ' class="' + cls.trim() + '"' : '') +
          (fill ? ' style="background-color:#' + fill + '"' : '') + '>' +
          (runOn > 0 ? '<div style="width:' + (m.widths[cp] + runOn - 8) + 'px">' + escapeHtml(text) + '</div>' : escapeHtml(text)) +
          '</td>';
      }
      html += '</tr>';
    }
    return html;
  }

  function renderChunk(k) {
    const body = document.createElement('tbody');
    body.innerHTML = chunkHtml(view.m, k);
    return body;
  }

  function setSpacer(height) {
    view.spacer = height;
    view.spacerCell.style.height = height + 'px';
  }

  function chunkBodies() {
    return Array.prototype.slice.call(view.table.tBodies, 1);
  }

  function append() {
    view.table.appendChild(renderChunk(view.last + 1));
    view.last++;
    if (view.last - view.first + 1 > MAX_CHUNKS) dropFirst();
  }

  /** Swaps the top chunk for spacer of the same height, so nothing on screen moves. */
  function dropFirst() {
    const body = chunkBodies()[0];
    const height = body.getBoundingClientRect().height;
    view.m.measured[view.first] = height;
    body.remove();
    setSpacer(view.spacer + height);
    view.first++;
  }

  /** Renders the chunk above the first one again, keeping what's on screen in place. */
  function prepend() {
    const m = view.m;
    const k = view.first - 1;
    const body = renderChunk(k);
    view.table.tBodies[0].after(body);
    const height = body.getBoundingClientRect().height;
    const oldSpacer = view.spacer;
    const newSpacer = k === 0 ? 0 : Math.max(0, oldSpacer - chunkHeight(m, k));
    setSpacer(newSpacer);
    m.measured[k] = height;
    view.first = k;
    const moved = newSpacer + height - oldSpacer;
    if (Math.abs(moved) > 0.5) window.scrollBy(0, moved);
    if (view.last - view.first + 1 > MAX_CHUNKS) {
      const bodies = chunkBodies();
      bodies[bodies.length - 1].remove();
      view.last--;
    }
  }

  /** Re-renders around chunk [k] (a jump far down or up), with the spacer standing in for the rows above. */
  function rebuild(k) {
    const m = view.m;
    chunkBodies().forEach(function (body) { body.remove(); });
    const first = Math.max(0, k - 1);
    const last = Math.min(m.chunkCount - 1, first + 2);
    let spacer = 0;
    for (let j = 0; j < first; j++) spacer += chunkHeight(m, j);
    setSpacer(spacer);
    for (let j = first; j <= last; j++) view.table.appendChild(renderChunk(j));
    view.first = first;
    view.last = last;
  }

  function ensureRow(r) {
    const p = view.m.rowPos[r];
    if (p == null || p < 0) return false;
    const k = Math.floor(p / view.m.perChunk);
    if (k < view.first || k > view.last) rebuild(k);
    return true;
  }

  function scrollToRow(r, x) {
    if (!ensureRow(r)) return;
    const tr = view.table.querySelector('tr[data-r="' + r + '"]');
    if (!tr) return;
    const y = tr.getBoundingClientRect().top + window.scrollY - view.head.getBoundingClientRect().height;
    window.scrollTo(x || 0, Math.max(0, y));
  }

  /** The row at the top of the screen and the sideways scroll, to come back to this spot later. */
  function currentPlace() {
    if (!view) return null;
    const below = view.head.getBoundingClientRect().height;
    const bodies = chunkBodies();
    for (let i = 0; i < bodies.length; i++) {
      if (bodies[i].getBoundingClientRect().bottom <= below) continue;
      const rows = bodies[i].rows;
      for (let j = 0; j < rows.length; j++) {
        if (rows[j].getBoundingClientRect().bottom > below) return { row: +rows[j].dataset.r, x: window.scrollX };
      }
    }
    return { row: 0, x: window.scrollX };
  }

  function onScroll() {
    if (frame) return;
    frame = requestAnimationFrame(function () {
      frame = 0;
      fillScreen();
    });
  }

  /** Keeps about two screens of rows rendered above and below what's showing. */
  function fillScreen() {
    if (!view) return;
    const vv = window.visualViewport;
    const height = Math.max(window.innerHeight, vv ? vv.height : 0);
    for (let guard = 0; guard < 3; guard++) {
      const bodies = chunkBodies();
      if (!bodies.length) break;
      const lastBottom = bodies[bodies.length - 1].getBoundingClientRect().bottom;
      const firstTop = bodies[0].getBoundingClientRect().top;
      if (view.last < view.m.chunkCount - 1 && lastBottom < height * 3) {
        append();
      } else if (view.first > 0 && firstTop > -height * 2) {
        prepend();
      } else {
        break;
      }
    }
  }

  function cellElement(match) {
    return document.getElementById('c' + match.r + '_' + match.c);
  }

  /** Finds [query] in every cell's shown text, across all sheets. */
  function runSearch(query) {
    document.querySelectorAll('td.hit').forEach(function (el) { el.classList.remove('hit', 'cur'); });
    search.matches = [];
    search.index = -1;
    search.capped = false;
    search.sets = sheets.map(function () { return null; });
    if (!query) {
      C.post({ type: 'search', current: -1, total: 0, capped: false });
      return;
    }
    const needle = query.toLocaleLowerCase();
    outer:
    for (let s = 0; s < sheets.length; s++) {
      const m = model(sheets[s]);
      const set = new Set();
      search.sets[s] = set;
      for (let p = 0; p < m.rows.length; p++) {
        const r = m.rows[p];
        const row = m.data[r];
        if (!row) continue;
        for (let i = 0; i < m.cols.length; i++) {
          const c = m.cols[i];
          const cell = row[c];
          if (!cell || cell.t === 'z') continue;
          const text = cellText(cell);
          if (!text || text.toLocaleLowerCase().indexOf(needle) < 0) continue;
          if (search.matches.length >= MAX_MATCHES) {
            search.capped = true;
            break outer;
          }
          search.matches.push({ s: s, r: r, c: c });
          set.add(r * KEY + c);
        }
      }
    }
    if (!search.matches.length) {
      C.post({ type: 'search', current: -1, total: 0, capped: false });
      return;
    }
    // Highlight matches already on screen, then start at the first one from here on.
    const set = search.sets[active];
    if (set && view) {
      set.forEach(function (key) {
        const el = document.getElementById('c' + Math.floor(key / KEY) + '_' + (key % KEY));
        if (el) el.classList.add('hit');
      });
    }
    const here = currentPlace();
    const fromRow = here ? here.row : 0;
    let start = search.matches.findIndex(function (m) { return m.s === active && m.r >= fromRow; });
    if (start < 0) start = search.matches.findIndex(function (m) { return m.s > active; });
    goTo(start < 0 ? 0 : start);
  }

  function goTo(index) {
    const previous = search.matches[search.index];
    if (previous) {
      const el = cellElement(previous);
      if (el) el.classList.remove('cur');
    }
    search.index = index;
    const match = search.matches[index];
    if (match.s !== active) {
      show(match.s);
      C.post({ type: 'sheet', index: match.s });
    }
    if (view && ensureRow(match.r)) {
      let el = cellElement(match);
      if (el) {
        el.classList.add('hit', 'cur');
        el.scrollIntoView({ block: 'center', inline: 'center' });
        fillScreen();
        el = cellElement(match);
        if (el) el.classList.add('hit', 'cur');
      }
    }
    C.post({ type: 'search', current: index, total: search.matches.length, capped: search.capped });
  }
})();
