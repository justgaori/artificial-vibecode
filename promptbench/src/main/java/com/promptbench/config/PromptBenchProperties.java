package com.promptbench.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * application.properties 의 promptbench.* 설정.
 */
@ConfigurationProperties(prefix = "promptbench")
public class PromptBenchProperties {

    private final Llm llm = new Llm();
    private final Map<String, Price> pricing = new HashMap<>();
    /** 효율 점수 계산 시 기준 토큰 수(문제에 값이 없을 때). */
    private int defaultBaselineTokens = 3000;

    private final Grading grading = new Grading();
    public Grading getGrading() { return grading; }

    /** 서버 재채점 설정 (promptbench.grading.*). */
    public static class Grading {
        /** false 면 예전처럼 브라우저 결과로만 채점(검증 안 됨 표시). */
        private boolean serverEnabled = true;
        /** 테스트 1건 제한 시간(ms). GraalJS 인터프리터는 브라우저보다 느려 브라우저(2초)보다 넉넉히 둔다. */
        private long timeoutMs = 3000;
        /** 테스트 1건에서 실행할 수 있는 최대 문장 수(무한 루프 2차 방어). */
        private long statementLimit = 200_000_000L;
        /** 동시에 실행할 최대 테스트 수. */
        private int maxConcurrent = 2;
        public boolean isServerEnabled() { return serverEnabled; }
        public void setServerEnabled(boolean v) { this.serverEnabled = v; }
        public long getTimeoutMs() { return timeoutMs; }
        public void setTimeoutMs(long v) { this.timeoutMs = v; }
        public long getStatementLimit() { return statementLimit; }
        public void setStatementLimit(long v) { this.statementLimit = v; }
        public int getMaxConcurrent() { return maxConcurrent; }
        public void setMaxConcurrent(int v) { this.maxConcurrent = v; }
    }

    public Llm getLlm() { return llm; }
    public Map<String, Price> getPricing() { return pricing; }
    public int getDefaultBaselineTokens() { return defaultBaselineTokens; }
    public void setDefaultBaselineTokens(int v) { this.defaultBaselineTokens = v; }

    public static class Llm {
        /** auto | mock | openrouter. auto 면 API 키 유무로 결정. */
        private String mode = "auto";
        private String apiKey = "";
        private String baseUrl = "https://openrouter.ai/api/v1";
        /** 채팅 기본 모델 (세션 시작 시 다른 모델을 고를 수 있음). */
        private String model = "google/gemma-4-31b-it:free";
        /** 문제 생성 모델. 비어 있으면 model 을 쓴다. */
        private String generationModel = "nvidia/nemotron-3.5-super-vl:free";
        /** 세션 코칭 모델. 비어 있으면 model 을 쓴다. */
        private String coachModel = "";
        /** 문제 생성 시 structured outputs(JSON 스키마)를 시도할지. 모델 카탈로그에서 지원하는 모델일 때만 쓴다. */
        private boolean structuredGeneration = true;
        private String mockModel = "mock/promptbench-sim";
        /** 모의 모드에서 응답 지연을 흉내내는 시간(ms). 테스트에서는 0. */
        private long mockDelayMs = 400;
        private int timeoutSeconds = 90;
        private int maxTokens = 2048;

        /** auto | openrouter | gemini */
        private String provider = "auto";
        private String geminiApiKey = "";
        private String geminiBaseUrl = "https://generativelanguage.googleapis.com/v1beta/openai";
        private String geminiModel = "gemini-3.5-flash-lite";
        private String geminiGenerationModel = "gemini-4-hydrogen";
        private String geminiCoachModel = "gemini-3.5-flash-lite";
        /** Gemini 가 503/429/시간초과일 때 한 번 재시도할 대체 모델 (빈 값이면 재시도 안 함). */
        private String geminiFallbackModel = "gemini-3.5-flash-lite";
        /** 실제 AI 호출이 실패하면 모의 응답으로 대신하고 '모의' 로 표시한다. */
        private boolean fallbackToMock = true;
        /** 시작할 때 AI 서버(443 포트)에 접속되는지 확인하고, 안 되면 모의 모드로 시작한다. */
        private boolean startupCheck = true;
        /** 시작 시 모의 모드로 바뀐 이유 (화면 안내용, 설정값 아님). */
        private String startupNotice;
        private int geminiMaxTokens = 8192;

        public String getProvider() { return provider; }
        public void setProvider(String v) { this.provider = v; }
        public String getGeminiApiKey() { return geminiApiKey; }
        public void setGeminiApiKey(String v) { this.geminiApiKey = v; }
        public String getGeminiBaseUrl() { return geminiBaseUrl; }
        public void setGeminiBaseUrl(String v) { this.geminiBaseUrl = v; }
        public String getGeminiModel() { return geminiModel; }
        public void setGeminiModel(String v) { this.geminiModel = v; }
        public String getGeminiGenerationModel() { return geminiGenerationModel; }
        public void setGeminiGenerationModel(String v) { this.geminiGenerationModel = v; }
        public boolean isFallbackToMock() { return fallbackToMock; }
        public void setFallbackToMock(boolean v) { this.fallbackToMock = v; }
        public boolean isStartupCheck() { return startupCheck; }
        public void setStartupCheck(boolean v) { this.startupCheck = v; }
        public String getStartupNotice() { return startupNotice; }
        public void setStartupNotice(String v) { this.startupNotice = v; }
        public String getGeminiFallbackModel() { return geminiFallbackModel; }
        public void setGeminiFallbackModel(String v) { this.geminiFallbackModel = v; }
        public String getGeminiCoachModel() { return geminiCoachModel; }
        public void setGeminiCoachModel(String v) { this.geminiCoachModel = v; }
        public int getGeminiMaxTokens() { return geminiMaxTokens; }
        public void setGeminiMaxTokens(int v) { this.geminiMaxTokens = v; }

        private static boolean blank(String s) { return s == null || s.isBlank(); }

        /**
         * 실제 공급자. provider=auto 이면 GEMINI_API_KEY 가 있거나 OPENROUTER_API_KEY 값이 Google 키 형식(AIza…)일 때 gemini.
         */
        public String resolvedProvider() {
            if ("gemini".equalsIgnoreCase(provider)) return "gemini";
            if ("openrouter".equalsIgnoreCase(provider)) return "openrouter";
            if (!blank(geminiApiKey)) return "gemini";
            if (!blank(apiKey) && apiKey.trim().startsWith("AIza")) return "gemini";
            return "openrouter";
        }

        /** 공급자에 맞게 키·주소·모델을 정리한다 (LlmConfig 에서 한 번 호출). */
        public void applyProvider() {
            if (!"gemini".equals(resolvedProvider())) return;
            if (!blank(geminiApiKey)) apiKey = geminiApiKey;
            baseUrl = geminiBaseUrl;
            model = geminiModel;
            generationModel = geminiGenerationModel;
            coachModel = geminiCoachModel;
            if (maxTokens < geminiMaxTokens) maxTokens = geminiMaxTokens; // Gemini 3+ 는 생각(thinking)을 끌 수 없고 출력 토큰 한도를 같이 쓴다
        }

        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getGenerationModel() { return generationModel == null || generationModel.isBlank() ? model : generationModel; }
        public void setGenerationModel(String generationModel) { this.generationModel = generationModel; }
        public String getCoachModel() { return coachModel == null || coachModel.isBlank() ? model : coachModel; }
        public void setCoachModel(String coachModel) { this.coachModel = coachModel; }
        public boolean isStructuredGeneration() { return structuredGeneration; }
        public void setStructuredGeneration(boolean structuredGeneration) { this.structuredGeneration = structuredGeneration; }
        public String getMockModel() { return mockModel; }
        public void setMockModel(String mockModel) { this.mockModel = mockModel; }
        public long getMockDelayMs() { return mockDelayMs; }
        public void setMockDelayMs(long mockDelayMs) { this.mockDelayMs = mockDelayMs; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }

        public boolean isMock() {
            if ("mock".equalsIgnoreCase(mode)) return true;
            if ("openrouter".equalsIgnoreCase(mode)) return false;
            return apiKey == null || apiKey.isBlank();
        }
    }

    /** 100만 토큰당 USD 단가. */
    public static class Price {
        private double inputPerMillion;
        private double outputPerMillion;

        public Price() {}
        public Price(double in, double out) { this.inputPerMillion = in; this.outputPerMillion = out; }
        public double getInputPerMillion() { return inputPerMillion; }
        public void setInputPerMillion(double v) { this.inputPerMillion = v; }
        public double getOutputPerMillion() { return outputPerMillion; }
        public void setOutputPerMillion(double v) { this.outputPerMillion = v; }
    }
}
