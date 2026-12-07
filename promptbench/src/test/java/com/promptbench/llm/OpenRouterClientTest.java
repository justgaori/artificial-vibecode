package com.promptbench.llm;

import com.promptbench.config.PromptBenchProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenRouterClientTest {

    static final String RESPONSE = """
            {"id":"gen-1","model":"openai/gpt-4o-mini","choices":[{"message":{"role":"assistant","content":"안녕하세요"}}],
             "usage":{"prompt_tokens":123,"completion_tokens":45,"total_tokens":168}}
            """;

    @Test
    void usage_토큰을_그대로_읽는다() {
        PromptBenchProperties.Llm props = new PromptBenchProperties.Llm();
        props.setApiKey("sk-test");
        props.setModel("openai/gpt-4o-mini");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer sk-test"))
                .andExpect(jsonPath("$.model").value("openai/gpt-4o-mini"))
                .andExpect(jsonPath("$.messages[1].content").value("질문"))
                .andRespond(withSuccess(RESPONSE, MediaType.APPLICATION_JSON));

        OpenRouterClient client = new OpenRouterClient(builder, props, false);
        LlmResponse r = client.complete(new LlmRequest(LlmPurpose.ASSISTANT_CHAT,
                List.of(ChatMessage.system("sys"), ChatMessage.user("질문")), Map.of()));

        assertThat(r.content()).isEqualTo("안녕하세요");
        assertThat(r.promptTokens()).isEqualTo(123);
        assertThat(r.completionTokens()).isEqualTo(45);
        assertThat(r.simulated()).isFalse();
        server.verify();
    }

    private static PromptBenchProperties.Llm props() {
        PromptBenchProperties.Llm props = new PromptBenchProperties.Llm();
        props.setApiKey("sk-test");
        props.setModel("google/gemma-4-31b-it:free");
        return props;
    }

    static final String RICH_RESPONSE = """
            {"model":"qwen/qwen3-coder-next","choices":[{"message":{"role":"assistant","content":"{}"}}],
             "usage":{"prompt_tokens":1000,"completion_tokens":200,"cost":0.00028,
                      "prompt_tokens_details":{"cached_tokens":600},"completion_tokens_details":{"reasoning_tokens":150}}}
            """;

    @Test
    void 모델_추론강도_세션키_구조화출력을_요청에_넣고_usage_cost_캐시_추론토큰을_읽는다() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(jsonPath("$.model").value("qwen/qwen3-coder-next"))
                .andExpect(jsonPath("$.reasoning.effort").value("high"))
                .andExpect(jsonPath("$.session_id").value("promptbench-session-7"))
                .andExpect(jsonPath("$.response_format.type").value("json_schema"))
                .andExpect(jsonPath("$.response_format.json_schema.strict").value(true))
                .andExpect(jsonPath("$.response_format.json_schema.schema.type").value("object"))
                .andExpect(jsonPath("$.provider.require_parameters").value(true))
                .andRespond(withSuccess(RICH_RESPONSE, MediaType.APPLICATION_JSON));
        var schema = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"type\":\"object\"}");
        LlmResponse r = new OpenRouterClient(builder, props(), false).complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION,
                List.of(ChatMessage.user("문제")), Map.of(), "qwen/qwen3-coder-next", "high", "promptbench-session-7", schema));
        server.verify();
        assertThat(r.apiCostUsd()).isEqualTo(0.00028);
        assertThat(r.cachedTokens()).isEqualTo(600);
        assertThat(r.reasoningTokens()).isEqualTo(150);
        assertThat(r.structured()).isTrue();
    }

    @Test
    void 구조화출력이_거부되면_스키마_없이_다시_시도한다() throws Exception {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(jsonPath("$.response_format").exists())
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest()
                        .body("{\"error\":{\"message\":\"No endpoints found that support response_format\"}}"));
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(jsonPath("$.response_format").doesNotExist())
                .andExpect(jsonPath("$.model").value("google/gemma-4-31b-it:free"))
                .andRespond(withSuccess(RESPONSE, MediaType.APPLICATION_JSON));
        var schema = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"type\":\"object\"}");
        LlmResponse r = new OpenRouterClient(builder, props(), false).complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION,
                List.of(ChatMessage.user("문제")), Map.of(), null, null, null, schema));
        server.verify();
        assertThat(r.structured()).isFalse();
        assertThat(r.apiCostUsd()).isNull();
        assertThat(r.promptTokens()).isEqualTo(123);
    }

    @Test
    void 에러_응답은_예외로_바꾼다() {
        PromptBenchProperties.Llm props = new PromptBenchProperties.Llm();
        props.setApiKey("sk-test");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andRespond(withSuccess("{\"error\":{\"message\":\"rate limited\"}}", MediaType.APPLICATION_JSON));
        OpenRouterClient client = new OpenRouterClient(builder, props, false);
        assertThatThrownBy(() -> client.complete(new LlmRequest(LlmPurpose.ASSISTANT_CHAT, List.of(ChatMessage.user("q")), Map.of())))
                .isInstanceOf(LlmException.class).hasMessageContaining("rate limited");
    }
}
