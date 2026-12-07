package com.promptbench.llm;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * LLM 호출 요청.
 * @param context         모의 LLM이 결정적 응답을 만들 때 참고하는 부가 정보. 실제 API로는 전송하지 않는다.
 * @param model           사용할 모델 ID (null 이면 클라이언트 기본 모델)
 * @param reasoningEffort OpenRouter reasoning.effort (null/빈 값이면 보내지 않음)
 * @param sessionKey      OpenRouter session_id (프롬프트 캐시 sticky routing 용, null 이면 보내지 않음)
 * @param jsonSchema      structured outputs 용 JSON 스키마 (null 이면 사용 안 함)
 */
public record LlmRequest(LlmPurpose purpose, List<ChatMessage> messages, Map<String, String> context,
                         String model, String reasoningEffort, String sessionKey, JsonNode jsonSchema) {

    public LlmRequest(LlmPurpose purpose, List<ChatMessage> messages, Map<String, String> context) {
        this(purpose, messages, context, null, null, null, null);
    }
}
