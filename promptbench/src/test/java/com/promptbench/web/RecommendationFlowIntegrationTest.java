package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.promptbench.domain.ProblemRepository;
import com.promptbench.service.ProblemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 모의 모드: 세션별 모델 선택 → 모델 단가로 모의 비용 → 추천 → 모의 코칭 → 모델 비교. */
@SpringBootTest(properties = {
        // 이 테스트는 브라우저 결과로 채점하는 흐름(가짜 코드 + 실행 결과)을 검증한다. 서버 재채점은 ServerGradingIntegrationTest 에서.
        "promptbench.grading.server-enabled=false",
        "promptbench.llm.mode=mock",
        "promptbench.llm.mock-delay-ms=0",
        "spring.datasource.url=jdbc:h2:mem:reco;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@DirtiesContext
class RecommendationFlowIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired ProblemRepository problemRepo;
    @Autowired ProblemService problemService;

    private JsonNode call(RequestBuilder rb, int expected) throws Exception {
        String body = mvc.perform(rb).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return body.isEmpty() ? null : om.readTree(body);
    }

    private JsonNode postJson(String url, Object body, int expected) throws Exception {
        return call(post(url).contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(body)), expected);
    }

    private ArrayNode outputs(JsonNode cases, boolean allCorrect) {
        ArrayNode outs = om.createArrayNode();
        for (int i = 0; i < cases.size(); i++) {
            ObjectNode o = outs.addObject();
            o.put("index", i);
            o.put("ok", true);
            o.put("result", allCorrect || i > 0 ? cases.get(i).get("expected").toString() : "\"wrong\"");
        }
        return outs;
    }

    private long solve(long problemId, String model, String effort, boolean correct, String... messages) throws Exception {
        Map<String, Object> start = new HashMap<>(Map.of("problemId", problemId, "nickname", model == null ? "기본" : model));
        if (model != null) start.put("model", model);
        if (effort != null) start.put("reasoningEffort", effort);
        long sid = postJson("/api/sessions", start, 201).get("id").asLong();
        for (String m : messages) postJson("/api/sessions/" + sid + "/chat", Map.of("message", m), 200);
        JsonNode tests = problemService.tests(problemRepo.findById(problemId).orElseThrow());
        postJson("/api/sessions/" + sid + "/submit", Map.of("code", "function f(){}", "outputs", outputs(tests, correct)), 200);
        return sid;
    }

    @Test
    void 모델선택_추천_코칭_모델비교() throws Exception {
        JsonNode models = call(get("/api/models"), 200);
        assertThat(models.get("mock").asBoolean()).isTrue();
        assertThat(models.get("verifiedAt").asText()).isEqualTo("2026-11-22");
        assertThat(models.get("models").size()).isGreaterThanOrEqualTo(5);

        long pid = postJson("/api/problems/generate", Map.of("category", "문자열", "difficulty", "EASY"), 201).get("problem").get("id").asLong();
        JsonNode all = problemService.allCases(problemRepo.findById(pid).orElseThrow());
        postJson("/api/problems/" + pid + "/validation", Map.of("outputs", outputs(all, true)), 200);

        // 잘못된 모델 / 추론 강도
        postJson("/api/sessions", Map.of("problemId", pid, "model", "unknown/model"), 400);
        postJson("/api/sessions", Map.of("problemId", pid, "reasoningEffort", "ultra"), 400);

        // qwen3-coder-next 는 reasoning 미지원 → 추론 강도 무시
        JsonNode s = postJson("/api/sessions", Map.of("problemId", pid, "model", "qwen/qwen3-coder-next", "reasoningEffort", "high"), 201);
        assertThat(s.get("model").asText()).isEqualTo("qwen/qwen3-coder-next");
        assertThat(s.get("reasoningEffort").isNull()).isTrue();
        long sid = s.get("id").asLong();
        JsonNode c = postJson("/api/sessions/" + sid + "/chat", Map.of("message", "힌트 주세요"), 200);
        int pt = c.get("prompt").get("promptTokens").asInt(), ct = c.get("prompt").get("completionTokens").asInt();
        assertThat(c.get("prompt").get("model").asText()).isEqualTo("qwen/qwen3-coder-next");
        assertThat(c.get("prompt").get("costSource").asText()).isEqualTo("모의");
        assertThat(c.get("prompt").get("costUsd").asDouble()).isCloseTo((pt * 0.12 + ct * 0.8) / 1_000_000d, within(1e-12));

        // 제출 전에는 추천 불가
        call(get("/api/sessions/" + sid + "/recommendations"), 409);
        JsonNode tests = problemService.tests(problemRepo.findById(pid).orElseThrow());
        postJson("/api/sessions/" + sid + "/submit", Map.of("code", "x", "outputs", outputs(tests, true)), 200);

        JsonNode rec = call(get("/api/sessions/" + sid + "/recommendations"), 200);
        assertThat(rec.get("signals").get("promptCount").asInt()).isEqualTo(1);
        assertThat(rec.get("items").toString()).contains("MODEL_CHEAPER").contains("FEATURE_REAL_KEY");
        assertThat(rec.get("nextModelId").asText()).isEqualTo("deepseek/deepseek-v4.1-flash");

        JsonNode report = call(get("/api/sessions/" + sid + "/report"), 200);
        assertThat(report.get("notes").toString()).contains("qwen/qwen3-coder-next");

        // 모의 코칭: 세션 토큰에는 포함하지 않음, 두 번 불러도 같은 결과
        call(get("/api/sessions/" + sid + "/coach"), 204);
        JsonNode coach = postJson("/api/sessions/" + sid + "/coach", Map.of(), 200);
        assertThat(coach.get("text").asText()).startsWith("[모의 코칭]");
        assertThat(coach.get("simulated").asBoolean()).isTrue();
        assertThat(coach.get("promptTokens").asInt()).isPositive();
        assertThat(postJson("/api/sessions/" + sid + "/coach", Map.of(), 200).get("text")).isEqualTo(coach.get("text"));
        assertThat(call(get("/api/sessions/" + sid), 200).get("totalTokens").asInt()).isEqualTo(pt + ct);

        // 다른 모델 세션 2개 (기본 모의 모델 / claude-haiku-5.5 + 추론 low, 1개 틀림)
        solve(pid, null, null, true, "힌트", "코드 보여줘");
        long hs = solve(pid, "anthropic/claude-haiku-5.5", "low", false, "왜 안돼", "에러남", "또 실패", "틀려요");
        assertThat(call(get("/api/sessions/" + hs), 200).get("reasoningEffort").asText()).isEqualTo("low");
        JsonNode hrec = call(get("/api/sessions/" + hs + "/recommendations"), 200);
        assertThat(hrec.get("items").toString()).contains("MODEL_STRONGER").contains("FEATURE_ATTACH_CODE");

    }
}
