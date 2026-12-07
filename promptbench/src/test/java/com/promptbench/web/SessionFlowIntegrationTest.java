package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.promptbench.domain.Problem;
import com.promptbench.domain.ProblemRepository;
import com.promptbench.domain.PromptLog;
import com.promptbench.domain.PromptLogRepository;
import com.promptbench.service.ProblemService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 모의 LLM 모드에서 문제 생성 → 검증 → 세션 시작 → 채팅 2회 → 제출 → 리포트 → 리더보드 전체 흐름.
 */
@SpringBootTest(properties = {
        // 이 테스트는 브라우저 결과로 채점하는 흐름(가짜 코드 + 실행 결과)을 검증한다. 서버 재채점은 ServerGradingIntegrationTest 에서.
        "promptbench.grading.server-enabled=false",
        "promptbench.llm.mode=mock",
        "promptbench.llm.mock-delay-ms=0",
        "spring.datasource.url=jdbc:h2:mem:flow;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@DirtiesContext
class SessionFlowIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired ProblemRepository problemRepo;
    @Autowired PromptLogRepository logRepo;
    @Autowired ProblemService problemService;

    private JsonNode call(org.springframework.test.web.servlet.RequestBuilder rb, int expectedStatus) throws Exception {
        MvcResult r = mvc.perform(rb).andExpect(status().is(expectedStatus)).andReturn();
        String body = r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return body.isEmpty() ? null : om.readTree(body);
    }

    private JsonNode postJson(String url, Object body, int expected) throws Exception {
        return call(post(url).contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(body)), expected);
    }

    /** 브라우저 Web Worker 대신 "정답을 낸 실행 결과"를 만든다(기대값을 그대로 반환했다고 가정). */
    private ArrayNode correctOutputs(JsonNode cases, int breakIndex) {
        ArrayNode outs = om.createArrayNode();
        for (int i = 0; i < cases.size(); i++) {
            ObjectNode o = outs.addObject();
            o.put("index", i);
            o.put("ok", true);
            o.put("result", i == breakIndex ? "\"wrong\"" : cases.get(i).get("expected").toString());
            o.put("timeMs", 0.2);
        }
        return outs;
    }

    @Test
    void 모의모드_전체_흐름() throws Exception {
        call(get("/api/config"), 200);
        assertThat(call(get("/api/config"), 200).get("mock").asBoolean()).isTrue();

        // 1) 문제 생성 → PENDING_VALIDATION
        JsonNode gen = postJson("/api/problems/generate", java.util.Map.of("category", "스택", "difficulty", "MEDIUM"), 201);
        long problemId = gen.get("problem").get("id").asLong();
        assertThat(gen.get("problem").get("status").asText()).isEqualTo("PENDING_VALIDATION");
        assertThat(gen.get("simulated").asBoolean()).isTrue();
        assertThat(gen.get("promptTokens").asInt()).isPositive();

        // 검증 전에는 세션을 시작할 수 없다
        postJson("/api/sessions", java.util.Map.of("problemId", problemId), 409);

        // 2) 검증: 참조 해답 실행 결과 제출 → VALIDATED
        JsonNode payload = call(get("/api/problems/" + problemId + "/validation-payload"), 200);
        assertThat(payload.get("referenceSolution").asText()).contains(payload.get("functionName").asText());
        Problem p = problemRepo.findById(problemId).orElseThrow();
        JsonNode allCases = problemService.allCases(p);
        assertThat(payload.get("inputs").size()).isEqualTo(allCases.size());
        JsonNode validated = postJson("/api/problems/" + problemId + "/validation",
                java.util.Map.of("outputs", correctOutputs(allCases, -1)), 200);
        assertThat(validated.get("status").asText()).isEqualTo("VALIDATED");
        // 검증 후에는 참조 해답을 내려주지 않는다
        call(get("/api/problems/" + problemId + "/validation-payload"), 403);

        // 풀이 화면용 문제 조회에는 숨은 테스트/참조 해답이 없다
        JsonNode view = call(get("/api/problems/" + problemId), 200);
        assertThat(view.toString()).doesNotContain("referenceSolution").doesNotContain("expected\":true,\"args");
        assertThat(view.get("hiddenTestCount").asInt()).isEqualTo(problemService.tests(p).size());

        // 3) 세션 시작
        JsonNode s = postJson("/api/sessions", java.util.Map.of("problemId", problemId, "nickname", "가온", "shareReplay", true), 201);
        long sid = s.get("id").asLong();
        assertThat(s.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(s.get("simulated").asBoolean()).isTrue();

        // 4) 채팅 2회 — 응답 usage 가 PromptLog 와 세션 합계에 그대로 기록되는지
        JsonNode c1 = postJson("/api/sessions/" + sid + "/chat", java.util.Map.of("message", "힌트 주세요"), 200);
        JsonNode c2 = postJson("/api/sessions/" + sid + "/chat",
                java.util.Map.of("message", "정답 코드 보여줘", "code", "function isValidBrackets(s) {}"), 200);
        assertThat(c1.get("prompt").get("assistantMessage").asText()).startsWith("[모의 응답]");
        assertThat(c2.get("prompt").get("assistantMessage").asText()).contains("function isValidBrackets");
        assertThat(c2.get("prompt").get("includedCode").asBoolean()).isTrue();
        int pt = c1.get("prompt").get("promptTokens").asInt() + c2.get("prompt").get("promptTokens").asInt();
        int ct = c1.get("prompt").get("completionTokens").asInt() + c2.get("prompt").get("completionTokens").asInt();
        // 두 번째 프롬프트는 대화 이력을 포함하므로 입력 토큰이 더 크다
        assertThat(c2.get("prompt").get("promptTokens").asInt()).isGreaterThan(c1.get("prompt").get("promptTokens").asInt());
        assertThat(c2.get("session").get("promptCount").asInt()).isEqualTo(2);
        assertThat(c2.get("session").get("promptTokens").asInt()).isEqualTo(pt);
        assertThat(c2.get("session").get("completionTokens").asInt()).isEqualTo(ct);
        List<PromptLog> logs = logRepo.findBySessionIdOrderBySeqAsc(sid);
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0).getPromptTokens()).isEqualTo(c1.get("prompt").get("promptTokens").asInt());
        assertThat(logs).allMatch(PromptLog::isSimulated);
        double expectedCost = (pt * 0.15 + ct * 0.60) / 1_000_000d;
        assertThat(c2.get("session").get("costUsd").asDouble()).isCloseTo(expectedCost, org.assertj.core.api.Assertions.within(1e-12));

        // 5) 테스트 입력(기대값 없음) → 제출
        JsonNode inputs = call(get("/api/sessions/" + sid + "/test-inputs"), 200);
        assertThat(inputs.toString()).doesNotContain("expected");
        JsonNode tests = problemService.tests(p);
        assertThat(inputs.get("inputs").size()).isEqualTo(tests.size());
        JsonNode submitted = postJson("/api/sessions/" + sid + "/submit", java.util.Map.of(
                "code", "function isValidBrackets(s) { /* ... */ }", "outputs", correctOutputs(tests, -1),
                "pasteCount", 1, "pastedChars", 120), 200);
        assertThat(submitted.get("status").asText()).isEqualTo("SUBMITTED");
        assertThat(submitted.get("passRate").asDouble()).isEqualTo(1.0);
        assertThat(submitted.get("durationMs").asLong()).isGreaterThanOrEqualTo(0);

        // 제출 후에는 채팅/재제출 불가
        postJson("/api/sessions/" + sid + "/chat", java.util.Map.of("message", "또 질문"), 409);
        postJson("/api/sessions/" + sid + "/submit", java.util.Map.of("code", "x", "outputs", List.of()), 409);

        // 6) 리포트
        JsonNode report = call(get("/api/sessions/" + sid + "/report"), 200);
        assertThat(report.get("dataLabel").asText()).isEqualTo("모의 데이터");
        assertThat(report.get("timeline").size()).isEqualTo(2);
        assertThat(report.get("session").get("totalTokens").asInt()).isEqualTo(pt + ct);
        assertThat(report.get("leaderboardRank").asInt()).isEqualTo(1);
        assertThat(report.get("testResults").size()).isEqualTo(tests.size());
        assertThat(report.get("notes").toString()).contains("모의 데이터").contains("붙여넣기");

        // 7) 두 번째 사용자: AI 없이 풀었지만 1개 틀림 → 순위 없음, 첫 번째 사용자가 1위 유지
        long sid2 = postJson("/api/sessions", java.util.Map.of("problemId", problemId, "nickname", "친구"), 201).get("id").asLong();
        JsonNode sub2 = postJson("/api/sessions/" + sid2 + "/submit",
                java.util.Map.of("code", "...", "outputs", correctOutputs(tests, 0)), 200);
        assertThat(sub2.get("passRate").asDouble()).isLessThan(1.0);

        // 세 번째 사용자: 채팅 1회로 100% → 토큰이 더 적어 1위
        long sid3 = postJson("/api/sessions", java.util.Map.of("problemId", problemId, "nickname", "효율왕"), 201).get("id").asLong();
        postJson("/api/sessions/" + sid3 + "/chat", java.util.Map.of("message", "코드"), 200);
        postJson("/api/sessions/" + sid3 + "/submit", java.util.Map.of("code", "...", "outputs", correctOutputs(tests, -1)), 200);

        JsonNode board = call(get("/api/leaderboard").param("problemId", String.valueOf(problemId)), 200);
        JsonNode entries = board.get("entries");
        assertThat(entries).hasSize(3);
        assertThat(entries.get(0).get("nickname").asText()).isEqualTo("효율왕");
        assertThat(entries.get(0).get("rank").asInt()).isEqualTo(1);
        assertThat(entries.get(1).get("nickname").asText()).isEqualTo("가온");
        assertThat(entries.get(2).get("rank").isNull()).isTrue();

        // 8) 리플레이: 공개 동의 세션만
        call(get("/api/sessions/" + sid + "/replay"), 200);
        call(get("/api/sessions/" + sid3 + "/replay"), 403);

        // CSV
        mvc.perform(get("/api/sessions/export.csv")).andExpect(status().isOk())
                .andExpect(r -> assertThat(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).contains("효율왕").contains("모의"));
    }

    @Test
    void 잘못된_요청은_한국어_오류를_돌려준다() throws Exception {
        mvc.perform(get("/api/sessions/99999")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("세션을 찾을 수 없습니다")));
        mvc.perform(post("/api/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
