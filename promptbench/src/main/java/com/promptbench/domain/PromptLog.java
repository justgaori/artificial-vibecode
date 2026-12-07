package com.promptbench.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** 사용자 프롬프트 1회 = LLM 호출 1회의 측정 기록. */
@Entity
@Table(indexes = @Index(columnList = "session_id"))
public class PromptLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private SolveSession session;
    private int seq;
    private Instant sentAt;
    private Instant respondedAt;
    /** 세션 시작 후 경과 시간(ms, 프롬프트 전송 시점). */
    private long elapsedMs;
    private long latencyMs;
    @Column(length = 20000)
    private String userMessage;
    @Column(length = 50000)
    private String assistantMessage;
    private boolean includedCode;
    private int promptTokens;
    private int completionTokens;
    private double costUsd;
    private String model;
    private boolean simulated;
    /** 캐시에서 읽은 입력 토큰 (usage.prompt_tokens_details.cached_tokens). */
    private Integer cachedTokens;
    /** 출력 토큰 중 추론(생각) 토큰 (usage.completion_tokens_details.reasoning_tokens). */
    private Integer reasoningTokens;
    /** OpenRouter usage.cost (실제 청구액, USD). 없으면 null. */
    private Double apiCostUsd;
    /** 비용 출처: API(usage.cost) / 단가표 / 모의 */
    private String costSource;

    public Long getId() { return id; }
    public SolveSession getSession() { return session; }
    public void setSession(SolveSession session) { this.session = session; }
    public int getSeq() { return seq; }
    public void setSeq(int seq) { this.seq = seq; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
    public Instant getRespondedAt() { return respondedAt; }
    public void setRespondedAt(Instant respondedAt) { this.respondedAt = respondedAt; }
    public long getElapsedMs() { return elapsedMs; }
    public void setElapsedMs(long elapsedMs) { this.elapsedMs = elapsedMs; }
    public long getLatencyMs() { return latencyMs; }
    public void setLatencyMs(long latencyMs) { this.latencyMs = latencyMs; }
    public String getUserMessage() { return userMessage; }
    public void setUserMessage(String userMessage) { this.userMessage = userMessage; }
    public String getAssistantMessage() { return assistantMessage; }
    public void setAssistantMessage(String assistantMessage) { this.assistantMessage = assistantMessage; }
    public boolean isIncludedCode() { return includedCode; }
    public void setIncludedCode(boolean includedCode) { this.includedCode = includedCode; }
    public int getPromptTokens() { return promptTokens; }
    public void setPromptTokens(int promptTokens) { this.promptTokens = promptTokens; }
    public int getCompletionTokens() { return completionTokens; }
    public void setCompletionTokens(int completionTokens) { this.completionTokens = completionTokens; }
    public double getCostUsd() { return costUsd; }
    public void setCostUsd(double costUsd) { this.costUsd = costUsd; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public boolean isSimulated() { return simulated; }
    public int getCachedTokens() { return cachedTokens == null ? 0 : cachedTokens; }
    public void setCachedTokens(Integer v) { this.cachedTokens = v; }
    public int getReasoningTokens() { return reasoningTokens == null ? 0 : reasoningTokens; }
    public void setReasoningTokens(Integer v) { this.reasoningTokens = v; }
    public Double getApiCostUsd() { return apiCostUsd; }
    public void setApiCostUsd(Double v) { this.apiCostUsd = v; }
    public String getCostSource() { return costSource; }
    public void setCostSource(String v) { this.costSource = v; }
    public void setSimulated(boolean simulated) { this.simulated = simulated; }
}
