// docs/demo/format-tests/*.json 을 문제 257 에 제출해 서버 재채점 점수를 표로 낸다(Gemini 호출 없음).
// 사용: node scripts/format-tests.mjs [결과.json]   (서버가 8080 에서 떠 있어야 함)
import fs from 'fs';
import path from 'path';
const B = process.env.PB_URL || 'http://localhost:8080';
const dir = path.join('docs', 'demo', 'format-tests');
const j = async (u, o) => { const r = await fetch(B + u, o); if (!r.ok) throw new Error(u + ' ' + r.status + ' ' + await r.text()); return r.json(); };
const post = (u, b) => j(u, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(b) });
const names = fs.readdirSync(dir).filter(f => f.endsWith('.json')).sort();
const rows = [];
for (const f of names) {
  const code = fs.readFileSync(path.join(dir, f), 'utf8');
  const s = await post('/api/sessions', { problemId: 257, nickname: '형식점검', model: 'gemini-3.5-flash-lite' });
  await post(`/api/sessions/${s.id}/submit`, { code, outputs: [], pasteCount: 0, pastedChars: 0 });
  const r = await j(`/api/sessions/${s.id}/report`);
  const parts = r.score.parts;
  rows.push({ name: f.replace('.json', ''), id: s.id, pass: `${r.session.passedCount}/${r.session.totalCount}`, total: r.score.total, grade: r.score.grade,
    screen: parts[0].points, zone: parts[1].points, ux: parts[2].points, zoneReason: parts[1].reason,
    items: Object.fromEntries((parts[2].items || []).map(i => [i.name, { p: i.points, why: i.reason }])) });
}
console.log('name'.padEnd(24), 'id'.padEnd(5), 'pass', 'total'.padStart(6), 'screen', 'zone'.padStart(5), 'ux'.padStart(5), '대비 크기 넘침 반응 색간격');
for (const r of rows) {
  const it = n => String(r.items[n]?.p ?? '-').padStart(3);
  console.log(r.name.padEnd(24), String(r.id).padEnd(5), r.pass.padEnd(4), String(r.total).padStart(6), String(r.screen).padStart(6), String(r.zone).padStart(5), String(r.ux).padStart(5),
    it('글자 대비'), it('글자 크기'), it('가로 넘침'), it('반응형'), it('색·간격 일관성'));
}
if (process.argv[2]) fs.writeFileSync(process.argv[2], JSON.stringify(rows, null, 2), 'utf8');
console.log('IDS', rows.map(r => r.id).join(','));