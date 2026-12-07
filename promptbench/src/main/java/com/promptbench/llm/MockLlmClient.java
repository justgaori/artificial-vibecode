package com.promptbench.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.promptbench.config.PromptBenchProperties;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * API 키 없이 전체 흐름을 시연하기 위한 모의 LLM.
 * - 문제 생성: mock/problems.json 의 미리 만든 문제를 결정적으로 고른다.
 * - 채팅: 질문 키워드와 턴 번호로 정해진 답을 돌려준다.
 * - 토큰: UTF-8 바이트 수 / 4 (+메시지당 4) 로 계산한 "모의" 값이며 실제 토크나이저 값이 아니다.
 */
public class MockLlmClient implements LlmClient {

    private final PromptBenchProperties.Llm props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final List<JsonNode> problems = new ArrayList<>();

    public MockLlmClient(PromptBenchProperties.Llm props) {
        this.props = props;
        try (InputStream in = getClass().getResourceAsStream("/mock/problems.json")) {
            if (in == null) throw new IllegalStateException("mock/problems.json 이 없습니다.");
            mapper.readTree(in).forEach(problems::add);
        } catch (IOException e) {
            throw new IllegalStateException("모의 문제를 읽지 못했습니다.", e);
        }
    }

    public List<JsonNode> cannedProblems() { return List.copyOf(problems); }

    @Override
    public LlmResponse complete(LlmRequest request) {
        long t0 = System.nanoTime();
        String content = switch (request.purpose()) {
            case PROBLEM_GENERATION -> generateProblem(request.context());
            case ASSISTANT_CHAT -> reply(request);
            case COACHING -> coach(request.context());
        };
        if (props.getMockDelayMs() > 0) {
            try { Thread.sleep(props.getMockDelayMs()); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        long latency = (System.nanoTime() - t0) / 1_000_000;
        int promptTokens = request.messages().stream().mapToInt(m -> estimateTokens(m.content()) + 4).sum();
        int completionTokens = estimateTokens(content);
        String model = request.model() == null || request.model().isBlank() ? props.getMockModel() : request.model();
        return new LlmResponse(content, model, promptTokens, completionTokens, latency, true);
    }

    /** 모의 토큰 수: UTF-8 바이트 / 4 올림. */
    public static int estimateTokens(String s) {
        if (s == null || s.isEmpty()) return 0;
        return (s.getBytes(StandardCharsets.UTF_8).length + 3) / 4;
    }

    private String generateProblem(Map<String, String> ctx) {
        String difficulty = ctx.getOrDefault("difficulty", "EASY");
        String category = ctx.getOrDefault("category", "");
        int seq = parseInt(ctx.get("seq"));
        List<JsonNode> pool = problems.stream()
                .filter(p -> !category.isBlank() && p.path("category").asText().contains(category.trim()))
                .toList();
        if (pool.isEmpty()) pool = problems.stream().filter(p -> p.path("difficulty").asText().equalsIgnoreCase(difficulty)).toList();
        if (pool.isEmpty()) pool = problems;
        JsonNode chosen = pool.get(Math.floorMod(seq, pool.size())).deepCopy();
        ((ObjectNode) chosen).remove("hint");
        try {
            return "```json\n" + mapper.writerWithDefaultPrettyPrinter().writeValueAsString(chosen) + "\n```";
        } catch (IOException e) {
            throw new LlmException("모의 문제 직렬화 실패", e);
        }
    }

    private String reply(LlmRequest req) {
        Map<String, String> ctx = req.context();
        String fn = ctx.getOrDefault("functionName", "solution");
        String title = ctx.getOrDefault("problemTitle", "문제");
        int turn = parseInt(ctx.get("turn"));
        String last = req.messages().isEmpty() ? "" : req.messages().get(req.messages().size() - 1).content();
        JsonNode p = problems.stream().filter(x -> x.path("functionName").asText().equals(fn)).findFirst().orElse(null);
        String hint = p != null ? p.path("hint").asText() : "입력과 출력 예시를 먼저 손으로 따라가 보고, 경계값(빈 입력 등)을 따로 처리하세요.";
        String solution = p != null ? p.path("referenceSolution").asText() : ctx.getOrDefault("referenceSolution", "");

        String q = last.toLowerCase();
        boolean wantsCode = q.contains("코드") || q.contains("정답") || q.contains("구현") || q.contains("code");
        boolean debugging = q.contains("에러") || q.contains("오류") || q.contains("틀") || q.contains("error") || q.contains("실패");
        boolean wantsHint = q.contains("힌트") || q.contains("어떻게") || q.contains("방법") || q.contains("접근");

        String prefix = "[모의 응답] ";
        if (debugging) {
            return prefix + "테스트가 실패한다면 다음을 확인해 보세요.\n"
                    + "1. 함수 이름이 정확히 `" + fn + "` 인지\n"
                    + "2. 빈 입력 같은 경계값을 처리하는지\n"
                    + "3. console.log 대신 값을 return 하는지\n\n힌트: " + hint;
        }
        if (wantsCode || (!wantsHint && turn >= 2)) {
            return prefix + "'" + title + "' 문제의 풀이 예시입니다.\n\n```javascript\n" + solution + "```\n\n"
                    + "이 코드를 에디터에 붙여 넣고 제출해 보세요.";
        }
        return prefix + "'" + title + "' 문제는 이렇게 접근해 보세요.\n\n" + hint
                + "\n\n더 필요하면 \"코드 보여줘\"라고 요청하세요.";
    }

    /** 모의 코칭: 규칙 기반 추천 요약(context.ruleSummary)을 그대로 문장으로 돌려준다. */
    private String coach(Map<String, String> ctx) {
        return "[모의 코칭] " + ctx.getOrDefault("ruleSummary", "이번 세션의 기록을 바탕으로 다음 연습에서 질문을 더 구체적으로 써 보세요.")
                + "\n(실제 API 키를 설정하면 코칭 모델이 프롬프트 기록을 읽고 직접 조언합니다.)";
    }

    private static int parseInt(String s) {
        try { return s == null ? 0 : Integer.parseInt(s); } catch (NumberFormatException e) { return 0; }
    }

    @Override
    public String modelName() { return props.getMockModel(); }

    @Override
    public boolean isMock() { return true; }
}
