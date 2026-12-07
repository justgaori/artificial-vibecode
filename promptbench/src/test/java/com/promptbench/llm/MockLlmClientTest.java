package com.promptbench.llm;

import com.promptbench.config.PromptBenchProperties;
import com.promptbench.service.ProblemJsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MockLlmClientTest {

    private MockLlmClient client() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setMockDelayMs(0);
        return new MockLlmClient(p);
    }

    @Test
    void 모의문제는_3개_이상이고_모두_파싱된다() {
        MockLlmClient c = client();
        assertThat(c.cannedProblems()).hasSizeGreaterThanOrEqualTo(3);
        for (int seq = 0; seq < c.cannedProblems().size(); seq++) {
            LlmResponse r = c.complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION, List.of(ChatMessage.user("x")),
                    Map.of("difficulty", "EASY", "category", "없는분야", "seq", String.valueOf(seq))));
            assertThat(ProblemJsonParser.parse(r.content()).tests().size()).isGreaterThanOrEqualTo(3);
            assertThat(r.simulated()).isTrue();
        }
    }

    @Test
    void 같은_입력이면_같은_응답과_토큰을_돌려준다() {
        MockLlmClient c = client();
        LlmRequest req = new LlmRequest(LlmPurpose.ASSISTANT_CHAT,
                List.of(ChatMessage.system("sys"), ChatMessage.user("힌트 주세요")),
                Map.of("functionName", "isPalindrome", "problemTitle", "회문", "turn", "1"));
        LlmResponse a = c.complete(req), b = c.complete(req);
        assertThat(a.content()).isEqualTo(b.content()).startsWith("[모의 응답]").contains("toLowerCase");
        assertThat(a.promptTokens()).isEqualTo(b.promptTokens()).isPositive();
        assertThat(a.completionTokens()).isEqualTo(MockLlmClient.estimateTokens(a.content()));
        assertThat(a.model()).isEqualTo("mock/promptbench-sim");
    }

    @Test
    void 코드를_요청하면_참조_해답을_준다() {
        LlmResponse r = client().complete(new LlmRequest(LlmPurpose.ASSISTANT_CHAT, List.of(ChatMessage.user("코드 보여줘")),
                Map.of("functionName", "compress", "problemTitle", "런 렝스 압축", "turn", "1")));
        assertThat(r.content()).contains("function compress").contains("```javascript");
    }
}
