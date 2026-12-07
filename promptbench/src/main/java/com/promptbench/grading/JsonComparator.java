package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * 채점용 JSON 비교. 객체 키 순서는 무시하고, 숫자는 정수/실수 구분 없이 1e-9 오차로 비교한다.
 */
public final class JsonComparator {
    private static final double EPS = 1e-9;

    private JsonComparator() {}

    public static boolean equivalent(JsonNode a, JsonNode b) {
        if (a == null || a.isMissingNode()) a = com.fasterxml.jackson.databind.node.NullNode.getInstance();
        if (b == null || b.isMissingNode()) b = com.fasterxml.jackson.databind.node.NullNode.getInstance();
        if (a.isNumber() && b.isNumber()) {
            double x = a.asDouble(), y = b.asDouble();
            return Math.abs(x - y) <= EPS * Math.max(1.0, Math.max(Math.abs(x), Math.abs(y)));
        }
        if (a.getNodeType() != b.getNodeType()) return false;
        if (a.isArray()) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) if (!equivalent(a.get(i), b.get(i))) return false;
            return true;
        }
        if (a.isObject()) {
            if (a.size() != b.size()) return false;
            for (Map.Entry<String, JsonNode> e : a.properties()) {
                if (!b.has(e.getKey()) || !equivalent(e.getValue(), b.get(e.getKey()))) return false;
            }
            return true;
        }
        return a.equals(b);
    }
}
