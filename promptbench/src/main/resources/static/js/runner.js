// 채점기: 사용자 코드를 브라우저 Web Worker 안에서 테스트 1건씩 실행한다.
// - 테스트마다 새 Worker 를 만들고, 제한 시간이 지나면 terminate() 로 강제 종료한다(무한 루프 대비).
// - Worker 안에서는 fetch / XMLHttpRequest / importScripts 등을 막는다.
// - 반환값은 JSON.stringify 해서 서버로 보내고, 기대값 비교는 서버가 한다.
const PBRunner = (() => {
  const workerSource = `
    self.fetch = undefined; self.XMLHttpRequest = undefined; self.WebSocket = undefined;
    self.importScripts = function () { throw new Error('importScripts 는 사용할 수 없습니다.'); };
    self.onmessage = function (e) {
      const { code, fn, args } = e.data;
      const logs = [];
      const console = { log: (...a) => logs.push(a.map(String).join(' ')), error: (...a) => logs.push(a.map(String).join(' ')) };
      try {
        const f = new Function('console', code + '\\n;return (typeof ' + fn + ' === "function") ? ' + fn + ' : undefined;')(console);
        if (typeof f !== 'function') throw new Error('함수 ' + fn + ' 를 찾을 수 없습니다. 함수 이름을 확인하세요.');
        const t0 = performance.now();
        const r = f(...args);
        const ms = performance.now() - t0;
        let out;
        try { out = JSON.stringify(r === undefined ? null : r); } catch (err) { throw new Error('반환값을 JSON 으로 바꿀 수 없습니다: ' + err.message); }
        self.postMessage({ ok: true, result: out === undefined ? 'null' : out, ms, logs });
      } catch (err) {
        self.postMessage({ ok: false, error: String((err && err.message) || err), logs });
      }
    };`;
  const url = URL.createObjectURL(new Blob([workerSource], { type: 'application/javascript' }));

  function runOne(code, fn, args, timeoutMs) {
    return new Promise(resolve => {
      const w = new Worker(url);
      const timer = setTimeout(() => { w.terminate(); resolve({ ok: false, error: `시간 초과 (${timeoutMs}ms)` }); }, timeoutMs);
      w.onmessage = e => { clearTimeout(timer); w.terminate(); resolve(e.data); };
      w.onerror = e => { clearTimeout(timer); w.terminate(); e.preventDefault(); resolve({ ok: false, error: '문법/실행 오류: ' + (e.message || '알 수 없음') }); };
      w.postMessage({ code, fn, args: JSON.parse(JSON.stringify(args)) });
    });
  }

  /** inputs: 테스트별 args 배열의 배열. 반환: 서버 ExecutionOutput 형식 배열 */
  async function runAllJs(code, fn, inputs, { timeoutMs = 2000, onProgress } = {}) {
    const outputs = [];
    for (let i = 0; i < inputs.length; i++) {
      const r = await runOne(code, fn, inputs[i], timeoutMs);
      outputs.push({ index: i, ok: !!r.ok, result: r.ok ? r.result : null, error: r.ok ? null : r.error, timeMs: r.ms ?? null, logs: r.logs || [] });
      onProgress && onProgress(i + 1, inputs.length);
    }
    return outputs;
  }

  // 객체 키 순서를 무시한 간단 비교(예시 실행 화면 표시용; 실제 채점은 서버)
  function sameJson(a, b) {
    if (typeof a === 'number' && typeof b === 'number') return Math.abs(a - b) < 1e-9;
    if (Array.isArray(a) && Array.isArray(b)) return a.length === b.length && a.every((x, i) => sameJson(x, b[i]));
    if (a && b && typeof a === 'object' && typeof b === 'object' && !Array.isArray(a) && !Array.isArray(b)) {
      const ka = Object.keys(a), kb = Object.keys(b);
      return ka.length === kb.length && ka.every(k => k in b && sameJson(a[k], b[k]));
    }
    return a === b;
  }

  function isBundle(code) {
    const t = (code || '').trim();
    return t.startsWith('{') && t.includes('"html"');
  }

  function lookup(data, path) {
    let cur = data;
    for (const part of path.split('.')) {
      if (cur == null || typeof cur !== 'object') return '';
      cur = cur[part];
    }
    if (cur == null) return '';
    return typeof cur === 'object' ? JSON.stringify(cur) : String(cur);
  }

  function applyEl(src, data, locals) {
    return String(src || '').replace(/\$\{([A-Za-z0-9_.]+)}/g, (_, path) => lookupScoped(data, locals || {}, path));
  }

  function lookupScoped(data, locals, path) {
    const parts = path.split('.');
    let cur = Object.prototype.hasOwnProperty.call(locals, parts[0]) ? locals[parts[0]] : data;
    const start = Object.prototype.hasOwnProperty.call(locals, parts[0]) ? 1 : 0;
    for (let i = start; i < parts.length; i++) {
      if (cur == null || typeof cur !== 'object') return '';
      cur = cur[parts[i]];
    }
    if (cur == null) return '';
    return typeof cur === 'object' ? JSON.stringify(cur) : String(cur);
  }

  function lookupNode(data, locals, path) {
    const parts = path.split('.');
    let cur = Object.prototype.hasOwnProperty.call(locals, parts[0]) ? locals[parts[0]] : data;
    const start = Object.prototype.hasOwnProperty.call(locals, parts[0]) ? 1 : 0;
    for (let i = start; i < parts.length; i++) {
      if (cur == null || typeof cur !== 'object') return undefined;
      cur = cur[parts[i]];
    }
    return cur;
  }

  function isEmptyNode(n) {
    if (n == null) return true;
    if (Array.isArray(n)) return n.length === 0;
    if (typeof n === 'string') return n === '';
    return false;
  }

  function readBlock(src, from) {
    let depth = 1, i = from, elseTag = -1;
    while (i < src.length) {
      const tag = src.indexOf('<%', i);
      if (tag < 0) break;
      const close = src.indexOf('%>', tag);
      if (close < 0) break;
      const d = src.slice(tag + 2, close).trim();
      if (d.startsWith('if ') || d.startsWith('for ')) depth++;
      else if (d === 'end') {
        depth--;
        if (depth === 0) {
          const thenBody = elseTag < 0 ? src.slice(from, tag) : src.slice(from, elseTag);
          const elseBody = elseTag < 0 ? null : src.slice(src.indexOf('%>', elseTag) + 2, tag);
          return { thenBody, elseBody, next: close + 2 };
        }
      } else if (d === 'else' && depth === 1 && elseTag < 0) elseTag = tag;
      i = close + 2;
    }
    return { thenBody: src.slice(from), elseBody: null, next: src.length };
  }

  function condition(directive, data, locals) {
    let m = directive.match(/^if\s+empty\s+([A-Za-z0-9_.]+)$/);
    if (m) return isEmptyNode(lookupNode(data, locals, m[1]));
    m = directive.match(/^if\s+not\s+empty\s+([A-Za-z0-9_.]+)$/);
    if (m) return !isEmptyNode(lookupNode(data, locals, m[1]));
    m = directive.match(/^if\s+([A-Za-z0-9_.]+)\s*==\s*"([^"]*)"$/);
    if (m) return lookupScoped(data, locals, m[1]) === m[2];
    return false;
  }

  function expand(src, data, locals) {
    let out = '';
    let i = 0;
    while (i < src.length) {
      const tag = src.indexOf('<%', i);
      if (tag < 0) { out += applyEl(src.slice(i), data, locals); break; }
      out += applyEl(src.slice(i, tag), data, locals);
      const close = src.indexOf('%>', tag);
      if (close < 0) { out += applyEl(src.slice(tag), data, locals); break; }
      const directive = src.slice(tag + 2, close).trim();
      const after = close + 2;
      if (directive.startsWith('if ') || directive.startsWith('for ')) {
        const block = readBlock(src, after);
        if (directive.startsWith('for ')) {
          const fm = directive.match(/^for\s+([A-Za-z_][A-Za-z0-9_]*)\s+in\s+([A-Za-z0-9_.]+)$/);
          const arr = fm ? lookupNode(data, locals, fm[2]) : null;
          if (Array.isArray(arr)) {
            for (const item of arr) out += expand(block.thenBody, data, { ...locals, [fm[1]]: item });
          }
        } else if (condition(directive, data, locals)) out += expand(block.thenBody, data, locals);
        else if (block.elseBody != null) out += expand(block.elseBody, data, locals);
        i = block.next;
      } else i = after;
    }
    return out;
  }

  /** HTML·CSS·JSP 를 한 문서로 합친다. 서버 PageBundle 과 같은 규칙. */
  function renderBundle(code, args) {
    const files = JSON.parse(code);
    const data = Array.isArray(args) && args.length ? args[0] : {};
    const css = files.css || '';
    const jsp = expand(String(files.jsp || '').replace(/<%--[\s\S]*?--%>/g, ''), data, {});
    let html = expand(files.html || '', data, {});
    const style = '<style>' + css + '</style>';
    if (html.includes('</head>')) html = html.replace('</head>', style + '</head>');
    else html = '<!doctype html><html><head><meta charset="utf-8">' + style + '</head><body>' + html + '</body></html>';
    if (html.includes('</body>')) html = html.replace('</body>', jsp + '</body>');
    else html += jsp;
    return html;
  }

  async function runAll(code, fn, inputs, opts) {
    if (!isBundle(code)) return runAllJs(code, fn, inputs, opts);
    const outputs = [];
    const list = inputs || [];
    for (let i = 0; i < list.length; i++) {
      try {
        const html = renderBundle(code, list[i]);
        outputs.push({ index: i, ok: true, result: JSON.stringify(html), error: null, timeMs: 0, logs: [] });
      } catch (e) {
        outputs.push({ index: i, ok: false, result: null, error: e.message, timeMs: null, logs: [] });
      }
      opts && opts.onProgress && opts.onProgress(i + 1, list.length);
    }
    return outputs;
  }

  return { runAll, runOne, sameJson, isBundle, renderBundle };
})();
