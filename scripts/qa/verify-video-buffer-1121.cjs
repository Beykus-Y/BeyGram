'use strict';
const fs = require('node:fs');
const testClass = 'com.beykus.beygram.ui.screens.chat.VideoStartBufferQaTest';
const testMethod = 'compareRealGrowingFileAndCompleteFile';
const pattern = /^BG_VIDEO_QA_ROW round=([1-5]) growing=(true|false) buffer=(default|100|250|500|1000) ttff_ms=(\d+) seek_ready_ms=(\d+) rebuffers=(\d+) rebuffer_ms=(\d+)$/;
const keys = ['true/default', 'true/100', 'true/250', 'true/500', 'true/1000', 'false/default', 'false/100'];
const end = 'BG_VIDEO_QA_CONTROLS_OK samples=35 seed=1121';

function validateRaw(raw) {
  const clean = raw.replace(/\r/g, '').trimEnd();
  if (/FAILURES!!!|INSTRUMENTATION_(?:FAILED|ABORTED)|Process crashed|^onError:|^INSTRUMENTATION_(?:RESULT|STATUS): (?:shortMsg|longMsg|stack)=/m.test(clean)) {
    throw new Error('instrumentation reported failure');
  }
  const lines = clean.split('\n');
  let events = 0;
  let fields = new Map();
  for (const [i, line] of lines.entries()) {
    const field = /^INSTRUMENTATION_STATUS: ([^=]+)=(.*)$/.exec(line);
    if (field) {
      if (fields.has(field[1])) throw new Error('duplicate status field');
      fields.set(field[1], field[2]);
    } else if (line.startsWith('INSTRUMENTATION_STATUS_CODE:')) {
      if (events > 1 || line !== 'INSTRUMENTATION_STATUS_CODE: ' + ['1', '0'][events] ||
          fields.get('class') !== testClass || fields.get('test') !== testMethod ||
          fields.get('numtests') !== '1' || fields.get('current') !== '1') {
        throw new Error('unexpected test identity or status');
      }
      events++;
      fields = new Map();
    } else if (line.startsWith('INSTRUMENTATION_CODE:')) {
      if (events !== 2 || fields.size || line !== 'INSTRUMENTATION_CODE: -1' || i !== lines.length - 1) {
        throw new Error('invalid instrumentation footer');
      }
      return;
    }
  }
  throw new Error('missing instrumentation footer');
}

function validateRows(input) {
  const rows = new Map(keys.map(key => [key, new Map()]));
  const lines = input.replace(/\r/g, '').trim().split('\n');
  if (lines.pop() !== end || lines.length !== 35) throw new Error('missing or incomplete control receipt');
  for (const line of lines) {
    const m = pattern.exec(line);
    if (!m) throw new Error('invalid numeric receipt');
    const chosen = rows.get(m[2] + '/' + m[3]);
    if (!chosen || chosen.has(m[1])) throw new Error('unexpected or duplicate case / round');
    const v = m.slice(4).map(Number);
    if (v.some(n => !Number.isSafeInteger(n) || n > 30_000)) throw new Error('invalid duration/count');
    chosen.set(m[1], v);
  }
  if ([...rows.values()].some(rounds => rounds.size !== 5) ||
      [...rows.get('true/default').values()].filter(v => v[2] > 0 && v[3] > 0).length < 3 ||
      [...rows.values()].some(rounds => [...rounds.values()].some(v => (v[2] === 0) !== (v[3] === 0))) ||
      ['false/default', 'false/100'].some(key => [...rows.get(key).values()].some(v => v[2] > 0))) {
    throw new Error('invalid starvation / complete-file control');
  }
  return Object.fromEntries([...rows].map(([key, rounds]) => {
    const entries = [...rounds.values()];
    return [key, Object.fromEntries(['ttff_ms', 'seek_ready_ms', 'rebuffers', 'rebuffer_ms'].map((name, col) => {
      const sorted = entries.map(v => v[col]).sort((a, b) => a - b);
      return [name, { median: sorted[2], min: sorted[0], max: sorted[4], n: 5 }];
    }))];
  }));
}

function fixtures() {
  const status = code => 'INSTRUMENTATION_STATUS: class=' + testClass +
    '\nINSTRUMENTATION_STATUS: current=1\nINSTRUMENTATION_STATUS: numtests=1\nINSTRUMENTATION_STATUS: test=' + testMethod +
    '\nINSTRUMENTATION_STATUS_CODE: ' + code + '\n';
  const raw = status(1) + status(0) + 'INSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n';
  const lines = keys.flatMap(key => [1, 2, 3, 4, 5].map(round => {
    const [growing, buffer] = key.split('/');
    return 'BG_VIDEO_QA_ROW round=' + round + ' growing=' + growing + ' buffer=' + buffer +
      ' ttff_ms=1274 seek_ready_ms=286 rebuffers=' + (growing === 'true' ? '1 rebuffer_ms=3000' : '0 rebuffer_ms=0');
  }));
  const withEnd = lines.join('\n') + '\n' + end + '\n';
  validateRaw(raw.replace(/\n/g, '\r\n'));
  const r = validateRows(withEnd);
  if (r['true/default'].ttff_ms.median !== 1274 || r['false/100'].rebuffers.max !== 0) throw new Error('bad summary');
  const controls = [
    () => validateRaw('OK (1 test)\n'),
    () => validateRaw(raw.replace('STATUS_CODE: 0', 'STATUS_CODE: -2')),
    () => validateRaw(raw.replace('INSTRUMENTATION_CODE: -1', '')),
    () => validateRows(withEnd.replaceAll('rebuffers=1 rebuffer_ms=3000', 'rebuffers=0 rebuffer_ms=0')),
    () => validateRows(withEnd.replaceAll('rebuffers=0 rebuffer_ms=0', 'rebuffers=1 rebuffer_ms=2')),
    () => validateRows(withEnd.replace('round=2 growing=true buffer=default', 'round=1 growing=true buffer=default')),
    () => validateRows(withEnd.replace(end, '')),
  ];
  for (const rejected of controls) {
    let bad = false;
    try { rejected(); } catch { bad = true; }
    if (!bad) throw new Error('invalid receipt accepted');
  }
  return controls.length;
}

if (process.argv[2] === '--fixtures') {
  console.log('BG_VIDEO_QA_RECEIPT_FIXTURES_OK negative=' + fixtures());
} else {
  validateRaw(fs.readFileSync(process.argv[2], 'utf8'));
  const summary = validateRows(fs.readFileSync(process.argv[3], 'utf8'));
  console.log(JSON.stringify(summary, null, 2));
}
