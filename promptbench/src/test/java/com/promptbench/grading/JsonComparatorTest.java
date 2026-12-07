package com.promptbench.grading;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsonComparatorTest {
    private final ObjectMapper m = new ObjectMapper();

    private JsonNode j(String s) throws Exception { return m.readTree(s); }

    @Test
    void 정수와_실수는_같은_값이면_같다() throws Exception {
        assertThat(JsonComparator.equivalent(j("1"), j("1.0"))).isTrue();
        assertThat(JsonComparator.equivalent(j("0.30000000000000004"), j("0.3"))).isTrue();
        assertThat(JsonComparator.equivalent(j("1"), j("2"))).isFalse();
    }

    @Test
    void 객체_키_순서는_무시한다() throws Exception {
        assertThat(JsonComparator.equivalent(j("{\"a\":1,\"b\":[1,2]}"), j("{\"b\":[1,2],\"a\":1}"))).isTrue();
        assertThat(JsonComparator.equivalent(j("{\"a\":1}"), j("{\"a\":1,\"b\":2}"))).isFalse();
    }

    @Test
    void 배열은_순서를_비교하고_타입이_다르면_다르다() throws Exception {
        assertThat(JsonComparator.equivalent(j("[1,2]"), j("[2,1]"))).isFalse();
        assertThat(JsonComparator.equivalent(j("\"1\""), j("1"))).isFalse();
        assertThat(JsonComparator.equivalent(j("null"), null)).isTrue();
        assertThat(JsonComparator.equivalent(j("true"), j("true"))).isTrue();
    }
}
