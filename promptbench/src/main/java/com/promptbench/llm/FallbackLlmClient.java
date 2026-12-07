package com.promptbench.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 실제 AI 호출이 실패하면(네트워크 끊김, 키 오류, 한도 초과 등) 모의 응답으로 대신한다.
 * 대신한 응답은 simulated=true 로 기록되어 화면에 '모의' 배지가 붙고,
 * 채팅·코칭 답변 앞에는 실패 안내 문구가 붙는다. (시연 중 앱이 멈추지 않게 하기 위함)
 */
public class FallbackLlmClient implements LlmClient {
    private static final Logger log = LoggerFactory.getLogger(FallbackLlmClient.class);
    static final String NOTICE = "⚠ 실제 AI 호출에 실패해 모의 답변으로 대신했습니다. 이 답변의 토큰·비용은 모의 데이터입니다.";

    private final LlmClient real;
    private final MockLlmClient mock;
    private final AtomicInteger fallbacks = new AtomicInteger();
    private volatile String lastReason;

    public FallbackLlmClient(LlmClient real, MockLlmClient mock) {
        this.real = real;
        this.mock = mock;
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        try {
            return real.complete(request);
        } catch (LlmException e) {
            fallbacks.incrementAndGet();
            lastReason = shorten(e.getMessage());
            log.warn("실제 AI 호출 실패 → 모의 응답으로 대체합니다 ({}): {}", request.purpose(), lastReason);
            List<ChatMessage> msgs = new ArrayList<>(request.messages());
            LlmResponse m = mock.complete(new LlmRequest(request.purpose(), msgs, request.context(),
                    null, null, request.sessionKey(), request.jsonSchema()));
            String content = request.purpose() == LlmPurpose.PROBLEM_GENERATION ? m.content() : NOTICE + "\n\n" + m.content();
            return new LlmResponse(content, m.model(), m.promptTokens(), m.completionTokens(), m.latencyMs(), true,
                    null, 0, 0, m.structured());
        }
    }

    private static String shorten(String s) {
        if (s == null) return "알 수 없는 오류";
        s = s.replaceAll("AIza[0-9A-Za-z_\\-]+", "AIza***").replaceAll("sk-or-[0-9A-Za-z_\\-]+", "sk-or-***");
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }

    public int fallbackCount() { return fallbacks.get(); }
    public String lastReason() { return lastReason; }

    @Override
    public String modelName() { return real.modelName(); }

    @Override
    public boolean isMock() { return real.isMock(); }
}
