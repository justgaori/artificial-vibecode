// 프롬프트 타임라인 SVG: x = 세션 시작 후 경과 시간, 막대 = 프롬프트별 토큰(입력/출력), 선 = 누적 토큰
function renderTimeline(svg, prompts, durationMs) {
  const W = 1000, H = 240, L = 60, R = 60, T = 20, B = 36;
  const total = Math.max(durationMs || 0, ...prompts.map(p => p.elapsedMs + p.latencyMs), 1000);
  const maxBar = Math.max(1, ...prompts.map(p => p.promptTokens + p.completionTokens));
  const cumTotal = Math.max(1, prompts.reduce((a, p) => a + p.promptTokens + p.completionTokens, 0));
  const x = ms => L + (W - L - R) * ms / total;
  const yBar = v => H - B - (H - T - B) * v / maxBar;
  const yCum = v => H - B - (H - T - B) * v / cumTotal;
  let s = `<rect x="0" y="0" width="${W}" height="${H}" fill="#0b1220"/>`;
  s += `<line x1="${L}" y1="${H - B}" x2="${W - R}" y2="${H - B}" stroke="#475569"/>`;
  for (let i = 0; i <= 5; i++) {
    const ms = total * i / 5;
    s += `<text x="${x(ms)}" y="${H - B + 16}" fill="#94a3b8" font-size="12" text-anchor="middle">${total < 60000 ? (ms / 1000).toFixed(1) + '초' : PB.fmtDuration(ms)}</text>`;
  }
  s += `<text x="${L - 8}" y="${T + 4}" fill="#94a3b8" font-size="11" text-anchor="end">${maxBar}</text>`;
  s += `<text x="${W - R + 8}" y="${T + 4}" fill="#f59e0b" font-size="11">${cumTotal}</text>`;
  const bw = Math.max(6, Math.min(28, (W - L - R) / Math.max(prompts.length * 3, 1)));
  let cum = 0, path = `M ${x(0)} ${yCum(0)}`;
  prompts.forEach(p => {
    const cx = x(p.elapsedMs);
    const yIn = yBar(p.promptTokens), yAll = yBar(p.promptTokens + p.completionTokens);
    s += `<rect x="${cx - bw / 2}" y="${yIn}" width="${bw}" height="${H - B - yIn}" fill="#38bdf8"><title>#${p.seq} 입력 ${p.promptTokens}</title></rect>`;
    s += `<rect x="${cx - bw / 2}" y="${yAll}" width="${bw}" height="${yIn - yAll}" fill="#a78bfa"><title>#${p.seq} 출력 ${p.completionTokens}</title></rect>`;
    s += `<text x="${cx}" y="${yAll - 4}" fill="#e5e7eb" font-size="11" text-anchor="middle">#${p.seq}</text>`;
    cum += p.promptTokens + p.completionTokens;
    path += ` L ${x(p.elapsedMs)} ${yCum(cum)}`;
  });
  if (durationMs) {
    path += ` L ${x(durationMs)} ${yCum(cum)}`;
    s += `<line x1="${x(durationMs)}" y1="${T}" x2="${x(durationMs)}" y2="${H - B}" stroke="#22c55e" stroke-dasharray="4 3"/>`;
    s += `<text x="${x(durationMs) - 4}" y="${T + 12}" fill="#22c55e" font-size="12" text-anchor="end">제출</text>`;
  }
  s += `<path d="${path}" fill="none" stroke="#f59e0b" stroke-width="2"/>`;
  s += `<g font-size="12"><rect x="${L}" y="4" width="10" height="10" fill="#38bdf8"/><text x="${L + 14}" y="13" fill="#cbd5e1">입력 토큰</text>
        <rect x="${L + 90}" y="4" width="10" height="10" fill="#a78bfa"/><text x="${L + 104}" y="13" fill="#cbd5e1">출력 토큰</text>
        <line x1="${L + 180}" y1="9" x2="${L + 196}" y2="9" stroke="#f59e0b" stroke-width="2"/><text x="${L + 200}" y="13" fill="#cbd5e1">누적 토큰(오른쪽 축)</text></g>`;
  svg.setAttribute('viewBox', `0 0 ${W} ${H}`);
  svg.innerHTML = s;
}
