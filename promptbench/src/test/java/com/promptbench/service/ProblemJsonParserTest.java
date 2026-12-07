package com.promptbench.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProblemJsonParserTest {

    static final String VALID = """
            설명입니다.
            ```json
            {"title":"더하기","description":"두 수를 더한다","functionName":"add",
             "referenceSolution":"function add(a,b){return a+b}",
             "examples":[{"args":[1,2],"expected":3}],
             "tests":[{"args":[0,0],"expected":0},{"args":[-1,1],"expected":0},{"args":[2,2],"expected":4}]}
            ```
            """;

    @Test
    void 코드펜스와_설명이_섞여도_파싱한다() {
        var p = ProblemJsonParser.parse(VALID);
        assertThat(p.functionName()).isEqualTo("add");
        assertThat(p.tests()).hasSize(3);
        assertThat(p.starterCode()).contains("function add");
    }

    @Test
    void 테스트가_부족하거나_함수가_없으면_거부한다() {
        String bad = """
                {"title":"x","description":"y","functionName":"add",
                 "referenceSolution":"function sum(a,b){return a+b}",
                 "examples":[{"args":[1,2],"expected":3}],
                 "tests":[{"args":[0,0],"expected":0}]}
                """;
        assertThatThrownBy(() -> ProblemJsonParser.parse(bad))
                .isInstanceOf(ProblemJsonParser.InvalidProblemException.class)
                .hasMessageContaining("tests")
                .hasMessageContaining("add");
    }

    @Test
    void 구조화출력의_argsJson_expectedJson_형식도_받는다() {
        String structured = """
                {"title":"합","description":"d","functionName":"add","starterCode":"",
                 "referenceSolution":"function add(a,b){return a+b}",
                 "examples":[{"argsJson":"[1,2]","expectedJson":"3"}],
                 "tests":[{"argsJson":"[[1],[2]]","expectedJson":"{\\"x\\":1}"},{"argsJson":"[0,0]","expectedJson":"0"},{"argsJson":"[2,2]","expectedJson":"4"}]}
                """;
        var p = ProblemJsonParser.parse(structured);
        assertThat(p.examples().get(0).get("args").toString()).isEqualTo("[1,2]");
        assertThat(p.tests().get(0).get("expected").get("x").asInt()).isEqualTo(1);
        assertThatThrownBy(() -> ProblemJsonParser.parse(structured.replace("\"[0,0]\"", "\"[0,\"")))
                .isInstanceOf(ProblemJsonParser.InvalidProblemException.class);
    }

    @Test
    void JSON이_없으면_거부한다() {
        assertThatThrownBy(() -> ProblemJsonParser.parse("죄송합니다, 만들 수 없습니다."))
                .isInstanceOf(ProblemJsonParser.InvalidProblemException.class);
    }
}
