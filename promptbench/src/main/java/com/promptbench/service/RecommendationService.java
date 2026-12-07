package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.domain.Difficulty;
import com.promptbench.domain.PromptLog;
import com.promptbench.domain.SolveSession;
import com.promptbench.service.ModelCatalog.ModelInfo;
import com.promptbench.service.ModelCatalog.Tier;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 세션 기록을 보고 "다음에 쓸 모델"과 "써 볼 기능·습관"을 규칙으로 추천한다.
 * LLM 을 부르지 않으므로 모의 모드에서도 똑같이 동작한다.
 */
@Service
public class RecommendationService {

    public enum Kind { MODEL, FEATURE, HABIT, GOOD, SITE }

    public record Item(String code, Kind kind, String title, String detail, String suggestedModelId) {}

    /** 추천 근거로 쓴 지표. */
    public record Signals(double passRate, int promptCount, int totalTokens, int baselineTokens, double tokenRatio,
                          long durationMs, double costUsd, int avgUserPromptChars, double contextGrowth,
                          int debugPrompts, int codeAttachedPrompts, int pasteCount, int pastedChars,
                          int codeChars, boolean askedFullSolutionFirst, int timeoutFailures, int failedTests,
                          int reasoningTokens, int cachedTokens, String difficulty, String model, String modelTier) {}

    public record Result(Signals signals, List<Item> items, String nextModelId, String summary) {}

    static final List<String> DEBUG_WORDS = List.of("에러", "오류", "틀려", "틀렸", "틀린", "실패", "안 돼", "안돼", "안 됨", "error", "fail", "왜 안");
    static final List<String> FULL_SOLUTION_WORDS = List.of("정답", "전체 코드", "코드 보여", "코드 줘", "다 짜", "풀어줘", "solution");

    private final ModelCatalog catalog;

    public RecommendationService(ModelCatalog catalog) { this.catalog = catalog; }

    public Result analyze(SolveSession s, List<PromptLog> logs, JsonNode testResults, int baselineTokens) {
        return analyze(s, logs, testResults, baselineTokens, null);
    }

    /** renderedHtml: 제출 코드를 예시 입력으로 실행해 얻은 HTML. 없으면 화면 비교는 생략한다. */
    public Result analyze(SolveSession s, List<PromptLog> logs, JsonNode testResults, int baselineTokens, String renderedHtml) {
        Signals sig = signals(s, logs, testResults, baselineTokens);
        List<Item> items = new ArrayList<>();
        items.addAll(siteFeedback(s, renderedHtml));
        items.addAll(promptFeedback(s, logs));
        Optional<ModelInfo> current = catalog.find(s.getModel());
        String nextModel = null;

        // ---------- 모델 추천 ----------
        boolean solved = sig.passRate() >= 1.0;
        boolean struggled = !solved && (sig.promptCount() >= 4 || sig.debugPrompts() >= 2);
        if (solved && sig.tokenRatio() <= 1.0 && sig.promptCount() > 0) {
            Optional<ModelInfo> cheaper = cheaperThan(current.orElse(null));
            if (cheaper.isPresent()) {
                nextModel = cheaper.get().id();
                items.add(new Item("MODEL_CHEAPER", Kind.MODEL, "더 싼 모델로도 충분해 보여요",
                        "기준 토큰 안에서 100% 통과했습니다. 다음에도 " + label(cheaper.get())
                                + " 로 풀어 보고 리포트·내 기록에서 비용·통과율을 비교해 보세요.", nextModel));
            } else {
                items.add(new Item("MODEL_KEEP", Kind.MODEL, "지금 모델을 유지하세요",
                        "이미 가장 싼 축의 모델로 기준 토큰 안에서 100% 통과했습니다.", null));
            }
        } else if (solved && sig.tokenRatio() > 2.0) {
            Optional<ModelInfo> cheaper = cheaperThan(current.orElse(null));
            nextModel = cheaper.map(ModelInfo::id).orElse(null);
            items.add(new Item("MODEL_TOKEN_HEAVY", Kind.MODEL, "풀긴 했지만 토큰을 기준의 " + fmt(sig.tokenRatio()) + "배 썼어요",
                    "모델을 바꾸기 전에 아래 '대화 이력 줄이기'를 먼저 시도하세요."
                            + cheaper.map(m -> " 비용이 부담되면 " + label(m) + " 도 후보입니다.").orElse(""), nextModel));
        }
        if (struggled) {
            Optional<ModelInfo> stronger = strongerCoder(current.orElse(null));
            if (stronger.isPresent()) {
                nextModel = stronger.get().id();
                items.add(new Item("MODEL_STRONGER", Kind.MODEL, "더 강한 코딩 모델을 써 보세요",
                        "통과율 " + pct(sig.passRate()) + ", 프롬프트 " + sig.promptCount() + "회, 오류 관련 질문 " + sig.debugPrompts()
                                + "회입니다. " + label(stronger.get()) + " 처럼 코딩·추론에 강한 모델은 같은 문제를 더 적은 왕복으로 풀 수 있습니다.", nextModel));
            }
            if (catalog.supportsReasoning(nextModel != null ? nextModel : s.getModel())
                    && (s.getReasoningEffort() == null || List.of("none", "low", "minimal").contains(s.getReasoningEffort()))) {
                items.add(new Item("FEATURE_REASONING", Kind.FEATURE, "추론(reasoning) 모드를 켜 보세요",
                        "세션 시작 시 '추론 강도'를 medium/high 로 고르면 모델이 답하기 전에 단계적으로 생각합니다. "
                                + "추론 토큰은 출력 토큰으로 과금되니 리포트의 추론 토큰 수와 통과율을 함께 비교하세요.", null));
            }
        }
        if (sig.reasoningTokens() > 0 && solved && sig.tokenRatio() <= 1.0) {
            items.add(new Item("FEATURE_REASONING_OFF", Kind.FEATURE, "통과했다면 추론을 낮춰 보세요",
                    "출력 토큰 중 " + sig.reasoningTokens() + "개가 추론 토큰이었습니다. 기준 토큰 안에서 통과했으니 추론 강도를 low 로 낮추면 비용이 줄어듭니다.", null));
        }

        // ---------- 습관·기능 추천 ----------
        if (sig.promptCount() == 0) {
            items.add(solved
                    ? new Item("GOOD_NO_AI", Kind.GOOD, "AI 없이 해결했어요", "토큰 0으로 100% 통과했습니다.", null)
                    : new Item("HABIT_ASK", Kind.HABIT, "AI에게 접근법부터 물어보세요",
                    "AI를 쓰지 않고 통과율 " + pct(sig.passRate()) + " 였습니다. \"이 문제의 접근 방법만 알려줘\"처럼 짧게 물으면 적은 토큰으로 방향을 잡을 수 있습니다.", null));
        }
        if (sig.promptCount() >= 3 && sig.avgUserPromptChars() < 25) {
            items.add(new Item("HABIT_SPECIFIC", Kind.HABIT, "질문을 더 구체적으로 쓰세요",
                    "평균 질문 길이가 " + sig.avgUserPromptChars() + "자로 짧습니다. 입력·출력 예시, 제약 조건(빈 입력, 정렬 여부), 지금 막힌 지점을 한 번에 적으면 왕복 횟수가 줄어듭니다.", null));
        }
        if (sig.contextGrowth() >= 3.0) {
            items.add(new Item("HABIT_CONTEXT", Kind.HABIT, "대화 이력 때문에 입력 토큰이 " + fmt(sig.contextGrowth()) + "배로 늘었어요",
                    "앱은 매 질문마다 이전 대화 전체를 다시 보냅니다. 질문 수를 줄이고 핵심만 묻거나, 필요한 코드만 첨부하세요. "
                            + "실제 API 에서는 같은 세션을 같은 공급자로 보내(session_id) 캐시 할인을 받을 수 있습니다.", null));
        }
        if (sig.debugPrompts() >= 1 && sig.codeAttachedPrompts() == 0) {
            items.add(new Item("FEATURE_ATTACH_CODE", Kind.FEATURE, "'현재 코드 함께 보내기'를 써 보세요",
                    "오류 관련 질문을 " + sig.debugPrompts() + "번 했지만 코드를 첨부하지 않았습니다. 코드를 같이 보내면 AI가 추측하지 않고 바로 원인을 짚을 수 있습니다.", null));
        }
        if (sig.codeAttachedPrompts() >= 3 && sig.codeAttachedPrompts() == sig.promptCount()) {
            items.add(new Item("HABIT_ATTACH_LESS", Kind.HABIT, "매번 코드를 첨부하지 않아도 돼요",
                    "모든 질문에 코드를 붙였습니다. 이전 대화에 코드가 이미 남아 있으니, 바뀐 부분이 있을 때만 첨부하면 입력 토큰이 줄어듭니다.", null));
        }
        if (sig.askedFullSolutionFirst()) {
            items.add(new Item("HABIT_HINT_FIRST", Kind.HABIT, "첫 질문부터 정답을 요청했어요",
                    "연습이 목적이라면 \"힌트만\" → \"의사코드\" → \"코드\" 순서로 요청해 보세요.", null));
        }
        if (sig.codeChars() > 0 && sig.pastedChars() >= sig.codeChars() * 0.8) {
            items.add(new Item("HABIT_UNDERSTAND", Kind.HABIT, "AI 코드를 거의 그대로 붙여넣었어요",
                    "제출 코드의 대부분(" + sig.pastedChars() + "자)이 붙여넣기였습니다. 제출 전에 \"이 코드가 빈 입력에서 어떻게 동작해?\"처럼 확인 질문을 하나 해 보세요.", null));
        }
        if (sig.timeoutFailures() > 0) {
            items.add(new Item("HABIT_COMPLEXITY", Kind.HABIT, "시간 초과가 있었어요",
                    "테스트 " + sig.timeoutFailures() + "개가 시간 초과였습니다. 질문할 때 \"입력이 최대 10만 개일 때 O(n) 으로\"처럼 시간 복잡도 조건을 함께 적으세요.", null));
        } else if (!solved && sig.failedTests() > 0 && sig.promptCount() > 0) {
            items.add(new Item("HABIT_TESTCASE", Kind.HABIT, "실패한 테스트를 질문에 넣어 보세요",
                    "숨은 테스트 " + sig.failedTests() + "개가 실패했습니다. 다음에는 제출 전에 경계값(빈 값, 음수, 중복)을 직접 예시로 들어 AI에게 확인을 요청하세요.", null));
        }
        if (s.isSimulated()) {
            items.add(new Item("FEATURE_REAL_KEY", Kind.FEATURE, "실제 모델로 비교해 보세요 (지금은 모의 데이터)",
                    "OPENROUTER_API_KEY 를 설정하면 같은 문제를 무료 모델과 저가 코딩 모델로 각각 풀어 보고, 모델 비교 페이지에서 토큰·비용·통과율을 비교할 수 있습니다.", null));
        }
        if (items.stream().noneMatch(i -> i.kind() != Kind.FEATURE) && solved) {
            items.add(new Item("GOOD_EFFICIENT", Kind.GOOD, "효율적으로 풀었어요", "프롬프트 " + sig.promptCount() + "회, 기준 토큰 대비 " + fmt(sig.tokenRatio()) + "배로 100% 통과했습니다.", null));
        }

        return new Result(sig, items, nextModel, summarize(sig, items));
    }

    /** 사용자가 보낸 문장에서 빠진 지시만 짚는다. */
    List<Item> promptFeedback(SolveSession s, List<PromptLog> logs) {
        List<Item> items = new ArrayList<>();
        if (logs == null || logs.isEmpty()) {
            items.add(new Item("PROMPT_NONE", Kind.HABIT, "프롬프트를 쓰지 않았습니다",
                    "앱 안 채팅 기록이 없습니다. 화면의 어느 구역을 먼저 만들지를 한 문장으로 적어야 측정이 됩니다.", null));
            return items;
        }
        String first = stripAttachedCode(logs.get(0).getUserMessage());
        String all = logs.stream().map(l -> stripAttachedCode(l.getUserMessage())).reduce("", (a, b) -> a + "\n" + b);
        if (first.contains("HTML 에 포함") || first.contains("입출력 예시") || (s.getProblem() != null && s.getProblem().getTitle() != null
                && first.contains(s.getProblem().getTitle()) && first.length() > 180)) {
            items.add(new Item("PROMPT_PASTE", Kind.HABIT, "문제 글을 그대로 붙였습니다",
                    "첫 프롬프트가 과제 문장과 채점 문구를 그대로 옮긴 형태입니다. 모델은 그 문장을 구현 지시로 받아 한 번에 답을 냅니다. "
                            + "\"홈 페이지만, 메뉴에는 상품·소개를 넣어 줘\"처럼 구역과 순서를 직접 적어야 합니다.", null));
        }
        if (logs.size() == 1 && first.length() > 80 && !containsAny(first, List.of("만 ", "먼저", "헤더", "메뉴", "푸터", "페이지"))) {
            items.add(new Item("PROMPT_WHOLE", Kind.HABIT, "한 번에 사이트 전체를 맡겼습니다",
                    "프롬프트가 1개이고, 어느 페이지·어느 구역부터인지를 나누지 않았습니다. 실무에서도 한 화면에 머리글·목록·빈 상태·푸터를 한 문장에 넣으면 가운데 구역이 빠집니다.", null));
        }
        if (!containsAny(all, List.of("빈", "없을 때", "0개", "에러", "오류", "없으면"))) {
            items.add(new Item("PROMPT_EMPTY", Kind.HABIT, "비었을 때 화면을 말하지 않았습니다",
                    "프롬프트에 목록이 비었을 때 무엇을 보일지 없습니다. 운영 중인 사이트는 그 문구가 따로 있습니다. \"상품이 없으면 '상품이 없습니다'를 보여 줘\"처럼 한 줄을 넣으세요.", null));
        }
        if (s.getPromptCount() >= 2 && sigAvg(logs) < 20) {
            items.add(new Item("PROMPT_SHORT", Kind.HABIT, "프롬프트가 너무 짧습니다",
                    "질문 평균이 짧아 화면 문구, 빠지면 안 되는 요소, 어느 페이지인지를 모델이 추측합니다.", null));
        }
        return items;
    }

    private static int sigAvg(List<PromptLog> logs) {
        int n = 0, chars = 0;
        for (PromptLog l : logs) {
            n++;
            chars += stripAttachedCode(l.getUserMessage()).length();
        }
        return n == 0 ? 0 : chars / n;
    }

    /** 실행된 HTML 화면을, 운영 중인 사이트의 흔한 구성과 비교한다. 점수나 트래픽은 측정하지 않았다. */
    List<Item> siteFeedback(SolveSession s, String html) {
        List<Item> items = new ArrayList<>();
        if (html == null || !html.contains("<")) return items;
        String lower = html.toLowerCase(Locale.ROOT);
        String visible = html.replaceAll("(?is)<script.*?>.*?</script>", " ")
                .replaceAll("(?is)<style.*?>.*?</style>", " ")
                .replaceAll("<[^>]+>", " ");
        boolean header = lower.contains("<header") || lower.contains("role=\"banner\"");
        boolean nav = lower.contains("<nav") || lower.contains("role=\"navigation\"");
        boolean footer = lower.contains("<footer") || lower.contains("role=\"contentinfo\"");
        int buttons = countTag(lower, "<button");
        int links = countTag(lower, "<a ");
        int gaps = 0;
        if (!header) { gaps++; items.add(new Item("SITE_HEADER", Kind.SITE, "머리글이 없습니다",
                "쇼핑몰·포털·블로그는 첫 화면에 서비스 이름이 있는 머리글이 있습니다. 이번 실행 화면에는 header 가 없습니다. 이렇게 쓰세요: \"맨 위에 가게 이름이 있는 머리글을 높이 120px 로 만들고, 오른쪽에 주문하기 버튼을 넣어 줘.\" 모델은 gemini-3.5-flash-lite 를 권합니다(2026-12-07 실측 7회에서 gemini-3.8-flash 는 한 번도 직접 답하지 못했고, 4회는 gemini-3.5-flash-lite 가 대신 답했습니다).", "gemini-3.5-flash-lite")); }
        if (!nav && links < 2) { gaps++; items.add(new Item("SITE_NAV", Kind.SITE, "페이지를 옮길 메뉴가 없습니다",
                "실제 사이트는 메뉴나 링크로 다른 페이지로 갑니다. 이번 화면에는 nav 가 없고 링크도 " + links + "개입니다. 이렇게 쓰세요: \"홈, 메뉴, 상세로 가는 링크를 가로 막대에 넣어 줘.\" 모델은 gemini-3.5-flash-lite 를 권합니다(2026-12-07 실측 7회에서 gemini-3.8-flash 는 한 번도 직접 답하지 못했고, 4회는 gemini-3.5-flash-lite 가 대신 답했습니다).", "gemini-3.5-flash-lite")); }
        if (buttons == 0) { gaps++; items.add(new Item("SITE_BUTTON", Kind.SITE, "누를 수 있는 버튼이 없습니다",
                "주문, 검색, 다음 단계처럼 방문자 행동이 버튼으로 보입니다. 이번 화면의 button 은 0개입니다. 이렇게 쓰세요: \"메뉴 카드마다 담기 버튼을 넣고, 머리글에 주문하기 버튼을 만들어 줘.\" 모델은 gemini-3.5-flash-lite 를 권합니다(2026-12-07 실측 7회에서 gemini-3.8-flash 는 한 번도 직접 답하지 못했고, 4회는 gemini-3.5-flash-lite 가 대신 답했습니다).", "gemini-3.5-flash-lite")); }
        if (!footer) { gaps++; items.add(new Item("SITE_FOOTER", Kind.SITE, "푸터가 없습니다",
                "운영 중인 사이트는 아래에 안내·저작 표시가 있습니다. 이번 화면에는 footer 가 없습니다. 이렇게 쓰세요: \"바닥에는 가게 이름, 고객센터, 약관을 세 칸으로 넣어 줘.\" 모델은 gemini-3.5-flash-lite 를 권합니다(2026-12-07 실측 7회에서 gemini-3.8-flash 는 한 번도 직접 답하지 못했고, 4회는 gemini-3.5-flash-lite 가 대신 답했습니다).", "gemini-3.5-flash-lite")); }
        if (visible.contains("undefined") || visible.contains("NaN")) {
            gaps++;
            items.add(new Item("SITE_BROKEN", Kind.SITE, "화면에 깨진 값이 보입니다",
                    "방문자에게 보이는 글에 undefined 또는 NaN 이 있습니다. 데이터가 비었을 때의 문구가 없습니다.", null));
        }
        if (gaps == 0) {
            items.add(new Item("SITE_OK", Kind.SITE, "작은 사이트의 뼈대는 있습니다",
                    "머리글·메뉴·버튼·푸터가 실행 화면에 있습니다. 실서비스는 로그인 상태, 오류 문구, 키보드로 이동되는 초점까지 갖습니다. 이번 채점은 그 상태까지 보지 않습니다.", null));
        } else {
            boolean reasoningOn = s.getReasoningEffort() != null && !List.of("none", "low", "minimal").contains(s.getReasoningEffort());
            if (catalog.supportsReasoning(s.getModel()) && !reasoningOn) {
                items.add(new Item("SITE_REASONING", Kind.FEATURE, "구현 전에 추론으로 구역 목록을 먼저 받게 하세요",
                        "빠진 구역이 " + gaps + "개입니다. 지금 모델은 카탈로그상 추론을 지원합니다. 세션 시작 때 추론 강도를 medium 으로 두고 \"머리글, 메뉴, 페이지, 푸터를 목록으로 먼저\"라고 시키면, 한 번에 긴 HTML을 받다가 메뉴를 빠뜨리는 경우가 줄어듭니다. 어느 모델이 더 잘 만드는지는 측정하지 않았습니다.", null));
            } else if (catalog.find("openai/gpt-5.1-codex-mini").isPresent() && !"openai/gpt-5.1-codex-mini".equals(s.getModel())) {
                items.add(new Item("SITE_STRUCTURED", Kind.MODEL, "구역을 먼저 고정하려면 Codex Mini 의 structured outputs",
                        "GPT-5.1 Codex Mini 는 카탈로그(2026-11-22 확인)상 structured outputs 와 reasoning 을 지원합니다. 코드를 받기 전에 페이지·구역 JSON 을 스키마로 고정한 뒤 구현하게 하면, 화면에서 빠지는 블록을 줄이는 데 쓸 수 있습니다. 품질 우열은 여기서 재지 않았습니다.",
                        "openai/gpt-5.1-codex-mini"));
            }
        }
        return items;
    }

    private static int countTag(String lowerHtml, String tag) {
        int n = 0, i = 0;
        while ((i = lowerHtml.indexOf(tag, i)) >= 0) { n++; i += tag.length(); }
        return n;
    }

    Signals signals(SolveSession s, List<PromptLog> logs, JsonNode testResults, int baselineTokens) {
        int prompts = logs.size();
        int totalUserChars = 0, debug = 0, attached = 0, reasoning = 0, cached = 0;
        for (PromptLog l : logs) {
            String msg = stripAttachedCode(l.getUserMessage());
            totalUserChars += msg.length();
            if (containsAny(msg, DEBUG_WORDS)) debug++;
            if (l.isIncludedCode()) attached++;
            reasoning += l.getReasoningTokens();
            cached += l.getCachedTokens();
        }
        double growth = prompts >= 2 && logs.get(0).getPromptTokens() > 0
                ? (double) logs.get(prompts - 1).getPromptTokens() / logs.get(0).getPromptTokens() : 1.0;
        boolean fullFirst = prompts > 0 && containsAny(stripAttachedCode(logs.get(0).getUserMessage()), FULL_SOLUTION_WORDS);
        int timeouts = 0, failed = 0;
        if (testResults != null && testResults.isArray()) {
            for (JsonNode r : testResults) {
                if (!r.path("passed").asBoolean()) {
                    failed++;
                    if (r.path("error").asText("").contains("시간 초과")) timeouts++;
                }
            }
        }
        int baseline = baselineTokens > 0 ? baselineTokens : 3000;
        String tier = catalog.find(s.getModel()).map(m -> m.tier().name()).orElse("UNKNOWN");
        return new Signals(s.getPassRate(), prompts, s.getTotalTokens(), baseline, (double) s.getTotalTokens() / baseline,
                s.getDurationMs(), s.getCostUsd(), prompts == 0 ? 0 : totalUserChars / prompts, growth, debug, attached,
                s.getPasteCount(), s.getPastedChars(), s.getCode() == null ? 0 : s.getCode().length(), fullFirst, timeouts, failed,
                reasoning, cached, s.getProblem() != null && s.getProblem().getDifficulty() != null ? s.getProblem().getDifficulty().name() : null,
                s.getModel(), tier);
    }

    /** 현재보다 혼합 단가가 싼 채팅 모델 중 가장 싼 유료 모델(없으면 무료). 현재 모델이 카탈로그에 없으면 가장 싼 저가 모델. */
    Optional<ModelInfo> cheaperThan(ModelInfo current) {
        List<ModelInfo> chat = catalog.chatModels();
        double cur = current == null || current.isMock() ? Double.MAX_VALUE : current.blendedPerMillion();
        if (current != null && current.free()) return Optional.empty();
        return chat.stream().filter(m -> m.blendedPerMillion() < cur && m.tier() == Tier.BUDGET).findFirst()
                .or(() -> chat.stream().filter(m -> m.blendedPerMillion() < cur).findFirst());
    }

    /** 현재보다 한 단계 위 등급의 채팅 모델 중 가장 싼 것. */
    Optional<ModelInfo> strongerCoder(ModelInfo current) {
        Tier curTier = current == null || current.isMock() ? Tier.FREE : current.tier();
        Tier target = switch (curTier) {
            case MOCK, FREE -> Tier.BUDGET;
            case BUDGET -> Tier.STANDARD;
            case STANDARD, PREMIUM -> Tier.PREMIUM;
        };
        return catalog.chatModels().stream()
                .filter(m -> m.tier() == target && (current == null || !m.id().equals(current.id())))
                .filter(m -> m.supports() != null && (target != Tier.BUDGET || m.id().contains("coder") || m.supports().reasoning()))
                .findFirst();
    }

    static String stripAttachedCode(String msg) {
        if (msg == null) return "";
        int i = msg.indexOf("\n\n[현재 내 코드]");
        return i >= 0 ? msg.substring(0, i) : msg;
    }

    static boolean containsAny(String text, List<String> words) {
        String t = text.toLowerCase(Locale.ROOT);
        return words.stream().anyMatch(t::contains);
    }

    private static String summarize(Signals s, List<Item> items) {
        StringBuilder sb = new StringBuilder();
        sb.append("통과율 ").append(pct(s.passRate())).append(", 프롬프트 ").append(s.promptCount()).append("회, 토큰 ")
                .append(s.totalTokens()).append("(기준의 ").append(fmt(s.tokenRatio())).append("배). ");
        items.stream().filter(i -> i.kind() != Kind.GOOD).limit(3).forEach(i -> sb.append(i.title()).append(". "));
        return sb.toString().trim();
    }

    private static String label(ModelInfo m) {
        return m.label() + " (" + m.id() + ", 입력 $" + trim(m.inputPerMillion()) + " / 출력 $" + trim(m.outputPerMillion()) + " per 1M)";
    }

    private static String trim(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10000) / 10000.0); }

    private static String pct(double v) { return Math.round(v * 1000) / 10.0 + "%"; }

    private static String fmt(double v) { return String.valueOf(Math.round(v * 10) / 10.0); }
}
