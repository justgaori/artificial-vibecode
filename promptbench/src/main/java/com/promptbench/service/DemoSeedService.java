package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.config.PromptBenchProperties;
import com.promptbench.domain.*;
import com.promptbench.grading.CaseResult;
import com.promptbench.grading.ExecutionOutput;
import com.promptbench.grading.Grader;
import com.promptbench.llm.MockLlmClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 시연용 샘플 데이터. 리더보드·내 기록이 비어 보이지 않도록 '[샘플]' 문제와 '샘플-' 사용자 기록을 넣는다.
 * 모든 값은 지어낸 값이며 simulated=true(모의 배지), 채점 출처 SAMPLE 로 표시된다.
 */
@Service
public class DemoSeedService {
    public static final String PROBLEM_PREFIX = "[샘플] ";
    public static final String USER_PREFIX = "샘플-";

    private final ProblemRepository problems;
    private final SolveSessionRepository sessions;
    private final PromptLogRepository logs;
    private final AppUserRepository userRepo;
    private final UserService users;
    private final PricingService pricing;
    private final PromptBenchProperties props;
    private final ProblemService problemService;

    public DemoSeedService(ProblemRepository problems, SolveSessionRepository sessions, PromptLogRepository logs,
                           AppUserRepository userRepo, UserService users,
                           PricingService pricing, PromptBenchProperties props, ProblemService problemService) {
        this.problemService = problemService;
        this.problems = problems;
        this.sessions = sessions;
        this.logs = logs;
        this.userRepo = userRepo;
        this.users = users;
        this.pricing = pricing;
        this.props = props;
    }

    public record Result(Long problemId, int sessionsAdded, boolean alreadySeeded, String message) {}

    /** {pt, ct, 분, 프롬프트 수, 통과율%} */
    private static final Map<String, int[][]> SAMPLE = Map.of(
            "민준", new int[][]{{1400, 900, 14, 5, 100}, {800, 500, 8, 3, 100}},
            "서연", new int[][]{{2600, 1700, 22, 7, 83}, {1500, 900, 12, 4, 100}},
            "지호", new int[][]{{600, 300, 6, 2, 100}, {3000, 2000, 25, 8, 50}});
    private static final int[][] MINE = {{2200, 1400, 18, 6, 83}, {1500, 900, 12, 4, 100}, {900, 500, 7, 3, 100}};

    @Transactional
    public Result seed(String userToken) {
        Problem sample = problems.findAll().stream().filter(p -> p.getTitle() != null && p.getTitle().startsWith(PROBLEM_PREFIX))
                .findFirst().orElse(null);
        boolean already = sample != null;
        int added = 0;
        if (sample == null) {
            sample = createProblem();
            for (String name : List.of("민준", "서연", "지호")) {
                AppUser u = user(USER_PREFIX + name);
                int day = 3;
                for (int[] v : SAMPLE.get(name)) {
                    addSession(sample, u.getNickname(), u.getId(), v, day--);
                    added++;
                }
            }
        }
        if (userToken != null && !userToken.isBlank()) {
            AppUser me = users.require(userToken);
            boolean mineSeeded = sessions.findByUserIdOrderByIdAsc(me.getId()).stream()
                    .anyMatch(s -> s.getNickname().startsWith(USER_PREFIX));
            if (!mineSeeded) {
                String nick = (USER_PREFIX + me.getNickname());
                if (nick.length() > 30) nick = nick.substring(0, 30);
                int day = 6;
                for (int[] v : MINE) {
                    addSession(sample, nick, me.getId(), v, day -= 2);
                    added++;
                }
            }
        }
        String msg = added == 0 ? "샘플 데이터가 이미 들어가 있습니다."
                : "샘플 기록 " + added + "개를 넣었습니다. 모두 지어낸 값이며 '샘플'·'모의'로 표시됩니다.";
        return new Result(sample.getId(), added, already, msg);
    }

    private Problem createProblem() {
        MockLlmClient mock = new MockLlmClient(props.getLlm());
        JsonNode canned = mock.cannedProblems().get(0);
        ProblemJsonParser.Parsed p = ProblemJsonParser.parse(canned.toString());
        Problem e = new Problem();
        e.setTitle(PROBLEM_PREFIX + p.title());
        e.setDescription("(시연용 샘플 문제입니다.)\n\n" + p.description());
        e.setFunctionName(p.functionName());
        e.setStarterCode(p.starterCode());
        e.setReferenceSolution(p.referenceSolution());
        e.setExamplesJson(p.examples().toString());
        e.setTestsJson(p.tests().toString());
        e.setCategory("문자열");
        e.setDifficulty(Difficulty.EASY);
        e.setSimulated(true);
        e.setModel(props.getLlm().getMockModel());
        e.setBaselineTokens(EfficiencyCalculator.baselineFor(Difficulty.EASY));
        e.setStatus(ProblemStatus.VALIDATED);
        e.setValidationMessage("시연용 샘플 문제 (모의 데이터)");
        e.setValidatedAt(Instant.now());
        return problems.save(e);
    }

    private AppUser user(String nick) {
        return userRepo.findByNicknameKey(UserService.key(nick)).orElseGet(() -> users.register(nick).user());
    }

    private void addSession(Problem p, String nickname, Long userId, int[] v, int daysAgo) {
        String model = props.getLlm().getMockModel();
        JsonNode tests = problemService.tests(p);
        int total = tests.size();
        int passed = (int) Math.round(total * v[4] / 100.0);
        Instant end = Instant.now().minus(Duration.ofDays(daysAgo));
        SolveSession s = new SolveSession();
        s.setProblem(p);
        s.setNickname(nickname);
        s.setUserId(userId);
        s.setModel(model);
        s.setSimulated(true);
        s.setShareReplay(true);
        s.setStartedAt(end.minus(Duration.ofMinutes(v[2])));
        s.setSubmittedAt(end);
        s.setDurationMs(Duration.ofMinutes(v[2]).toMillis());
        s.setCode(p.getReferenceSolution());
        s.setPassedCount(passed);
        s.setTotalCount(total);
        s.setPassRate(total == 0 ? 0 : (double) passed / total);
        s.setPromptCount(v[3]);
        s.setPromptTokens(v[0]);
        s.setCompletionTokens(v[1]);
        s.setCostUsd(pricing.cost(model, v[0], v[1]));
        s.setGradingSource("SAMPLE");
        s.setServerVerified(false);
        s.setGradeMismatch(false);
        s.setGradeMismatchCount(0);
        s.setBrowserPassedCount(passed);
        s.setBrowserResultsJson("[]");
        s.setResultsJson(results(p, tests, passed));
        s.setStatus(SessionStatus.SUBMITTED);
        s.setEfficiencyScore(0);
        s = sessions.save(s);
        String[] asks = {"[샘플] 어떻게 접근하면 좋을까요? 힌트 주세요", "[샘플] 제 코드에서 틀린 부분을 찾아 주세요",
                "[샘플] 빈 문자열 같은 예외 경우도 처리했는지 봐 주세요"};
        for (int i = 0; i < v[3]; i++) {
            PromptLog l = new PromptLog();
            l.setSession(s);
            l.setSeq(i + 1);
            Instant at = s.getStartedAt().plus(Duration.ofMillis(s.getDurationMs() * (i + 1) / (v[3] + 1)));
            l.setSentAt(at);
            l.setRespondedAt(at.plusMillis(900));
            l.setElapsedMs(Duration.between(s.getStartedAt(), at).toMillis());
            l.setLatencyMs(900);
            l.setUserMessage(asks[i % asks.length]);
            l.setAssistantMessage("(샘플 답변) 시연용으로 지어낸 기록입니다.");
            l.setPromptTokens(v[0] / v[3]);
            l.setCompletionTokens(v[1] / v[3]);
            l.setCostUsd(pricing.cost(model, v[0] / v[3], v[1] / v[3]));
            l.setModel(model);
            l.setSimulated(true);
            l.setCostSource("샘플 데이터");
            logs.save(l);
        }
    }

    private String results(Problem p, JsonNode tests, int passed) {
        try {
            List<ExecutionOutput> outs = new ArrayList<>();
            for (int i = 0; i < tests.size(); i++) {
                JsonNode exp = tests.get(i).get("expected");
                outs.add(i < passed ? new ExecutionOutput(i, true, exp == null ? "null" : exp.toString(), null, 1.0)
                        : new ExecutionOutput(i, true, "\"(샘플 오답)\"", null, 1.0));
            }
            List<CaseResult> r = Grader.grade(tests, outs);
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(r);
        } catch (Exception e) {
            return "[]";
        }
    }
}
