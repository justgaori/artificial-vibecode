package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptbench.domain.*;
import com.promptbench.grading.CaseResult;
import com.promptbench.grading.ExecutionOutput;
import com.promptbench.grading.Grader;
import com.promptbench.llm.*;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * 세션 수명주기: 시작 → (AI 채팅 프록시 + 측정)* → 제출·채점 → 리포트.
 */
@Service
public class SessionService {

    public static final int MAX_MESSAGE_CHARS = 8000;
    public static final int MAX_CODE_CHARS = 20000;

    private final SolveSessionRepository sessions;
    private final PromptLogRepository logs;
    private final ProblemService problemService;
    public static final List<String> REASONING_EFFORTS = List.of("none", "low", "medium", "high");

    private final LlmClient llm;
    private final PricingService pricing;
    private final ModelCatalog catalog;
    private final RecommendationService recommender;
    private final com.promptbench.config.PromptBenchProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private GradingService grading;
    private UserService users;

    @org.springframework.beans.factory.annotation.Autowired
    void setExtras(GradingService grading, UserService users) {
        this.grading = grading;
        this.users = users;
    }

    public SessionService(SolveSessionRepository sessions, PromptLogRepository logs, ProblemService problemService,
                          LlmClient llm, PricingService pricing, ModelCatalog catalog, RecommendationService recommender,
                          com.promptbench.config.PromptBenchProperties props) {
        this.sessions = sessions;
        this.logs = logs;
        this.problemService = problemService;
        this.llm = llm;
        this.pricing = pricing;
        this.catalog = catalog;
        this.recommender = recommender;
        this.props = props;
    }

    public SolveSession start(Long problemId, String nickname, boolean shareReplay) {
        return start(problemId, nickname, shareReplay, null, null);
    }

    /**
     * @param model           채팅 모델 ID. null/빈 값이면 기본 모델. 카탈로그에 있는 채팅 모델이나 기본 모델만 허용.
     *                        모의 모드에서 카탈로그 모델을 고르면 답변·토큰은 모의 값이고 비용만 그 모델 단가로 계산한다.
     * @param reasoningEffort none/low/medium/high 또는 null(모델 기본). 모델이 reasoning 을 지원하지 않으면 무시.
     */
    public SolveSession start(Long problemId, String nickname, boolean shareReplay, String model, String reasoningEffort) {
        return start(problemId, nickname, shareReplay, model, reasoningEffort, null);
    }

    /**
     * @param userToken 등록 사용자 토큰(X-PB-User-Token). 유효하면 세션을 그 사용자에 연결하고 등록 닉네임을 쓴다.
     *                  없으면 게스트 세션. 게스트가 등록된 닉네임을 쓰면 409.
     */
    public SolveSession start(Long problemId, String nickname, boolean shareReplay, String model, String reasoningEffort,
                              String userToken) {
        AppUser user = null;
        if (userToken != null && !userToken.isBlank() && users != null) {
            user = users.touch(users.require(userToken));
        }
        if (user == null && users != null && nickname != null && !nickname.isBlank() && users.isRegisteredNickname(nickname)) {
            throw new ConflictException("등록된 닉네임입니다. 본인이라면 이 브라우저에서 닉네임을 등록/복원한 뒤 시작하세요.");
        }
        if (user != null) nickname = user.getNickname();
        Problem p = problemService.get(problemId);
        if (p.getStatus() != ProblemStatus.VALIDATED) {
            throw new ConflictException("검증을 통과한 문제만 풀 수 있습니다. (현재 상태: " + p.getStatus() + ")");
        }
        String nick = nickname == null || nickname.isBlank() ? "익명" : nickname.trim();
        if (nick.length() > 30) nick = nick.substring(0, 30);
        SolveSession s = new SolveSession();
        s.setProblem(p);
        s.setNickname(nick);
        s.setShareReplay(shareReplay);
        if (user != null) s.setUserId(user.getId());
        String chosen = model == null || model.isBlank() ? llm.modelName() : model.trim();
        if (!chosen.equals(llm.modelName()) && catalog.find(chosen).filter(m -> m.hasRole("CHAT") && !m.isMock()
                && m.provider().equals(catalog.activeProvider())).isEmpty()) {
            throw new BadRequestException("모델 목록에 없는 채팅 모델입니다: " + chosen);
        }
        String effort = reasoningEffort == null || reasoningEffort.isBlank() ? null : reasoningEffort.trim().toLowerCase();
        if (effort != null && !REASONING_EFFORTS.contains(effort)) {
            throw new BadRequestException("추론 강도는 none, low, medium, high 중 하나여야 합니다.");
        }
        if (effort != null && !catalog.supportsReasoning(chosen)) effort = null;
        s.setModel(chosen);
        s.setReasoningEffort(effort);
        s.setSimulated(llm.isMock());
        s.setStartedAt(Instant.now());
        s.setStatus(SessionStatus.IN_PROGRESS);
        return sessions.save(s);
    }

    public SolveSession get(Long id) {
        return sessions.findById(id).orElseThrow(() -> new NotFoundException("세션을 찾을 수 없습니다: " + id));
    }

    public List<PromptLog> logs(Long sessionId) { return logs.findBySessionIdOrderBySeqAsc(sessionId); }

    /**
     * 앱 내 AI 채팅 프록시. LLM 을 호출하고 응답의 usage 를 그대로 PromptLog 에 저장한다.
     */
    public PromptLog chat(Long sessionId, String message, String code) {
        SolveSession s = get(sessionId);
        if (s.getStatus() != SessionStatus.IN_PROGRESS) throw new ConflictException("이미 제출한 세션입니다.");
        if (message == null || message.isBlank()) throw new BadRequestException("메시지를 입력하세요.");
        if (message.length() > MAX_MESSAGE_CHARS) throw new BadRequestException("메시지는 " + MAX_MESSAGE_CHARS + "자 이하로 보내세요.");
        boolean includeCode = code != null && !code.isBlank();
        if (includeCode && code.length() > MAX_CODE_CHARS) throw new BadRequestException("코드가 너무 깁니다.");

        Problem p = s.getProblem();
        List<PromptLog> history = logs.findBySessionIdOrderBySeqAsc(sessionId);
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(assistantSystemPrompt(p)));
        for (PromptLog h : history) {
            messages.add(ChatMessage.user(h.getUserMessage()));
            messages.add(ChatMessage.assistant(h.getAssistantMessage()));
        }
        String userContent = includeCode
                ? message + "\n\n[현재 내 코드]\n```" + (code.trim().startsWith("{") ? "json" : "javascript") + "\n" + code + "\n```"
                : message;
        messages.add(ChatMessage.user(userContent));

        Instant sentAt = Instant.now();
        int seq = history.size() + 1;
        LlmResponse r = llm.complete(new LlmRequest(LlmPurpose.ASSISTANT_CHAT, messages, Map.of(
                "functionName", p.getFunctionName(),
                "problemTitle", p.getTitle(),
                "turn", String.valueOf(seq)),
                s.getModel(), s.getReasoningEffort(), "promptbench-session-" + s.getId(), null));
        Instant respondedAt = Instant.now();

        PromptLog log = new PromptLog();
        log.setSession(s);
        log.setSeq(seq);
        log.setSentAt(sentAt);
        log.setRespondedAt(respondedAt);
        log.setElapsedMs(Duration.between(s.getStartedAt(), sentAt).toMillis());
        log.setLatencyMs(r.latencyMs());
        log.setUserMessage(userContent);
        log.setAssistantMessage(r.content());
        log.setIncludedCode(includeCode);
        log.setPromptTokens(r.promptTokens());
        log.setCompletionTokens(r.completionTokens());
        log.setModel(r.model());
        log.setSimulated(r.simulated());
        log.setCachedTokens(r.cachedTokens());
        log.setReasoningTokens(r.reasoningTokens());
        log.setApiCostUsd(r.apiCostUsd());
        if (r.apiCostUsd() != null) {
            log.setCostUsd(r.apiCostUsd());
            log.setCostSource("API");
        } else {
            // 모의 모드에서는 세션에 고른 모델의 단가로 계산 (응답 model 은 고른 모델 ID 그대로)
            log.setCostUsd(pricing.cost(r.model(), r.promptTokens(), r.completionTokens()));
            log.setCostSource(r.simulated() ? "모의" : "gemini".equals(catalog.activeProvider()) ? "단가표(추정)" : "단가표");
        }
        logs.save(log);
        if (r.simulated() && !s.isSimulated()) s.setMockFallback(true);

        s.setPromptCount(seq);
        s.setPromptTokens(s.getPromptTokens() + r.promptTokens());
        s.setCompletionTokens(s.getCompletionTokens() + r.completionTokens());
        s.setCostUsd(s.getCostUsd() + log.getCostUsd());
        sessions.save(s);
        return log;
    }

    /** 채점용 테스트 입력. 기대값은 보내지 않는다. */
    public List<JsonNode> testInputs(Long sessionId) {
        SolveSession s = get(sessionId);
        JsonNode tests = problemService.tests(s.getProblem());
        List<JsonNode> inputs = new ArrayList<>();
        tests.forEach(t -> inputs.add(t.get("args")));
        return inputs;
    }

    public SolveSession submit(Long sessionId, String code, List<ExecutionOutput> outputs, int pasteCount, int pastedChars) {
        SolveSession s = get(sessionId);
        if (s.getStatus() != SessionStatus.IN_PROGRESS) throw new ConflictException("이미 제출한 세션입니다.");
        if (code != null && code.length() > MAX_CODE_CHARS * 2) throw new BadRequestException("코드가 너무 깁니다.");
        Instant now = Instant.now();
        JsonNode tests = problemService.tests(s.getProblem());
        // 1) 브라우저 결과: 빠른 미리보기(참고용)로만 기록
        List<CaseResult> browser = Grader.grade(tests, outputs);
        int browserPassed = (int) browser.stream().filter(CaseResult::passed).count();
        // 2) 서버 재채점: 제출 코드를 서버 샌드박스에서 숨은 테스트 입력으로 다시 실행 → 최종 결과
        List<ExecutionOutput> serverOutputs = grading == null ? null
                : grading.run(code, s.getProblem().getFunctionName(), tests);
        List<CaseResult> results;
        if (serverOutputs != null) {
            results = Grader.grade(tests, serverOutputs);
            int mismatch = 0;
            for (int i = 0; i < results.size(); i++) {
                if (i >= browser.size() || results.get(i).passed() != browser.get(i).passed()) mismatch++;
            }
            s.setGradingSource("SERVER");
            s.setServerVerified(true);
            s.setGradeMismatchCount(mismatch);
            s.setGradeMismatch(mismatch > 0);
        } else {
            results = browser;
            s.setGradingSource("BROWSER");
            s.setServerVerified(false);
            s.setGradeMismatchCount(0);
            s.setGradeMismatch(false);
        }
        String reference = s.getProblem().getReferenceSolution();
        if (com.promptbench.grading.PageBundle.isBundle(code)
                && com.promptbench.grading.PageBundle.isBundle(reference)) {
            results = comparePages(s.getId(), code, reference, tests, s.getProblem());
            s.setGradingSource("SITE8");
            s.setServerVerified(true);
            s.setGradeMismatch(false);
            s.setGradeMismatchCount(0);
        }
        boolean scoreSite = "SITE8".equals(s.getGradingSource());
        s.setBrowserPassedCount(browserPassed);
        try {
            s.setBrowserResultsJson(mapper.writeValueAsString(browser));
        } catch (Exception e) {
            s.setBrowserResultsJson("[]");
        }
        int passed = (int) results.stream().filter(CaseResult::passed).count();
        s.setCode(code);
        s.setSubmittedAt(now);
        s.setDurationMs(Duration.between(s.getStartedAt(), now).toMillis());
        s.setPassedCount(passed);
        s.setTotalCount(results.size());
        s.setPassRate(results.isEmpty() ? 0 : (double) passed / results.size());
        s.setPasteCount(Math.max(0, pasteCount));
        s.setPastedChars(Math.max(0, pastedChars));
        s.setEfficiencyScore(0);
        try {
            s.setResultsJson(mapper.writeValueAsString(results));
        } catch (Exception e) {
            s.setResultsJson("[]");
        }
        s.setStatus(SessionStatus.SUBMITTED);
        if (scoreSite) applyScore(s, mapper.valueToTree(results));
        return sessions.save(s);
    }

    /** 효율 점수 분해 (저장된 세션 값으로 다시 계산 가능). */
    public EfficiencyCalculator.Breakdown efficiency(SolveSession s) {
        Problem p = s.getProblem();
        return EfficiencyCalculator.composite(s.getPassRate(), s.getTotalTokens(), s.getDurationMs(), s.getCostUsd(),
                s.getPromptCount(), EfficiencyCalculator.baselines(p.getDifficulty(), baseline(p)));
    }

    public JsonNode browserResults(SolveSession s) {
        try {
            return mapper.readTree(s.getBrowserResultsJson() == null ? "[]" : s.getBrowserResultsJson());
        } catch (Exception e) {
            return mapper.createArrayNode();
        }
    }

    /** 사용자 기록: 등록 사용자의 모든 세션(오래된 순). */
    public List<SolveSession> history(Long userId) {
        return sessions.findByUserIdOrderByIdAsc(userId).stream().filter(x -> !x.isExcluded()).map(this::ensureScore).toList();
    }

    public int baseline(Problem p) {
        return p.getBaselineTokens() > 0 ? p.getBaselineTokens() : EfficiencyCalculator.baselineFor(p.getDifficulty());
    }

    public JsonNode results(SolveSession s) {
        if (s.getStatus() == SessionStatus.SUBMITTED
                && !"SITE6".equals(s.getGradingSource())
                && !"SITE7".equals(s.getGradingSource())
                && !"SITE8".equals(s.getGradingSource())
                && com.promptbench.grading.PageBundle.isBundle(s.getCode())
                && com.promptbench.grading.PageBundle.isBundle(s.getProblem().getReferenceSolution())) {
            List<CaseResult> compared = comparePages(s.getCode(), s.getProblem().getReferenceSolution(),
                    problemService.tests(s.getProblem()));
            int passed = (int) compared.stream().filter(CaseResult::passed).count();
            s.setPassedCount(passed);
            s.setTotalCount(compared.size());
            s.setPassRate(compared.isEmpty() ? 0 : (double) passed / compared.size());
            s.setGradingSource("SITE6");
            s.setServerVerified(true);
            s.setGradeMismatch(false);
            s.setGradeMismatchCount(0);
            try {
                s.setResultsJson(mapper.writeValueAsString(compared));
            } catch (Exception e) {
                s.setResultsJson("[]");
            }
            sessions.save(s);
        }
        try {
            return mapper.readTree(s.getResultsJson() == null ? "[]" : s.getResultsJson());
        } catch (Exception e) {
            return mapper.createArrayNode();
        }
    }

    private List<CaseResult> comparePages(long sessionId, String code, String reference, JsonNode tests, Problem problem) {
        String url = com.promptbench.grading.SiteShot.search(problem.getCategory(), problem.getTitle());
        com.promptbench.grading.SiteShot.RefShot ref = com.promptbench.grading.SiteShot.captureReference(sessionId, problem.getId(), url);
        java.awt.image.BufferedImage refShot = ref.image();
        String refLabel = ref.label();
        List<CaseResult> out = new ArrayList<>();
        for (int i = 0; i < tests.size(); i++) {
            JsonNode args = tests.get(i).get("args");
            JsonNode data = args != null && args.isArray() && !args.isEmpty() ? args.get(0) : args;
            String page = data == null ? "page" : data.path("page").asText("page");
            String shotName = page.replaceAll("[^a-z0-9]", "");
            if (shotName.isEmpty()) shotName = "page";
            shotName = shotName + i;
            try {
                String user = com.promptbench.grading.PageBundle.render(code, args);
                java.awt.image.BufferedImage mine = com.promptbench.grading.SiteShot.captureHtml(sessionId, shotName, user);
                com.promptbench.grading.ShotCompare.Review review = com.promptbench.grading.ShotCompare.compare(mine, refShot);
                if (mine == null || refShot == null) {
                    review = new com.promptbench.grading.ShotCompare.Review(false,
                            "스크린샷 비교를 만들지 못했습니다. 참고 주소: " + url + " (" + refLabel + ")");
                } else {
                    review = new com.promptbench.grading.ShotCompare.Review(review.passed(),
                            review.text() + " 참고 사이트: " + url + " (" + refLabel + ")");
                }
                out.add(new CaseResult(i, review.passed(), args, null, com.promptbench.grading.PageBundle.jsonString(user),
                        review.text(), 0.0, null));
            } catch (RuntimeException e) {
                out.add(new CaseResult(i, false, args, null, null, e.getMessage(), null, null));
            }
        }
        return out;
    }

    private List<CaseResult> comparePages(String code, String reference, JsonNode tests) {
        List<CaseResult> out = new ArrayList<>();
        for (int i = 0; i < tests.size(); i++) {
            JsonNode args = tests.get(i).get("args");
            try {
                String user = com.promptbench.grading.PageBundle.render(code, args);
                String ref = com.promptbench.grading.PageBundle.render(reference, args);
                com.promptbench.grading.PageCompare.Verdict v = com.promptbench.grading.PageCompare.judge(user, args != null && args.isArray() && !args.isEmpty() ? args.get(0) : args);
                out.add(new CaseResult(i, v.passed(), args, null, com.promptbench.grading.PageBundle.jsonString(user),
                        v.missing(), 0.0, com.promptbench.grading.PageBundle.jsonString(ref)));
            } catch (RuntimeException e) {
                out.add(new CaseResult(i, false, args, null, null, e.getMessage(), null, null));
            }
        }
        return out;
    }


    public List<SolveSession> recent() { return sessions.findTop20ByOrderByIdDesc().stream().filter(x -> !x.isExcluded()).toList(); }


    /** SITE8 세션 점수가 없거나 옛 버전이면 저장된 스크린샷으로 다시 계산해 저장한다(Gemini 호출 없음). */
    public SolveSession ensureScore(SolveSession s) {
        if (s.getStatus() != SessionStatus.SUBMITTED || !"SITE8".equals(s.getGradingSource())) return s;
        if (com.promptbench.grading.ScoreCalculator.VERSION.equals(s.getScoreVersion())) return s;
        applyScore(s, results(s));
        return sessions.save(s);
    }

    private void applyScore(SolveSession s, JsonNode results) {
        java.nio.file.Path dir = com.promptbench.grading.SiteShot.shotDir(s.getId());
        List<com.promptbench.grading.ScoreCalculator.Screen> screens = new ArrayList<>();
        for (JsonNode r : results) {
            JsonNode args = r.get("args");
            JsonNode data = args != null && args.isArray() && !args.isEmpty() ? args.get(0) : args;
            String page = data == null ? "page" : data.path("page").asText("page");
            String name = page.replaceAll("[^a-z0-9]", "");
            if (name.isEmpty()) name = "page";
            screens.add(new com.promptbench.grading.ScoreCalculator.Screen(page, r.path("passed").asBoolean(),
                    readPng(dir.resolve(name + r.path("index").asInt() + ".png"))));
        }
        String html = "", css = "", jsp = "";
        try {
            if (com.promptbench.grading.PageBundle.isBundle(s.getCode())) {
                JsonNode files = mapper.readTree(s.getCode());
                html = files.path("html").asText("");
                css = files.path("css").asText("");
                jsp = files.path("jsp").asText("");
            }
        } catch (Exception ignored) { /* 묶음을 못 읽으면 UI/UX 는 빈 페이지로 채점된다. */ }
        var result = com.promptbench.grading.ScoreCalculator.score(screens, html, css, jsp);
        s.setScore(result.total());
        s.setScoreVersion(result.version());
        try {
            s.setScoreJson(mapper.writeValueAsString(result));
        } catch (Exception e) {
            s.setScoreJson(null);
        }
    }

    private static java.awt.image.BufferedImage readPng(java.nio.file.Path p) {
        try {
            return java.nio.file.Files.exists(p) ? javax.imageio.ImageIO.read(p.toFile()) : null;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** 규칙 기반 추천 (모의 모드에서도 동작). */
    /** 제출 코드를 첫 예시 입력으로 실행해, 방문자가 보게 될 HTML 을 만든다. 실패하면 null. */
    private String firstScreen(SolveSession s) {
        if (grading == null || s.getCode() == null || s.getCode().isBlank()) return null;
        try {
            var cases = problemService.examples(s.getProblem());
            if (!cases.isArray() || cases.isEmpty()) cases = problemService.tests(s.getProblem());
            if (!cases.isArray() || cases.isEmpty()) return null;
            var one = new com.fasterxml.jackson.databind.ObjectMapper().createArrayNode().add(cases.get(0));
            var outs = grading.run(s.getCode(), s.getProblem().getFunctionName(), one);
            if (outs == null || outs.isEmpty() || !outs.get(0).ok() || outs.get(0).result() == null) return null;
            var node = new com.fasterxml.jackson.databind.ObjectMapper().readTree(outs.get(0).result());
            return node.isTextual() ? node.asText() : outs.get(0).result();
        } catch (Exception e) {
            return null;
        }
    }

    public RecommendationService.Result recommend(Long sessionId) {
        SolveSession s = get(sessionId);
        if (s.getStatus() != SessionStatus.SUBMITTED) throw new ConflictException("제출을 마친 세션만 추천을 볼 수 있습니다.");
        return recommender.analyze(s, logs.findBySessionIdOrderBySeqAsc(sessionId), results(s), baseline(s.getProblem()), firstScreen(s));
    }

    /**
     * (선택) AI 코칭: 코칭 모델에게 세션 요약과 프롬프트 기록을 주고 조언을 받는다.
     * 세션 측정 토큰과 분리해서 기록한다. 호출이 실패하면 규칙 기반 요약으로 대신한다.
     */
    public SolveSession coach(Long sessionId) {
        SolveSession s = get(sessionId);
        if (s.getStatus() != SessionStatus.SUBMITTED) throw new ConflictException("제출을 마친 세션만 코칭을 받을 수 있습니다.");
        if (s.getCoachText() != null) return s;
        RecommendationService.Result rec = recommend(sessionId);
        List<PromptLog> history = logs.findBySessionIdOrderBySeqAsc(sessionId);
        StringBuilder sb = new StringBuilder();
        sb.append("[문제] ").append(s.getProblem().getTitle()).append('\n');
        sb.append("[결과] ").append(rec.summary()).append("\n[화면 피드백]\n");
        rec.items().stream().filter(i -> i.kind() == RecommendationService.Kind.SITE || i.code().startsWith("SITE_") || i.code().startsWith("PROMPT_"))
                .forEach(i -> sb.append("- ").append(i.title()).append(": ").append(i.detail()).append('\n'));
        sb.append("[프롬프트 기록]\n");
        for (PromptLog l : history) {
            String q = RecommendationService.stripAttachedCode(l.getUserMessage());
            sb.append(l.getSeq()).append(". ").append(q.length() > 300 ? q.substring(0, 300) + "…" : q)
                    .append(" (입력 ").append(l.getPromptTokens()).append(" / 출력 ").append(l.getCompletionTokens()).append(" 토큰)\n");
        }
        List<ChatMessage> messages = List.of(
                ChatMessage.system("너는 AI 협업 코딩 코치다. 학생이 만든 웹 화면을 운영 중인 사이트(머리글, 메뉴, 버튼, 푸터)와 비교해 부족한 점을 말하고, "
                        + "다음에 쓸 모델과 기능은 아래 규칙 추천에 있는 것만 언급한다. 측정하지 않은 성능 순위는 말하지 않는다. 한국어 4~6줄."),
                ChatMessage.user(sb.toString()));
        String coachModel = llm.isMock() ? null : props.getLlm().getCoachModel();
        try {
            LlmResponse r = llm.complete(new LlmRequest(LlmPurpose.COACHING, messages,
                    Map.of("ruleSummary", rec.summary()), coachModel, null, null, null));
            s.setCoachText(r.content());
            s.setCoachModel(r.model());
            s.setCoachPromptTokens(r.promptTokens());
            s.setCoachCompletionTokens(r.completionTokens());
            s.setCoachCostUsd(r.apiCostUsd() != null ? r.apiCostUsd() : pricing.cost(r.model(), r.promptTokens(), r.completionTokens()));
            s.setCoachSimulated(r.simulated());
        } catch (LlmException e) {
            s.setCoachText("[규칙 기반 요약] " + rec.summary() + "\n(AI 코칭 호출 실패: " + e.getMessage() + ")");
            s.setCoachModel("rule-based");
            s.setCoachSimulated(false);
        }
        return sessions.save(s);
    }

    public List<SolveSession> allSubmitted() { return sessions.findByStatus(SessionStatus.SUBMITTED); }

    static String assistantSystemPrompt(Problem p) {
        boolean site = p.getReferenceSolution() != null && p.getReferenceSolution().contains("\"html\"");
        if (site) {
            return """
                    너는 PromptBench 안의 웹사이트 제작 도우미다. 사용자는 HTML, CSS, JSP 세 파일로 사이트를 만든다.
                    한국어로 짧게 답한 뒤, 코드는 ```html, ```css, ```jsp 세 블록으로만 보여 준다.
                    자바스크립트 함수로 감싸지 않는다. HTML에는 header, nav, main, footer 가 있고, 화면은 page 값 home, list, detail 로 가른다.
                    JSP는 ${cafeName}, ${notice}, ${item.name}, ${item.price}, ${selectedName}, ${selectedPrice}, ${selectedDesc},
                    <%% if page == "home" %%>, <%% if page == "list" %%>, <%% if page == "detail" %%>, <%% if empty items %%>, <%% for item in items %%>, <%% end %%> 만 쓴다.
                    각 구역은 빈 여백 없이 채운다. body 높이를 100vh 같은 값으로 고정하거나 overflow:hidden 으로 넘치는 내용을 숨기지 않는다(JSP 내용은 </body> 바로 앞에 붙는다).

                    [과제] %s
                    %s
                    """.formatted(p.getTitle(), p.getDescription() + "\n\n" + SiteGuide.of(p));
        }
        return """
                너는 PromptBench 안의 코딩 도우미다. 사용자는 아래 과제를 풀고 있다.
                한국어로 간결하게 답하고, 코드는 ```javascript 블록으로 보여준다. 함수 이름은 반드시 %s 를 쓴다.

                [과제] %s
                %s
                """.formatted(p.getFunctionName(), p.getTitle(), p.getDescription());
    }
}
