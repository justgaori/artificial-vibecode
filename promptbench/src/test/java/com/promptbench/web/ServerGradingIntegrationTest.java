package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.promptbench.domain.Problem;
import com.promptbench.domain.ProblemRepository;
import com.promptbench.service.ProblemService;
import com.promptbench.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 서버 재채점(GraalJS) + 닉네임 등록/내 기록 + 효율 점수 정렬. */
@SpringBootTest(properties = {
        "promptbench.llm.mode=mock",
        "promptbench.llm.mock-delay-ms=0",
        "promptbench.grading.timeout-ms=1000",
        "spring.datasource.url=jdbc:h2:mem:grading;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
@DirtiesContext
class ServerGradingIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper om;
    @Autowired ProblemRepository problemRepo;
    @Autowired ProblemService problemService;

    private JsonNode call(RequestBuilder rb, int expected) throws Exception {
        MvcResult r = mvc.perform(rb).andExpect(status().is(expected)).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return body.isEmpty() ? null : om.readTree(body);
    }

    private JsonNode postJson(String url, Object body, String token, int expected) throws Exception {
        var rb = post(url).contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(body));
        if (token != null) rb.header(UserService.TOKEN_HEADER, token);
        return call(rb, expected);
    }

    private ArrayNode outputs(JsonNode cases, boolean claimAllCorrect) {
        ArrayNode outs = om.createArrayNode();
        for (int i = 0; i < cases.size(); i++) {
            ObjectNode o = outs.addObject();
            o.put("index", i);
            o.put("ok", true);
            o.put("result", claimAllCorrect ? cases.get(i).get("expected").toString() : "\"wrong\"");
        }
        return outs;
    }

    private Problem validatedProblem() throws Exception {
        JsonNode gen = postJson("/api/problems/generate", Map.of("category", "문자열", "difficulty", "EASY"), null, 201);
        long pid = gen.get("problem").get("id").asLong();
        Problem p = problemRepo.findById(pid).orElseThrow();
        postJson("/api/problems/" + pid + "/validation", Map.of("outputs", outputs(problemService.allCases(p), true)), null, 200);
        return problemRepo.findById(pid).orElseThrow();
    }

    private JsonNode submit(long sid, String code, boolean claimAllCorrect, Problem p) throws Exception {
        return postJson("/api/sessions/" + sid + "/submit",
                Map.of("code", code, "outputs", outputs(problemService.tests(p), claimAllCorrect)), null, 200);
    }

    @Test
    void 서버가_다시_채점하고_조작된_브라우저_결과를_잡아낸다() throws Exception {
        Problem p = validatedProblem();
        String good = p.getReferenceSolution();
        String fn = p.getFunctionName();

        // 1) 맞는 코드 + 맞는 브라우저 결과 → 검증됨, 불일치 없음
        long s1 = postJson("/api/sessions", Map.of("problemId", p.getId(), "nickname", "정직"), null, 201).get("id").asLong();
        JsonNode r1 = submit(s1, good, true, p);
        assertThat(r1.get("gradingSource").asText()).isEqualTo("SERVER");
        assertThat(r1.get("serverVerified").asBoolean()).isTrue();
        assertThat(r1.get("passRate").asDouble()).isEqualTo(1.0);
        assertThat(r1.get("gradeMismatch").asBoolean()).isFalse();

        // 2) 틀린 코드인데 브라우저 결과를 "전부 정답"으로 조작 → 서버 결과가 최종, 불일치 표시
        long s2 = postJson("/api/sessions", Map.of("problemId", p.getId(), "nickname", "조작"), null, 201).get("id").asLong();
        JsonNode r2 = submit(s2, "function " + fn + "() { return 12345; }", true, p);
        assertThat(r2.get("passRate").asDouble()).isLessThan(1.0);
        assertThat(r2.get("gradeMismatch").asBoolean()).isTrue();
        assertThat(r2.get("browserPassedCount").asInt()).isEqualTo(problemService.tests(p).size());

        // 3) 무한 루프 → 시간 초과로 실패
        long s3 = postJson("/api/sessions", Map.of("problemId", p.getId(), "nickname", "루프"), null, 201).get("id").asLong();
        long t0 = System.currentTimeMillis();
        JsonNode r3 = submit(s3, "function " + fn + "() { while (true) {} }", false, p);
        assertThat(r3.get("passRate").asDouble()).isZero();
        JsonNode rep3 = call(get("/api/sessions/" + s3 + "/report"), 200);
        assertThat(rep3.get("testResults").get(0).get("error").asText()).containsAnyOf("시간 초과", "실행 한도");
        assertThat(System.currentTimeMillis() - t0).isLessThan(60_000);

        // 문제 검증도 서버가 참조 해답을 직접 실행: 브라우저가 "전부 틀림"을 보내도 VALIDATED
        JsonNode gen = postJson("/api/problems/generate", Map.of("category", "스택", "difficulty", "MEDIUM"), null, 201);
        long pid2 = gen.get("problem").get("id").asLong();
        Problem p2 = problemRepo.findById(pid2).orElseThrow();
        JsonNode v = postJson("/api/problems/" + pid2 + "/validation", Map.of("outputs", outputs(problemService.allCases(p2), false)), null, 200);
        assertThat(v.get("status").asText()).isEqualTo("VALIDATED");
        assertThat(v.get("validationMessage").asText()).contains("서버 실행");

        // 리포트: 효율 점수 분해 + 브라우저 미리보기 결과
        JsonNode rep2 = call(get("/api/sessions/" + s2 + "/report"), 200);
        assertThat(rep2.get("efficiency").isNull()).isTrue();
        assertThat(rep2.get("browserResults").size()).isEqualTo(problemService.tests(p).size());
        assertThat(rep2.get("notes").toString()).contains("달랐습니다");

        // 리더보드: 서버 기준 100% 만 순위, 검증 표시
        JsonNode board = call(get("/api/leaderboard").param("problemId", String.valueOf(p.getId())), 200).get("entries");
        assertThat(board.get(0).get("nickname").asText()).isEqualTo("정직");
        assertThat(board.get(0).get("verified").asBoolean()).isTrue();
        assertThat(board.get(1).get("rank").isNull()).isTrue();
    }

    @Test
    void 닉네임_등록_중복_내기록() throws Exception {
        Problem p = validatedProblem();
        JsonNode u = postJson("/api/users", Map.of("nickname", "가온"), null, 201);
        String token = u.get("token").asText();
        assertThat(token).startsWith("pbu_");

        // 같은 닉네임(대소문자·공백 무시) → 409 + 제안
        JsonNode dup = postJson("/api/users", Map.of("nickname", " 가온 "), null, 409);
        assertThat(dup.get("suggestion").asText()).isEqualTo("가온2");
        // 게스트가 등록 닉네임 사용 → 409
        postJson("/api/sessions", Map.of("problemId", p.getId(), "nickname", "가온"), null, 409);
        // 잘못된 토큰 → 401
        call(get("/api/users/me").header(UserService.TOKEN_HEADER, "pbu_nope"), 401);
        assertThat(call(get("/api/users/me").header(UserService.TOKEN_HEADER, token), 200).get("nickname").asText()).isEqualTo("가온");

        // 토큰으로 세션 2개 (모델 다르게) → 사용자에 연결, 닉네임은 등록 닉네임
        String good = p.getReferenceSolution();
        Map<String, Object> start = new HashMap<>(Map.of("problemId", p.getId(), "nickname", "아무거나"));
        JsonNode a = postJson("/api/sessions", start, token, 201);
        assertThat(a.get("nickname").asText()).isEqualTo("가온");
        assertThat(a.get("userId").asLong()).isEqualTo(u.get("id").asLong());
        postJson("/api/sessions/" + a.get("id").asLong() + "/chat", Map.of("message", "힌트 주세요"), null, 200);
        submit(a.get("id").asLong(), good, true, p);
        start.put("model", "qwen/qwen3-coder-next");
        JsonNode b = postJson("/api/sessions", start, token, 201);
        submit(b.get("id").asLong(), good, true, p);

        JsonNode h = call(get("/api/users/me/history").header(UserService.TOKEN_HEADER, token), 200);
        assertThat(h.get("sessions").size()).isEqualTo(2);
        assertThat(h.get("submittedCount").asInt()).isEqualTo(2);
        assertThat(h.get("trends").size()).isEqualTo(4);
        assertThat(h.get("byModel").size()).isEqualTo(2);
        assertThat(h.get("sessions").get(0).get("verified").asBoolean()).isTrue();
        // 토큰 없이 기록 조회 → 401
        call(get("/api/users/me/history"), 401);

        // 리더보드: 둘 다 100% → 효율 점수 높은 순 (채팅 안 한 b 가 먼저)
        JsonNode board = call(get("/api/leaderboard").param("problemId", String.valueOf(p.getId())), 200).get("entries");
        assertThat(board.get(0).get("sessionId").asLong()).isEqualTo(b.get("id").asLong());
        assertThat(board.get(0).get("totalTokens").asInt()).isLessThanOrEqualTo(board.get(1).get("totalTokens").asInt());
        assertThat(board.get(0).get("registered").asBoolean()).isTrue();
    }
}
