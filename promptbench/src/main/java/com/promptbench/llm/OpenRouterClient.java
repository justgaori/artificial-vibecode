package com.promptbench.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.config.PromptBenchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenRouter(OpenAI 호환) Chat Completions 클라이언트.
 * - 토큰 수는 응답의 usage.prompt_tokens / usage.completion_tokens 를 그대로 사용한다(추정하지 않음).
 * - usage.cost(실제 청구 크레딧), cached_tokens, reasoning_tokens 도 읽는다. (OpenRouter 는 usage 를 항상 포함해 돌려준다)
 * - jsonSchema 가 있으면 response_format: json_schema(strict) 로 요청하고, 거부(4xx)되면 스키마 없이 한 번 더 시도한다.
 * - sessionKey 가 있으면 session_id 를 보내 같은 세션의 요청이 같은 공급자로 가도록 한다(프롬프트 캐시 적중률↑).
 */
public class OpenRouterClient implements LlmClient {
    private static final Logger log = LoggerFactory.getLogger(OpenRouterClient.class);

    private final RestClient restClient;
    private final PromptBenchProperties.Llm props;
    /** true 면 Google Gemini 의 OpenAI 호환 엔드포인트: OpenRouter 전용 파라미터(provider, session_id, reasoning 객체)를 보내지 않는다. */
    private final boolean gemini;
    private final String label;

    public OpenRouterClient(RestClient.Builder builder, PromptBenchProperties.Llm props) {
        this(builder, props, true);
    }

    public OpenRouterClient(RestClient.Builder builder, PromptBenchProperties.Llm props, boolean configureTimeouts) {
        this(builder, props, configureTimeouts, false);
    }

    public OpenRouterClient(RestClient.Builder builder, PromptBenchProperties.Llm props, boolean configureTimeouts, boolean gemini) {
        this.props = props;
        this.gemini = gemini;
        this.label = gemini ? "Gemini" : "OpenRouter";
        if (configureTimeouts) {
            SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
            f.setConnectTimeout(10_000);
            f.setReadTimeout(props.getTimeoutSeconds() * 1000);
            builder = builder.requestFactory(f);
        }
        builder = builder.baseUrl(props.getBaseUrl())
                .defaultHeader("Authorization", "Bearer " + props.getApiKey());
        if (!gemini) {
            builder = builder.defaultHeader("HTTP-Referer", "http://localhost:8080").defaultHeader("X-Title", "PromptBench");
        }
        this.restClient = builder.build();
    }

    @Override
    public LlmResponse complete(LlmRequest request) {
        String model = request.model() == null || request.model().isBlank() ? props.getModel() : request.model();
        boolean wantStructured = request.jsonSchema() != null;
        long t0 = System.nanoTime();
        JsonNode json;
        boolean[] structuredOut = {wantStructured};
        try {
            json = callWithSchemaFallback(request, model, wantStructured, structuredOut);
        } catch (LlmException e) {
            String fb = gemini ? props.getGeminiFallbackModel() : null;
            if (fb == null || fb.isBlank() || fb.equals(model) || !isTransient(e.getCause())) throw e;
            log.warn("{} 모델 {} 이(가) 일시적으로 응답하지 않아 대체 모델 {} 로 다시 시도합니다: {}", label, model, fb, shortReason(e.getCause()));
            model = fb;
            structuredOut[0] = wantStructured;
            json = callWithSchemaFallback(request, model, wantStructured, structuredOut);
        }
        boolean structured = structuredOut[0];
        long latency = (System.nanoTime() - t0) / 1_000_000;
        if (json == null) throw new LlmException(label + " 응답이 비어 있습니다.");
        if (json.has("error")) {
            throw new LlmException(label + " 오류: " + json.path("error").path("message").asText(json.path("error").toString()));
        }
        JsonNode choices = json.path("choices");
        if (!choices.isArray() || choices.isEmpty()) throw new LlmException(label + " 응답에 choices 가 없습니다.");
        String content = choices.get(0).path("message").path("content").asText("");
        JsonNode usage = json.path("usage");
        int pt = usage.path("prompt_tokens").asInt(0);
        int ct = usage.path("completion_tokens").asInt(0);
        Double cost = usage.path("cost").isNumber() ? usage.path("cost").asDouble() : null;
        int cached = usage.path("prompt_tokens_details").path("cached_tokens").asInt(0);
        int reasoning = usage.path("completion_tokens_details").path("reasoning_tokens").asInt(0);
        // Gemini: total_tokens 가 prompt+completion 보다 크면 그 차이는 생각(thinking) 토큰(출력 단가로 과금) → 출력 토큰에 더한다.
        int total = usage.path("total_tokens").asInt(0);
        if (gemini && total > pt + ct) {
            int thinking = total - pt - ct;
            reasoning = Math.max(reasoning, thinking);
            ct += thinking;
        }
        // Gemini 는 응답 model 값 형식이 다를 수 있어(예: models/...) 단가표 조회를 위해 실제 요청한 모델 ID 를 기록한다.
        String respModel = gemini ? model : json.path("model").asText(model);
        return new LlmResponse(content, respModel, pt, ct, latency, false, cost, cached, reasoning, structured);
    }

    private JsonNode callWithSchemaFallback(LlmRequest request, String model, boolean wantStructured, boolean[] structuredOut) {
        try {
            return post(buildBody(request, model, wantStructured));
        } catch (HttpClientErrorException e) {
            if (!wantStructured || e.getStatusCode().value() == 429) {
                throw new LlmException(label + " 호출 실패: " + e.getStatusCode() + " " + e.getResponseBodyAsString(), e);
            }
            log.warn("structured outputs 요청이 거부되어 스키마 없이 다시 시도합니다: {}", e.getStatusCode());
            structuredOut[0] = false;
            try {
                return post(buildBody(request, model, false));
            } catch (RestClientException e2) {
                throw new LlmException(label + " 호출 실패: " + e2.getMessage(), e2);
            }
        } catch (RestClientException e) {
            throw new LlmException(label + " 호출 실패: " + e.getMessage(), e);
        }
    }

    /** 과부하(5xx)·요청 한도(429)·시간 초과/연결 오류처럼 다른 모델로 재시도할 만한 오류인지. */
    static boolean isTransient(Throwable t) {
        if (t instanceof org.springframework.web.client.HttpServerErrorException) return true;
        if (t instanceof HttpClientErrorException h) return h.getStatusCode().value() == 429;
        // 시간 초과·연결 오류, 응답 본문을 다 못 받은 경우(Error while extracting response) 등 4xx 가 아닌 오류
        return t instanceof org.springframework.web.client.RestClientException;
    }

    private static String shortReason(Throwable t) {
        if (t instanceof org.springframework.web.client.HttpStatusCodeException h) return String.valueOf(h.getStatusCode().value());
        return t == null ? "?" : t.getClass().getSimpleName();
    }

    private JsonNode post(Map<String, Object> body) {
        return restClient.post()
                .uri("/chat/completions")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class);
    }

    Map<String, Object> buildBody(LlmRequest request, String model, boolean structured) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", request.messages().stream()
                .map(m -> Map.of("role", m.role(), "content", m.content())).toList());
        body.put("max_tokens", props.getMaxTokens());
        if (request.purpose() == LlmPurpose.PROBLEM_GENERATION) body.put("temperature", 0.4);
        if (request.reasoningEffort() != null && !request.reasoningEffort().isBlank()) {
            if (gemini) {
                // Gemini 3 이상은 생각을 끌 수 없어(문서) none 은 보내지 않고 모델 기본값을 쓴다.
                if (!"none".equals(request.reasoningEffort())) body.put("reasoning_effort", request.reasoningEffort());
            } else {
                body.put("reasoning", Map.of("effort", request.reasoningEffort()));
            }
        }
        if (!gemini && request.sessionKey() != null && !request.sessionKey().isBlank()) {
            body.put("session_id", request.sessionKey());
        }
        if (structured) {
            body.put("response_format", Map.of("type", "json_schema",
                    "json_schema", Map.of("name", "promptbench_problem", "strict", true, "schema", request.jsonSchema())));
            if (!gemini) body.put("provider", Map.of("require_parameters", true));
        }
        return body;
    }

    @Override
    public String modelName() { return props.getModel(); }

    @Override
    public boolean isMock() { return false; }
}
