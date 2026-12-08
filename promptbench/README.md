# PromptBench — AI 협업 사이트 제작 측정 플랫폼

AI가 낸 **작은 웹사이트 제작 과제**(HTML·CSS·JSP 세 파일)를 사용자가 **앱 안의 AI 채팅만으로** 만들고, 그 과정의 **시간·토큰·비용·프롬프트 횟수**를 자동으로 측정합니다. 제출하면 헤드리스 Chrome 스크린샷과 제출한 HTML/CSS를 분석해 **100점 점수(SCORE3: 화면 통과 40 · 구간 완성도 20 · UI/UX 디자인 40)** 와 등급을 보여 줍니다. 토큰·비용·시간은 점수에 넣지 않고 측정값으로만 보여 줍니다.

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
4. 기본 모델: 채팅·코칭 **`gemini-3.5-flash-lite`(권장)**, 문제 생성 `gemini-4-hydrogen`. 2026-12-07 실측에서 `gemini-3.8-flash` 를 고른 7번은 한 번도 그 모델이 직접 답하지 못했고(503), 4번은 대체 모델 `gemini-3.5-flash-lite` 가, 3번은 모의 답변이 대신 답했습니다. 그래서 권장 모델을 `gemini-3.5-flash-lite` 로 바꿨습니다.
   - 모델이 503(과부하)·429(한도)·시간 초과로 실패하면 `GEMINI_FALLBACK_MODEL`(기본 `gemini-3.5-flash-lite`)로 한 번 다시 시도합니다. 그래도 실패해 모의 답변으로 대신하면 채팅·리포트에 **"모의 응답"** 배지가 붙고, 대체 모델이 답하면 실제로 답한 모델을 적습니다.
5. Gemini 는 응답에 비용을 주지 않아 비용은 **유료 등급 단가로 추정**합니다("단가표(추정)" 표시). 무료 등급이면 실제 청구액은 $0 입니다. `total_tokens` 가 입력+출력보다 크면 그 차이(생각 토큰)를 출력 토큰에 더합니다.

### 테스트 / 빌드
```powershell
.\gradlew.bat test                      # 단위 + 통합 테스트
.\gradlew.bat bootJar                   # build\libs\promptbench.jar 생성
java -jar build\libs\promptbench.jar
node scripts\e2e-mock.mjs               # (앱 실행 중) 모의 모드 전체 흐름을 HTTP 로 실행 (Node 18+)
node scripts\format-tests.mjs           # (앱 실행 중) 형식 13종(docs\demo\format-tests)을 문제 257 에 제출해 점수 표를 냄. Gemini 호출 없음, 점검 세션이 생김
```
단위 테스트는 **100개** 입니다.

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
1. **홈** — 분야(카페 쇼핑몰·팀 블로그·수업 포털·예약 사이트·동아리 홈페이지·직접 입력)를 골라 "AI로 문제 생성". 생성되는 문제는 **HTML·CSS·JSP 세 파일로 작은 웹사이트 한 개를 만드는 과제**입니다. 생성 직후 참조 해답을 테스트 입력으로 렌더링해 **자동 검증**하고, 통과한 문제만 "출제 가능"이 됩니다.
2. **풀이** — 닉네임 입력 후 "풀기 시작" → 타이머 시작. 왼쪽에는 문제와 실행 화면 미리보기(홈·메뉴·빈 목록·상세), **HTML / CSS / JSP** 탭 에디터(Monaco), 오른쪽에는 AI 채팅, 상단에는 경과 시간·토큰·비용·프롬프트 수가 있습니다. 문제 설명 끝에는 숨은 테스트가 쓰는 값 이름과 JSP 작성 규칙 요약이 붙습니다(값·정답은 없음).
3. **제출** — 서버가 세 파일을 테스트 입력마다 하나의 HTML 로 합쳐 **헤드리스 Chrome 스크린샷**을 찍고, 화면을 다섯 구간(머리글·메뉴·본문 위·본문·바닥)으로 나눠 판정합니다(채점 출처 `SITE8`).
4. **결과 리포트** — **점수(100점, `SCORE3`)** 와 등급, 항목별 이유, 피드백, 프롬프트 타임라인·기록, 실행 화면과 참고 사이트 스크린샷을 보여 줍니다. 참고 사이트 비교와 토큰·비용·시간은 점수에 넣지 않습니다. 공개 동의한 세션은 **프롬프트 리플레이** 가능.
5. **모델 선택** — 홈에서 세션마다 채팅 모델과 추론 강도(none/low/medium/high, 지원 모델만)를 고릅니다. 모델은 세션·프롬프트마다 기록됩니다.
6. **추천** — 리포트의 "추천" 칸이 세션 기록을 규칙으로 분석해 다음에 쓸 모델과 써 볼 기능·습관을 알려 줍니다. "AI 코칭 받기"를 누르면 코칭 모델이 프롬프트 기록을 읽고 조언합니다(측정 토큰과 별도 기록).
7. ~~모델 비교 (`/models.html`)~~ — 2026-11-28 제거했습니다. 모델별 결과는 리포트와 "내 기록"의 모델별 평균으로 봅니다. 추천 모델 카탈로그(가격·지원 기능·확인 날짜)를 보여 줍니다.

모의 모드에서 빠르게 시연하려면 채팅에 "힌트 주세요" → "정답 코드 보여줘"를 보내고, 받은 코드를 에디터에 붙여 넣어 제출하세요.

---

## 3. 점수 (SCORE3, 100점)

점수 계산에는 Gemini 를 쓰지 않습니다. **같은 제출이면 항상 같은 점수**가 나옵니다(형식 13종과 3번 반복 점검에서 표준편차 0).

| 항목 | 배점 | 계산 방법 |
|---|---|---|
| 화면 통과 | 40 | 테스트 화면마다 SITE8 통과/실패를 그대로 쓰고 화면 수로 나눕니다. SITE8 은 스크린샷에서 **머리글·메뉴·본문이 완전히 비었을 때만 실패**로 보고, 본문 위·바닥이 비거나 구간이 허전한 것은 피드백만 합니다. |
| 구간 완성도 | 20 | 화면마다 다섯 구간(머리글·메뉴·본문 위·본문·바닥)을 채워짐 1, 허전 0.5, 없음 0 으로 보고, 평균에 20 을 곱합니다. |
| UI/UX 디자인 | 40 | 제출한 HTML·CSS·JSP 만 읽어 아래 다섯 항목을 봅니다. 항목당 8점, 반점은 4점입니다. |

**UI/UX 디자인 다섯 항목 (항목당 8점)**

| 항목 | 기준 |
|---|---|
| 글자 대비 | WCAG AA 4.5:1 이상(큰 글자는 3:1). 배경은 조상 요소까지 올라가 실제 배경을 찾습니다. |
| 글자 크기 | 본문 14px 이상이고, 12px 보다 작은 글자가 없어야 합니다. |
| 가로 넘침 | 1280px·375px 화면에서 고정 너비가 화면을 넘기지 않아야 합니다(CSS 정적 분석, 브라우저는 쓰지 않음). |
| 반응형 | viewport 메타 태그 또는 media query 가 있고, 375px 에서 줄어들지 않는 고정 너비가 없어야 합니다. |
| 색·간격 일관성 | 회색이 아닌 고유 색 6가지 이하, 간격 값은 10종류 이하(2px 단위로 묶음)이거나 4px 배수가 80% 이상. 한쪽만 충족하면 4점입니다. |

**등급:** 90점 이상 **후보 우수**, 70점 이상 **통과**, 그 아래 **보완 필요**.

- 토큰·비용·시간·프롬프트 수는 점수에 넣지 않고 측정값으로만 보여 줍니다.
- 참고 사이트 스크린샷(카페는 할리스 공식 홈페이지)은 리포트의 "실행 화면"에서 나란히 보여 주는 **참고 정보**일 뿐 점수에 넣지 않습니다.

### UI/UX 분석 방식 (`StyleEngine`)
- `StyleEngine`(jsoup)이 HTML 의 `<style>`, 인라인 `style`, CSS 탭, JSP 탭을 **DOM 으로 읽고** 요소마다 계산된 글자색·배경·글자 크기·너비를 구합니다. `UiUxScore` 가 이 결과로 다섯 항목을 판정합니다.
- 지원: 선택자, 상속, 우선순위, `!important`, 인라인 style, CSS 변수 `var()`, rem/em/%/vw, min()/max()/clamp(), 단축 속성, rgb()/hsl()/이름 색/알파, 너비 조건 media.
- 브라우저를 띄우지 않으므로 같은 코드는 항상 같은 결과가 나옵니다.
- 같은 카페 페이지를 형식만 바꾼 **13종**(`docs/demo/format-tests/`: 인라인 스타일만, `<style>` 태그, flexbox, grid, 다크 테마, 한 줄 압축, 표 레이아웃, CSS 변수·rem·hsl, 반응형, div만 쓴 구조, 일부러 나쁜 3종)으로 점검했고, 정규식 분석이 잘못 읽던 경우를 `StyleEngine` 으로 고쳤습니다. 점검: `node scripts/format-tests.mjs`.

### 시연
- 2026-12-08 시연 세션 1281: `gemini-3.5-flash-lite` 실제 응답, **86점(통과)** = 화면 통과 40/40 + 구간 완성도 14/20 + UI/UX 디자인 32/40 (글자 대비에서 감점).
- 시연 영상은 따로 만들었고 이 저장소에는 넣지 않았습니다.

---

## 4. 아키텍처
```
브라우저 (static/*.html, 순수 JS)
 ├─ Monaco 에디터 (앱 안 /vendor/monaco, 실패 시 textarea)
 ├─ runner.js : 테스트 1건당 Web Worker 1개, 2초 제한 후 terminate
 └─ REST 호출 ──────────────┐
                            ▼
Spring Boot (com.promptbench)
 ├─ web      : ProblemController, SessionController, ConfigController, ApiExceptionHandler
 ├─ service  : ProblemService(생성·검증), SessionService(세션·채팅 프록시·채점·점수),
 │             PricingService(단가표), ProblemJsonParser, SiteGuide(JSP 작성 규칙),
 │             ModelCatalog(models.json), RecommendationService(규칙 기반 추천)
 ├─ grading  : PageBundle(HTML·CSS·JSP 합치기), SiteShot(헤드리스 Chrome 스크린샷·참고 화면 저장본),
 │             ShotCompare(SITE8 화면 통과·구간 판정), ScoreCalculator(SCORE3),
 │             StyleEngine·UiUxScore(UI/UX 디자인), Grader·JsonComparator(모의 함수 문제)
 ├─ llm      : LlmClient ─┬─ OpenRouterClient (OpenRouter, 또는 Gemini OpenAI 호환 엔드포인트)
 │                        └─ MockLlmClient    (키 없을 때, 결정적 응답 + 모의 토큰)
 └─ domain   : Problem, SolveSession, PromptLog (JPA) ──► H2 파일 DB ./data/promptbench.mv.db
                            │
                            ▼
                  OpenRouter / Gemini /chat/completions (usage 토큰 반환)
```

### 채점 방식과 그 이유
- 생성되는 문제는 **HTML·CSS·JSP 사이트 묶음**입니다. 풀이 화면의 세 탭은 `{"html","css","jsp"}` JSON 하나로 제출되고, `PageBundle` 이 CSS 를 `<style>` 로, JSP 를 본문 끝에 넣어 하나의 HTML 문서로 합칩니다. 테스트 데이터는 `${이름}` 자리에 끼워 넣습니다.
- 테스트 입력마다 합친 HTML 을 **헤드리스 Chrome**(`C:\Program Files\Google\Chrome\Application\chrome.exe`, 1280×900)으로 스크린샷을 찍습니다. Chrome 이 없으면 스크린샷을 만들지 못합니다.
- **SITE8 화면 판정:** 스크린샷을 머리글·메뉴·본문 위·본문·바닥 구간으로 나누고, 이웃 픽셀 차이(글자·색 경계)로 구간이 채워졌는지 봅니다. 머리글·메뉴·본문이 완전히 비었을 때만 실패입니다. 상품 사진은 보지 않습니다.
- 참고 사이트 화면은 `data/refcache/p{문제}-home.png` 에 저장하고, 접속·캡처가 실패하면 저장본을 씁니다. 리포트에 출처를 적으며 점수에는 넣지 않습니다.
- **UI/UX 디자인**은 스크린샷이 아니라 제출한 코드(HTML·CSS·JSP)를 `StyleEngine` 으로 읽어 계산합니다(위 "점수" 참고).
- 모의 모드의 문제 6개는 예전 **JavaScript 함수 문제**입니다. 이 문제는 브라우저 Web Worker(테스트당 2초 제한, `fetch`·`XMLHttpRequest`·`importScripts` 차단)로 미리보기를 실행하고, 서버가 **GraalJS**(`org.graalvm.polyglot:js-community:25.0.5`, 순수 Java 라이브러리라 Node 불필요)로 다시 실행해 기대값과 비교합니다. 객체 키 순서는 무시하고 숫자는 1e-9 오차를 허용합니다.
  - 샌드박스: 테스트 1건마다 새 Context. Java 호스트 접근·클래스 조회, 파일/네트워크 IO, 스레드·프로세스 생성, 네이티브, 환경 변수, 다른 언어 접근을 모두 끄고 `Java`/`Polyglot`/`load`/`print` 전역을 없앱니다.
  - 제한: 테스트당 3초(감시 스레드가 `context.close(true)` 로 강제 취소), 문장 수 2억 개(`ResourceLimits.statementLimit`), 동시 실행 2개, 코드 40,000자.
  - **한계:** 메모리 상한은 커뮤니티판 GraalJS 에서 지원하지 않습니다(Oracle GraalVM 전용 `sandbox.MaxHeapMemory`). 큰 배열을 만드는 코드는 서버 JVM 메모리를 쓸 수 있습니다. 인터프리터 모드라 브라우저보다 느려서, 브라우저에선 통과하고 서버에선 시간 초과가 날 수 있습니다(제한을 3초로 넉넉히 둠). 공개 서비스용 격리(별도 프로세스·컨테이너)는 아닙니다.
  - 끄기: `$env:PROMPTBENCH_SERVER_GRADING = "false"` → 예전처럼 브라우저 결과로 채점하고 "검증 안 됨" 표시.
  - JDK 25 에서 실행하면 Truffle 이 `sun.misc.Unsafe`·네이티브 접근 경고를 출력합니다(동작에는 영향 없음). `bootRun` 은 `--enable-native-access=ALL-UNNAMED` 를 붙입니다. jar 크기는 GraalJS 때문에 약 120MB 입니다.

### 문제 생성 검증 (2단계)
1. **구조 검증(서버):** JSON 파싱, 필수 필드, 함수 이름 형식(사이트 묶음은 참조 해답에 함수가 있는지 검사하지 않음), 테스트 3개 이상. 실패하면 한 번 더 생성합니다.
2. **실행 검증:** 참조 해답을 테스트 입력으로 렌더링 → 하나라도 실패하면 `REJECTED`(출제 안 함), 모두 되면 `VALIDATED`. 서버 채점이 켜져 있으면 서버 결과를 씁니다. 참조 해답은 검증 대기 상태에서만 내려주고 검증 후에는 403 입니다.

---

## 5. API 목록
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
| POST | `/api/sessions/{id}/submit` | `{code, outputs, pasteCount, pastedChars}` → 채점·제출 (사이트 과제는 `code` 가 `{"html","css","jsp"}` 묶음) |
| GET | `/api/sessions/{id}/shot/{name}` | 세션 스크린샷 PNG (테스트 화면, `ref` 는 참고 사이트) |
| GET | `/api/sessions/{id}/report` | 결과 리포트 |
| GET | `/api/sessions/{id}/replay` | 프롬프트 리플레이(공개 동의 + 제출 완료 세션만) |
| POST | `/api/users` | 닉네임 등록 `{nickname}` → `{id, nickname, token}` (토큰은 이때 한 번만). 중복이면 409 + `suggestion` |
| GET | `/api/users/me` | 헤더 `X-PB-User-Token` 의 사용자 (없거나 틀리면 401) |
| GET | `/api/users/me/history` | 내 세션 목록 + 변화 추이(앞쪽 절반 → 뒤쪽 절반 평균) + 모델별 평균 |
| GET | `/api/models` | 추천 모델 카탈로그 + 역할별 현재 모델(채팅·생성·코칭), 확인 날짜 |
| GET | `/api/sessions/{id}/recommendations` | 규칙 기반 추천(모델·기능·습관) + 근거 지표 (제출 후) |
| POST | `/api/sessions/{id}/coach` | AI 코칭 생성(한 번만 생성 후 저장). 키 없으면 모의 코칭, 실패 시 규칙 요약 |
| GET | `/api/sessions/{id}/coach` | 저장된 코칭 (없으면 204) |
| GET | `/api/sessions/export.csv` | 제출 세션 CSV(엑셀용 BOM 포함) |

`POST /api/sessions` 에 `X-PB-User-Token` 헤더가 있으면 세션이 그 사용자에 연결되고 등록 닉네임을 씁니다. 헤더 없이 등록된 닉네임을 쓰면 409. `POST /api/sessions` 는 `model`(카탈로그의 채팅 모델 ID), `reasoningEffort`(none/low/medium/high)도 받습니다. 목록에 없는 모델은 400.
제출 응답·리포트에는 `gradingSource`(사이트 과제는 `SITE8`, 모의 함수 문제는 SERVER/BROWSER), `serverVerified`, `browserPassedCount`, `gradeMismatch(Count)` 가, 사이트 과제 리포트에는 `score`(총점·등급·항목별 점수와 이유, 버전 `SCORE3`)가 들어갑니다. 세션에는 모의 대체 여부(`mockFallback`)와 기록 제외 여부(`excluded`, `excludedReason`)도 있습니다.

오류는 `{"error": "한국어 메시지"}` 형식(400/403/404/409/502)입니다.

---

## 6. 측정 지표 정의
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
| 화면 통과율 | SITE8 판정을 통과한 테스트 화면 수 / 전체 테스트 화면 수 |
| 점수 | 사이트 과제 100점(`SCORE3`): 화면 통과 40 + 구간 완성도 20 + UI/UX 디자인 40(항목당 8점). 등급은 90 이상 후보 우수, 70 이상 통과, 그 아래 보완 필요. 토큰·비용·시간·프롬프트 수와 참고 사이트 비교는 점수에 넣지 않음 |
| 붙여넣기 감지 | 에디터에 붙여넣은 횟수·글자 수 (AI 채팅 답을 붙여넣은 것도 포함, 참고 지표) |
| 문제 생성 토큰 | 문제 생성에 쓴 토큰은 문제(Problem)에 따로 저장하며 사용자 세션 토큰에는 넣지 않음 |

**모의 모드의 값:** 토큰 = 메시지별 `UTF-8 바이트 수 ÷ 4`(올림) + 메시지당 4, 지연시간 = 설정값(기본 400ms) 대기, 단가 = 가상 단가(입력 $0.15 / 출력 $0.60 per 1M). 모두 "모의 데이터"로 표시됩니다.

---

## 6-1. 모델·기능 추천 (2026-11-22 확인)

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

## 7. 한계
- **앱 밖의 AI**(ChatGPT, Cursor, Copilot 등) 사용은 측정할 수 없습니다. "앱 안 AI만 사용" 규칙 + 붙여넣기 감지로 보완하지만 완전하지 않습니다.
- 토큰 수는 모델·토크나이저마다 다르므로 **같은 모델끼리만** 비교해야 합니다(내 기록의 모델별 평균).
- 서버 재채점의 샌드박스 한계(메모리 상한 없음, 인터프리터 속도)는 위 "채점 방식" 참고(모의 함수 문제).
- 사이트 과제 스크린샷은 Windows 의 기본 설치 경로에 있는 Chrome 을 씁니다. Chrome 이 없으면 스크린샷 채점을 만들 수 없습니다.
- UI/UX 분석은 브라우저를 띄우지 않는 CSS 정적 분석입니다. 그라데이션·이미지 배경 위 글자, 겹친 레이어, `:hover` 같은 상태, 자바스크립트로 바뀌는 스타일은 판단에서 빼거나 보지 못하고, 가로 넘침도 CSS 너비 규칙으로만 봅니다.
- 모의 모드에서 모델을 고르면 답변·토큰은 모의 값이고 비용만 그 모델 단가로 계산합니다. 모델 간 "품질" 비교는 실제 키로만 의미가 있습니다.
- 추천은 규칙 기반이라 문제의 맥락을 이해하지 못합니다. 모델 카탈로그 가격은 확인 날짜 이후 바뀔 수 있습니다.
- 생성 문제는 HTML·CSS·JSP 사이트 과제입니다. 모의 문제 6개는 예전 JavaScript 함수 문제이고, Java/Python 채점이나 REST API 문제는 없습니다.
- 신원은 **닉네임 + 브라우저 토큰**뿐입니다(비밀번호·이메일 없음). 토큰을 잃으면(브라우저 데이터 삭제) 그 닉네임을 되찾을 수 없고, 토큰이 유출되면 남이 그 닉네임으로 기록할 수 있습니다. 같은 사람이 닉네임을 여러 개 만들 수도 있습니다. 게스트 세션은 여전히 가능합니다.
- LLM 이 만든 문제는 참조 해답과 테스트가 **같이 틀린** 경우(둘이 서로 일치하지만 문제 설명과 다른 경우)를 잡지 못합니다.
- 시작 후 오래 방치해도 소요 시간에 포함됩니다(일시정지 없음).
- H2 파일 DB 라 여러 서버에서 동시에 쓸 수 없습니다. 운영 시 MySQL/PostgreSQL 로 바꿔야 합니다.

---

## 8. 구현 범위
| 우선순위 | 기능 | 상태 |
|---|---|---|
| P0 | 문제 생성 + 자동 검증 | ✅ |
| P0 | AI 채팅 프록시 + usage 기록 | ✅ |
| P0 | 세션 측정 | ✅ |
| P0 | 코드 제출·채점 | ✅ 사이트 과제: HTML·CSS·JSP 묶음 + 헤드리스 Chrome 스크린샷(SITE8) / 모의 함수 문제: 브라우저 미리보기 + 서버 재채점(GraalJS) |
| P0 | 결과 리포트 + 타임라인 그래프 | ✅ |
| 추가 | 100점 점수(SCORE3) | ✅ 화면 통과 40 · 구간 완성도 20 · UI/UX 디자인 40, 리포트·내 기록에 점수와 항목별 이유 (2026-12-07) |
| P1 | 프롬프트 리플레이 | ✅ (공개 동의 시) |
| P2 | 교강사 대시보드 | ⚠️ CSV 내보내기만 (반별 목록·통계 화면 없음) |
| P2 | 프롬프트 피드백(AI 코칭) | ✅ 규칙 기반 추천 + 선택형 AI 코칭 (2026-11-22 추가) |
| 추가 | 닉네임 등록 + 내 기록 | ✅ 토큰 기반 간이 신원, `/history.html` 추이 그래프 (2026-11-28) |
| 추가 | 모의 응답 표시·기록 제외 | ✅ 모의 대체 답변에 "모의 응답" 배지, 점검 세션은 `excluded` 로 표시해 내 기록·최근 세션에서 뺌(행은 지우지 않음) (2026-12-07) |
| 추가 | 모델·기능 추천 | ✅ 세션별 모델·추론 강도 선택, 리포트 추천, 모델 카탈로그 (모델 비교 페이지는 2026-11-28 제거) (2026-11-22 추가) |

## 9. 폴더 구조
```
promptbench/
├─ build.gradle, settings.gradle, gradlew, gradlew.bat, gradle/wrapper/
├─ .env.example, .gitignore, .gitattributes
├─ .cursor/rules/promptbench.mdc     # Cursor 프로젝트 규칙
├─ .cursor/commands/mock-e2e.md      # Cursor 커맨드: 모의 모드 E2E 확인
├─ docs/PRD.md, docs/AI_LOG.md       # 기획서, AI 협업 기록
├─ docs/demo/format-tests/           # 형식 점검용 사이트 묶음 13종
├─ docs/demo/cafe-257-bundle.json    # 손으로 만든 참고용 카페 페이지
├─ scripts/e2e-mock.mjs              # HTTP 전체 흐름 스모크 테스트
├─ scripts/format-tests.mjs          # 형식 13종 점수 점검
└─ src/
   ├─ main/java/com/promptbench/{config,domain,grading,llm,service,web}
   │                              # grading: 스크린샷 채점(SITE8), ScoreCalculator, StyleEngine, UiUxScore
   ├─ main/resources/application.properties
   ├─ main/resources/mock/problems.json   # 모의 문제 6개
   ├─ main/resources/models.json          # 추천 모델 카탈로그 (가격·지원 기능, 확인 날짜 포함)
   ├─ main/resources/static/              # index, solve, report, replay, history + js/css
   └─ test/java/com/promptbench/          # 단위 + 통합 테스트
```

## 10. 출처와 AI 활용 범위
- 프레임워크/라이브러리: Spring Boot 3.5.16(Gradle Wrapper 9.9.2), Spring Data JPA, H2 Database, Jackson, jsoup 1.18.3(UI/UX 스타일 분석), GraalJS 25.0.5(모의 함수 문제 서버 채점), JUnit 5 / AssertJ / Spring Test(테스트), Monaco Editor 0.52.2(MIT, npm 패키지의 min/vs 를 `static/vendor/monaco` 에 포함, 쓰지 않는 언어 파일은 뺌).
- 외부 API: OpenRouter Chat Completions, Google Gemini(OpenAI 호환 엔드포인트). 스크린샷은 설치된 Google Chrome(헤드리스)으로 찍습니다.
- AI 활용: 이 프로젝트의 PRD 초안, 코드, 테스트, 문서 초안은 AI 에이전트와 협업해 작성했습니다. 자세한 과정은 AI 협업 기록 [`docs/AI_LOG.md`](docs/AI_LOG.md) 에 있습니다.
