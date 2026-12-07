package com.promptbench.web;

import com.promptbench.config.PromptBenchProperties;
import com.promptbench.llm.LlmClient;
import com.promptbench.service.PricingService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class ConfigController {
    private final LlmClient llm;
    private final PricingService pricing;
    private final PromptBenchProperties props;

    public ConfigController(LlmClient llm, PricingService pricing, PromptBenchProperties props) {
        this.llm = llm;
        this.pricing = pricing;
        this.props = props;
    }

    @GetMapping("/api/config")
    public Map<String, Object> config() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("mock", llm.isMock());
        m.put("model", llm.modelName());
        m.put("provider", llm.isMock() ? "mock" : props.getLlm().resolvedProvider());
        m.put("startupNotice", props.getLlm().getStartupNotice());
        if (llm instanceof com.promptbench.llm.FallbackLlmClient f) {
            m.put("fallbackCount", f.fallbackCount());
            m.put("fallbackReason", f.lastReason());
        }
        m.put("dataLabel", llm.isMock() ? "모의 데이터" : "실측 데이터(API usage)");
        PromptBenchProperties.Price p = pricing.priceOf(llm.modelName()).orElse(null);
        m.put("priceRegistered", p != null);
        m.put("inputPerMillionUsd", p == null ? 0 : p.getInputPerMillion());
        m.put("outputPerMillionUsd", p == null ? 0 : p.getOutputPerMillion());
        return m;
    }
}
