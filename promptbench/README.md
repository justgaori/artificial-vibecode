# PromptBench — AI 협업 코딩 측정 플랫폼

AI가 낸 코딩 문제를 사용자가 **앱 안의 AI 채팅만으로** 풀고, 그 과정의 **시간·토큰·비용·프롬프트 횟수**를 자동으로 측정합니다. 제출한 코드는 숨은 테스트로 채점해 "정확도 + 효율"을 함께 보여 줍니다.

- **대상 사용자:** AI 코딩을 연습하는 컴퓨터공학 전공 학생, 취업을 준비하는 신입 개발자, (2차) AI 활용 수업을 운영하는 교강사
- **문제의식:** 기존 코딩 테스트는 AI 사용을 금지하거나 측정하지 않습니다. 하지만 지금은 "AI와 얼마나 효율적으로 협업하는가"가 중요한 역량입니다.

---

## 1. 실행 방법 (Windows)

### 준비물
- **JDK 17 이상** (JDK 21, 25 확인됨). `java -version` 으로 확인하세요.
- Gradle 은 설치하지 않아도 됩니다. 포함된 `gradlew.bat`(Gradle 9.9.2)이 처음 실행할 때 자동으로 내려받습니다.
- 인터넷 연결 (첫 빌드 시 의존성 다운로드. Monaco 에디터는 앱 안에 들어 있어 인터넷이 없어도 열림)

### 모의(Mock) 모드로 바로 실행 — API 키 없이
```powershell
cd "C:\Users\gaon8\Desktop\과제(포폴)\artificial-vibecode\promptbench"
.\gradlew.bat bootRun
```
브라우저에서 **http://localhost:8080** 을 엽니다. 종료는 터미널에서 `Ctrl + C`.

키가 없으면 자동으로 모의 모드가 됩니다. 미리 준비된 문제 6개와 정해진 답변을 쓰고, 화면과 리포트의 토큰·비용·지연시간에는 **"모의 데이터"** 라벨이 붙습니다.

### OpenRouter 로 실제 LLM 사용
1. https://openrouter.ai 에서 API 키를 만듭니다.
2. PowerShell 에서 환경 변수를 설정하고 실행합니다.
   ```powershell
   # 현재 터미널에서만 적용
   $env:OPENROUTER_API_KEY = "sk-or-v1-..."
   # (선택) 역할별 모델 바꾸기 — 기본값은 아래 "모델·기능 추천" 표 참고
   $env:OPENROUTER_MODEL = "qwen/qwen3-coder-next"                  # 채팅 기본 (기본값 google/gemma-4-31b-it:free)
   $env:OPENROUTER_GENERATION_MODEL = "openai/gpt-5.1-codex-mini"   # 문제 생성 (기본값 nvidia/nemotron-3.5-super-vl:free)
   $env:OPENROUTER_COACH_MODEL = "deepseek/deepseek-v4.1-flash"     # AI 코칭 (비우면 채팅 기본 모델)
   .\gradlew.bat bootRun
   ```
   계속 쓰려면 `[Environment]::SetEnvironmentVariable("OPENROUTER_API_KEY", "sk-or-v1-...", "User")` 로 저장한 뒤 새 터미널을 여세요.
3. 또는 `.env.example` 을 `.env` 로 복사해 `OPENROUTER_API_KEY=...` 를 채워도 됩니다. (`.env` 는 `.gitignore` 에 포함)

> 무료 모델은 OpenRouter 사정에 따라 이름이 바뀌거나 느릴 수 있습니다. 실제로 처음 기본값이던 `meta-llama/llama-3.3-70b-instruct:free` 는 2026-11-22 확인 때 목록에서 사라져 기본값을 바꿨습니다. 응답이 없으면 `OPENROUTER_MODEL` 을 다른 모델로 바꾸세요.
> 채팅 모델은 세션을 시작할 때 홈 화면에서 고를 수도 있습니다(`src/main/resources/models.json` 목록).

### Google Gemini 사용 (2026-11-28 추가)
1. https://aistudio.google.com/apikey 에서 키를 만듭니다. (Gemini 앱 구독과 API 키는 별개)
2. `.env` 에 `GEMINI_API_KEY=...` 를 넣습니다. `OPENROUTER_API_KEY` 칸에 `AIza…` 키를 넣어도 자동으로 Gemini 로 연결됩니다.
3. Gemini 의 OpenAI 호환 엔드포인트(`https://generativelanguage.googleapis.com/v1beta/openai/`)를 씁니다. OpenRouter 전용 값(`provider.require_parameters`, `session_id`)은 보내지 않고, 추론 강도는 `reasoning_effort` 로 보냅니다(Gemini 3 이상은 생각을 끌 수 없어 `none` 은 보내지 않음).
4. 기본 모델: 채팅·코칭 `gemini-3.5-flash-lite`, 문제 생성 `gemini-4-hydrogen` (처음엔 `gemini-3.8-flash` 였으나 2026-11-28 실측에서 503·약 98초 지연이 반복돼 바꿈) (출처: https://ai.google.dev/gemini-api/docs/pricing , 2026-11-28 확인, 둘 다 무료 등급 있음).
   - 모델이 503(과부하)·429(한도)·시간 초과로 실패하면 `GEMINI_FALLBACK_MODEL`(기본 `gemini-3.5-flash-lite`)로 한 번 다시 시도한다. 2026-11-28 실측 때 `gemini-3.8-flash` 가 503 을 돌려줘 이 경로로 생성됐다.
5. Gemini 는 응답에 비용을 주지 않아 비용은 **유료 등급 단가로 추정**합니다("단가표(추정)" 표시). 무료 등급이면 실제 청구액은 $0 입니다. `total_tokens` 가 입력+출력보다 크면 그 차이(생각 토큰)를 출력 토큰에 더합니다.

### 테스트 / 빌드
```powershell
.\gradlew.bat test                      # 단위 + 통합 테스트
.\gradlew.bat bootJar                   # build\libs\promptbench.jar 생성
java -jar build\libs\promptbench.jar
node scripts\e2e-mock.mjs               # (앱 실행 중) 모의 모드 전체 흐름을 HTTP 로 실행 (Node 18+)
```
포트를 바꾸려면 `$env:PORT = "9090"`. 정한 포트(기본 8080)가 이미 쓰이고 있으면 다음 빈 포트(최대 +20)로 켜지고 콘솔에 알려 준다.

### 시연용 묶음 (발표장 PC, Java 설치 없이) — 2026-11-28 추가
```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-demo-bundle.ps1   # 바탕화면\PromptBench-demo 폴더 + .zip
powershell -ExecutionPolicy Bypass -File scripts\make-demo-bundle.ps1 -NoEnv   # .env(키) 빼고 만들기
```
- 폴더 구성: `app\promptbench.jar`, `jre\`(설치된 JDK 로 jlink 한 최소 실행 환경), `start.bat`/`stop.bat`, `README-demo.txt`, `.env`(기본으로 프로젝트 `.env` 복사).
- `start.bat`: 묶음 폴더 기준 상대 경로로 실행 → 준비되면(`run\port.txt` 생성) 그 포트로 브라우저를 연다. `stop.bat`: `run\app.pid` 의 프로세스를 끈다. 기록은 묶음 안 `data\`, 로그는 `logs\app.log`.
- 오프라인 대비: 켤 때 AI 서버에 3초 안에 접속이 안 되면 모의 모드로 시작(화면 위 안내). 사용 중 AI 호출이 실패하면 그 응답만 모의 답변으로 대신하고 '모의' 배지 + 안내 문구를 붙인다(`PROMPTBENCH_FALLBACK_TO_MOCK=false` 로 끔).
- 샘플 데이터: 홈의 "샘플 데이터 넣기"(`POST /api/demo/seed`)가 '[샘플]' 문제와 '샘플-' 사용자 기록 9개(닉네임 등록 시 내 기록 3개 추가)를 넣는다. 전부 지어낸 값이며 '모의'로 표시된다.
- **`.env` 에는 API 키가 있으므로 시연 후 폴더와 zip 을 지우고, 남에게 넘기지 말 것.**

---

## 2. 사용 흐름
1. **홈** — 분야·난이도를 골라 "AI로 문제 생성". 생성 직후 브라우저가 참조 해답을 모든 테스트에 실행해 **자동 검증**하고, 통과한 문제만 "출제 가능"이 됩니다.
2. **풀이** — 닉네임 입력 후 "풀기 시작" → 타이머 시작. 왼쪽 문제·에디터(Monaco), 오른쪽 AI 채팅, 상단에 경과 시간·토큰·비용·프롬프트 수.
3. **제출** — 숨은 테스트를 브라우저 Web Worker 에서 먼저 실행(미리보기)하고, **서버가 제출 코드를 다시 실행해 최종 채점** → **결과 리포트**(통과율, 소요 시간, 토큰, 비용, 프롬프트 수, 효율 점수, 타임라인 그래프, 프롬프트 기록, 테스트별 결과).
4. **점수(100점, 사이트 과제)** — 서버 재채점 스크린샷으로 화면 통과 40 + 구간 완성도 20, 제출 HTML/CSS로 UI/UX 디자인 40 를 계산(`SCORE3`). 참고 사이트 화면 비교는 점수에 넣지 않음.  토큰·프롬프트 수는 점수에 넣지 않고 측정값으로만 보여 줌. 공개 동의한 세션은 **프롬프트 리플레이** 가능. (리더보드는 2026-12-07 제거)
5. **모델 선택** — 홈에서 세션마다 채팅 모델과 추론 강도(none/low/medium/high, 지원 모델만)를 고릅니다. 모델은 세션·프롬프트마다 기록됩니다.
6. **추천** — 리포트의 "추천" 칸이 세션 기록을 규칙으로 분석해 다음에 쓸 모델과 써 볼 기능·습관을 알려 줍니다. "AI 코칭 받기"를 누르면 코칭 모델이 프롬프트 기록을 읽고 조언합니다(측정 토큰과 별도 기록).
7. ~~모델 비교 (`/models.html`)~~ — 2026-11-28 제거했습니다. 모델별 결과는 리포트와 "내 기록"의 모델별 평균으로 봅니다. 추천 모델 카탈로그(가격·지원 기능·확인 날짜)를 보여 줍니다.

모의 모드에서 빠르게 시연하려면 채팅에 "힌트 주세요" → "정답 코드 보여줘"를 보내고, 받은 코드를 에디터에 붙여 넣어 제출하세요.

---

## 3. 아키텍처
```
브라우저 (static/*.html, 순수 JS)
 ├─ Monaco 에디터 (앱 안 /vendor/monaco, 실패 시 textarea)
 ├─ runner.js : 테스트 1건당 Web Worker 1개, 2초 제한 후 terminate
 └─ REST 호출 ──────────────┐
                            ▼
Spring Boot (com.promptbench)
 ├─ web      : ProblemController, SessionController, ConfigController, ApiExceptionHandler
 ├─ service  : ProblemService(생성·검증), SessionService(세션·채팅 프록시·채점·점수),
 │             PricingService(단가표), EfficiencyCalculator, ProblemJsonParser,
 │             ModelCatalog(models.json), RecommendationService(규칙 기반 추천)
 ├─ grading  : Grader, JsonComparator (기대값 비교는 서버에서만)
 ├─ llm      : LlmClient ─┬─ OpenRouterClient (OPENROUTER_API_KEY 있을 때)
 │                        └─ MockLlmClient    (키 없을 때, 결정적 응답 + 모의 토큰)
 └─ domain   : Problem, SolveSession, PromptLog (JPA) ──► H2 파일 DB ./data/promptbench.mv.db
                            │
                            ▼
                  OpenRouter /chat/completions (usage 토큰 반환)
```

### 채점 방식과 그 이유
- 문제는 **JavaScript 함수 구현**으로 고정했습니다. 사용자 코드는 **브라우저 Web Worker** 안에서만 실행합니다.
  - 서버에서 남의 코드를 실행하지 않아도 되고(보안), 별도 샌드박스 서버(Judge0 등) 없이 Windows 노트북 한 대로 시연할 수 있습니다.
  - 테스트마다 새 Worker 를 만들고 2초가 지나면 강제 종료해 무한 루프를 막습니다. Worker 안에서는 `fetch`, `XMLHttpRequest`, `importScripts` 를 막습니다.
- 브라우저에는 숨은 테스트의 **입력값만** 내려가고(`/test-inputs`), 반환값을 서버로 보내면 **서버가 기대값과 비교**합니다. 객체 키 순서는 무시하고 숫자는 1e-9 오차를 허용합니다.
- **서버 재채점 (2026-11-28 추가):** 제출하면 서버가 제출 코드를 **GraalJS**(`org.graalvm.polyglot:js-community:25.0.5`, 순수 Java 라이브러리라 Node 불필요)로 숨은 테스트 입력에 다시 실행합니다. **서버 결과가 최종**(리포트·점수)이고, 브라우저 결과는 미리보기로만 따로 저장해 케이스별로 다르면 "불일치"로 표시합니다. 문제 검증(참조 해답 실행)도 서버가 직접 합니다.
  - 샌드박스: 테스트 1건마다 새 Context. Java 호스트 접근·클래스 조회, 파일/네트워크 IO, 스레드·프로세스 생성, 네이티브, 환경 변수, 다른 언어 접근을 모두 끄고 `Java`/`Polyglot`/`load`/`print` 전역을 없앱니다.
  - 제한: 테스트당 3초(감시 스레드가 `context.close(true)` 로 강제 취소), 문장 수 2억 개(`ResourceLimits.statementLimit`), 동시 실행 2개, 코드 40,000자.
  - **한계:** 메모리 상한은 커뮤니티판 GraalJS 에서 지원하지 않습니다(Oracle GraalVM 전용 `sandbox.MaxHeapMemory`). 큰 배열을 만드는 코드는 서버 JVM 메모리를 쓸 수 있습니다. 인터프리터 모드라 브라우저보다 느려서, 브라우저에선 통과하고 서버에선 시간 초과가 날 수 있습니다(제한을 3초로 넉넉히 둠). 공개 서비스용 격리(별도 프로세스·컨테이너)는 아닙니다.
  - 끄기: `$env:PROMPTBENCH_SERVER_GRADING = "false"` → 예전처럼 브라우저 결과로 채점하고 "검증 안 됨" 표시.
  - JDK 25 에서 실행하면 Truffle 이 `sun.misc.Unsafe`·네이티브 접근 경고를 출력합니다(동작에는 영향 없음). `bootRun` 은 `--enable-native-access=ALL-UNNAMED` 를 붙입니다. jar 크기는 GraalJS 때문에 약 120MB 입니다.

### 문제 생성 검증 (2단계)
1. **구조 검증(서버):** JSON 파싱, 필수 필드, 함수 이름 형식, 참조 해답에 함수가 있는지, 예시 1개·테스트 3개 이상. 실패하면 한 번 더 생성합니다.
2. **실행 검증(브라우저):** 참조 해답을 예시+테스트 전체에 실행 → 하나라도 틀리면 `REJECTED`(출제 안 함), 모두 맞으면 `VALIDATED`. 참조 해답은 검증 대기 상태에서만 내려주고 검증 후에는 403 입니다.

---

## 4. API 목록
| 메서드 | 경로 | 설명 |
|---|---|---|
| GET | `/api/config` | 모드(모의/실제), 공급자, 모델, 단가, 시작 시 모의 전환 이유, 실패→모의 대체 횟수 |
| POST | `/api/demo/seed` | 시연용 샘플 데이터 넣기(중복 실행 시 추가 안 함) |
| GET | `/api/problems` | 문제 목록 |
| POST | `/api/problems/generate` | `{category, difficulty: EASY\|MEDIUM\|HARD}` → LLM 문제 생성(검증 대기) |
| GET | `/api/problems/{id}` | 풀이용 문제 정보(설명, 예시, 시작 코드). 숨은 테스트·해답 없음 |
| GET | `/api/problems/{id}/validation-payload` | 검증용 참조 해답 + 전체 입력 (검증 대기 상태에서만) |
| POST | `/api/problems/{id}/validation` | `{outputs:[{index, ok, result, error, timeMs}]}` → VALIDATED/REJECTED |
| POST | `/api/sessions` | `{problemId, nickname, shareReplay}` → 세션 시작(시작 시각 기록) |
| GET | `/api/sessions` | 최근 세션 20개 |
| GET | `/api/sessions/{id}` | 세션 상태·누적 측정값 |
| GET | `/api/sessions/{id}/prompts` | 프롬프트 기록 |
| POST | `/api/sessions/{id}/chat` | `{message, code?}` → LLM 프록시 호출 + 토큰 기록 |
| GET | `/api/sessions/{id}/test-inputs` | 숨은 테스트 입력값(기대값 제외) |
| POST | `/api/sessions/{id}/submit` | `{code, outputs, pasteCount, pastedChars}` → 채점·제출 |
| GET | `/api/sessions/{id}/report` | 결과 리포트 |
| GET | `/api/sessions/{id}/replay` | 프롬프트 리플레이(공개 동의 + 제출 완료 세션만) |
| POST | `/api/users` | 닉네임 등록 `{nickname}` → `{id, nickname, token}` (토큰은 이때 한 번만). 중복이면 409 + `suggestion` |
| GET | `/api/users/me` | 헤더 `X-PB-User-Token` 의 사용자 (없거나 틀리면 401) |
| GET | `/api/users/me/history` | 내 세션 목록 + 변화 추이(앞쪽 절반 → 뒤쪽 절반 평균) + 모델별 평균 |
| GET | `/api/models` | 추천 모델 카탈로그 + 역할별 현재 모델(채팅·생성·코칭), 확인 날짜 |
| GET | `/api/sessions/{id}/recommendations` | 규칙 기반 추천(모델·기능·습관) + 근거 지표 (제출 후) |
| POST | `/api/sessions/{id}/coach` | AI 코칭 생성(한 번만 생성 후 저장). 키 없으면 모의 코칭, 실패 시 규칙 요약 |
| GET | `/api/sessions/{id}/coach` | 저장된 코칭 (없으면 204) |

`POST /api/sessions` 에 `X-PB-User-Token` 헤더가 있으면 세션이 그 사용자에 연결되고 등록 닉네임을 씁니다. 헤더 없이 등록된 닉네임을 쓰면 409. 제출 응답·리포트에는 `gradingSource`(SERVER/BROWSER), `serverVerified`, `browserPassedCount`, `gradeMismatch(Count)` 가, 리포트에는 `efficiency`(점수 분해)가 들어갑니다.
`POST /api/sessions` 는 `model`(카탈로그의 채팅 모델 ID), `reasoningEffort`(none/low/medium/high)도 받습니다. 목록에 없는 모델은 400.
| GET | `/api/sessions/export.csv` | 제출 세션 CSV(엑셀용 BOM 포함) |

오류는 `{"error": "한국어 메시지"}` 형식(400/403/404/409/502)입니다.

---

## 5. 측정 지표 정의
| 지표 | 정의 |
|---|---|
| 소요 시간 | 제출 시각 − 시작 시각 (서버 시각, 일시정지 없음) |
| 프롬프트 수 | 사용자가 AI 채팅으로 보낸 메시지 수 (= LLM 호출 수) |
| 토큰 | 프롬프트마다 API 응답의 `usage.prompt_tokens`(입력), `usage.completion_tokens`(출력)를 그대로 저장하고 합산. **추정하지 않음** |
| 입력 토큰에 포함되는 것 | 시스템 프롬프트(문제 설명) + 이전 대화 전체 + 이번 질문(+ "현재 코드 함께 보내기" 시 코드). 그래서 대화가 길어질수록 입력 토큰이 늘어납니다 |
| 응답 지연 | 서버가 LLM 에 요청을 보내고 응답을 받기까지 걸린 시간(ms). 무료 모델은 편차가 커서 참고용 |
| 비용 | 실제 모드: OpenRouter 응답의 `usage.cost`(실제 청구액)가 있으면 그 값(리포트에 "API" 표시). 없으면 `입력 토큰 × 입력 단가 + 출력 토큰 × 출력 단가` (단가 우선순위: `application.properties` → `models.json` 카탈로그 → `:free` 는 0, 미등록은 0 + "단가 미등록") |
| 캐시 토큰 | `usage.prompt_tokens_details.cached_tokens` — 프롬프트 캐시에서 읽은 입력 토큰(입력 토큰에 포함) |
| 추론 토큰 | `usage.completion_tokens_details.reasoning_tokens` — 출력 토큰에 포함되어 출력 단가로 과금 |
| 통과율 | 통과한 숨은 테스트 수 / 전체 숨은 테스트 수 (예시는 제외) |
| 효율 점수 | 2026-11-28 제거. 통과율·토큰·시간·비용은 기록만 하고, 결과 판단은 리포트 피드백(실행 화면, 프롬프트, 모델 기능)만 한다. 리더보드는 2026-12-07 제거. 사이트 과제는 `SCORE3` 100점 점수(화면 통과 40 · 구간 완성도 20 · UI/UX 디자인 40, 항목당 8점)를 쓴다. 참고 사이트 비교는 점수에 넣지 않는다. |
| 붙여넣기 감지 | 에디터에 붙여넣은 횟수·글자 수 (AI 채팅 답을 붙여넣은 것도 포함, 참고 지표) |
| 문제 생성 토큰 | 문제 생성에 쓴 토큰은 문제(Problem)에 따로 저장하며 사용자 세션 토큰에는 넣지 않음 |

**모의 모드의 값:** 토큰 = 메시지별 `UTF-8 바이트 수 ÷ 4`(올림) + 메시지당 4, 지연시간 = 설정값(기본 400ms) 대기, 단가 = 가상 단가(입력 $0.15 / 출력 $0.60 per 1M). 모두 "모의 데이터"로 표시됩니다.

---

## 5-1. 모델·기능 추천 (2026-11-22 확인)

가격·컨텍스트·지원 파라미터는 **2026-11-22 (KST)** 에 OpenRouter 공개 모델 목록 API(https://openrouter.ai/api/v1/models)에서 직접 확인한 값입니다. 가격은 100만 토큰당 USD(입력/출력)이며 자주 바뀝니다. 모델 성능은 직접 측정하지 않았고, "공급사 설명"은 OpenRouter 모델 설명을 옮긴 것입니다.

| PromptBench 역할 | 추천 모델 ID | 가격 (입력/출력) | 쓸 기능 | 이유 |
|---|---|---|---|---|
| 문제 생성 (가성비) | `openai/gpt-5.1-codex-mini` | $0.25 / $2.00 | structured outputs(JSON 스키마) + reasoning | 스키마 강제로 파싱 실패를 줄이고, 해답·테스트를 같이 만들 때 추론이 도움. 문제 생성은 횟수가 적어 비용 부담이 작음 |
| 문제 생성 (품질 우선) | `anthropic/claude-sonnet-5.5` | $2.00 / $10.00 | structured outputs + reasoning | 공급사 설명상 기능 구현·버그 수정에 강함. 시연용 문제 세트를 미리 만들어 둘 때 |
| 문제 생성 (무료) | `nvidia/nemotron-3.5-super-vl:free` (기본값) | 무료 | structured outputs | 확인한 무료 모델 중 structured_outputs 를 지원하는 모델 |
| 채팅 도우미 (저가·빠름) | `qwen/qwen3-coder-next` | $0.12 / $0.80 | 스트리밍(향후), session_id 캐시 | 코딩 에이전트용 모델(공급사 설명). reasoning 파라미터가 없어 생각 토큰 없이 응답 |
| 채팅 도우미 (추론 토글) | `anthropic/claude-haiku-5.5` | $0.10 / $0.50 | reasoning effort 조절, 프롬프트 캐시(캐시 읽기 $0.01) | 싸고 추론을 켜고 끌 수 있어 "추론 on/off" 비교 실험에 적합 |
| 채팅 도우미 (상위) | `moonshotai/kimi-k2.7-code` | $0.60 / $3.00 | reasoning | 코딩 특화(공급사 설명). 어려운 문제에서 비교용 |
| 시연·수업 (무료) | `google/gemma-4-31b-it:free` (채팅 기본값) | 무료 | JSON 모드(response_format) | 무료. 단 structured_outputs 는 목록에 없음. 무료 모델은 속도 제한이 있고 사라질 수 있음 |
| 코칭/평가 | `deepseek/deepseek-v4.1-flash` | $0.0498 / $0.1992 | reasoning, structured outputs | 확인한 유료 모델 중 가장 싼 축. 세션 끝에 한 번만 호출하므로 거의 비용이 들지 않음 |

PromptBench 가 쓰는(또는 쓸) OpenRouter API 기능:
| 기능 | 상태 | 내용 |
|---|---|---|
| structured outputs (`response_format: {type: "json_schema", strict: true}`) | ✅ 문제 생성 | 카탈로그에서 지원 표시된 생성 모델이면 JSON 스키마로 요청하고 `provider.require_parameters: true` 로 지원 공급자만 쓰게 함. 4xx 로 거부되면 스키마 없이 한 번 더 시도. strict 스키마는 임의 타입을 못 받아 케이스 값을 `argsJson`/`expectedJson` 문자열로 받음 |
| usage 회계 (`usage.cost`, cached/reasoning tokens) | ✅ | OpenRouter 문서상 usage 는 **항상 자동 포함**되고, `usage: {include: true}` 는 더 이상 효과가 없는(deprecated) 파라미터라 보내지 않음 |
| 프롬프트 캐시 sticky routing (`session_id`) | ✅ 채팅 | 세션마다 `session_id` 를 보내 같은 공급자로 라우팅 → 대화 이력 재전송 시 캐시 적중 기대. 실제 캐시 토큰은 리포트에 표시 |
| reasoning (`reasoning.effort`) | ✅ 채팅 | 세션 시작 시 none/low/medium/high 선택(지원 모델만). 추론 토큰은 출력 토큰으로 과금 |
| 스트리밍 (`stream: true`) | ❌ 미구현 | 체감 속도에는 좋지만 지연 측정·usage 수집 로직이 바뀌어 이번에는 넣지 않음 |
| Anthropic `cache_control` 명시 캐시 | ❌ 미구현 | Anthropic 모델은 메시지 단위로 켜야 함(문서). 시스템 프롬프트가 짧아 효과가 작다고 판단 |

### 추천 규칙 (리포트 "추천" 칸)
| 조건 | 추천 |
|---|---|
| 100% 통과 + 토큰 ≤ 기준 | 더 싼 모델 (저가 등급 중 가장 싼 것) |
| 100% 통과 + 토큰 > 기준×2 | 대화 이력 줄이기, 그다음 더 싼 모델 |
| 미통과 + (프롬프트 ≥ 4 또는 오류 질문 ≥ 2), 또는 어려움 + 통과율 < 50% | 한 등급 위 코딩 모델 + 추론 켜기 |
| 쉬움 문제에서 추론 토큰 사용 | 추론 강도 낮추기 |
| 평균 질문 < 25자 (3회 이상) | 예시·제약을 넣어 구체적으로 질문 |
| 마지막 입력 토큰 ≥ 첫 입력 토큰×3 | 대화 이력(컨텍스트) 줄이기 |
| 오류 질문 있는데 코드 첨부 0회 / 매번 첨부 | "현재 코드 함께 보내기" 사용 / 필요할 때만 첨부 |
| 첫 질문에서 정답 요청 | 힌트 → 의사코드 → 코드 순서 |
| 붙여넣기 ≥ 제출 코드의 80% | 확인 질문 하기 |
| 시간 초과 테스트 / 일반 실패 | 시간 복잡도 조건 명시 / 경계값 예시 확인 |
| 모의 모드 | 실제 키로 모델 비교 |

---

## 6. 한계
- **앱 밖의 AI**(ChatGPT, Cursor, Copilot 등) 사용은 측정할 수 없습니다. "앱 안 AI만 사용" 규칙 + 붙여넣기 감지로 보완하지만 완전하지 않습니다.
- 토큰 수는 모델·토크나이저마다 다르므로 **같은 모델끼리만** 비교해야 합니다(내 기록의 모델별 평균).
- 서버 재채점의 샌드박스 한계(메모리 상한 없음, 인터프리터 속도)는 위 "채점 방식" 참고.
- 모의 모드에서 모델을 고르면 답변·토큰은 모의 값이고 비용만 그 모델 단가로 계산합니다. 모델 간 "품질" 비교는 실제 키로만 의미가 있습니다.
- 추천은 규칙 기반이라 문제의 맥락을 이해하지 못합니다. 모델 카탈로그 가격은 확인 날짜 이후 바뀔 수 있습니다.
- JavaScript 함수 문제만 지원합니다. Java/Python 채점, REST API 문제는 아직 없습니다.
- 신원은 **닉네임 + 브라우저 토큰**뿐입니다(비밀번호·이메일 없음). 토큰을 잃으면(브라우저 데이터 삭제) 그 닉네임을 되찾을 수 없고, 토큰이 유출되면 남이 그 닉네임으로 기록할 수 있습니다. 같은 사람이 닉네임을 여러 개 만들 수도 있습니다. 게스트 세션은 여전히 가능합니다.
- LLM 이 만든 문제는 참조 해답과 테스트가 **같이 틀린** 경우(둘이 서로 일치하지만 문제 설명과 다른 경우)를 잡지 못합니다.
- 시작 후 오래 방치해도 소요 시간에 포함됩니다(일시정지 없음).
- H2 파일 DB 라 여러 서버에서 동시에 쓸 수 없습니다. 운영 시 MySQL/PostgreSQL 로 바꿔야 합니다.

---

## 7. 구현 범위
| 우선순위 | 기능 | 상태 |
|---|---|---|
| P0 | 문제 생성 + 자동 검증 | ✅ |
| P0 | AI 채팅 프록시 + usage 기록 | ✅ |
| P0 | 세션 측정 | ✅ |
| P0 | 코드 제출·채점 | ✅ 브라우저 미리보기 + **서버 재채점(GraalJS)** (2026-11-28) |
| P0 | 결과 리포트 + 타임라인 그래프 | ✅ |
| P1 | 리더보드 | ❌ 2026-12-07 제거 (점수 100점으로 대체) |
| P1 | 프롬프트 리플레이 | ✅ (공개 동의 시) |
| P2 | 교강사 대시보드 | ⚠️ CSV 내보내기만 (반별 목록·통계 화면 없음) |
| P2 | 프롬프트 피드백(AI 코칭) | ✅ 규칙 기반 추천 + 선택형 AI 코칭 (2026-11-22 추가) |
| 추가 | 닉네임 등록 + 내 기록 | ✅ 토큰 기반 간이 신원, `/history.html` 추이 그래프 (2026-11-28) |
| 추가 | 효율 점수(종합) | ✅ 통과율·토큰·시간·비용·프롬프트 종합, (2026-11-28, 이후 제거) |
| 추가 | 모델·기능 추천 | ✅ 세션별 모델·추론 강도 선택, 리포트 추천, 모델 카탈로그 (모델 비교 페이지는 2026-11-28 제거) (2026-11-22 추가) |

## 8. 폴더 구조
```
promptbench/
├─ build.gradle, settings.gradle, gradlew, gradlew.bat, gradle/wrapper/
├─ .env.example, .gitignore, .gitattributes
├─ .cursor/rules/promptbench.mdc     # Cursor 프로젝트 규칙
├─ .cursor/commands/mock-e2e.md      # Cursor 커맨드: 모의 모드 E2E 확인
├─ docs/PRD.md, docs/AI_LOG.md       # 기획서, AI 협업 기록
├─ scripts/e2e-mock.mjs              # HTTP 전체 흐름 스모크 테스트
└─ src/
   ├─ main/java/com/promptbench/{config,domain,grading,llm,service,web}
   ├─ main/resources/application.properties
   ├─ main/resources/mock/problems.json   # 모의 문제 6개
   ├─ main/resources/models.json          # 추천 모델 카탈로그 (가격·지원 기능, 확인 날짜 포함)
   ├─ main/resources/static/              # index, solve, report, replay, history + js/css
   └─ test/java/com/promptbench/          # 단위 + 통합 테스트
```

## 9. 출처와 AI 활용 범위
- 프레임워크/라이브러리: Spring Boot 3.5, Spring Data JPA, H2 Database, Jackson, JUnit 5 / AssertJ / Spring Test(테스트), Monaco Editor 0.52.2(MIT, npm 패키지의 min/vs 를 `static/vendor/monaco` 에 포함, 쓰지 않는 언어 파일은 뺌).
- 외부 API: OpenRouter Chat Completions (OpenAI 호환).
- AI 활용: 이 프로젝트의 PRD 초안, 코드, 테스트, 문서 초안은 AI 에이전트와 협업해 작성했습니다. 자세한 과정은 `docs/AI_LOG.md` 에 기록합니다.
