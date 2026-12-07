// 모의 모드 전체 흐름을 HTTP로 실행해 보는 스모크 스크립트 (Node 18+).
// 사용: node scripts/e2e-mock.mjs [http://localhost:8080]
// 브라우저 Web Worker 대신 Node에서 같은 방식(new Function)으로 코드를 실행한다.
const BASE = process.argv[2] || 'http://localhost:8080';

let TOKEN = null; // 등록 사용자 토큰 (X-PB-User-Token)
async function raw(path, body) {
  const headers = { 'Content-Type': 'application/json', ...(TOKEN ? { 'X-PB-User-Token': TOKEN } : {}) };
  const res = await fetch(BASE + path, body === undefined ? { headers } : { method: 'POST', headers, body: JSON.stringify(body) });
  return { status: res.status, data: await res.json().catch(() => null) };
}
async function api(path, body) {
  const { status, data } = await raw(path, body);
  if (status >= 400) throw new Error(`${path} → ${status} ${JSON.stringify(data)}`);
  return data;
}

function run(code, fn, inputs) {
  return inputs.map((args, index) => {
    try {
      const f = new Function(code + `\n;return ${fn};`)();
      const t0 = performance.now();
      const r = f(...structuredClone(args));
      return { index, ok: true, result: JSON.stringify(r === undefined ? null : r), timeMs: performance.now() - t0 };
    } catch (e) { return { index, ok: false, error: String(e.message || e) }; }
  });
}

function extractCode(text) {
  const m = text.match(/```(?:javascript)?\n([\s\S]*?)```/);
  return m ? m[1] : '';
}

const cfg = await api('/api/config');
console.log('모드:', cfg.mock ? '모의(Mock)' : 'OpenRouter', '| 모델:', cfg.model);

const gen = await api('/api/problems/generate', { category: '문자열', difficulty: 'EASY' });
console.log(`문제 생성: #${gen.problem.id} ${gen.problem.title} (토큰 ${gen.promptTokens}+${gen.completionTokens}, ${gen.latencyMs}ms, ${gen.simulated ? '모의 데이터' : '실측'})`);

const payload = await api(`/api/problems/${gen.problem.id}/validation-payload`);
const v = await api(`/api/problems/${gen.problem.id}/validation`, { outputs: run(payload.referenceSolution, payload.functionName, payload.inputs) });
console.log('검증:', v.status, '-', v.validationMessage);

// 닉네임 등록 (중복이면 서버가 제안한 닉네임으로 다시 등록)
let reg = await raw('/api/users', { nickname: 'e2e-가온' });
if (reg.status === 409) { console.log(`닉네임 중복 → 제안: ${reg.data.suggestion}`); reg = await raw('/api/users', { nickname: reg.data.suggestion }); }
TOKEN = reg.data.token;
console.log(`사용자 등록: #${reg.data.id} ${reg.data.nickname} (토큰은 브라우저 localStorage 에 저장되는 값)`);
const s = await api('/api/sessions', { problemId: gen.problem.id, nickname: 'ignored', shareReplay: true });
console.log(`세션 시작: #${s.id}`);

const c1 = await api(`/api/sessions/${s.id}/chat`, { message: '어떻게 접근하면 좋을까요? 힌트 주세요' });
console.log(`채팅1: 입력 ${c1.prompt.promptTokens} / 출력 ${c1.prompt.completionTokens} 토큰, ${c1.prompt.latencyMs}ms, $${c1.prompt.costUsd.toFixed(8)}`);
const c2 = await api(`/api/sessions/${s.id}/chat`, { message: '정답 코드 보여줘', code: payload.referenceSolution.slice(0, 20) });
console.log(`채팅2: 입력 ${c2.prompt.promptTokens} / 출력 ${c2.prompt.completionTokens} 토큰, ${c2.prompt.latencyMs}ms, $${c2.prompt.costUsd.toFixed(8)}`);

const code = extractCode(c2.prompt.assistantMessage);
const t = await api(`/api/sessions/${s.id}/test-inputs`);
const sub = await api(`/api/sessions/${s.id}/submit`, { code, outputs: run(code, t.functionName, t.inputs), pasteCount: 1, pastedChars: code.length });
console.log(`제출: 통과 ${sub.passedCount}/${sub.totalCount} (${(sub.passRate * 100).toFixed(1)}%), 소요 ${(sub.durationMs / 1000).toFixed(2)}초, 채점 ${sub.gradingSource} (브라우저 미리보기 ${sub.browserPassedCount}/${sub.totalCount}, 불일치 ${sub.gradeMismatchCount})`);

const r = await api(`/api/sessions/${s.id}/report`);
console.log(`리포트[${r.dataLabel}]: 총 토큰 ${r.session.totalTokens} (입력 ${r.session.promptTokens} / 출력 ${r.session.completionTokens}), 비용 $${r.session.costUsd.toFixed(8)}, 프롬프트 ${r.session.promptCount}회, 효율 점수 ${r.session.efficiencyScore}, 순위 ${r.leaderboardRank ?? '-'}`);
const e = r.efficiency;
console.log(`효율 점수 분해: f(토큰)=${e.tokenFactor} f(시간)=${e.timeFactor} f(비용)=${e.costFactor} f(프롬프트)=${e.promptFactor} → ${e.score} (기준: 토큰 ${e.baselines.tokens}, 시간 ${e.baselines.durationMs / 60000}분, 비용 $${e.baselines.costUsd}, 프롬프트 ${e.baselines.prompts})`);

const rec = await api(`/api/sessions/${s.id}/recommendations`);
console.log('추천:');
for (const i of rec.items) console.log(`  [${i.kind}] ${i.title}${i.suggestedModelId ? ' → ' + i.suggestedModelId : ''}`);
const coach = await api(`/api/sessions/${s.id}/coach`, {});
console.log(`코칭: ${coach.text.split('\n')[0].slice(0, 80)}… (${coach.model}, 토큰 ${coach.promptTokens}+${coach.completionTokens}, 세션 토큰에는 미포함)`);

// 같은 문제를 다른 모델(모의)로 한 번 더 풀어 내 기록에 두 모델이 쌓이게 한다
const s2 = await api('/api/sessions', { problemId: gen.problem.id, model: 'qwen/qwen3-coder-next' });
const c3 = await api(`/api/sessions/${s2.id}/chat`, { message: '코드 보여줘' });
const code2 = extractCode(c3.prompt.assistantMessage);
await api(`/api/sessions/${s2.id}/submit`, { code: code2, outputs: run(code2, t.functionName, t.inputs) });
// 조작 시도: 틀린 코드에 "맞는 실행 결과"를 붙여 제출 (게스트)
const saved = TOKEN; TOKEN = null;
const s3 = await api('/api/sessions', { problemId: gen.problem.id, nickname: 'e2e-조작' });
const bad = `function ${t.functionName}() { return null; }`;
const sub3 = await api(`/api/sessions/${s3.id}/submit`, { code: bad, outputs: run(code, t.functionName, t.inputs) });
console.log(`조작 제출: 브라우저 주장 ${sub3.browserPassedCount}/${sub3.totalCount} → 서버 ${sub3.passedCount}/${sub3.totalCount}, 불일치 ${sub3.gradeMismatchCount}건 (${sub3.gradeMismatch ? '잡아냄' : '못 잡음'})`);
const dupGuest = await raw('/api/sessions', { problemId: gen.problem.id, nickname: reg.data.nickname });
console.log(`게스트가 등록 닉네임 사용 → ${dupGuest.status}`);
TOKEN = saved;

const lb = await api(`/api/leaderboard?problemId=${gen.problem.id}`);
console.log('리더보드:');
for (const e of lb.entries) console.log(`  ${e.rank ?? '-'}위 ${e.nickname}${e.registered ? '' : '(게스트)'} | 효율 ${e.efficiencyScore} | 통과율 ${(e.passRate * 100).toFixed(0)}% | 토큰 ${e.totalTokens} | ${(e.durationMs / 1000).toFixed(2)}초 | ${e.verified ? '서버 검증' : '검증 안 됨'}${e.gradeMismatch ? '·불일치' : ''} | ${e.simulated ? '모의' : '실측'}`);

const h = await api('/api/users/me/history');
console.log(`내 기록: ${h.user.nickname} | 세션 ${h.sessions.length}개 (제출 ${h.submittedCount})`);
for (const tr of h.trends) console.log(`  ${tr.label}: ${tr.firstHalfAvg.toFixed(4)} → ${tr.secondHalfAvg.toFixed(4)} (${tr.changePct ?? '-'}%)`);
for (const m of h.byModel) console.log(`  [모델] ${m.model} | 세션 ${m.sessions} | 평균 효율 ${m.avgEfficiency.toFixed(1)} | 평균 토큰 ${Math.round(m.avgTokens)}`);
