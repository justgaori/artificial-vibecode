package com.promptbench.llm;

import com.promptbench.config.PromptBenchProperties;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FallbackLlmClientTest {
    private static LlmClient failing() {
        return new LlmClient() {
            public LlmResponse complete(LlmRequest r) { throw new LlmException("Gemini 호출 실패: 503 key=AIza" + "y".repeat(35)); }
            public String modelName() { return "gemini-3.5-flash-lite"; }
            public boolean isMock() { return false; }
        };
    }

    @Test
    void 실제_호출이_실패하면_모의_응답에_표시를_붙이고_키는_가린다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setMockDelayMs(0);
        FallbackLlmClient c = new FallbackLlmClient(failing(), new MockLlmClient(p));
        LlmResponse r = c.complete(new LlmRequest(LlmPurpose.ASSISTANT_CHAT, List.of(ChatMessage.user("힌트")), Map.of()));
        assertThat(r.simulated()).isTrue();
        assertThat(r.content()).startsWith("⚠ 실제 AI 호출에 실패해");
        assertThat(r.model()).isEqualTo(p.getMockModel());
        assertThat(c.fallbackCount()).isEqualTo(1);
        assertThat(c.lastReason()).contains("AIza***").doesNotContain("yyyy");
        assertThat(c.isMock()).isFalse();
    }

    @Test
    void 문제_생성은_JSON_그대로_모의_문제를_돌려준다() {
        PromptBenchProperties.Llm p = new PromptBenchProperties.Llm();
        p.setMockDelayMs(0);
        FallbackLlmClient c = new FallbackLlmClient(failing(), new MockLlmClient(p));
        LlmResponse r = c.complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION, List.of(ChatMessage.user("문제")),
                Map.of("category", "문자열", "difficulty", "EASY", "seq", "0")));
        assertThat(r.simulated()).isTrue();
        assertThat(r.content()).doesNotContain("⚠").contains("\"functionName\"");
    }

    @Test
    void 접속_확인은_닫힌_포트면_false() {
        assertThat(LlmConfig.reachable("https://127.0.0.1:1/v1")).isFalse();
        assertThat(LlmConfig.host("https://generativelanguage.googleapis.com/v1beta/openai")).isEqualTo("generativelanguage.googleapis.com");
    }
}
