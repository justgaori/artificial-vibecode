package com.promptbench.grading;

import com.promptbench.grading.StyleEngine.Rgba;
import com.promptbench.grading.StyleEngine.St;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * UI/UX 디자인 40점. 제출 HTML/CSS/JSP를 DOM 으로 읽고(StyleEngine) 요소마다 계산된 색·크기·너비로 판단한다. Gemini 없음.
 * 같은 코드면 같은 점수가 나온다. 참고 사이트와의 유사도는 넣지 않는다.
 * 항목당 8점(반점은 4점): 글자 대비, 글자 크기, 가로 넘침, 반응형, 색·간격 일관성. 가로 넘침은 브라우저 대신 CSS 너비 규칙으로 본다.
 */
public final class UiUxScore {
    static final double ITEM = 8;
    public static final double MAX = 40;
    private static final int BODY_MIN = 14;
    private static final int ANY_MIN = 12;
    private static final double AA = 4.5;
    private static final double AA_LARGE = 3.0;
    private static final Pattern VIEWPORT = Pattern.compile("(?is)<meta[^>]*name\\s*=\\s*[\"']?viewport[\"']?");
    private static final Pattern STYLE_BLOCK = Pattern.compile("(?is)<style[^>]*>(.*?)</style>");

    private UiUxScore() {}

    /** 한 번 읽은 문서. */
    static final class Doc {
        List<St> wide, narrow;
        boolean viewport, media, empty;
    }

    public static ScoreCalculator.Part part(String html, String css) { return part(html, css, ""); }

    public static ScoreCalculator.Part part(String html, String css, String jsp) {
        List<ScoreCalculator.Part> items = items(html, css, jsp);
        double points = ScoreCalculator.round1(items.stream().mapToDouble(ScoreCalculator.Part::points).sum());
        List<String> failed = new ArrayList<>();
        for (ScoreCalculator.Part p : items) if (p.points() < p.max()) failed.add(p.name());
        String reason;
        if (items.stream().allMatch(i -> i.reason().startsWith(EMPTY))) reason = EMPTY;
        else if (failed.isEmpty()) reason = "대비·글자 크기·가로 넘침·반응형·색과 간격이 기준을 충족합니다.";
        else reason = "미충족: " + String.join(", ", failed) + ".";
        return new ScoreCalculator.Part("UI/UX 디자인", points, MAX, reason, items);
    }

    static final String EMPTY = "제출한 HTML/CSS가 거의 비어 있습니다.";

    static List<ScoreCalculator.Part> items(String html, String css) { return items(html, css, ""); }

    static List<ScoreCalculator.Part> items(String html, String css, String jsp) {
        Doc d = analyze(html, css, jsp);
        if (d.empty) {
            return List.of(item("글자 대비", false, EMPTY), item("글자 크기", false, EMPTY), item("가로 넘침", false, EMPTY),
                    item("반응형", false, EMPTY), item("색·간격 일관성", false, EMPTY));
        }
        return List.of(contrastItem(d), fontItem(d), overflowItem(d), responsiveItem(d), consistencyItem(d));
    }

    static Doc analyze(String html, String css, String jsp) {
        String src = (html == null ? "" : html) + "\n" + (jsp == null ? "" : jsp);
        src = src.replaceAll("(?s)<%--.*?--%>", " ").replaceAll("(?s)<%.*?%>", " ").replaceAll("(?s)<!--.*?-->", " ");
        StringBuilder styles = new StringBuilder();
        Matcher m = STYLE_BLOCK.matcher(src);
        while (m.find()) styles.append(m.group(1)).append('\n');
        src = STYLE_BLOCK.matcher(src).replaceAll(" ");
        String allCss = styles + "\n" + (css == null ? "" : css);
        Doc d = new Doc();
        d.viewport = VIEWPORT.matcher(src).find();
        d.media = Pattern.compile("(?i)@media").matcher(allCss).find();
        String text = src.replaceAll("(?is)<script.*?</script>", "").replaceAll("(?s)<[^>]+>", " ").replaceAll("&[a-z]+;", " ").replaceAll("\\s+", " ").trim();
        d.empty = text.isEmpty() && StyleEngine.stripComments(allCss).replaceAll("\\s+", "").isEmpty();
        if (d.empty) return d;
        StyleEngine.Sheet sheet = new StyleEngine.Sheet(src, allCss);
        d.wide = sheet.compute(1280);
        d.narrow = sheet.compute(375);
        return d;
    }

    static ScoreCalculator.Part item(String name, boolean ok, String reason) {
        return new ScoreCalculator.Part(name, ok ? ITEM : 0, ITEM, reason);
    }

    static ScoreCalculator.Part item(String name, double points, String reason) {
        return new ScoreCalculator.Part(name, ScoreCalculator.round1(points), ITEM, reason);
    }

    static ScoreCalculator.Part contrastItem(Doc d) {
        Set<String> failed = new LinkedHashSet<>();
        Set<String> checked = new LinkedHashSet<>();
        int unknown = 0;
        double worst = Double.MAX_VALUE;
        String worstAt = "";
        for (List<St> list : List.of(d.wide, d.narrow)) {
            for (St s : list) {
                if (s.hidden || s.textLen == 0) continue;
                if (s.fg == null || s.effBg == null) { if (list == d.wide) unknown++; continue; }
                Rgba fg = s.fg.a() < 0.999 ? StyleEngine.blend(s.fg, s.effBg) : s.fg;
                double ratio = contrast(fg.rgb(), s.effBg.rgb());
                boolean large = s.fs >= 24 || (s.bold && s.fs >= 18.66);
                double need = large ? AA_LARGE : AA;
                checked.add(s.desc);
                if (ratio < need) failed.add(s.desc);
                if (ratio < worst) {
                    worst = ratio;
                    worstAt = String.format(Locale.ROOT, "%s #%06x/#%06x %.1f:1", s.desc, fg.rgb(), s.effBg.rgb(), ratio);
                }
            }
        }
        String note = unknown > 0 ? " 배경이 그라데이션·이미지거나 색을 읽지 못한 요소 " + unknown + "개는 판단에서 뺐습니다." : "";
        if (checked.isEmpty()) return item("글자 대비", true, "대비를 확인할 글자 요소가 없습니다." + note);
        boolean ok = failed.isEmpty();
        return item("글자 대비", ok, ok
                ? "글자 요소 " + checked.size() + "종류가 WCAG AA 기준(4.5:1, 큰 글자 3:1)을 충족합니다. 가장 낮은 값 " + worstAt + "." + note
                : "대비율이 WCAG AA 기준(4.5:1)보다 낮은 글자가 있습니다(" + failed.size() + "/" + checked.size() + "종류). 가장 낮은 값 " + worstAt + "." + note);
    }

    static ScoreCalculator.Part fontItem(Doc d) {
        double smallest = Double.MAX_VALUE;
        String smallAt = "";
        java.util.Map<Long, Integer> weight = new java.util.HashMap<>();
        for (List<St> list : List.of(d.wide, d.narrow)) {
            for (St s : list) {
                if (s.hidden || s.textLen == 0) continue;
                if (s.fs < smallest) { smallest = s.fs; smallAt = s.desc + " " + trimNum(s.fs) + "px"; }
                if (list == d.wide) weight.merge(Math.round(s.fs * 10), s.textLen, Integer::sum);
            }
        }
        if (weight.isEmpty()) return item("글자 크기", true, "글자 요소가 없어 크기를 확인하지 못했습니다.");
        long mainKey = weight.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).get().getKey();
        double main = mainKey / 10.0;
        if (main < BODY_MIN) return item("글자 크기", false, "본문 글자가 " + trimNum(main) + "px 로, 기준 14px보다 작습니다.");
        if (smallest < ANY_MIN) return item("글자 크기", false, "12px보다 작은 글자가 있습니다(" + smallAt + ").");
        return item("글자 크기", true, "본문 " + trimNum(main) + "px, 가장 작은 글자 " + trimNum(smallest) + "px 로 기준(본문 14px, 최소 12px)을 충족합니다.");
    }

    static ScoreCalculator.Part overflowItem(Doc d) {
        String at375 = overflowAt(d.narrow, 375);
        String at1280 = overflowAt(d.wide, 1280);
        if (at375 == null && at1280 == null) return item("가로 넘침", true, "고정 너비 규칙이 1280px·375px 화면을 넘기지 않습니다(CSS 정적 분석).");
        List<String> bits = new ArrayList<>();
        if (at1280 != null) bits.add("1280px에서 " + at1280);
        if (at375 != null) bits.add("375px에서 " + at375);
        return item("가로 넘침", false, String.join(", ", bits) + ". CSS 고정 너비로 판단했습니다.");
    }

    static ScoreCalculator.Part responsiveItem(Doc d) {
        String overflow = overflowAt(d.narrow, 375);
        if (!d.viewport && !d.media) {
            String extra = overflow == null ? "" : " 375px에서 줄어들지 않는 고정 너비도 있습니다(" + overflow + ").";
            return item("반응형", false, "viewport 메타나 media query가 없습니다." + extra);
        }
        if (overflow != null) return item("반응형", false, (d.viewport ? "viewport 메타는 있지만, " : "media query는 있지만, ")
                + "375px에서 줄어들지 않는 고정 너비가 있습니다(" + overflow + ").");
        return item("반응형", true, (d.viewport ? "viewport 메타" : "media query") + "가 있고, 375px에서 깨지는 고정 너비가 없습니다.");
    }

    static ScoreCalculator.Part consistencyItem(Doc d) {
        List<int[]> clusters = new ArrayList<>();
        Set<Double> spaces = new TreeSet<>();
        for (St s : d.wide) {
            if (s.hidden) continue;
            if (s.ownBg && s.effBg != null) addCluster(clusters, s.effBg.rgb());
            if (s.textLen > 0 && s.fg != null && s.effBg != null) {
                Rgba fg = s.fg.a() < 0.999 ? StyleEngine.blend(s.fg, s.effBg) : s.fg;
                addCluster(clusters, fg.rgb());
            }
            for (double px : s.spacing) spaces.add(Math.round(px * 10) / 10.0);
        }
        Set<Integer> unique = new LinkedHashSet<>();
        int multiples = 0;
        for (double px : spaces) {
            unique.add((int) Math.round(px / 2.0) * 2);
            if (Math.abs(px / 4.0 - Math.round(px / 4.0)) < 0.15) multiples++;
        }
        boolean paletteOk = clusters.size() <= 6;
        boolean spaceOk = spaces.isEmpty() || unique.size() <= 10 || multiples * 1.0 / spaces.size() >= 0.8;
        String pal = "회색이 아닌 고유 색 " + clusters.size() + "가지(비슷한 색은 하나로 묶음, 기준 6가지 이하)";
        String sp = spaces.isEmpty() ? "간격 값 없음" : "간격 값 " + unique.size() + "종류";
        if (paletteOk && spaceOk) return item("색·간격 일관성", ITEM, pal + ", " + sp + "로 일정합니다.");
        if (paletteOk || spaceOk) {
            String bad = !paletteOk ? pal + "라 색이 많습니다" : sp + "라 간격이 흩어져 있습니다";
            return item("색·간격 일관성", ITEM / 2, bad + ". 다른 한쪽은 기준을 충족합니다.");
        }
        return item("색·간격 일관성", 0, pal + "라 색이 많고, " + sp + "라 간격도 흩어져 있습니다.");
    }

    /** 고정 너비가 viewport 를 넘는 요소를 찾는다. max-width 가 있거나 퍼센트·vw·min()이면 허용, 스크롤 상자 안은 제외. */
    static String overflowAt(List<St> list, int viewport) {
        for (St s : list) {
            if (s.hidden || s.clipped) continue;
            Double min = StyleEngine.lengthPx(s.minWidth, s.fs, 16, viewport, null);
            if (min != null && min > viewport + 0.5) return s.desc + " min-width " + trimNum(min) + "px";
            if (s.width == null) continue;
            Double w = StyleEngine.lengthPx(s.width, s.fs, 16, viewport, null);
            if (w == null || w <= viewport + 0.5) continue;
            if (s.maxWidth != null) {
                String mw = s.maxWidth.trim();
                Double max = StyleEngine.lengthPx(mw, s.fs, 16, viewport, null);
                if (mw.endsWith("%") || (max != null && max <= viewport + 0.5)) continue;
            }
            return s.desc + " width " + trimNum(w) + "px";
        }
        return null;
    }

    static double contrast(int a, int b) {
        double l1 = relLum(a), l2 = relLum(b);
        double hi = Math.max(l1, l2), lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    static double relLum(int rgb) {
        return 0.2126 * lin((rgb >> 16) & 255) + 0.7152 * lin((rgb >> 8) & 255) + 0.0722 * lin(rgb & 255);
    }

    static double lin(int c) {
        double s = c / 255.0;
        return s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    static boolean isGray(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) <= 20;
    }

    static void addCluster(List<int[]> clusters, int rgb) {
        if (isGray(rgb)) return;
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (int[] c : clusters) {
            if (Math.abs(c[0] - r) <= 40 && Math.abs(c[1] - g) <= 40 && Math.abs(c[2] - b) <= 40) return;
        }
        clusters.add(new int[]{r, g, b});
    }

    static String trimNum(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }
}