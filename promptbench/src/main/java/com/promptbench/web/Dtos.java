package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.domain.Difficulty;
import com.promptbench.domain.Problem;
import com.promptbench.domain.PromptLog;
import com.promptbench.domain.SolveSession;
import com.promptbench.grading.ExecutionOutput;

import java.time.Instant;
import java.util.List;

/** API 요청/응답 DTO 모음. */
public final class Dtos {
    private Dtos() {}

    public record GenerateRequest(String category, Difficulty difficulty) {}

    public record ValidationRequest(List<ExecutionOutput> outputs) {}

    public record StartRequest(Long problemId, String nickname, Boolean shareReplay, String model, String reasoningEffort) {}

    public record ChatRequest(String message, String code) {}

    public record SubmitRequest(String code, List<ExecutionOutput> outputs, Integer pasteCount, Integer pastedChars) {}

    public record ProblemSummary(Long id, String title, String category, Difficulty difficulty, String difficultyLabel,
                                 String status, String validationMessage, boolean simulated, String model,
                                 Instant createdAt) {
        static ProblemSummary of(Problem p) {
            return new ProblemSummary(p.getId(), p.getTitle(), p.getCategory(), p.getDifficulty(),
                    p.getDifficulty() == null ? "" : p.getDifficulty().getLabel(), p.getStatus().name(),
                    p.getValidationMessage(), p.isSimulated(), p.getModel(), p.getCreatedAt());
        }
    }

    /** 풀이 화면용 문제 정보. 숨은 테스트와 참조 해답은 포함하지 않는다. */
    public record ProblemView(ProblemSummary summary, String description, String functionName, String starterCode,
                              JsonNode examples, int hiddenTestCount, int baselineTokens) {}

    public record GenerationResult(ProblemSummary problem, int promptTokens, int completionTokens, double costUsd,
                                   long latencyMs, boolean simulated) {}

    /** 검증용 페이로드(참조 해답 + 전체 입력). */
    public record ValidationPayload(Long problemId, String functionName, String referenceSolution, List<JsonNode> inputs) {}

    public record SessionView(Long id, Long problemId, String problemTitle, String nickname, String model,
                              boolean simulated, boolean shareReplay, String status, Instant startedAt,
                              Instant submittedAt, long durationMs, int promptCount, int promptTokens,
                              int completionTokens, int totalTokens, double costUsd, int passedCount, int totalCount,
                              double passRate, double efficiencyScore, int pasteCount, int pastedChars,
                              String reasoningEffort, boolean coached, Long userId, String gradingSource,
                              boolean serverVerified, Integer browserPassedCount, boolean gradeMismatch,
                              int gradeMismatchCount, boolean mockFallback, boolean excluded, String excludedReason) {
        static SessionView of(SolveSession s) {
            return new SessionView(s.getId(), s.getProblem().getId(), s.getProblem().getTitle(), s.getNickname(),
                    s.getModel(), s.isSimulated(), s.isShareReplay(), s.getStatus().name(), s.getStartedAt(),
                    s.getSubmittedAt(), s.getDurationMs(), s.getPromptCount(), s.getPromptTokens(),
                    s.getCompletionTokens(), s.getTotalTokens(), s.getCostUsd(), s.getPassedCount(),
                    s.getTotalCount(), s.getPassRate(), s.getEfficiencyScore(), s.getPasteCount(), s.getPastedChars(),
                    s.getReasoningEffort(), s.getCoachText() != null, s.getUserId(), s.getGradingSource(),
                    s.isServerVerified(), s.getBrowserPassedCount(), s.isGradeMismatch(), s.getGradeMismatchCount(),
                    s.isMockFallback(), s.isExcluded(), s.getExcludedReason());
        }
    }

    public record PromptView(int seq, Instant sentAt, long elapsedMs, long latencyMs, String userMessage,
                             String assistantMessage, boolean includedCode, int promptTokens, int completionTokens,
                             double costUsd, String model, boolean simulated, int cachedTokens, int reasoningTokens,
                             String costSource) {
        static PromptView of(PromptLog l) {
            return new PromptView(l.getSeq(), l.getSentAt(), l.getElapsedMs(), l.getLatencyMs(), l.getUserMessage(),
                    l.getAssistantMessage(), l.isIncludedCode(), l.getPromptTokens(), l.getCompletionTokens(),
                    l.getCostUsd(), l.getModel(), l.isSimulated(), l.getCachedTokens(), l.getReasoningTokens(),
                    l.getCostSource());
        }
    }

    public record ChatResponse(PromptView prompt, SessionView session) {}

    public record Report(SessionView session, ProblemView problem, List<PromptView> timeline, JsonNode testResults,
                         String code, int baselineTokens, boolean priceRegistered, Integer leaderboardRank, String dataLabel,
                         List<String> notes, com.promptbench.service.EfficiencyCalculator.Breakdown efficiency,
                         JsonNode browserResults) {}

    public record LeaderboardEntry(Integer rank, Long sessionId, String nickname, String model, boolean simulated,
                                   double passRate, int totalTokens, long durationMs, double costUsd, int promptCount,
                                   double efficiencyScore, boolean shareReplay, boolean verified, boolean gradeMismatch,
                                   boolean registered, String answeredModel) {}

    public record RegisterRequest(String nickname) {}

    public record UserView(Long id, String nickname, Instant createdAt, String token) {}

    public record HistoryItem(Long sessionId, Long problemId, String problemTitle, Difficulty difficulty, String model,
                              boolean simulated, String status, Instant startedAt, Instant submittedAt, long durationMs,
                              int totalTokens, double costUsd, int promptCount, double passRate, double efficiencyScore,
                              boolean verified, boolean gradeMismatch) {
        public static HistoryItem of(SolveSession s) {
            return new HistoryItem(s.getId(), s.getProblem().getId(), s.getProblem().getTitle(), s.getProblem().getDifficulty(),
                    s.getModel(), s.isSimulated(), s.getStatus().name(), s.getStartedAt(), s.getSubmittedAt(),
                    s.getDurationMs(), s.getTotalTokens(), s.getCostUsd(), s.getPromptCount(), s.getPassRate(),
                    s.getEfficiencyScore(), s.isServerVerified(), s.isGradeMismatch());
        }
    }

    /** 앞쪽 절반 평균 → 뒤쪽 절반 평균 (제출 세션 2개 이상일 때). */
    public record Trend(String metric, String label, double firstHalfAvg, double secondHalfAvg, Double changePct,
                        boolean lowerIsBetter) {}

    public record ModelSummary(String model, int sessions, double avgTokens, double avgCostUsd, double avgDurationMs,
                               double avgPassRate, double avgEfficiency) {}

    public record History(UserView user, List<HistoryItem> sessions, int submittedCount, List<Trend> trends,
                          List<ModelSummary> byModel) {}

    public record Leaderboard(ProblemSummary problem, List<LeaderboardEntry> entries) {}

    public record CoachView(String text, String model, int promptTokens, int completionTokens, double costUsd,
                            boolean simulated) {
        static CoachView of(SolveSession s) {
            return new CoachView(s.getCoachText(), s.getCoachModel(), s.getCoachPromptTokens(), s.getCoachCompletionTokens(),
                    s.getCoachCostUsd(), s.isCoachSimulated());
        }
    }
}
