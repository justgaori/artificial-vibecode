package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptbench.config.PromptBenchProperties;
import com.promptbench.domain.*;
import com.promptbench.llm.LlmClient;
import com.promptbench.llm.OpenRouterClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 OpenRouter 클라이언트 경로(가짜 HTTP 서버)로 채팅 프록시가 API usage 값을 그대로 저장하는지 확인한다.
 */
@SpringBootTest(properties = {
        "promptbench.llm.mode=mock",
        "spring.datasource.url=jdbc:h2:mem:proxy;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "promptbench.pricing[openai/gpt-4o-mini].input-per-million=0.15",
        "promptbench.pricing[openai/gpt-4o-mini].output-per-million=0.60"
})
@AutoConfigureMockMvc
@DirtiesContext
class OpenRouterProxyIntegrationTest {

    static MockRestServiceServer server;

    @TestConfiguration
    static class FakeOpenRouter {
        @Bean @Primary
        LlmClient openRouterForTest() {
            PromptBenchProperties.Llm props = new PromptBenchProperties.Llm();
            props.setApiKey("sk-test");
            props.setModel("openai/gpt-4o-mini");
            RestClient.Builder b = RestClient.builder();
            server = MockRestServiceServer.bindTo(b).build();
            return new OpenRouterClient(b, props, false);
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired ProblemRepository problems;
    @Autowired PromptLogRepository logs;

    @org.junit.jupiter.api.BeforeEach
    void resetServer() { server.reset(); }

    private Problem validatedProblem() {
        Problem p = new Problem();
        p.setTitle("더하기");
        p.setDescription("두 수를 더하세요");
        p.setFunctionName("add");
        p.setReferenceSolution("function add(a,b){return a+b}");
        p.setExamplesJson("[{\"args\":[1,2],\"expected\":3}]");
        p.setTestsJson("[{\"args\":[0,0],\"expected\":0},{\"args\":[2,2],\"expected\":4},{\"args\":[-1,1],\"expected\":0}]");
        p.setDifficulty(Difficulty.EASY);
        p.setStatus(ProblemStatus.VALIDATED);
        return problems.save(p);
    }

    @Test
    void 세션에서_고른_모델로_요청하고_usage_cost를_실제_비용으로_쓴다() throws Exception {
        Problem p = validatedProblem();
        server.expect(ExpectedCount.once(), requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.model").value("qwen/qwen3-coder-next"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.session_id").exists())
                .andRespond(withSuccess("""
                        {"model":"qwen/qwen3-coder-next","choices":[{"message":{"role":"assistant","content":"ok"}}],
                         "usage":{"prompt_tokens":2000,"completion_tokens":100,"cost":0.0042,"prompt_tokens_details":{"cached_tokens":1500}}}
                        """, MediaType.APPLICATION_JSON));
        String sBody = mvc.perform(post("/api/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("problemId", p.getId(), "model", "qwen/qwen3-coder-next"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long sid = om.readTree(sBody).get("id").asLong();
        String cBody = mvc.perform(post("/api/sessions/" + sid + "/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("message", "질문"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        server.verify();
        JsonNode c = om.readTree(cBody);
        assertThat(c.get("prompt").get("costUsd").asDouble()).isEqualTo(0.0042);
        assertThat(c.get("prompt").get("costSource").asText()).isEqualTo("API");
        assertThat(c.get("prompt").get("cachedTokens").asInt()).isEqualTo(1500);
        assertThat(c.get("session").get("costUsd").asDouble()).isEqualTo(0.0042);
    }

    @Test
    void 채팅_프록시는_API_usage_값을_그대로_기록한다() throws Exception {
        Problem p = new Problem();
        p.setTitle("더하기");
        p.setDescription("두 수를 더하세요");
        p.setFunctionName("add");
        p.setReferenceSolution("function add(a,b){return a+b}");
        p.setExamplesJson("[{\"args\":[1,2],\"expected\":3}]");
        p.setTestsJson("[{\"args\":[0,0],\"expected\":0},{\"args\":[2,2],\"expected\":4},{\"args\":[-1,1],\"expected\":0}]");
        p.setDifficulty(Difficulty.EASY);
        p.setStatus(ProblemStatus.VALIDATED);
        p = problems.save(p);

        server.expect(ExpectedCount.once(), requestTo("https://openrouter.ai/api/v1/chat/completions"))
                .andRespond(withSuccess("""
                        {"model":"openai/gpt-4o-mini","choices":[{"message":{"role":"assistant","content":"a+b 를 반환하세요"}}],
                         "usage":{"prompt_tokens":1234,"completion_tokens":56,"total_tokens":1290}}
                        """, MediaType.APPLICATION_JSON));

        String sBody = mvc.perform(post("/api/sessions").contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("problemId", p.getId(), "nickname", "실측"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long sid = om.readTree(sBody).get("id").asLong();

        String cBody = mvc.perform(post("/api/sessions/" + sid + "/chat").contentType(MediaType.APPLICATION_JSON)
                        .content(om.writeValueAsString(Map.of("message", "어떻게 풀어요?"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode c = om.readTree(cBody);
        server.verify();

        assertThat(c.get("prompt").get("promptTokens").asInt()).isEqualTo(1234);
        assertThat(c.get("prompt").get("completionTokens").asInt()).isEqualTo(56);
        assertThat(c.get("prompt").get("simulated").asBoolean()).isFalse();
        assertThat(c.get("session").get("totalTokens").asInt()).isEqualTo(1290);
        assertThat(c.get("session").get("costUsd").asDouble()).isEqualTo((1234 * 0.15 + 56 * 0.60) / 1_000_000d);
        PromptLog log = logs.findBySessionIdOrderBySeqAsc(sid).get(0);
        assertThat(log.getPromptTokens()).isEqualTo(1234);
        assertThat(log.getCompletionTokens()).isEqualTo(56);
        assertThat(log.getModel()).isEqualTo("openai/gpt-4o-mini");
    }
}
