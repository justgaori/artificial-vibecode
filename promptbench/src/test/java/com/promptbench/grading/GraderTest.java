package com.promptbench.grading;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GraderTest {
    @Test
    void 결과를_기대값과_비교하고_누락_오류는_실패로_본다() throws Exception {
        var cases = new ObjectMapper().readTree("""
                [{"args":[1],"expected":2},{"args":[2],"expected":{"x":[1]}},{"args":[3],"expected":true},{"args":[4],"expected":0}]
                """);
        List<CaseResult> r = Grader.grade(cases, List.of(
                new ExecutionOutput(0, true, "2", null, 0.1),
                new ExecutionOutput(1, true, "{\"x\":[1]}", null, 0.1),
                new ExecutionOutput(2, false, null, "시간 초과 (2000ms)", null),
                new ExecutionOutput(3, true, "not-json{", null, 0.1)));
        assertThat(r).extracting(CaseResult::passed).containsExactly(true, true, false, false);
        assertThat(r.get(2).error()).contains("시간 초과");

        List<CaseResult> missing = Grader.grade(cases, List.of());
        assertThat(missing).allMatch(c -> !c.passed());
    }

    @Test
    void HTML_요구사항은_문구_포함으로_채점한다() throws Exception {
        var cases = new ObjectMapper().readTree("""
                [{"args":[{"title":"장바구니"}],"expected":{"mustInclude":["장바구니","커피"],"mustNotInclude":["undefined"]}}]
                """);
        var ok = Grader.grade(cases, List.of(new ExecutionOutput(0, true, "\"<h1>장바구니</h1><li>커피</li>\"", null, 1.0)));
        assertThat(ok.get(0).passed()).isTrue();
        var bad = Grader.grade(cases, List.of(new ExecutionOutput(0, true, "\"<h1>장바구니</h1>\"", null, 1.0)));
        assertThat(bad.get(0).passed()).isFalse();
        assertThat(bad.get(0).error()).contains("커피");
    }
}
