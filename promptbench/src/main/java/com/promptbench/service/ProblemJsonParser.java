package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * LLM 이 생성한 문제 JSON 을 파싱하고 구조를 검증한다(1차 검증).
 * 2차 검증(참조 해답이 실제로 테스트를 통과하는지)은 브라우저 Web Worker 실행 결과로 한다.
 */
public final class ProblemJsonParser {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*");

    private ProblemJsonParser() {}

    public record Parsed(String title, String description, String functionName, String starterCode,
                         String referenceSolution, JsonNode examples, JsonNode tests) {}

    public static class InvalidProblemException extends RuntimeException {
        public InvalidProblemException(String m) { super(m); }
    }

    /** ```json 펜스나 앞뒤 설명이 섞여 있어도 첫 '{' ~ 마지막 '}' 구간을 JSON 으로 본다. */
    public static String extractJson(String content) {
        if (content == null) throw new InvalidProblemException("응답이 비어 있습니다.");
        int s = content.indexOf('{'), e = content.lastIndexOf('}');
        if (s < 0 || e <= s) throw new InvalidProblemException("응답에서 JSON 객체를 찾지 못했습니다.");
        return content.substring(s, e + 1);
    }

    public static Parsed parse(String content) {
        JsonNode n;
        try {
            n = MAPPER.readTree(extractJson(content));
        } catch (InvalidProblemException e) {
            throw e;
        } catch (Exception e) {
            throw new InvalidProblemException("JSON 파싱 실패: " + e.getMessage());
        }
        List<String> errors = new ArrayList<>();
        String title = text(n, "title", errors);
        String description = text(n, "description", errors);
        String fn = text(n, "functionName", errors);
        String ref = text(n, "referenceSolution", errors);
        String starter = n.path("starterCode").asText("");
        boolean bundle = com.promptbench.grading.PageBundle.isBundle(ref);
        if (fn != null && !IDENT.matcher(fn).matches()) errors.add("functionName 이 올바른 JavaScript 식별자가 아닙니다.");
        if (!bundle && fn != null && ref != null && !ref.contains(fn)) errors.add("referenceSolution 에 함수 " + fn + " 이(가) 없습니다.");
        if (starter.isBlank() && bundle) starter = ProblemService.EMPTY_SITE;
        else if (starter.isBlank() && fn != null) starter = "function " + fn + "() {\n  // 여기에 코드를 작성하세요\n}\n";
        JsonNode examples = n.path("examples");
        examples = examples.isArray() ? normalizeCases(examples, errors) : MAPPER.createArrayNode();
        JsonNode tests = normalizeCases(n.path("tests"), errors);
        checkCases("examples", examples, 0, errors);
        checkCases("tests", tests, 3, errors);
        if (!errors.isEmpty()) throw new InvalidProblemException(String.join(" / ", errors));
        return new Parsed(title, description, fn, starter, ref, examples, tests);
    }

    /**
     * structured outputs(strict) 스키마에서는 임의 타입을 쓸 수 없어서 args/expected 를 JSON 문자열(argsJson/expectedJson)로 받는다.
     * 두 형식 모두 {args:[...], expected:...} 로 통일한다.
     */
    static JsonNode normalizeCases(JsonNode arr, List<String> errors) {
        if (!arr.isArray()) return arr;
        com.fasterxml.jackson.databind.node.ArrayNode out = MAPPER.createArrayNode();
        for (int i = 0; i < arr.size(); i++) {
            JsonNode c = arr.get(i);
            if (c.has("argsJson") || c.has("expectedJson")) {
                com.fasterxml.jackson.databind.node.ObjectNode o = out.addObject();
                try {
                    o.set("args", MAPPER.readTree(c.path("argsJson").asText("")));
                    o.set("expected", MAPPER.readTree(c.path("expectedJson").asText("")));
                } catch (Exception e) {
                    errors.add("케이스 " + i + " 의 argsJson/expectedJson 을 JSON 으로 해석할 수 없습니다.");
                }
            } else {
                out.add(c);
            }
        }
        return out;
    }

    private static String text(JsonNode n, String field, List<String> errors) {
        String v = n.path(field).asText("");
        if (v.isBlank()) { errors.add(field + " 가 비어 있습니다."); return null; }
        return v;
    }

    private static void checkCases(String name, JsonNode arr, int min, List<String> errors) {
        if (!arr.isArray() || arr.size() < min) { errors.add(name + " 는 " + min + "개 이상이어야 합니다."); return; }
        for (int i = 0; i < arr.size(); i++) {
            JsonNode c = arr.get(i);
            if (!c.path("args").isArray()) errors.add(name + "[" + i + "].args 는 배열이어야 합니다.");
            if (!c.has("expected")) errors.add(name + "[" + i + "].expected 가 없습니다.");
        }
    }
}
