package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptbench.domain.Difficulty;
import com.promptbench.domain.Problem;
import com.promptbench.domain.PromptLog;
import com.promptbench.domain.SolveSession;
import com.promptbench.service.RecommendationService.Item;
import com.promptbench.service.RecommendationService.Result;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationServiceTest {

    private final ModelCatalog catalog = new ModelCatalog();
    private final RecommendationService svc = new RecommendationService(catalog);

    private SolveSession session(String model, Difficulty d, double passRate, int pt, int ct, boolean simulated) {
        Problem p = new Problem();
        p.setTitle("t");
        p.setDifficulty(d);
        SolveSession s = new SolveSession();
        s.setProblem(p);
        s.setModel(model);
        s.setSimulated(simulated);
        s.setPassRate(passRate);
        s.setPromptTokens(pt);
        s.setCompletionTokens(ct);
        s.setCode("function f(){ return 1; }");
        return s;
    }

    private PromptLog log(int seq, String msg, int pt, boolean code) {
        PromptLog l = new PromptLog();
        l.setSeq(seq);
        l.setUserMessage(code ? msg + "\n\n[현재 내 코드]\n```javascript\nx\n```" : msg);
        l.setPromptTokens(pt);
        l.setCompletionTokens(50);
        l.setIncludedCode(code);
        return l;
    }

    private static List<String> codes(Result r) { return r.items().stream().map(Item::code).toList(); }

    private JsonNode results(String json) throws Exception { return new ObjectMapper().readTree(json); }

    @Test
    void 기준_안에서_풀면_더_싼_모델과_실제키_비교를_추천한다() throws Exception {
        SolveSession s = session("mock/promptbench-sim", Difficulty.EASY, 1.0, 400, 200, true);
        Result r = svc.analyze(s, List.of(log(1, "회문 판별할 때 특수문자는 어떻게 지우나요?", 150, false), log(2, "고마워요 마지막으로 확인", 250, false)),
                results("[{\"passed\":true},{\"passed\":true}]"), 2000);
        assertThat(codes(r)).contains("MODEL_CHEAPER", "FEATURE_REAL_KEY");
        assertThat(r.nextModelId()).isEqualTo("deepseek/deepseek-v4.1-flash");
        assertThat(r.signals().tokenRatio()).isEqualTo(0.3);
    }

    @Test
    void 무료모델로_고전하면_강한모델_추론_코드첨부_구체적질문을_추천한다() throws Exception {
        SolveSession s = session("google/gemma-4-31b-it:free", Difficulty.MEDIUM, 0.5, 3000, 800, false);
        List<PromptLog> logs = List.of(log(1, "왜 안돼", 300, false), log(2, "에러남", 400, false),
                log(3, "또 실패", 500, false), log(4, "틀려요", 600, false));
        Result r = svc.analyze(s, logs, results("[{\"passed\":true},{\"passed\":false,\"error\":null}]"), 3000);
        assertThat(codes(r)).contains("MODEL_STRONGER", "FEATURE_REASONING", "FEATURE_ATTACH_CODE", "HABIT_SPECIFIC", "HABIT_TESTCASE");
        assertThat(codes(r)).doesNotContain("FEATURE_REAL_KEY");
        String next = r.nextModelId();
        assertThat(catalog.find(next)).get().extracting(ModelCatalog.ModelInfo::tier).isEqualTo(ModelCatalog.Tier.BUDGET);
        assertThat(r.signals().debugPrompts()).isEqualTo(4);
    }

    @Test
    void 대화_이력_증가와_정답_먼저_요청과_붙여넣기를_잡는다() throws Exception {
        SolveSession s = session("qwen/qwen3-coder-next", Difficulty.EASY, 1.0, 9000, 1000, false);
        s.setPastedChars(25);
        List<PromptLog> logs = new ArrayList<>();
        logs.add(log(1, "정답 코드 보여줘", 200, true));
        logs.add(log(2, "이 부분 설명해줘 자세히 부탁해요", 500, true));
        logs.add(log(3, "다른 방법도 있을까요 알려주세요", 900, true));
        Result r = svc.analyze(s, logs, results("[{\"passed\":true}]"), 2000);
        assertThat(codes(r)).contains("MODEL_TOKEN_HEAVY", "HABIT_CONTEXT", "HABIT_HINT_FIRST", "HABIT_UNDERSTAND", "HABIT_ATTACH_LESS");
        assertThat(r.signals().contextGrowth()).isEqualTo(4.5);
    }

    @Test
    void AI없이_풀면_칭찬하고_시간초과는_복잡도를_권한다() throws Exception {
        Result good = svc.analyze(session("anthropic/claude-haiku-5.5", Difficulty.EASY, 1.0, 0, 0, false), List.of(),
                results("[{\"passed\":true}]"), 2000);
        assertThat(codes(good)).contains("GOOD_NO_AI");

        Result slow = svc.analyze(session("anthropic/claude-haiku-5.5", Difficulty.HARD, 0.8, 500, 100, false),
                List.of(log(1, "O(n) 으로 하는 방법을 알려줘", 500, false)),
                results("[{\"passed\":true},{\"passed\":false,\"error\":\"시간 초과 (2000ms)\"}]"), 4000);
        assertThat(codes(slow)).contains("HABIT_COMPLEXITY");
        assertThat(slow.signals().timeoutFailures()).isEqualTo(1);
    }

    @Test
    void 실행_화면에_메뉴와_푸터가_없으면_사이트_피드백을_낸다() {
        SolveSession s = session("gemini-3.5-flash-lite", Difficulty.HARD, 1.0, 800, 400, false);
        String html = "<h1>장바구니</h1><p>커피 4,000원</p>";
        Result r = svc.analyze(s, List.of(), null, 4000, html);
        assertThat(codes(r)).contains("SITE_NAV", "SITE_FOOTER", "SITE_BUTTON", "PROMPT_NONE");
        assertThat(r.items().stream().filter(i -> i.code().startsWith("SITE_")).map(Item::detail).toList())
                .allMatch(d -> !d.contains("1위") && !d.contains("더 뛰어"));
    }

    @Test
    void 문제_글을_그대로_붙인_프롬프트를_짚는다() {
        SolveSession s = session("gemini-3.5-flash-lite", Difficulty.HARD, 1.0, 1400, 751, false);
        s.getProblem().setTitle("쿠폰 장바구니");
        PromptLog log = log(1, "쿠폰 장바구니\n입출력 예시\nHTML 에 포함: 장바구니", 1400, false);
        Result r = svc.analyze(s, List.of(log), null, 4000, "<header>가게</header><nav><a href=\"#\">메뉴</a><a href=\"#\">소개</a></nav><button>주문</button><footer>안내</footer>");
        assertThat(codes(r)).contains("PROMPT_PASTE", "PROMPT_EMPTY");
    }

    @Test
    void 카탈로그는_가격과_기능_플래그를_가진다() {
        assertThat(catalog.catalog().verifiedAt()).isEqualTo("2026-11-22");
        assertThat(catalog.chatModels()).isNotEmpty().allMatch(m -> !m.isMock());
        assertThat(catalog.supportsStructured("nvidia/nemotron-3.5-super-vl:free")).isTrue();
        assertThat(catalog.supportsStructured("google/gemma-4-31b-it:free")).isFalse();
        assertThat(catalog.supportsReasoning("qwen/qwen3-coder-next")).isFalse();
        assertThat(catalog.find("openai/gpt-5.3-codex")).get().extracting(ModelCatalog.ModelInfo::outputPerMillion).isEqualTo(14.0);
        assertThat(catalog.chatModels().get(0).free()).isTrue(); // 싼 순 정렬
    }

    @Test
    void 가격은_카탈로그로_계산된다() {
        PricingService pricing = new PricingService(new com.promptbench.config.PromptBenchProperties(), catalog);
        assertThat(pricing.cost("qwen/qwen3-coder-next", 1_000_000, 1_000_000)).isEqualTo(0.92, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(pricing.isRegistered("anthropic/claude-haiku-5.5")).isTrue();
    }
}
