package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 풀이 화면의 HTML·CSS·JSP 묶음. 예시 데이터는 ${이름} 으로만 끼워 넣는다. */
public final class PageBundle {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern EL = Pattern.compile("\\$\\{([A-Za-z0-9_.]+)}");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);

    private PageBundle() {}

    public static boolean isBundle(String code) {
        if (code == null) return false;
        String t = code.trim();
        return t.startsWith("{") && t.contains("\"html\"");
    }

    /** 세 파일을 한 HTML 문서로 합친다. args 는 인자 배열이고, 첫 객체를 데이터로 쓴다. */
    public static String render(String code, JsonNode args) {
        try {
            JsonNode files = MAPPER.readTree(code);
            JsonNode data = args != null && args.isArray() && !args.isEmpty() ? args.get(0) : MAPPER.createObjectNode();
            String css = files.path("css").asText("");
            String jsp = expand(stripComments(files.path("jsp").asText("")), data, java.util.Map.of());
            String html = expand(files.path("html").asText(""), data, java.util.Map.of());
            String style = "<style>" + css + "</style>";
            if (html.contains("</head>")) html = html.replaceFirst("</head>", Matcher.quoteReplacement(style) + "</head>");
            else html = "<!doctype html><html><head><meta charset=\"utf-8\">" + style + "</head><body>" + html + "</body></html>";
            if (html.contains("</body>")) html = html.replaceFirst("</body>", Matcher.quoteReplacement(jsp) + "</body>");
            else html = html + jsp;
            return html;
        } catch (Exception e) {
            throw new IllegalArgumentException("HTML·CSS·JSP 묶음을 읽지 못했습니다.");
        }
    }

    public static String jsonString(String html) {
        try {
            return MAPPER.writeValueAsString(html);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static String stripComments(String jsp) {
        return JSP_COMMENT.matcher(jsp).replaceAll("");
    }

    static String apply(String src, JsonNode data) {
        return apply(src, data, java.util.Map.of());
    }

    private static String apply(String src, JsonNode data, java.util.Map<String, JsonNode> locals) {
        Matcher m = EL.matcher(src);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(lookup(data, locals, m.group(1))));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** <% if page == "list" %> <% if empty items %> <% for item in items %> <% else %> <% end %> */
    static String expand(String src, JsonNode data, java.util.Map<String, JsonNode> locals) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < src.length()) {
            int tag = src.indexOf("<%", i);
            if (tag < 0) { out.append(apply(src.substring(i), data, locals)); break; }
            out.append(apply(src.substring(i, tag), data, locals));
            int close = src.indexOf("%>", tag);
            if (close < 0) { out.append(apply(src.substring(tag), data, locals)); break; }
            String directive = src.substring(tag + 2, close).trim();
            int after = close + 2;
            if (directive.startsWith("if ") || directive.startsWith("for ")) {
                Block block = readBlock(src, after);
                if (directive.startsWith("for ")) {
                    java.util.regex.Matcher fm = java.util.regex.Pattern
                            .compile("for\\s+([A-Za-z_][A-Za-z0-9_]*)\\s+in\\s+([A-Za-z0-9_.]+)").matcher(directive);
                    JsonNode arr = fm.matches() ? lookupNode(data, locals, fm.group(2)) : null;
                    if (arr != null && arr.isArray()) {
                        for (JsonNode item : arr) {
                            java.util.Map<String, JsonNode> next = new java.util.HashMap<>(locals);
                            next.put(fm.group(1), item);
                            out.append(expand(block.thenBody, data, next));
                        }
                    }
                } else if (condition(directive, data, locals)) {
                    out.append(expand(block.thenBody, data, locals));
                } else if (block.elseBody != null) {
                    out.append(expand(block.elseBody, data, locals));
                }
                i = block.next;
            } else {
                i = after;
            }
        }
        return out.toString();
    }

    private record Block(String thenBody, String elseBody, int next) {}

    private static Block readBlock(String src, int from) {
        int depth = 1;
        int i = from;
        int elseTag = -1;
        while (i < src.length()) {
            int tag = src.indexOf("<%", i);
            if (tag < 0) break;
            int close = src.indexOf("%>", tag);
            if (close < 0) break;
            String d = src.substring(tag + 2, close).trim();
            if (d.startsWith("if ") || d.startsWith("for ")) depth++;
            else if ("end".equals(d)) {
                depth--;
                if (depth == 0) {
                    String thenBody = elseTag < 0 ? src.substring(from, tag) : src.substring(from, elseTag);
                    String elseBody = elseTag < 0 ? null : src.substring(src.indexOf("%>", elseTag) + 2, tag);
                    return new Block(thenBody, elseBody, close + 2);
                }
            } else if ("else".equals(d) && depth == 1 && elseTag < 0) {
                elseTag = tag;
            }
            i = close + 2;
        }
        return new Block(src.substring(from), null, src.length());
    }

    private static boolean condition(String directive, JsonNode data, java.util.Map<String, JsonNode> locals) {
        java.util.regex.Matcher empty = java.util.regex.Pattern.compile("if\\s+empty\\s+([A-Za-z0-9_.]+)").matcher(directive);
        if (empty.matches()) return isEmpty(lookupNode(data, locals, empty.group(1)));
        java.util.regex.Matcher notEmpty = java.util.regex.Pattern.compile("if\\s+not\\s+empty\\s+([A-Za-z0-9_.]+)").matcher(directive);
        if (notEmpty.matches()) return !isEmpty(lookupNode(data, locals, notEmpty.group(1)));
        java.util.regex.Matcher eq = java.util.regex.Pattern.compile("if\\s+([A-Za-z0-9_.]+)\\s*==\\s*\"([^\"]*)\"").matcher(directive);
        if (eq.matches()) return eq.group(2).equals(lookup(data, locals, eq.group(1)));
        return false;
    }

    private static boolean isEmpty(JsonNode n) {
        if (n == null || n.isMissingNode() || n.isNull()) return true;
        if (n.isArray()) return n.isEmpty();
        if (n.isTextual()) return n.asText().isEmpty();
        return false;
    }

    private static String lookup(JsonNode data, java.util.Map<String, JsonNode> locals, String path) {
        JsonNode cur = lookupNode(data, locals, path);
        if (cur == null || cur.isMissingNode() || cur.isNull()) return "";
        if (cur.isValueNode()) return cur.asText();
        return cur.toString();
    }

    private static JsonNode lookupNode(JsonNode data, java.util.Map<String, JsonNode> locals, String path) {
        String[] parts = path.split("\\.");
        JsonNode cur = locals.containsKey(parts[0]) ? locals.get(parts[0]) : data;
        int start = locals.containsKey(parts[0]) ? 1 : 0;
        if (!locals.containsKey(parts[0])) cur = data;
        for (int i = start; i < parts.length; i++) {
            if (cur == null || cur.isMissingNode() || cur.isNull()) return null;
            cur = cur.get(parts[i]);
        }
        return cur;
    }
}
