package com.promptbench.service;

import com.promptbench.domain.Difficulty;

/**
 * 효율 점수 (0~100, 높을수록 좋음).
 *
 * <pre>
 * 점수 = 100 × 통과율 × (0.40·f(토큰) + 0.25·f(시간) + 0.20·f(비용) + 0.15·f(프롬프트 수))
 * f(x, 기준) = 기준 / (기준 + x)      → x=0 이면 1, x=기준 이면 0.5, x=기준×3 이면 0.25
 * </pre>
 * 기준값은 하나다. 토큰 3,000, 시간 20분, 비용 = 3,000 × $1/100만 토큰, 프롬프트 5.
 * 예전에 문제에 저장된 기준 토큰이 있으면 토큰·비용 기준만 그 값을 쓴다.
 * 기준만큼 쓰면 50점, 하나도 안 쓰면(AI 없이 바로 제출) 100점에 가깝다.
 */
public final class EfficiencyCalculator {
    public static final double W_TOKENS = 0.40, W_TIME = 0.25, W_COST = 0.20, W_PROMPTS = 0.15;
    /** 비용 기준을 만들 때 쓰는 기준 단가: 토큰 1개당 USD ($1 / 100만 토큰). */
    public static final double REFERENCE_USD_PER_TOKEN = 1.0 / 1_000_000;

    private EfficiencyCalculator() {}

    public record Baselines(int tokens, long durationMs, double costUsd, int prompts) {}

    public record Breakdown(double score, double passRate, double tokenFactor, double timeFactor, double costFactor,
                            double promptFactor, Baselines baselines, String formula) {}

    public static final String FORMULA =
            "100 × 통과율 × (0.40·f(토큰) + 0.25·f(시간) + 0.20·f(비용) + 0.15·f(프롬프트)), f(x,기준) = 기준/(기준+x)";

    public static double factor(double used, double baseline) {
        if (baseline <= 0) return used <= 0 ? 1.0 : 0.0;
        double x = Math.max(0, used);
        return baseline / (baseline + x);
    }

    public static Baselines baselines(Difficulty ignored, int baselineTokens) {
        int tokens = baselineTokens > 0 ? baselineTokens : baselineFor(null);
        return new Baselines(tokens, 20 * 60_000, tokens * REFERENCE_USD_PER_TOKEN, 5);
    }

    public static Breakdown composite(double passRate, int tokens, long durationMs, double costUsd, int prompts, Baselines b) {
        double p = Math.max(0, Math.min(1, passRate));
        double ft = factor(tokens, b.tokens());
        double fd = factor(durationMs, b.durationMs());
        double fc = factor(costUsd, b.costUsd());
        double fn = factor(prompts, b.prompts());
        double raw = 100.0 * p * (W_TOKENS * ft + W_TIME * fd + W_COST * fc + W_PROMPTS * fn);
        return new Breakdown(round1(raw), p, round3(ft), round3(fd), round3(fc), round3(fn), b, FORMULA);
    }

    private static double round1(double v) { return Math.round(v * 10) / 10.0; }
    private static double round3(double v) { return Math.round(v * 1000) / 1000.0; }

    /**
     * (이전 버전) 토큰만 본 점수 = 100 × 통과율 × min(1, 기준 토큰 / 사용 토큰). 비교·호환용으로 남겨 둔다.
     */
    public static double score(double passRate, int usedTokens, int baselineTokens) {
        if (passRate <= 0) return 0;
        double ratio = usedTokens <= 0 ? 1.0 : Math.min(1.0, (double) baselineTokens / usedTokens);
        return Math.round(100.0 * passRate * ratio * 10) / 10.0;
    }

    public static int baselineFor(Difficulty ignored) {
        return 3000;
    }
}
