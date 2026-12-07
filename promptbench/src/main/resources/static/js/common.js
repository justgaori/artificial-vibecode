// 공통 유틸
const PB = {
  async api(path, opts = {}) {
    const u = PB.user.get();
    const res = await fetch(path, {
      ...opts,
      headers: { 'Content-Type': 'application/json', ...(u && u.token ? { 'X-PB-User-Token': u.token } : {}), ...(opts.headers || {}) },
      body: opts.body && typeof opts.body !== 'string' ? JSON.stringify(opts.body) : opts.body,
    });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { data = text; }
    if (!res.ok) { const err = new Error((data && data.error) || `요청 실패 (${res.status})`); err.status = res.status; err.data = data; throw err; }
    return data;
  },
  // 가벼운 신원: 닉네임 + 무작위 토큰을 이 브라우저 localStorage 에 저장 (비밀번호 없음)
  user: {
    get() { try { return JSON.parse(localStorage.getItem('pb.user') || 'null'); } catch { return null; } },
    set(u) { localStorage.setItem('pb.user', JSON.stringify({ id: u.id, nickname: u.nickname, token: u.token })); },
    clear() { localStorage.removeItem('pb.user'); },
  },
  verifiedBadge(source, mismatch) {
    if (source === 'SERVER') return mismatch ? '<span class="badge bad" title="브라우저 미리보기와 서버 채점 결과가 달랐습니다. 서버 결과가 최종입니다.">서버 검증 · 불일치</span>'
                                             : '<span class="badge ok" title="서버가 제출 코드를 다시 실행해 채점했습니다">서버 검증</span>';
    if (source === 'SITE7' || source === 'SITE8') return '<span class="badge ok" title="실제 사이트 스크린샷과 비교했습니다">스크린샷 비교</span>';
    if (source === 'SITE' || source === 'SITE2' || source === 'SITE3' || source === 'SITE4' || source === 'SITE5' || source === 'SITE6') return '<span class="badge ok" title="화면에 보이는 구역, 데이터, 여백, 글자 크기, 대비, 메뉴 링크를 채점했습니다">화면 채점</span>';
    return '';
  },
  esc(s) {
    return String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  },
  q(name) { return new URLSearchParams(location.search).get(name); },
  fmtDuration(ms) {
    const s = Math.max(0, Math.floor(ms / 1000));
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
    const pad = n => String(n).padStart(2, '0');
    return h > 0 ? `${h}:${pad(m)}:${pad(sec)}` : `${pad(m)}:${pad(sec)}`;
  },
  fmtUsd(v) { return '$' + Number(v || 0).toFixed(6); },
  fmtPct(v) { return Math.round((v || 0) * 1000) / 10 + '%'; },
  fmtNum(v) { return Number(v || 0).toLocaleString('ko-KR'); },
  fmtTime(iso) { return iso ? new Date(iso).toLocaleString('ko-KR') : '-'; },
  dataBadge(simulated) {
    return simulated ? '<span class="badge mock" title="API 키 없이 실행된 모의 LLM 값입니다">모의 데이터</span>'
                     : '<span class="badge real" title="OpenRouter 응답 usage 값">실측</span>';
  },
  statusBadge(status) {
    const map = { VALIDATED: ['ok', '출제 가능'], PENDING_VALIDATION: ['pending', '검증 대기'], REJECTED: ['bad', '검증 실패'],
                  IN_PROGRESS: ['pending', '진행 중'], SUBMITTED: ['ok', '제출 완료'] };
    const [cls, label] = map[status] || ['', status];
    return `<span class="badge ${cls}">${label}</span>`;
  },
  // 채팅 응답의 ```코드``` 블록을 <pre>로 렌더링 (나머지는 이스케이프)
  renderMarkdownLite(text) {
    const parts = String(text ?? '').split(/```(?:[a-zA-Z]*)\n?/);
    return parts.map((p, i) => i % 2 === 1 ? `<pre>${PB.esc(p)}</pre>` : PB.esc(p)).join('');
  },
  async config() {
    if (!PB._config) PB._config = await PB.api('/api/config');
    return PB._config;
  },
  async renderModeBanner(el) {
    try {
      const c = await PB.config();
      const who = c.provider === 'gemini' ? 'Gemini' : 'OpenRouter';
      let html = c.mock
        ? `<div class="banner mock"><b>모의(Mock) 모드</b> — ${c.startupNotice ? PB.esc(c.startupNotice) : 'API 키가 설정되지 않아'} 미리 준비된 문제와 답변을 사용합니다. 화면의 토큰·비용·지연시간은 모두 <b>모의 데이터</b>입니다.</div>`
        : `<div class="banner real"><b>${who} 모드</b> — 모델 <code>${PB.esc(c.model)}</code>. 토큰은 API 응답의 usage 값을 그대로 기록합니다.${c.priceRegistered ? '' : ' (단가 미등록: 비용 0 표시)'}</div>`;
      if (c.fallbackCount) html += `<div class="banner mock"><b>실제 AI 호출 실패 ${c.fallbackCount}회</b> — 그 응답은 모의 답변으로 대신했고 '모의'로 표시됩니다. 마지막 원인: ${PB.esc(c.fallbackReason || '')}</div>`;
      el.innerHTML = html;
    } catch (e) { el.innerHTML = `<div class="banner mock error">서버 설정을 불러오지 못했습니다: ${PB.esc(e.message)}</div>`; }
  },
};
document.addEventListener('DOMContentLoaded', () => {
  const path = location.pathname;
  document.querySelectorAll('header.top nav a').forEach(a => {
    const href = a.getAttribute('href') || '';
    const home = href === '/' || href.endsWith('index.html');
    const here = home ? (path === '/' || path.endsWith('/index.html')) : path.endsWith(href);
    if (here) a.classList.add('on');
  });
  document.querySelectorAll('main table').forEach(t => {
    if (t.parentElement && t.parentElement.classList.contains('table-scroll')) return;
    const wrap = document.createElement('div');
    wrap.className = 'table-scroll';
    t.parentNode.insertBefore(wrap, t);
    wrap.appendChild(t);
  });
});
