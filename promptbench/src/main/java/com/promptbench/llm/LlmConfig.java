package com.promptbench.llm;

import com.promptbench.config.PromptBenchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class LlmConfig {
    private static final Logger log = LoggerFactory.getLogger(LlmConfig.class);

    @Bean
    public LlmClient llmClient(PromptBenchProperties props, RestClient.Builder builder,
                               com.promptbench.service.ModelCatalog catalog) {
        props.getLlm().applyProvider();
        String provider = props.getLlm().resolvedProvider();
        if (!props.getLlm().isMock() && props.getLlm().isStartupCheck() && !reachable(props.getLlm().getBaseUrl())) {
            props.getLlm().setMode("mock");
            props.getLlm().setStartupNotice("AI 서버(" + host(props.getLlm().getBaseUrl()) + ")에 접속할 수 없어 모의 모드로 시작했습니다. 인터넷 연결을 확인한 뒤 앱을 다시 켜면 실제 AI 를 씁니다.");
            log.warn(props.getLlm().getStartupNotice());
        }
        // 모의 모드는 예전처럼 OpenRouter 모델 목록을 쓴다.
        catalog.setActiveProvider(props.getLlm().isMock() ? "openrouter" : provider);
        if (props.getLlm().isMock()) {
            log.warn("OPENROUTER_API_KEY 가 없어 모의(Mock) LLM 모드로 실행합니다. 토큰/비용은 모의 데이터입니다.");
            return new MockLlmClient(props.getLlm());
        }
        if ("gemini".equals(provider)) {
            log.info("Gemini 모드로 실행합니다 (OpenAI 호환 엔드포인트). 채팅 {}, 문제 생성 {}, 코칭 {}",
                    props.getLlm().getModel(), props.getLlm().getGenerationModel(), props.getLlm().getCoachModel());
            return wrap(new OpenRouterClient(builder, props.getLlm(), true, true), props);
        }
        log.info("OpenRouter 모드로 실행합니다. 모델: {}", props.getLlm().getModel());
        return wrap(new OpenRouterClient(builder, props.getLlm()), props);
    }

    private static LlmClient wrap(LlmClient real, PromptBenchProperties props) {
        return props.getLlm().isFallbackToMock() ? new FallbackLlmClient(real, new MockLlmClient(props.getLlm())) : real;
    }

    static String host(String baseUrl) {
        try { return java.net.URI.create(baseUrl).getHost(); } catch (Exception e) { return String.valueOf(baseUrl); }
    }

    /** AI 서버의 443 포트에 3초 안에 TCP 연결이 되는지만 확인한다 (키는 보내지 않음). */
    static boolean reachable(String baseUrl) {
        String h = host(baseUrl);
        if (h == null) return false;
        try (java.net.Socket sock = new java.net.Socket()) {
            int port = baseUrl.startsWith("http://") ? 80 : 443;
            sock.connect(new java.net.InetSocketAddress(h, port), 3000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
