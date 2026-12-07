package com.promptbench.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 추천 모델 카탈로그 (src/main/resources/models.json).
 * 가격·지원 기능은 OpenRouter /api/v1/models 에서 확인한 값이며 verifiedAt 날짜 기준이다. 바뀌면 파일만 고치면 된다.
 */
@Service
public class ModelCatalog {

    public enum Tier { MOCK, FREE, BUDGET, STANDARD, PREMIUM }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Supports(boolean structuredOutputs, boolean responseFormat, boolean reasoning, boolean tools) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ModelInfo(String id, String label, Tier tier, List<String> roles, double inputPerMillion,
                            double outputPerMillion, double cacheReadPerMillion, long contextLength,
                            long maxCompletionTokens, boolean free, Supports supports, String note) {
        /** 입력 3 : 출력 1 가정의 100만 토큰당 혼합 단가 (채팅은 대화 이력 때문에 입력이 더 많다). */
        public double blendedPerMillion() { return (inputPerMillion * 3 + outputPerMillion) / 4; }
        public boolean hasRole(String role) { return roles != null && roles.contains(role); }
        public boolean isMock() { return tier == Tier.MOCK; }
        /** 공급자: mock/… → mock, "회사/모델" 형식 → openrouter, 슬래시 없는 ID(gemini-…) → gemini. */
        @com.fasterxml.jackson.annotation.JsonProperty("provider")
        public String provider() { return ModelCatalog.providerOf(id); }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Catalog(String verifiedAt, String source, List<ModelInfo> models) {}

    private final Catalog catalog;

    public ModelCatalog() {
        try (InputStream in = getClass().getResourceAsStream("/models.json")) {
            if (in == null) throw new IllegalStateException("models.json 이 없습니다.");
            this.catalog = new ObjectMapper().readValue(in, Catalog.class);
        } catch (IOException e) {
            throw new IllegalStateException("모델 카탈로그를 읽지 못했습니다.", e);
        }
    }

    public Catalog catalog() { return catalog; }

    /** 현재 실행 중인 LLM 공급자 (LlmConfig 가 설정). 모의 모드에서는 openrouter 목록을 쓴다. */
    private volatile String activeProvider = "openrouter";
    public void setActiveProvider(String p) { this.activeProvider = "gemini".equals(p) ? "gemini" : "openrouter"; }
    public String activeProvider() { return activeProvider; }

    public static String providerOf(String id) {
        if (id == null) return "openrouter";
        if (id.startsWith("mock/")) return "mock";
        return id.contains("/") ? "openrouter" : "gemini";
    }

    public List<ModelInfo> all() { return catalog.models(); }

    public Optional<ModelInfo> find(String id) {
        if (id == null) return Optional.empty();
        return catalog.models().stream().filter(m -> m.id().equals(id)).findFirst();
    }

    /** 채팅용으로 고를 수 있는 실제 모델(모의 모델 제외), 싼 순. */
    public List<ModelInfo> chatModels() {
        return catalog.models().stream().filter(m -> !m.isMock() && m.hasRole("CHAT") && m.provider().equals(activeProvider))
                .sorted(Comparator.comparingDouble(ModelInfo::blendedPerMillion)).toList();
    }

    public boolean supportsStructured(String id) {
        return find(id).map(m -> m.supports() != null && m.supports().structuredOutputs()).orElse(false);
    }

    public boolean supportsReasoning(String id) {
        return find(id).map(m -> m.supports() != null && m.supports().reasoning()).orElse(false);
    }
}
