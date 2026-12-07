package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * 반환된 HTML 을 문서로 파싱해, 소스 코드가 아니라 화면에 보이는 글과 버튼을 검사한다.
 * script·style 안 글자는 화면 글자로 세지 않는다.
 */
public final class ScreenCheck {
    private ScreenCheck() {}

    public static String visibleText(String html) {
        Document doc = Jsoup.parse(html == null ? "" : html);
        doc.select("script, style").remove();
        return doc.text();
    }

    public static List<String> controlLabels(String html) {
        Document doc = Jsoup.parse(html == null ? "" : html);
        List<String> labels = new ArrayList<>();
        for (Element e : doc.select("button, a, input[type=button], input[type=submit], [role=button]")) {
            String t = e.tagName().equals("input") ? e.attr("value") : e.text();
            if (t != null && !t.isBlank()) labels.add(t.trim());
        }
        return labels;
    }

    /** 통과면 null, 아니면 화면에 없는 항목 설명. */
    public static String judge(String html, JsonNode screen) {
        String text = visibleText(html);
        List<String> labels = controlLabels(html);
        StringBuilder miss = new StringBuilder();
        for (JsonNode n : array(screen, "texts")) {
            if (!text.contains(n.asText())) add(miss, "안 보임: " + n.asText());
        }
        for (JsonNode n : array(screen, "buttons")) {
            String want = n.asText();
            if (labels.stream().noneMatch(l -> l.contains(want))) add(miss, "버튼 없음: " + want);
        }
        for (JsonNode n : array(screen, "absent")) {
            String ban = n.asText();
            if (!ban.isEmpty() && (text.contains(ban) || labels.stream().anyMatch(l -> l.contains(ban)))) {
                add(miss, "보이면 안 됨: " + ban);
            }
        }
        return miss.isEmpty() ? null : "실행 화면 기준. " + miss;
    }

    private static List<JsonNode> array(JsonNode screen, String field) {
        JsonNode n = screen.get(field);
        if (n == null || !n.isArray()) return List.of();
        List<JsonNode> list = new ArrayList<>();
        n.forEach(list::add);
        return list;
    }

    private static void add(StringBuilder miss, String item) {
        if (!miss.isEmpty()) miss.append(", ");
        miss.append(item);
    }
}
