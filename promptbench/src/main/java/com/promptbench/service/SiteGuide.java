package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.promptbench.domain.Problem;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 사이트 과제 문제 설명 끝에 붙이는 "JSP 작성 규칙" 요약.
 * 채점기가 읽는 값 이름은 숨은 테스트 입력의 키에서 뽑는다(값·정답 코드는 보여 주지 않는다).
 */
public final class SiteGuide {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SiteGuide() {}

    public static boolean isSite(Problem p) {
        return p.getReferenceSolution() != null && p.getReferenceSolution().contains("\"html\"");
    }

    public static String of(Problem p) {
        if (!isSite(p)) return "";
        Set<String> fields = new LinkedHashSet<>();
        Set<String> lists = new LinkedHashSet<>();
        Set<String> itemFields = new LinkedHashSet<>();
        Set<String> pages = new LinkedHashSet<>();
        try {
            JsonNode tests = MAPPER.readTree(p.getTestsJson() == null ? "[]" : p.getTestsJson());
            for (JsonNode t : tests) {
                JsonNode args = t.get("args");
                JsonNode data = args != null && args.isArray() && !args.isEmpty() ? args.get(0) : args;
                if (data == null || !data.isObject()) continue;
                Iterator<String> it = data.fieldNames();
                while (it.hasNext()) {
                    String k = it.next();
                    JsonNode v = data.get(k);
                    if ("page".equals(k)) { pages.add(v.asText()); continue; }
                    if (v.isArray()) {
                        lists.add(k);
                        for (JsonNode item : v) if (item.isObject()) item.fieldNames().forEachRemaining(itemFields::add);
                    } else {
                        fields.add(k);
                    }
                }
            }
        } catch (Exception e) {
            return "";
        }
        StringBuilder sb = new StringBuilder("[JSP 작성 규칙] 이 앱의 JSP는 자바 코드(request.getParameter, out.print, <%@ %> 등)를 실행하지 않고 아래 문법만 읽습니다.\n");
        if (!pages.isEmpty()) sb.append("- 화면 구분: page 값은 ").append(String.join(", ", pages))
                .append(" 입니다. <% if page == \"home\" %> … <% end %> 처럼 화면마다 블록을 씁니다.\n");
        if (!fields.isEmpty()) sb.append("- 값 넣기: ").append(String.join(", ", fields.stream().map(f -> "${" + f + "}").toList())).append('\n');
        for (String l : lists) {
            String item = itemFields.isEmpty() ? "${item}" : String.join(" ", itemFields.stream().map(f -> "${item." + f + "}").toList());
            sb.append("- 목록: <% for item in ").append(l).append(" %> ").append(item).append(" <% end %>, 비었을 때: <% if empty ")
                    .append(l).append(" %> … <% else %> … <% end %>\n");
        }
        sb.append("- 같은 문법은 HTML 탭에서도 쓸 수 있습니다. CSS는 </head> 바로 앞에, JSP 내용은 </body> 바로 앞(HTML 맨 끝)에 붙습니다.\n");
        sb.append("- 그래서 body 높이를 100vh로 막거나 overflow:hidden 을 주면 JSP 내용이 화면 밖으로 밀려 안 보입니다. 화면에 보일 본문은 HTML의 <main> 안에 쓰거나, JSP에 머리글부터 바닥까지 전부 쓰세요.\n");
        sb.append("- 값이 없는 화면도 있으니 빈 경우 문구를 넣으세요.");
        return sb.toString();
    }
}