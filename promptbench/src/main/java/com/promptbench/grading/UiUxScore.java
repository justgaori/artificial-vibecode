package com.promptbench.grading;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * UI/UX 디자인 15점. 제출 HTML/CSS만으로 계산하며, 같은 코드면 같은 점수가 나온다(Gemini 없음).
 * 참고 사이트와의 유사도는 넣지 않는다. 가로 넘침은 헤드리스 브라우저 대신 CSS 고정 너비를 본다(찍을 때마다 달라지지 않게).
 * 항목당 3점: 글자 대비, 글자 크기, 가로 넘침, 반응형, 색·간격 일관성.
 */
public final class UiUxScore {
    static final double ITEM = 3;
    public static final double MAX = 15;
    private static final int BODY_MIN = 14;
    private static final int ANY_MIN = 12;
    private static final double AA = 4.5;
    private static final Pattern STYLE_ATTR = Pattern.compile("(?is)\\sstyle\\s*=\\s*([\"'])(.*?)\\1");
    private static final Pattern VIEWPORT = Pattern.compile("(?is)<meta[^>]*name\\s*=\\s*[\"']viewport[\"']");
    private static final Pattern FONT_SIZE = Pattern.compile("(?i)(?:^|;)\\s*font-size\\s*:\\s*([^;]+)");
    private static final Pattern WIDTH_DECL = Pattern.compile("(?i)(?:^|;)\\s*(min-width|width|max-width)\\s*:\\s*([^;]+)");
    private static final Pattern COLOR_DECL = Pattern.compile("(?i)(?:^|;)\\s*(color|background-color|background)\\s*:\\s*([^;]+)");
    private static final Pattern SPACING_DECL = Pattern.compile("(?i)(?:^|;)\\s*(padding|padding-top|padding-right|padding-bottom|padding-left|margin|margin-top|margin-right|margin-bottom|margin-left|gap|row-gap|column-gap)\\s*:\\s*([^;]+)");
    private static final Pattern MEDIA_MAX = Pattern.compile("(?i)max-width\\s*:\\s*([0-9.]+)\\s*(px|rem|em)");
    private static final Pattern MEDIA_MIN = Pattern.compile("(?i)min-width\\s*:\\s*([0-9.]+)\\s*(px|rem|em)");
    private static final Map<String, Integer> NAMES = Map.ofEntries(
            Map.entry("white", 0xFFFFFF), Map.entry("black", 0x000000), Map.entry("red", 0xFF0000),
            Map.entry("blue", 0x0000FF), Map.entry("green", 0x008000), Map.entry("navy", 0x000080),
            Map.entry("maroon", 0x800000), Map.entry("purple", 0x800080), Map.entry("teal", 0x008080),
            Map.entry("olive", 0x808000), Map.entry("orange", 0xFFA500), Map.entry("yellow", 0xFFFF00),
            Map.entry("pink", 0xFFC0CB), Map.entry("brown", 0xA52A2A), Map.entry("beige", 0xF5F5DC),
            Map.entry("ivory", 0xFFFFF0), Map.entry("gray", 0x808080), Map.entry("grey", 0x808080),
            Map.entry("silver", 0xC0C0C0), Map.entry("navyblue", 0x000080), Map.entry("whitesmoke", 0xF5F5F5),
            Map.entry("darkgray", 0xA9A9A9), Map.entry("darkgrey", 0xA9A9A9), Map.entry("dimgray", 0x696969),
            Map.entry("lightgray", 0xD3D3D3), Map.entry("lightgrey", 0xD3D3D3), Map.entry("gainsboro", 0xDCDCDC));

    private UiUxScore() {}

    record Rule(String selector, String body, Integer mediaMax, Integer mediaMin) {}

    public static ScoreCalculator.Part part(String html, String css) {
        List<ScoreCalculator.Part> items = items(html, css);
        double points = ScoreCalculator.round1(items.stream().mapToDouble(ScoreCalculator.Part::points).sum());
        List<String> failed = new ArrayList<>();
        for (ScoreCalculator.Part p : items) if (p.points() < p.max()) failed.add(p.name());
        String reason;
        if (almostEmpty(html, css)) reason = "제출한 HTML/CSS가 거의 비어 있습니다.";
        else if (failed.isEmpty()) reason = "대비·글자 크기·가로 넘침·반응형·색과 간격이 기준을 충족합니다.";
        else reason = "미충족: " + String.join(", ", failed) + ".";
        return new ScoreCalculator.Part("UI/UX 디자인", points, MAX, reason, items);
    }

    static List<ScoreCalculator.Part> items(String html, String css) {
        html = html == null ? "" : html;
        css = css == null ? "" : stripComments(css);
        if (almostEmpty(html, css)) {
            String empty = "제출한 HTML/CSS가 거의 비어 있습니다.";
            return List.of(item("글자 대비", false, empty), item("글자 크기", false, empty),
                    item("가로 넘침", false, empty), item("반응형", false, empty), item("색·간격 일관성", false, empty));
        }
        List<Rule> rules = rules(html, css);
        return List.of(contrastItem(rules), fontItem(rules), overflowItem(rules), responsiveItem(html, css, rules), consistencyItem(rules));
    }

    static ScoreCalculator.Part item(String name, boolean ok, String reason) {
        return new ScoreCalculator.Part(name, ok ? ITEM : 0, ITEM, reason);
    }

    static ScoreCalculator.Part item(String name, double points, String reason) {
        return new ScoreCalculator.Part(name, ScoreCalculator.round1(points), ITEM, reason);
    }

    static boolean almostEmpty(String html, String css) {
        String text = html.replaceAll("(?is)<script.*?</script>", "").replaceAll("(?is)<style.*?</style>", "")
                .replaceAll("(?s)<[^>]+>", " ").replaceAll("&[a-z]+;", " ").replaceAll("\\s+", " ").trim();
        String c = stripComments(css == null ? "" : css).replaceAll("\\s+", "");
        return text.isEmpty() && c.isEmpty();
    }

    static ScoreCalculator.Part contrastItem(List<Rule> rules) {
        Integer bodyBg = colorOn(rules, true, "html", "body");
        Integer bodyFg = colorOn(rules, false, "html", "body");
        if (bodyBg == null) bodyBg = 0xFFFFFF;
        if (bodyFg == null) bodyFg = 0x000000;
        double worst = contrast(bodyFg, bodyBg);
        String worstAt = String.format(Locale.ROOT, "본문 글자/배경 %.1f:1", worst);
        for (Rule r : rules) {
            if (skipInteractive(r.selector())) continue;
            Integer fg = lastColor(r.body(), false);
            if (fg == null) continue;
            Integer bg = backgroundFor(r, rules, bodyBg);
            double c = contrast(fg, bg);
            if (c < worst) {
                worst = c;
                worstAt = String.format(Locale.ROOT, "%s %.1f:1", shortSel(r.selector()), c);
            }
        }
        boolean ok = worst >= AA;
        return item("글자 대비", ok, ok
                ? "본문 글자/배경 대비율이 WCAG AA 기준(4.5:1) 이상입니다(" + worstAt + ")."
                : "대비율이 WCAG AA 기준(4.5:1)보다 낮습니다(" + worstAt + ").");
    }

    static ScoreCalculator.Part fontItem(List<Rule> rules) {
        Double htmlPx = fontOn(rules, 16, "html");
        double root = htmlPx == null ? 16 : htmlPx;
        Double bodyPx = fontOn(rules, root, "body", "html, body", "html,body");
        double body = bodyPx == null ? root : bodyPx;
        double smallest = body;
        String smallAt = "본문 " + trimNum(body) + "px";
        for (Rule r : rules) {
            Matcher m = FONT_SIZE.matcher(r.body());
            String last = null;
            while (m.find()) last = m.group(1);
            if (last == null) continue;
            Double px = toPx(last, root, body);
            if (px == null) continue;
            if (px < smallest) {
                smallest = px;
                smallAt = shortSel(r.selector()) + " " + last.trim() + "(" + trimNum(px) + "px)";
            }
        }
        if (body < BODY_MIN) return item("글자 크기", false, "본문 글자가 " + trimNum(body) + "px 로, 기준 14px보다 작습니다.");
        if (smallest < ANY_MIN) return item("글자 크기", false, "12px보다 작은 글자가 있습니다(" + smallAt + ").");
        return item("글자 크기", true, "본문 " + trimNum(body) + "px, 가장 작은 글자 " + trimNum(smallest) + "px 로 기준(본문 14px, 최소 12px)을 충족합니다.");
    }

    static ScoreCalculator.Part overflowItem(List<Rule> rules) {
        String at375 = overflowAt(rules, 375);
        String at1280 = overflowAt(rules, 1280);
        if (at375 == null && at1280 == null) return item("가로 넘침", true, "고정 너비 규칙이 1280px·375px 화면을 넘기지 않습니다(CSS 정적 분석).");
        List<String> bits = new ArrayList<>();
        if (at1280 != null) bits.add("1280px에서 " + at1280);
        if (at375 != null) bits.add("375px에서 " + at375);
        return item("가로 넘침", false, String.join(", ", bits) + ". CSS 고정 너비로 판단했습니다.");
    }

    static ScoreCalculator.Part responsiveItem(String html, String css, List<Rule> rules) {
        boolean viewport = VIEWPORT.matcher(html).find();
        boolean media = Pattern.compile("(?i)@media").matcher(css).find();
        String overflow = overflowAt(rules, 375);
        if (!viewport && !media) {
            String extra = overflow == null ? "" : " 375px에서 줄어들지 않는 고정 너비도 있습니다(" + overflow + ").";
            return item("반응형", false, "viewport 메타나 media query가 없습니다." + extra);
        }
        if (overflow != null) return item("반응형", false, (viewport ? "viewport 메타는 있지만, " : "media query는 있지만, ")
                + "375px에서 줄어들지 않는 고정 너비가 있습니다(" + overflow + ").");
        return item("반응형", true, (viewport ? "viewport 메타" : "media query") + "가 있고, 375px에서 깨지는 고정 너비가 없습니다.");
    }

    static ScoreCalculator.Part consistencyItem(List<Rule> rules) {
        List<int[]> clusters = new ArrayList<>();
        for (Rule r : rules) {
            Matcher m = COLOR_DECL.matcher(r.body());
            while (m.find()) {
                Integer rgb = parseColor(colorToken(m.group(1), m.group(2)));
                if (rgb == null || isGray(rgb)) continue;
                addCluster(clusters, rgb);
            }
        }
        List<Double> spaces = new ArrayList<>();
        for (Rule r : rules) {
            Matcher m = SPACING_DECL.matcher(r.body());
            while (m.find()) collectSpacing(spaces, m.group(2));
        }
        Set<Integer> unique = new LinkedHashSet<>();
        int multiples = 0;
        for (double px : spaces) {
            if (px <= 0) continue;
            unique.add((int) Math.round(px / 2.0) * 2);
            if (Math.abs(px / 4.0 - Math.round(px / 4.0)) < 0.15) multiples++;
        }
        int counted = 0;
        for (double px : spaces) if (px > 0) counted++;
        boolean paletteOk = clusters.size() <= 6;
        boolean spaceOk = counted == 0 || unique.size() <= 10 || (counted > 0 && multiples * 1.0 / counted >= 0.8);
        String pal = "회색이 아닌 고유 색 " + clusters.size() + "가지(비슷한 색은 하나로 묶음, 기준 6가지 이하)";
        String sp = counted == 0 ? "간격 값 없음" : "간격 값 " + unique.size() + "종류";
        if (paletteOk && spaceOk) return item("색·간격 일관성", 3, pal + ", " + sp + "로 일정합니다.");
        if (paletteOk || spaceOk) {
            String bad = !paletteOk ? pal + "라 색이 많습니다" : sp + "라 간격이 흩어져 있습니다";
            return item("색·간격 일관성", 1.5, bad + ". 다른 한쪽은 기준을 충족합니다.");
        }
        return item("색·간격 일관성", 0, pal + "라 색이 많고, " + sp + "라 간격도 흩어져 있습니다.");
    }

    static String overflowAt(List<Rule> rules, int viewport) {
        for (Rule r : rules) {
            if (!appliesAt(r, viewport)) continue;
            Double width = null, min = null, max = null;
            boolean fluid = false;
            Matcher m = WIDTH_DECL.matcher(r.body());
            while (m.find()) {
                String prop = m.group(1).toLowerCase(Locale.ROOT);
                String raw = m.group(2).trim();
                if (raw.equalsIgnoreCase("auto") || raw.equals("100%") || raw.equals("100vw") || raw.equalsIgnoreCase("fit-content")
                        || raw.equalsIgnoreCase("min-content") || raw.equalsIgnoreCase("max-content")) {
                    if (prop.equals("width") || prop.equals("max-width")) fluid = true;
                    continue;
                }
                Double px = toPx(raw, 16, 16);
                if (px == null) continue;
                if (prop.equals("min-width")) min = px;
                else if (prop.equals("max-width")) max = px;
                else width = px;
            }
            if (min != null && min > viewport + 0.5) return shortSel(r.selector()) + " min-width " + trimNum(min) + "px";
            if (width != null && width > viewport + 0.5) {
                if (fluid) continue;
                if (max != null && max <= viewport + 0.5) continue;
                return shortSel(r.selector()) + " width " + trimNum(width) + "px";
            }
        }
        return null;
    }

    static boolean appliesAt(Rule r, int viewport) {
        if (r.mediaMax() != null && viewport > r.mediaMax()) return false;
        if (r.mediaMin() != null && viewport < r.mediaMin()) return false;
        return true;
    }

    static List<Rule> rules(String html, String css) {
        List<Rule> out = new ArrayList<>();
        parseCss(out, css, null, null);
        Matcher sm = STYLE_ATTR.matcher(html);
        while (sm.find()) out.add(new Rule("[style]", sm.group(2), null, null));
        return out;
    }

    static void parseCss(List<Rule> out, String css, Integer mediaMax, Integer mediaMin) {
        int i = 0;
        String s = css;
        while (i < s.length()) {
            int at = indexOfIgnore(s, "@media", i);
            int brace = s.indexOf('{', i);
            if (brace < 0) break;
            if (at >= 0 && at < brace) {
                int open = s.indexOf('{', at);
                if (open < 0) break;
                int close = matchBrace(s, open);
                if (close < 0) break;
                String prelude = s.substring(at, open);
                Integer max = pxIn(MEDIA_MAX, prelude);
                Integer min = pxIn(MEDIA_MIN, prelude);
                parseCss(out, s.substring(open + 1, close), max != null ? max : mediaMax, min != null ? min : mediaMin);
                i = close + 1;
                continue;
            }
            String selector = s.substring(i, brace).trim();
            int close = matchBrace(s, brace);
            if (close < 0) break;
            String body = s.substring(brace + 1, close);
            if (!selector.isEmpty() && !selector.startsWith("@")) out.add(new Rule(selector, body, mediaMax, mediaMin));
            i = close + 1;
        }
    }

    /** 같은 규칙의 배경이 없으면 선택자 조상(.site-footer strong → .site-footer)의 배경을 쓴다. */
    static Integer backgroundFor(Rule r, List<Rule> rules, Integer bodyBg) {
        Integer own = lastColor(r.body(), true);
        if (own != null) return own;
        for (String cand : ancestorSelectors(r.selector())) {
            Integer bg = colorOn(rules, true, cand);
            if (bg != null) return bg;
        }
        return bodyBg;
    }

    static List<String> ancestorSelectors(String selector) {
        List<String> out = new ArrayList<>();
        for (String part : selector.split(",")) {
            String t = part.trim().replaceAll("\\s+", " ");
            if (t.isEmpty()) continue;
            out.add(t);
            String[] toks = t.split(" ");
            if (toks.length < 2) continue;
            out.add(toks[toks.length - 1]);
            for (int i = toks.length - 1; i > 0; i--) {
                StringBuilder a = new StringBuilder();
                for (int j = 0; j < i; j++) {
                    if (j > 0) a.append(' ');
                    a.append(toks[j]);
                }
                out.add(a.toString());
            }
        }
        return out;
    }

    static Integer colorOn(List<Rule> rules, boolean background, String... selectors) {
        Integer found = null;
        for (Rule r : rules) {
            if (r.mediaMax() != null || r.mediaMin() != null) continue;
            if (!selectorHits(r.selector(), selectors)) continue;
            Integer c = lastColor(r.body(), background);
            if (c != null) found = c;
        }
        return found;
    }

    static Double fontOn(List<Rule> rules, double parent, String... selectors) {
        Double found = null;
        for (Rule r : rules) {
            if (r.mediaMax() != null || r.mediaMin() != null) continue;
            if (!selectorHits(r.selector(), selectors)) continue;
            Matcher m = FONT_SIZE.matcher(r.body());
            String last = null;
            while (m.find()) last = m.group(1);
            if (last == null) continue;
            Double px = toPx(last, parent, parent);
            if (px != null) found = px;
        }
        return found;
    }

    static boolean selectorHits(String selector, String... wants) {
        String[] parts = selector.split(",");
        for (String p : parts) {
            String t = p.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            for (String w : wants) if (t.equals(w.replaceAll("\\s+", "")) || t.equals("html,body") && w.contains("html")) return true;
        }
        return false;
    }

    static Integer lastColor(String body, boolean background) {
        Integer found = null;
        Matcher m = COLOR_DECL.matcher(body);
        while (m.find()) {
            String prop = m.group(1).toLowerCase(Locale.ROOT);
            if (background && prop.equals("color")) continue;
            if (!background && !prop.equals("color")) continue;
            Integer c = parseColor(colorToken(prop, m.group(2)));
            if (c != null) found = c;
        }
        return found;
    }

    static String colorToken(String prop, String value) {
        String v = value.trim();
        if (!prop.equalsIgnoreCase("background")) return v.split("!")[0].trim();
        Matcher m = Pattern.compile("#[0-9a-fA-F]{3,8}|rgba?\\([^)]*\\)|hsla?\\([^)]*\\)|\\b[a-zA-Z]+\\b").matcher(v);
        String last = null;
        while (m.find()) {
            String t = m.group();
            if (t.equalsIgnoreCase("url") || t.equalsIgnoreCase("no") || t.equalsIgnoreCase("repeat")
                    || t.equalsIgnoreCase("scroll") || t.equalsIgnoreCase("fixed") || t.equalsIgnoreCase("left")
                    || t.equalsIgnoreCase("right") || t.equalsIgnoreCase("center") || t.equalsIgnoreCase("top")
                    || t.equalsIgnoreCase("bottom") || t.equalsIgnoreCase("cover") || t.equalsIgnoreCase("contain")
                    || t.equalsIgnoreCase("transparent") || t.equalsIgnoreCase("inherit") || t.equalsIgnoreCase("none")
                    || t.equalsIgnoreCase("border") || t.equalsIgnoreCase("box") || t.equalsIgnoreCase("padding")) continue;
            last = t;
        }
        return last;
    }

    static Integer parseColor(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ROOT).split("!")[0].trim();
        if (t.isEmpty() || t.equals("inherit") || t.equals("currentcolor") || t.equals("transparent") || t.startsWith("var(") || t.startsWith("linear-") || t.startsWith("radial-")) return null;
        if (t.startsWith("#")) {
            String h = t.substring(1);
            if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
            if (h.length() == 4 || h.length() == 8) h = h.substring(0, 6);
            if (h.length() != 6) return null;
            try { return Integer.parseInt(h, 16); } catch (NumberFormatException e) { return null; }
        }
        Matcher rgb = Pattern.compile("rgba?\\(\\s*([0-9.]+)\\s*,\\s*([0-9.]+)\\s*,\\s*([0-9.]+)").matcher(t);
        if (rgb.find()) {
            int r = clampCh(rgb.group(1)), g = clampCh(rgb.group(2)), b = clampCh(rgb.group(3));
            return (r << 16) | (g << 8) | b;
        }
        return NAMES.get(t.replace(" ", ""));
    }

    static int clampCh(String s) {
        double v = Double.parseDouble(s);
        if (v <= 1 && s.contains(".")) v *= 255;
        return (int) Math.round(Math.max(0, Math.min(255, v)));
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
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (int[] c : clusters) {
            if (Math.abs(c[0] - r) <= 40 && Math.abs(c[1] - g) <= 40 && Math.abs(c[2] - b) <= 40) return;
        }
        clusters.add(new int[]{r, g, b});
    }

    static void collectSpacing(List<Double> out, String value) {
        Matcher m = Pattern.compile("([0-9.]+)\\s*(px|rem|em|%)?").matcher(value);
        while (m.find()) {
            Double px = toPx(m.group(0), 16, 16);
            if (px != null && px > 0) out.add(px);
        }
    }

    static Double toPx(String raw, double remBase, double emBase) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ROOT).split("!")[0].trim();
        if (t.equals("0")) return 0.0;
        switch (t) {
            case "xx-small": return 9.0;
            case "x-small": return 10.0;
            case "small": return 13.0;
            case "medium": return 16.0;
            case "large": return 18.0;
            case "x-large": return 24.0;
            case "xx-large": return 32.0;
            case "smaller": return 13.0;
            case "larger": return 19.0;
            default: break;
        }
        Matcher m = Pattern.compile("^([0-9.]+)\\s*(px|rem|em|pt|%)?$").matcher(t);
        if (!m.find()) return null;
        double n = Double.parseDouble(m.group(1));
        String u = m.group(2);
        if (u == null || u.equals("px")) return n;
        if (u.equals("rem")) return n * remBase;
        if (u.equals("em")) return n * emBase;
        if (u.equals("pt")) return n * 96 / 72.0;
        if (u.equals("%")) return emBase * n / 100.0;
        return null;
    }

    static Integer pxIn(Pattern p, String s) {
        Matcher m = p.matcher(s);
        if (!m.find()) return null;
        Double px = toPx(m.group(1) + m.group(2), 16, 16);
        return px == null ? null : (int) Math.round(px);
    }

    static int matchBrace(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i;
            }
        }
        return -1;
    }

    static int indexOfIgnore(String s, String needle, int from) {
        return s.toLowerCase(Locale.ROOT).indexOf(needle, from);
    }

    static String stripComments(String css) {
        return css.replaceAll("(?s)/\\*.*?\\*/", "");
    }

    static boolean skipInteractive(String selector) {
        String s = selector.toLowerCase(Locale.ROOT);
        return s.contains(":hover") || s.contains(":active") || s.contains(":focus") || s.contains(":visited");
    }

    static String shortSel(String selector) {
        String t = selector.replaceAll("\\s+", " ").trim();
        return t.length() > 40 ? t.substring(0, 37) + "..." : t;
    }

    static String trimNum(double v) {
        if (Math.abs(v - Math.round(v)) < 0.05) return String.valueOf(Math.round(v));
        return String.format(Locale.ROOT, "%.1f", v);
    }
}