package com.promptbench.llm;

import com.promptbench.config.PromptBenchProperties;
import com.promptbench.service.ModelCatalog;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServiceUnavailable;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiProviderTest {
    private static final String FAKE_GOOGLE_KEY = "AIza" + "x".repeat(35);

    @Test
    void 공급자_자동_선택() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        assertThat(p.resolvedProvider()).isEqualTo("openrouter");
        p.setApiKey("sk-or-v1-abc");
        assertThat(p.resolvedProvider()).isEqualTo("openrouter");
        p.setApiKey(FAKE_GOOGLE_KEY); // OPENROUTER_API_KEY 칸에 Google 키를 넣은 경우
        assertThat(p.resolvedProvider()).isEqualTo("gemini");
        p.setApiKey("sk-or-v1-abc");
        p.setGeminiApiKey("g-key");
        assertThat(p.resolvedProvider()).isEqualTo("gemini");
        p.setProvider("openrouter");
        assertThat(p.resolvedProvider()).isEqualTo("openrouter");
    }

    @Test
    void gemini_로_바뀌면_주소_모델_키가_바뀐다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setApiKey("sk-or-v1-abc");
        p.setGeminiApiKey("g-key");
        p.applyProvider();
        assertThat(p.getApiKey()).isEqualTo("g-key");
        assertThat(p.getBaseUrl()).isEqualTo("https://generativelanguage.googleapis.com/v1beta/openai");
        assertThat(p.getModel()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(p.getGenerationModel()).isEqualTo("gemini-4-hydrogen");
        assertThat(p.getCoachModel()).isEqualTo("gemini-3.5-flash-lite");
        assertThat(p.getMaxTokens()).isGreaterThanOrEqualTo(8192);
        assertThat(p.isMock()).isFalse();
    }

    @Test
    void 카탈로그는_활성_공급자의_채팅_모델만_고른다() {
        ModelCatalog c = new ModelCatalog();
        assertThat(c.find("gemini-3.8-flash").orElseThrow().provider()).isEqualTo("gemini");
        assertThat(c.chatModels()).allMatch(m -> m.provider().equals("openrouter"));
        c.setActiveProvider("gemini");
        assertThat(c.chatModels()).isNotEmpty().allMatch(m -> m.provider().equals("gemini"));
        assertThat(c.supportsStructured("gemini-3.8-flash")).isTrue();
    }

    @Test
    void gemini_요청에는_OpenRouter_전용_파라미터가_없고_생각_토큰을_출력에_더한다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setApiKey(FAKE_GOOGLE_KEY);
        p.applyProvider();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer " + FAKE_GOOGLE_KEY))
                .andExpect(jsonPath("$.model").value("gemini-3.8-flash"))
                .andExpect(jsonPath("$.reasoning_effort").value("low"))
                .andExpect(jsonPath("$.reasoning").doesNotExist())
                .andExpect(jsonPath("$.session_id").doesNotExist())
                .andExpect(jsonPath("$.provider").doesNotExist())
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andRespond(withSuccess("""
                        {"model":"gemini-3.8-flash","choices":[{"message":{"role":"assistant","content":"{}"}}],
                         "usage":{"prompt_tokens":100,"completion_tokens":40,"total_tokens":190}}
                        """, MediaType.APPLICATION_JSON));
        OpenRouterClient client = new OpenRouterClient(builder, p, false, true);
        LlmResponse r = client.complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION,
                List.of(ChatMessage.user("문제")), Map.of(), "gemini-3.8-flash", "low", "promptbench-session-1",
                new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("type", "object")));
        assertThat(r.promptTokens()).isEqualTo(100);
        assertThat(r.completionTokens()).isEqualTo(90); // 40 + 생각 50
        assertThat(r.reasoningTokens()).isEqualTo(50);
        assertThat(r.apiCostUsd()).isNull(); // Gemini 는 비용을 돌려주지 않음 → 단가표 추정
        server.verify();
    }

    @Test
    void gemini_에서_none_은_보내지_않는다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setGeminiApiKey("g-key");
        p.applyProvider();
        OpenRouterClient client = new OpenRouterClient(RestClient.builder(), p, false, true);
        Map<String, Object> body = client.buildBody(new LlmRequest(LlmPurpose.ASSISTANT_CHAT, List.of(ChatMessage.user("q")),
                Map.of(), null, "none", "k", null), "gemini-3.5-flash-lite", false);
        assertThat(body).doesNotContainKeys("reasoning_effort", "reasoning", "session_id", "provider");
    }

    @Test
    void gemini_모델이_503이면_대체_모델로_한번_재시도한다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setApiKey(FAKE_GOOGLE_KEY);
        p.applyProvider();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(jsonPath("$.model").value("gemini-3.8-flash")).andRespond(withServiceUnavailable());
        server.expect(jsonPath("$.model").value("gemini-3.5-flash-lite"))
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andRespond(withSuccess("""
                        {"model":"models/gemini-3.5-flash-lite","choices":[{"message":{"role":"assistant","content":"{}"}}],
                         "usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}
                        """, MediaType.APPLICATION_JSON));
        OpenRouterClient client = new OpenRouterClient(builder, p, false, true);
        LlmResponse r = client.complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION,
                List.of(ChatMessage.user("문제")), Map.of(), "gemini-3.8-flash", null, "k",
                new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("type", "object")));
        assertThat(r.model()).isEqualTo("gemini-3.5-flash-lite"); // 실제로 쓴 모델로 기록(단가표 조회용)
        assertThat(r.structured()).isTrue();
        server.verify();
    }
}
