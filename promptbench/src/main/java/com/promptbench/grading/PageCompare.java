package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 실행된 페이지가 사이트로서 갖춰졌는지 본다. 기준 페이지의 단어 목록은 채점에 쓰지 않는다. */
public final class PageCompare {
    private PageCompare() {}

    public record Verdict(boolean passed, String missing) {}

    public static Verdict judge(String userHtml, JsonNode data) {
        userHtml = withoutHidden(userHtml);
        String text = visible(userHtml);
        List<String> missing = new ArrayList<>();
        if (!hasTag(userHtml, "header")) missing.add("머리글");
        if (!hasTag(userHtml, "nav")) missing.add("메뉴");
        if (!hasTag(userHtml, "main")) missing.add("본문");
        if (!hasTag(userHtml, "footer")) missing.add("푸터");
        if (countLinks(userHtml) < 2) missing.add("이동 링크 2개");
        String nav = navText(userHtml);
        if (!nav.contains("홈")) missing.add("홈 링크");
        if (!nav.contains("메뉴")) missing.add("메뉴 링크");
        if (!nav.contains("상세")) missing.add("상세 링크");
        String css = stylesheet(userHtml);
        if (!hasReadableSpace(css)) missing.add("여백");
        if (!hasReadableFont(css)) missing.add("글꼴");
        if (!hasColor(css)) missing.add("색");
        else if (!hasContrast(css)) missing.add("대비");
        if (!hasTag(userHtml, "h1") && !hasTag(userHtml, "h2")) missing.add("제목");
        if (text.contains("undefined") || text.contains("NaN")) missing.add("깨진 값");
        if (data != null && data.isObject()) {
            require(text, data, "cafeName", missing);
            require(text, data, "shopName", missing);
            String page = data.path("page").asText("");
            if ("home".equals(page)) require(text, data, "notice", missing);
            if ("detail".equals(page)) {
                require(text, data, "selectedName", missing);
                require(text, data, "selectedPrice", missing);
                require(text, data, "selectedDesc", missing);
            }
            if ("list".equals(page)) {
                JsonNode items = data.get("items");
                boolean empty = items == null || !items.isArray() || items.isEmpty();
                if (empty) {
                    if (!text.contains("없") && !text.contains("비어")) missing.add("빈 목록 안내");
                } else {
                    for (JsonNode item : items) {
                        require(text, item, "name", missing);
                        require(text, item, "price", missing);
                    }
                }
            }
            if (showsOtherScreen(text, data, page)) missing.add("다른 화면");
        }
        if (missing.isEmpty()) return new Verdict(true, null);
        return new Verdict(false, "사이트 화면에 없습니다: " + String.join(", ", missing));
    }

    private static void require(String text, JsonNode data, String field, List<String> missing) {
        if (data == null || !data.has(field) || data.get(field).isNull()) return;
        String value = data.get(field).asText("");
        if (value.isBlank()) return;
        if (!text.contains(value)) missing.add(value);
    }

    /** display:none 으로만 숨긴 요소는 화면에 없는 것으로 본다. 다시 보이게 하는 규칙이 있으면 그대로 둔다. */
    static String withoutHidden(String html) {
        if (html == null) return "";
        String css = stylesheet(html);
        java.util.Set<String> hidden = new java.util.HashSet<>();
        java.util.Set<String> shown = new java.util.HashSet<>();
        Matcher rules = Pattern.compile("([^{}]+)\\{([^}]*)\\}").matcher(css);
        while (rules.find()) {
            String body = rules.group(2);
            Matcher classes = Pattern.compile("\\.([a-z0-9_-]+)").matcher(rules.group(1));
            while (classes.find()) {
                String name = classes.group(1);
                if (body.matches("(?s).*display\\s*:\\s*(?:block|flex|grid|inline|inline-block|contents|table)\\b.*")) shown.add(name);
                else if (body.matches("(?s).*display\\s*:\\s*none\\b.*") || body.matches("(?s).*visibility\\s*:\\s*hidden\\b.*")) hidden.add(name);
            }
        }
        hidden.removeAll(shown);
        String s = html;
        s = s.replaceAll("(?is)<([a-z0-9]+)\\b[^>]*\\bstyle\\s*=\\s*(['\"])[^'\"]*display\\s*:\\s*none\\b[^'\"]*\\2[^>]*>.*?</\\1>", " ");
        for (String name : hidden) {
            s = s.replaceAll("(?is)<([a-z0-9]+)\\b[^>]*\\bclass\\s*=\\s*(['\"])[^'\"]*\\b" + Pattern.quote(name) + "\\b[^'\"]*\\2[^>]*>.*?</\\1>", " ");
        }
        return s;
    }

    static String visible(String html) {
        if (html == null) return "";
        String s = html.replaceAll("(?is)<style\\b[^>]*>.*?</style>", " ");
        s = s.replaceAll("(?is)<script\\b[^>]*>.*?</script>", " ");
        s = s.replaceAll("(?s)<[^>]+>", " ");
        return s.replaceAll("\\s+", " ").trim();
    }

    private static boolean hasTag(String html, String tag) {
        return html != null && html.toLowerCase().contains("<" + tag);
    }

    /** style 태그와 style 속성만 본다. 본문이나 주석의 단어는 스타일이 아니다. */
    static String stylesheet(String html) {
        if (html == null) return "";
        StringBuilder css = new StringBuilder();
        Matcher blocks = Pattern.compile("(?is)<style\\b[^>]*>(.*?)</style>").matcher(html);
        while (blocks.find()) css.append(blocks.group(1)).append('\n');
        Matcher attrs = Pattern.compile("(?i)\\bstyle\\s*=\\s*(\"([^\"]*)\"|'([^']*)')").matcher(html);
        while (attrs.find()) css.append(attrs.group(2) != null ? attrs.group(2) : attrs.group(3)).append('\n');
        return css.toString().replaceAll("(?s)/\\*.*?\\*/", " ").toLowerCase();
    }

    static boolean hasReadableSpace(String css) {
        Matcher m = Pattern.compile("(padding|margin|gap)\\s*:\\s*([^;}{]+)").matcher(css);
        while (m.find()) {
            Matcher n = Pattern.compile("(\\d+(?:\\.\\d+)?)(px|rem|em)?").matcher(m.group(2));
            while (n.find()) {
                Double px = toPx(n.group(1), n.group(2));
                if (px != null && px >= 8) return true;
            }
        }
        return false;
    }

    static boolean hasReadableFont(String css) {
        Matcher m = Pattern.compile("font-size\\s*:\\s*(\\d+(?:\\.\\d+)?)(px|rem|em)?").matcher(css);
        while (m.find()) {
            Double px = toPx(m.group(1), m.group(2));
            if (px != null && px >= 14) return true;
        }
        return false;
    }

    private static Double toPx(String num, String unit) {
        double v = Double.parseDouble(num);
        if (unit == null || unit.isEmpty() || "px".equals(unit)) return v;
        if ("rem".equals(unit) || "em".equals(unit)) return v * 16;
        return null;
    }

    /** 글자색과 배경색이 둘 다 있고, 겹쳐 보이지 않을 만큼 떨어져 있는지. */
    static boolean hasContrast(String css) {
        String color = firstColor(css, "(?:^|[\\s;{])color\\s*:\\s*([^;}{]+)");
        String background = firstColor(css, "background(?:-color)?\\s*:\\s*([^;}{]+)");
        if (color == null || background == null) return false;
        return contrast(color, background) >= 3;
    }

    private static String firstColor(String css, String pattern) {
        Matcher m = Pattern.compile(pattern).matcher(css);
        if (!m.find()) return null;
        Matcher hex = Pattern.compile("#([0-9a-f]{3}|[0-9a-f]{6})\\b").matcher(m.group(1));
        if (hex.find()) return hex.group(1);
        if (m.group(1).contains("white")) return "ffffff";
        if (m.group(1).contains("black")) return "000000";
        return null;
    }

    private static double contrast(String a, String b) {
        double l1 = luminance(a);
        double l2 = luminance(b);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    private static double luminance(String hex) {
        if (hex.length() == 3) hex = "" + hex.charAt(0) + hex.charAt(0) + hex.charAt(1) + hex.charAt(1) + hex.charAt(2) + hex.charAt(2);
        double r = channel(Integer.parseInt(hex.substring(0, 2), 16));
        double g = channel(Integer.parseInt(hex.substring(2, 4), 16));
        double b = channel(Integer.parseInt(hex.substring(4, 6), 16));
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(int value) {
        double s = value / 255.0;
        return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
    }

    private static boolean showsOtherScreen(String text, JsonNode data, String page) {
        boolean emptyList = "list".equals(page) && (data.get("items") == null || !data.get("items").isArray() || data.get("items").isEmpty());
        if (emptyList) return false;
        if (!text.contains("비어") && !text.contains("없습니다")) return false;
        String notice = data.path("notice").asText("");
        String desc = data.path("selectedDesc").asText("");
        return !notice.contains("비어") && !notice.contains("없습니다")
                && !desc.contains("비어") && !desc.contains("없습니다");
    }

    static boolean hasColor(String css) {
        return Pattern.compile("(?:^|[\\s;{])(?:color|background(?:-color)?|border-color)\\s*:\\s*[^;}{]+").matcher(css).find();
    }

    private static String navText(String html) {
        if (html == null) return "";
        Matcher m = Pattern.compile("(?is)<nav\\b[^>]*>(.*?)</nav>").matcher(html);
        if (!m.find()) return "";
        return m.group(1).replaceAll("(?s)<[^>]+>", " ");
    }

    private static int countLinks(String html) {
        if (html == null) return 0;
        int n = 0;
        int i = 0;
        String lower = html.toLowerCase();
        while ((i = lower.indexOf("<a", i)) >= 0) { n++; i += 2; }
        return n;
    }
}
