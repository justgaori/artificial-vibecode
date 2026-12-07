package com.promptbench.llm;

/**
 * LLM 응답. 토큰 수는 실제 모드에서는 API 응답의 usage 값 그대로이며, 모의 모드(simulated=true)에서는 글자 수 기반 모의 값이다.
 * @param apiCostUsd      OpenRouter usage.cost (크레딧 = USD). 없으면 null
 * @param cachedTokens    usage.prompt_tokens_details.cached_tokens (캐시에서 읽은 입력 토큰)
 * @param reasoningTokens usage.completion_tokens_details.reasoning_tokens (출력 토큰에 포함됨)
 * @param structured      structured outputs(response_format json_schema)가 실제로 적용됐는지
 */
public record LlmResponse(String content, String model, int promptTokens, int completionTokens,
                          long latencyMs, boolean simulated, Double apiCostUsd, int cachedTokens,
                          int reasoningTokens, boolean structured) {

    public LlmResponse(String content, String model, int promptTokens, int completionTokens, long latencyMs, boolean simulated) {
        this(content, model, promptTokens, completionTokens, latencyMs, simulated, null, 0, 0, false);
    }

    public int totalTokens() { return promptTokens + completionTokens; }
}
