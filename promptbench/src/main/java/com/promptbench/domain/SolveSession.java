package com.promptbench.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** 한 사용자가 한 문제를 푸는 측정 단위. */
@Entity
public class SolveSession {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.EAGER)
    private Problem problem;
    private String nickname;
    private String model;
    private boolean simulated;
    /** 프롬프트 리플레이 공개 동의. */
    private boolean shareReplay;
    @Enumerated(EnumType.STRING)
    private SessionStatus status = SessionStatus.IN_PROGRESS;
    private Instant startedAt;
    private Instant submittedAt;
    private long durationMs;
    @Column(length = 50000)
    private String code;
    private int passedCount;
    private int totalCount;
    private double passRate;
    private int promptCount;
    private int promptTokens;
    private int completionTokens;
    private double costUsd;
    private double efficiencyScore;
    @Column(length = 100000)
    private String resultsJson;
    private int pasteCount;
    private int pastedChars;
    /** 세션에서 쓴 reasoning.effort (null = 모델 기본값). */
    private String reasoningEffort;
    /** AI 코칭(선택): 세션 측정 토큰에는 포함하지 않고 따로 기록한다. */
    @Column(length = 8000)
    private String coachText;
    private String coachModel;
    private Integer coachPromptTokens;
    private Integer coachCompletionTokens;
    private Double coachCostUsd;
    private Boolean coachSimulated;

    /** 연결된 사용자(AppUser.id). 게스트 세션은 null. */
    private Long userId;
    /** 최종 채점 출처: SERVER(서버 재채점) 또는 BROWSER(서버 채점 꺼짐·불가). */
    private String gradingSource;
    /** 서버가 직접 채점했으면 true. */
    private Boolean serverVerified;
    /** 브라우저 미리보기 결과(참고용). */
    private Integer browserPassedCount;
    @Column(length = 100000)
    private String browserResultsJson;
    /** 브라우저 결과와 서버 결과가 한 케이스라도 다르면 true. */
    private Boolean gradeMismatch;
    private Integer gradeMismatchCount;

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getGradingSource() { return gradingSource; }
    public void setGradingSource(String gradingSource) { this.gradingSource = gradingSource; }
    public boolean isServerVerified() { return Boolean.TRUE.equals(serverVerified); }
    public void setServerVerified(Boolean serverVerified) { this.serverVerified = serverVerified; }
    public Integer getBrowserPassedCount() { return browserPassedCount; }
    public void setBrowserPassedCount(Integer browserPassedCount) { this.browserPassedCount = browserPassedCount; }
    public String getBrowserResultsJson() { return browserResultsJson; }
    public void setBrowserResultsJson(String browserResultsJson) { this.browserResultsJson = browserResultsJson; }
    public boolean isGradeMismatch() { return Boolean.TRUE.equals(gradeMismatch); }
    public void setGradeMismatch(Boolean gradeMismatch) { this.gradeMismatch = gradeMismatch; }
    public int getGradeMismatchCount() { return gradeMismatchCount == null ? 0 : gradeMismatchCount; }
    public void setGradeMismatchCount(Integer gradeMismatchCount) { this.gradeMismatchCount = gradeMismatchCount; }

    public Long getId() { return id; }
    public Problem getProblem() { return problem; }
    public void setProblem(Problem problem) { this.problem = problem; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public boolean isSimulated() { return simulated; }
    public void setSimulated(boolean simulated) { this.simulated = simulated; }
    public boolean isShareReplay() { return shareReplay; }
    public void setShareReplay(boolean shareReplay) { this.shareReplay = shareReplay; }
    public SessionStatus getStatus() { return status; }
    public void setStatus(SessionStatus status) { this.status = status; }
    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(Instant submittedAt) { this.submittedAt = submittedAt; }
    public long getDurationMs() { return durationMs; }
    public void setDurationMs(long durationMs) { this.durationMs = durationMs; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public int getPassedCount() { return passedCount; }
    public void setPassedCount(int passedCount) { this.passedCount = passedCount; }
    public int getTotalCount() { return totalCount; }
    public void setTotalCount(int totalCount) { this.totalCount = totalCount; }
    public double getPassRate() { return passRate; }
    public void setPassRate(double passRate) { this.passRate = passRate; }
    public int getPromptCount() { return promptCount; }
    public void setPromptCount(int promptCount) { this.promptCount = promptCount; }
    public int getPromptTokens() { return promptTokens; }
    public void setPromptTokens(int promptTokens) { this.promptTokens = promptTokens; }
    public int getCompletionTokens() { return completionTokens; }
    public void setCompletionTokens(int completionTokens) { this.completionTokens = completionTokens; }
    public int getTotalTokens() { return promptTokens + completionTokens; }
    public double getCostUsd() { return costUsd; }
    public void setCostUsd(double costUsd) { this.costUsd = costUsd; }
    public double getEfficiencyScore() { return efficiencyScore; }
    public void setEfficiencyScore(double efficiencyScore) { this.efficiencyScore = efficiencyScore; }
    public String getResultsJson() { return resultsJson; }
    public void setResultsJson(String resultsJson) { this.resultsJson = resultsJson; }
    public int getPasteCount() { return pasteCount; }
    public void setPasteCount(int pasteCount) { this.pasteCount = pasteCount; }
    public int getPastedChars() { return pastedChars; }
    public void setPastedChars(int pastedChars) { this.pastedChars = pastedChars; }
    public String getReasoningEffort() { return reasoningEffort; }
    public void setReasoningEffort(String v) { this.reasoningEffort = v; }
    public String getCoachText() { return coachText; }
    public void setCoachText(String v) { this.coachText = v; }
    public String getCoachModel() { return coachModel; }
    public void setCoachModel(String v) { this.coachModel = v; }
    public int getCoachPromptTokens() { return coachPromptTokens == null ? 0 : coachPromptTokens; }
    public void setCoachPromptTokens(Integer v) { this.coachPromptTokens = v; }
    public int getCoachCompletionTokens() { return coachCompletionTokens == null ? 0 : coachCompletionTokens; }
    public void setCoachCompletionTokens(Integer v) { this.coachCompletionTokens = v; }
    public double getCoachCostUsd() { return coachCostUsd == null ? 0 : coachCostUsd; }
    public void setCoachCostUsd(Double v) { this.coachCostUsd = v; }
    public boolean isCoachSimulated() { return Boolean.TRUE.equals(coachSimulated); }
    public void setCoachSimulated(Boolean v) { this.coachSimulated = v; }

    /** 내 기록·최근 목록에서 뺀 세션(테스트·옛 채점·시연 리허설 등). 행은 지우지 않는다. */
    private Boolean excluded;
    private String excludedReason;
    /** 실제 AI 호출이 실패해 모의 답변으로 대신한 메시지가 하나라도 있는 세션. */
    private Boolean mockFallback;

    public boolean isExcluded() { return Boolean.TRUE.equals(excluded); }
    public void setExcluded(Boolean v) { this.excluded = v; }
    public String getExcludedReason() { return excludedReason; }
    public void setExcludedReason(String v) { this.excludedReason = v; }
    public boolean isMockFallback() { return Boolean.TRUE.equals(mockFallback); }
    public void setMockFallback(Boolean v) { this.mockFallback = v; }

    /** 사이트 과제 점수(100점)와 버전·세부 항목(JSON). */
    private Double score;
    private String scoreVersion;
    @Column(length = 8000)
    private String scoreJson;

    public Double getScore() { return score; }
    public void setScore(Double v) { this.score = v; }
    public String getScoreVersion() { return scoreVersion; }
    public void setScoreVersion(String v) { this.scoreVersion = v; }
    public String getScoreJson() { return scoreJson; }
    public void setScoreJson(String v) { this.scoreJson = v; }
}
