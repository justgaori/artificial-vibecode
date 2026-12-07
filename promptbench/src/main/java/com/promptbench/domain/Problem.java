package com.promptbench.domain;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
public class Problem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String title;
    private String category;
    @Enumerated(EnumType.STRING)
    private Difficulty difficulty;
    @Column(length = 20000)
    private String description;
    private String functionName;
    @Column(length = 20000)
    private String starterCode;
    @Column(length = 20000)
    private String referenceSolution;
    @Column(length = 100000)
    private String examplesJson;
    @Column(length = 100000)
    private String testsJson;
    @Enumerated(EnumType.STRING)
    private ProblemStatus status = ProblemStatus.PENDING_VALIDATION;
    @Column(length = 4000)
    private String validationMessage;
    /** 모의 LLM으로 생성된 문제인지. */
    private boolean simulated;
    private String model;
    private int genPromptTokens;
    private int genCompletionTokens;
    private double genCostUsd;
    private long genLatencyMs;
    private int baselineTokens;
    /** 문제 생성에 structured outputs(JSON 스키마)가 실제로 적용됐는지. */
    private Boolean generationStructured;
    private Instant createdAt = Instant.now();
    private Instant validatedAt;

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public Difficulty getDifficulty() { return difficulty; }
    public void setDifficulty(Difficulty difficulty) { this.difficulty = difficulty; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getFunctionName() { return functionName; }
    public void setFunctionName(String functionName) { this.functionName = functionName; }
    public String getStarterCode() { return starterCode; }
    public void setStarterCode(String starterCode) { this.starterCode = starterCode; }
    public String getReferenceSolution() { return referenceSolution; }
    public void setReferenceSolution(String referenceSolution) { this.referenceSolution = referenceSolution; }
    public String getExamplesJson() { return examplesJson; }
    public void setExamplesJson(String examplesJson) { this.examplesJson = examplesJson; }
    public String getTestsJson() { return testsJson; }
    public void setTestsJson(String testsJson) { this.testsJson = testsJson; }
    public ProblemStatus getStatus() { return status; }
    public void setStatus(ProblemStatus status) { this.status = status; }
    public String getValidationMessage() { return validationMessage; }
    public void setValidationMessage(String validationMessage) { this.validationMessage = validationMessage; }
    public boolean isSimulated() { return simulated; }
    public void setSimulated(boolean simulated) { this.simulated = simulated; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public int getGenPromptTokens() { return genPromptTokens; }
    public void setGenPromptTokens(int v) { this.genPromptTokens = v; }
    public int getGenCompletionTokens() { return genCompletionTokens; }
    public void setGenCompletionTokens(int v) { this.genCompletionTokens = v; }
    public double getGenCostUsd() { return genCostUsd; }
    public void setGenCostUsd(double v) { this.genCostUsd = v; }
    public long getGenLatencyMs() { return genLatencyMs; }
    public void setGenLatencyMs(long v) { this.genLatencyMs = v; }
    public int getBaselineTokens() { return baselineTokens; }
    public void setBaselineTokens(int baselineTokens) { this.baselineTokens = baselineTokens; }
    public boolean isGenerationStructured() { return Boolean.TRUE.equals(generationStructured); }
    public void setGenerationStructured(Boolean v) { this.generationStructured = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getValidatedAt() { return validatedAt; }
    public void setValidatedAt(Instant validatedAt) { this.validatedAt = validatedAt; }
}
