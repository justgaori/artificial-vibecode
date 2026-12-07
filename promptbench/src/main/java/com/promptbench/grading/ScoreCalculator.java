package com.promptbench.grading;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 사이트 과제 점수(100점). 서버 재채점 스크린샷만으로 계산하며 같은 화면이면 같은 점수가 나온다.
 * - 화면 통과 60점: 테스트 화면마다 SITE8 통과/실패(ShotCompare.compare) 그대로, 화면 수로 나눈다.
 * - 구간 완성도 25점: 화면마다 머리글·메뉴·본문 위·본문·바닥이 채워짐 1, 허전함 0.5, 없음 0. 평균 × 25.
 * - 참고 배치 유사도 15점: 홈 화면만. 다섯 구간의 글자·색 경계 밀도를 가장 빽빽한 구간 = 1 로 맞춘 뒤
 *   참고 사이트와의 평균 절대 차이를 1 에서 뺀다. 색이 많이 섞인 칸(사진)은 세지 않는다.
 *   홈 화면이 거의 비어 있으면(모든 구간 밀도 0.15 미만) 그 화면의 유사도는 0 이다(빈 화면이 분포만으로 점수를 받지 않게).
 * 토큰·프롬프트 수는 점수에 넣지 않는다(측정값으로만 보여 준다).
 */
public final class ScoreCalculator {
    public static final String VERSION = "SCORE1";
    static final String[] ZONES = {"머리글", "메뉴", "본문 위", "본문", "바닥"};
    /** 유사도용 겹치지 않는 다섯 구간. */
    static final double[][] PROFILE_BANDS = {{0, 0.14}, {0.14, 0.24}, {0.24, 0.48}, {0.48, 0.82}, {0.82, 1}};
    static final String[] PROFILE_NAMES = {"머리글", "메뉴", "본문 위", "본문 아래", "바닥"};

    private ScoreCalculator() {}

    public record Screen(String label, boolean passed, BufferedImage image) {}
    public record Part(String name, double points, double max, String reason) {}
    public record Result(String version, double total, String grade, List<Part> parts, String refLabel) {}

    public static Result score(List<Screen> screens, BufferedImage ref, String refLabel) {
        List<Part> parts = new ArrayList<>();
        parts.add(screenPart(screens));
        parts.add(zonePart(screens));
        parts.add(similarityPart(screens, ref, refLabel));
        double total = round1(parts.stream().mapToDouble(Part::points).sum());
        return new Result(VERSION, total, grade(total), parts, refLabel);
    }

    public static String grade(double total) {
        if (total >= 90) return "후보 우수";
        if (total >= 70) return "통과";
        return "보완 필요";
    }

    static Part screenPart(List<Screen> screens) {
        if (screens.isEmpty()) return new Part("화면 통과", 0, 60, "채점한 화면이 없습니다.");
        List<String> failed = new ArrayList<>();
        for (int i = 0; i < screens.size(); i++) {
            if (!screens.get(i).passed()) failed.add(screens.get(i).label() + "(" + (i + 1) + "번)");
        }
        int passed = screens.size() - failed.size();
        double points = round1(60.0 * passed / screens.size());
        String reason = failed.isEmpty() ? screens.size() + "개 화면 모두 통과했습니다."
                : passed + "/" + screens.size() + " 화면 통과. 실패: " + String.join(", ", failed);
        return new Part("화면 통과", points, 60, reason);
    }

    static Part zonePart(List<Screen> screens) {
        if (screens.isEmpty()) return new Part("구간 완성도", 0, 25, "채점한 화면이 없습니다.");
        double sum = 0;
        Map<String, int[]> counts = new LinkedHashMap<>(); // [허전, 없음]
        for (String z : ZONES) counts.put(z, new int[2]);
        for (Screen s : screens) {
            for (String z : ZONES) {
                double credit = s.image() == null ? 0 : zoneCredit(ShotCompare.zoneDetail(s.image(), z));
                sum += credit;
                if (credit == 0.5) counts.get(z)[0]++;
                else if (credit == 0) counts.get(z)[1]++;
            }
        }
        double points = round1(25.0 * sum / (screens.size() * ZONES.length));
        List<String> notes = new ArrayList<>();
        counts.forEach((z, c) -> {
            if (c[1] > 0) notes.add(z + " 없음 " + c[1] + "화면");
            if (c[0] > 0) notes.add(z + " 허전 " + c[0] + "화면");
        });
        String reason = notes.isEmpty() ? "모든 화면의 다섯 구간이 채워져 있습니다." : String.join(", ", notes);
        return new Part("구간 완성도", points, 25, reason);
    }

    /** SITE8 과 같은 기준: 0.15 미만 없음(0), 0.9 미만 허전(0.5), 그 이상 채워짐(1). */
    static double zoneCredit(double detail) {
        if (detail < 0.15) return 0;
        if (detail < 0.9) return 0.5;
        return 1;
    }

    static Part similarityPart(List<Screen> screens, BufferedImage ref, String refLabel) {
        String source = refLabel == null || refLabel.isBlank() ? "출처 기록 없음" : refLabel;
        if (ref == null) return new Part("참고 배치 유사도", 0, 15, "참고 사이트 화면이 없어 0점입니다(" + source + ").");
        List<BufferedImage> homes = new ArrayList<>();
        for (Screen s : screens) if ("home".equals(s.label()) && s.image() != null) homes.add(s.image());
        if (homes.isEmpty()) return new Part("참고 배치 유사도", 0, 15, "홈 화면 스크린샷이 없어 0점입니다.");
        double[] r = profile(ref);
        double simSum = 0;
        int emptyHomes = 0;
        double[] diff = new double[PROFILE_BANDS.length];
        for (BufferedImage img : homes) {
            if (rawMax(img) < 0.15) {
                emptyHomes++;
                for (int i = 0; i < diff.length; i++) diff[i] += 1;
                continue;
            }
            double[] m = profile(img);
            double d = 0;
            for (int i = 0; i < m.length; i++) {
                double a = Math.abs(m[i] - r[i]);
                d += a;
                diff[i] += a;
            }
            simSum += 1 - d / m.length;
        }
        double sim = simSum / homes.size();
        int worst = 0;
        for (int i = 1; i < diff.length; i++) if (diff[i] > diff[worst]) worst = i;
        double points = round1(15 * sim);
        String reason = String.format(Locale.ROOT, "홈 화면 %d장의 구간 밀도 분포가 참고 사이트와 %.0f%% 비슷합니다. 가장 다른 구간: %s. 참고 화면: %s. 사진 칸은 세지 않았습니다.",
                homes.size(), sim * 100, PROFILE_NAMES[worst], source)
                + (emptyHomes > 0 ? " 거의 빈 홈 화면 " + emptyHomes + "장은 0으로 셌습니다." : "");
        return new Part("참고 배치 유사도", points, 15, reason);
    }

    /** 다섯 구간 밀도를 가장 큰 값 = 1 로 맞춘 분포. 모두 0 이면 0 벡터. */
    static double[] profile(BufferedImage img) {
        double[] v = new double[PROFILE_BANDS.length];
        double max = 0;
        for (int i = 0; i < v.length; i++) {
            v[i] = ShotCompare.textDensity(img, PROFILE_BANDS[i][0], PROFILE_BANDS[i][1]);
            max = Math.max(max, v[i]);
        }
        if (max > 0) for (int i = 0; i < v.length; i++) v[i] /= max;
        return v;
    }

    static double rawMax(BufferedImage img) {
        double max = 0;
        for (double[] b : PROFILE_BANDS) max = Math.max(max, ShotCompare.textDensity(img, b[0], b[1]));
        return max;
    }

    static double round1(double v) { return Math.round(v * 10) / 10.0; }
}