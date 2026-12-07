package com.promptbench.service;

import com.promptbench.domain.Difficulty;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EfficiencyCalculatorTest {
    private final EfficiencyCalculator.Baselines easy = EfficiencyCalculator.baselines(Difficulty.EASY, 0);

    @Test
    void 기준값은_난이도별로_정해진다() {
        assertThat(easy.tokens()).isEqualTo(3000);
        assertThat(easy.durationMs()).isEqualTo(1_200_000);
        assertThat(easy.costUsd()).isCloseTo(0.003, within(1e-12));
        assertThat(easy.prompts()).isEqualTo(5);
        EfficiencyCalculator.Baselines stored = EfficiencyCalculator.baselines(Difficulty.HARD, 5000);
        assertThat(stored.tokens()).isEqualTo(5000);
        assertThat(stored.durationMs()).isEqualTo(1_200_000);
        assertThat(stored.prompts()).isEqualTo(5);
    }

    @Test
    void factor_는_0이면_1_기준이면_절반() {
        assertThat(EfficiencyCalculator.factor(0, 100)).isEqualTo(1.0);
        assertThat(EfficiencyCalculator.factor(100, 100)).isEqualTo(0.5);
        assertThat(EfficiencyCalculator.factor(300, 100)).isEqualTo(0.25);
        assertThat(EfficiencyCalculator.factor(-5, 100)).isEqualTo(1.0);
    }

    @Test
    void 모든_항목이_기준과_같으면_50점() {
        var b = EfficiencyCalculator.composite(1.0, 3000, 1_200_000, 0.003, 5, easy);
        assertThat(b.score()).isEqualTo(50.0);
    }

    @Test
    void 아무것도_안_쓰고_바로_맞히면_100점() {
        assertThat(EfficiencyCalculator.composite(1.0, 0, 0, 0, 0, easy).score()).isEqualTo(100.0);
    }

    @Test
    void 통과율에_비례하고_0이면_0점() {
        assertThat(EfficiencyCalculator.composite(0.5, 3000, 1_200_000, 0.003, 5, easy).score()).isEqualTo(25.0);
        assertThat(EfficiencyCalculator.composite(0.0, 0, 0, 0, 0, easy).score()).isZero();
    }

    @Test
    void 가중치대로_계산된다() {
        // 토큰 기준의 3배(0.25), 시간 0(1), 비용 0(1), 프롬프트 기준(0.5)
        // 100 × (0.40×0.25 + 0.25×1 + 0.20×1 + 0.15×0.5) = 62.5
        var b = EfficiencyCalculator.composite(1.0, 9000, 0, 0, 5, easy);
        assertThat(b.score()).isEqualTo(62.5);
        assertThat(b.tokenFactor()).isEqualTo(0.25);
        assertThat(b.promptFactor()).isEqualTo(0.5);
        assertThat(EfficiencyCalculator.W_TOKENS + EfficiencyCalculator.W_TIME + EfficiencyCalculator.W_COST
                + EfficiencyCalculator.W_PROMPTS).isCloseTo(1.0, within(1e-12));
    }

    @Test
    void 더_적게_쓰면_점수가_오른다() {
        double more = EfficiencyCalculator.composite(1.0, 4000, 900_000, 0.004, 6, easy).score();
        double less = EfficiencyCalculator.composite(1.0, 1000, 300_000, 0.001, 2, easy).score();
        assertThat(less).isGreaterThan(more);
    }
}
