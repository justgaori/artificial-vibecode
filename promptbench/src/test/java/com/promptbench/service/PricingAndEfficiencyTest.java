package com.promptbench.service;

import com.promptbench.config.PromptBenchProperties;
import com.promptbench.domain.Difficulty;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PricingAndEfficiencyTest {

    @Test
    void 비용은_토큰과_단가표로_계산한다() {
        PromptBenchProperties props = new PromptBenchProperties();
        props.getPricing().put("openai/gpt-4o-mini", new PromptBenchProperties.Price(0.15, 0.60));
        PricingService pricing = new PricingService(props);
        assertThat(pricing.cost("openai/gpt-4o-mini", 1_000_000, 500_000)).isCloseTo(0.45, within(1e-12));
        assertThat(pricing.cost("some/model:free", 1000, 1000)).isZero();
        assertThat(pricing.isRegistered("some/model:free")).isTrue();
        assertThat(pricing.isRegistered("unknown/model")).isFalse();
        assertThat(pricing.cost("unknown/model", 1000, 1000)).isZero();
    }

    @Test
    void 효율점수는_기준토큰_이하면_통과율에_비례하고_초과하면_줄어든다() {
        assertThat(EfficiencyCalculator.score(1.0, 1000, 2000)).isEqualTo(100.0);
        assertThat(EfficiencyCalculator.score(1.0, 4000, 2000)).isEqualTo(50.0);
        assertThat(EfficiencyCalculator.score(0.5, 0, 2000)).isEqualTo(50.0);
        assertThat(EfficiencyCalculator.score(0.0, 10, 2000)).isZero();
        assertThat(EfficiencyCalculator.baselineFor(Difficulty.HARD)).isEqualTo(3000);
    }
}
