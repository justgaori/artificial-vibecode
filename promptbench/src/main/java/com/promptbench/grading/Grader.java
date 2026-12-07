package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 테스트 케이스(args/expected)와 브라우저 실행 결과를 비교해 채점한다.
 * 기대값은 서버에만 있고, 브라우저에는 입력(args)만 내려간다.
 */
public final class Grader {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Grader() {}

    public static List<CaseResult> grade(JsonNode cases, List<ExecutionOutput> outputs) {
        Map<Integer, ExecutionOutput> byIndex = outputs == null ? Map.of()
                : outputs.stream().collect(Collectors.toMap(ExecutionOutput::index, Function.identity(), (a, b) -> a));
        List<CaseResult> results = new ArrayList<>();
        for (int i = 0; i < cases.size(); i++) {
            JsonNode c = cases.get(i);
            JsonNode expected = c.get("expected");
            ExecutionOutput o = byIndex.get(i);
            if (o == null) {
                results.add(new CaseResult(i, false, c.get("args"), expected, null, "실행 결과가 없습니다.", null, null));
                continue;
            }
            if (!o.ok()) {
                results.add(new CaseResult(i, false, c.get("args"), expected, o.result(), o.error(), o.timeMs(), null));
                continue;
            }
            boolean passed;
            String error = null;
            try {
                JsonNode actual = o.result() == null ? null : MAPPER.readTree(o.result());
                if (expected != null && expected.isObject() && expected.has("mustInclude")) {
                    String html = actual != null && actual.isTextual() ? actual.asText() : String.valueOf(actual);
                    StringBuilder miss = new StringBuilder();
                    for (JsonNode n : expected.withArray("mustInclude")) {
                        if (!html.contains(n.asText())) miss.append(miss.isEmpty() ? "" : ", ").append(n.asText());
                    }
                    if (expected.has("mustNotInclude")) {
                        for (JsonNode n : expected.withArray("mustNotInclude")) {
                            if (!n.asText().isEmpty() && html.contains(n.asText())) miss.append(miss.isEmpty() ? "" : ", ").append("있으면 안 됨: ").append(n.asText());
                        }
                    }
                    passed = miss.isEmpty();
                    if (!passed) error = "요구사항에 없는 화면입니다. 빠진 내용: " + miss;
                } else {
                    passed = JsonComparator.equivalent(expected, actual);
                }
            } catch (Exception e) {
                passed = false;
                error = "결과를 JSON으로 해석할 수 없습니다.";
            }
            results.add(new CaseResult(i, passed, c.get("args"), expected, o.result(), error, o.timeMs(), null));
        }
        return results;
    }
}
