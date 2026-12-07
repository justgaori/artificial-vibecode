package com.promptbench.service;

import com.promptbench.config.PromptBenchProperties;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * 비용 = prompt_tokens × 입력 단가 + completion_tokens × 출력 단가 (단가는 100만 토큰당 USD).
 * 단가 우선순위: application.properties 의 promptbench.pricing → models.json 카탈로그 → ':free' 모델은 0.
 * 실제 모드에서 OpenRouter 가 usage.cost 를 주면 그 값을 우선 쓴다(SessionService).
 */
@Service
public class PricingService {
    private final PromptBenchProperties props;
    private final ModelCatalog catalog;

    @org.springframework.beans.factory.annotation.Autowired
    public PricingService(PromptBenchProperties props, ModelCatalog catalog) {
        this.props = props;
        this.catalog = catalog;
    }

    public PricingService(PromptBenchProperties props) { this(props, null); }

    public Optional<PromptBenchProperties.Price> priceOf(String model) {
        if (model == null) return Optional.empty();
        PromptBenchProperties.Price p = props.getPricing().get(model);
        if (p == null && catalog != null) {
            p = catalog.find(model).map(m -> new PromptBenchProperties.Price(m.inputPerMillion(), m.outputPerMillion())).orElse(null);
        }
        if (p == null && model.endsWith(":free")) p = new PromptBenchProperties.Price(0, 0);
        return Optional.ofNullable(p);
    }

    public boolean isRegistered(String model) { return priceOf(model).isPresent(); }

    public double cost(String model, int promptTokens, int completionTokens) {
        return priceOf(model)
                .map(p -> (promptTokens * p.getInputPerMillion() + completionTokens * p.getOutputPerMillion()) / 1_000_000d)
                .orElse(0d);
    }
}
