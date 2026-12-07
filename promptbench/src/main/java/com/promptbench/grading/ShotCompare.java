package com.promptbench.grading;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** 머리글·메뉴·본문이 완전히 비었는지만 실패로 본다. 본문 위·바닥과 허전한 구간은 피드백만 한다. 참고 사이트의 상품 사진은 세지 않는다. */
public final class ShotCompare {
    private ShotCompare() {}

    public record Review(boolean passed, String text) {}

    /** required 가 true 이면 이 구간이 완전히 비었을 때만 실패. 본문은 본문 위를 포함한 넓은 구간이다. */
    private record Band(String name, double from, double to, boolean required) {}

    private static final Band[] BANDS = {
            new Band("머리글", 0, 0.14, true),
            new Band("메뉴", 0.14, 0.24, true),
            new Band("본문 위", 0.24, 0.48, false),
            new Band("본문", 0.24, 0.82, true),
            new Band("바닥", 0.82, 1, false)
    };

    public static Review compare(BufferedImage mine, BufferedImage ref) {
        if (mine == null) return new Review(false, "스크린샷이 없어 비교하지 못했습니다.");
        List<String> gone = new ArrayList<>();
        List<String> thin = new ArrayList<>();
        for (Band band : BANDS) {
            // 본문은 위·아래 어느 쪽에만 있어도 있는 것으로 본다. 넓은 구간 평균을 내면 짧은 글이 희석된다.
            double mineDetail = "본문".equals(band.name)
                    ? Math.max(detail(mine, 0.24, 0.48), detail(mine, 0.48, 0.82))
                    : detail(mine, band.from, band.to);
            if (mineDetail < 0.15) {
                if (band.required) gone.add(band.name);
                else if (!thin.contains(band.name)) thin.add(band.name);
            } else if (mineDetail < 0.9) {
                if (!thin.contains(band.name)) thin.add(band.name);
            }
        }
        StringBuilder text = new StringBuilder();
        if (gone.isEmpty() && thin.isEmpty()) {
            text.append("상품 사진은 보지 않았습니다. 머리글·메뉴·본문에 글자와 색 구분이 있습니다.");
        } else {
            text.append("상품 사진은 보지 않았습니다. ");
            if (!gone.isEmpty()) text.append("없는 부분: ").append(String.join(", ", gone)).append(" 구간에 글자와 색 구분이 거의 없습니다. ");
            if (!thin.isEmpty()) text.append("부족한 부분: ").append(String.join(", ", thin)).append(" 구간은 글자가 적어 허전합니다.");
        }
        return new Review(gone.isEmpty(), text.toString().trim());
    }

    /** 점수용: 구간 이름별 밀도. 본문은 채점과 같이 본문 위·아래 중 큰 값. */
    public static double zoneDetail(BufferedImage image, String zone) {
        for (Band band : BANDS) {
            if (!band.name.equals(zone)) continue;
            return "본문".equals(zone) ? Math.max(detail(image, 0.24, 0.48), detail(image, 0.48, 0.82))
                    : detail(image, band.from, band.to);
        }
        throw new IllegalArgumentException("없는 구간: " + zone);
    }

    /**
     * 유사도용 밀도: detail 과 같지만 가로 16칸 묶음 안에 색(채널당 3비트)이 7가지 이상 섞이면 사진으로 보고 세지 않는다.
     */
    static double textDensity(BufferedImage image, double from, double to) {
        int y0 = Math.max(0, (int) (image.getHeight() * from));
        int y1 = Math.min(image.getHeight() - 1, (int) (image.getHeight() * to));
        if (y1 <= y0) return 0;
        int stepX = Math.max(1, image.getWidth() / 400);
        int stepY = Math.max(1, (y1 - y0) / 24);
        int window = 16;
        int n = 0;
        int hits = 0;
        for (int y = y0; y < y1; y += stepY) {
            for (int x0 = 0; x0 + stepX * window < image.getWidth(); x0 += stepX * window) {
                java.util.Set<Integer> colors = new java.util.HashSet<>();
                int wHits = 0;
                for (int k = 0; k < window; k++) {
                    int x = x0 + k * stepX;
                    int rgb = image.getRGB(x, y);
                    colors.add(((rgb >> 21) & 7) << 6 | ((rgb >> 13) & 7) << 3 | ((rgb >> 5) & 7));
                    if (Math.abs(lum(rgb) - lum(image.getRGB(x + stepX, y))) > 24) wHits++;
                }
                if (colors.size() >= 7) continue;
                hits += wHits;
                n += window;
            }
        }
        return n == 0 ? 0 : (hits * 100.0) / n;
    }

    /** 이웃 픽셀 차이. 글자와 색 경계가 많을수록 크다. */
    static double detail(BufferedImage image, double from, double to) {
        int y0 = Math.max(0, (int) (image.getHeight() * from));
        int y1 = Math.min(image.getHeight() - 1, (int) (image.getHeight() * to));
        if (y1 <= y0) return 0;
        int stepX = Math.max(1, image.getWidth() / 400);
        int stepY = Math.max(1, (y1 - y0) / 24);
        int n = 0;
        int hits = 0;
        for (int y = y0; y < y1; y += stepY) {
            for (int x = 0; x < image.getWidth() - stepX; x += stepX) {
                int jump = Math.abs(lum(image.getRGB(x, y)) - lum(image.getRGB(x + stepX, y)));
                if (jump > 24) hits++;
                n++;
            }
        }
        return n == 0 ? 0 : (hits * 100.0) / n;
    }

    private static int lum(int rgb) {
        int r = (rgb >> 16) & 0xff;
        int g = (rgb >> 8) & 0xff;
        int b = rgb & 0xff;
        return (r * 3 + g * 6 + b) / 10;
    }
}
