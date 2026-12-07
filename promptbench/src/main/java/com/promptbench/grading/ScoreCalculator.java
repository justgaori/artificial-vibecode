package com.promptbench.grading;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 사이트 과제 점수(100점). 같은 제출이면 같은 점수가 나온다(Gemini 없음).
 * - 화면 통과 40점: 테스트 화면마다 SITE8 통과/실패(ShotCompare.compare) 그대로, 화면 수로 나눈다.
 * - 구간 완성도 20점: 화면마다 머리글·메뉴·본문 위·본문·바닥이 채워짐 1, 허전함 0.5, 없음 0. 평균 × 20.
 * - UI/UX 디자인 40점: 제출 HTML/CSS의 글자 대비·글자 크기·가로 넘침·반응형·색과 간격(항목당 8점, 반점은 4점).
 * 참고 사이트 화면과의 유사도는 점수에 넣지 않는다. 토큰·프롬프트 수도 점수에 넣지 않는다.
 */
public final class ScoreCalculator {
    public static final String VERSION = "SCORE3";
    public static final double SCREEN_MAX = 40;
    public static final double ZONE_MAX = 20;
    static final String[] ZONES = {"머리글", "메뉴", "본문 위", "본문", "바닥"};

    private ScoreCalculator() {}

    public record Screen(String label, boolean passed, BufferedImage image) {}
    public record Part(String name, double points, double max, String reason, List<Part> items) {
        public Part(String name, double points, double max, String reason) {
            this(name, points, max, reason, List.of());
        }
    }
    public record Result(String version, double total, String grade, List<Part> parts) {}

    public static Result score(List<Screen> screens, String html, String css) { return score(screens, html, css, ""); }

    public static Result score(List<Screen> screens, String html, String css, String jsp) {
        List<Part> parts = new ArrayList<>();
        parts.add(screenPart(screens));
        parts.add(zonePart(screens));
        parts.add(UiUxScore.part(html, css, jsp));
        double total = round1(parts.stream().mapToDouble(Part::points).sum());
        return new Result(VERSION, total, grade(total), parts);
    }

    public static String grade(double total) {
        if (total >= 90) return "후보 우수";
        if (total >= 70) return "통과";
        return "보완 필요";
    }

    static Part screenPart(List<Screen> screens) {
        if (screens.isEmpty()) return new Part("화면 통과", 0, SCREEN_MAX, "채점한 화면이 없습니다.");
        List<String> failed = new ArrayList<>();
        for (int i = 0; i < screens.size(); i++) {
            if (!screens.get(i).passed()) failed.add(screens.get(i).label() + "(" + (i + 1) + "번)");
        }
        int passed = screens.size() - failed.size();
        double points = round1(SCREEN_MAX * passed / screens.size());
        String reason = failed.isEmpty() ? screens.size() + "개 화면 모두 통과했습니다."
                : passed + "/" + screens.size() + " 화면 통과. 실패: " + String.join(", ", failed);
        return new Part("화면 통과", points, SCREEN_MAX, reason);
    }

    static Part zonePart(List<Screen> screens) {
        if (screens.isEmpty()) return new Part("구간 완성도", 0, ZONE_MAX, "채점한 화면이 없습니다.");
        double sum = 0;
        Map<String, int[]> counts = new LinkedHashMap<>();
        for (String z : ZONES) counts.put(z, new int[2]);
        for (Screen s : screens) {
            for (String z : ZONES) {
                double credit = s.image() == null ? 0 : zoneCredit(ShotCompare.zoneDetail(s.image(), z));
                sum += credit;
                if (credit == 0.5) counts.get(z)[0]++;
                else if (credit == 0) counts.get(z)[1]++;
            }
        }
        double points = round1(ZONE_MAX * sum / (screens.size() * ZONES.length));
        List<String> notes = new ArrayList<>();
        counts.forEach((z, c) -> {
            if (c[1] > 0) notes.add(z + " 없음 " + c[1] + "화면");
            if (c[0] > 0) notes.add(z + " 허전 " + c[0] + "화면");
        });
        String reason = notes.isEmpty() ? "모든 화면의 다섯 구간이 채워져 있습니다." : String.join(", ", notes);
        return new Part("구간 완성도", points, ZONE_MAX, reason);
    }

    /** SITE8 과 같은 기준: 0.15 미만 없음(0), 0.9 미만 허전(0.5), 그 이상 채워짐(1). */
    static double zoneCredit(double detail) {
        if (detail < 0.15) return 0;
        if (detail < 0.9) return 0.5;
        return 1;
    }

    static double round1(double v) { return Math.round(v * 10) / 10.0; }
}