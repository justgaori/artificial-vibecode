package com.promptbench.grading;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class JsSandboxTest {
    static JsSandbox box;

    @BeforeAll static void init() { box = new JsSandbox(2, 50_000_000L); }
    @AfterAll static void done() { box.close(); }

    @Test
    void runsFunctionAndReturnsJson() {
        ExecutionOutput o = box.run(0, "function add(a, b) { console.log('x'); return [a + b, {k: true}]; }", "add", "[2, 3]", 3000);
        assertThat(o.ok()).isTrue();
        assertThat(o.result()).isEqualTo("[5,{\"k\":true}]");
    }

    @Test
    void syntaxErrorDoesNotIncludeTheWholeSource() {
        String code = "function f(a) { return {a:1 b:2}; }";
        ExecutionOutput o = box.run(0, code, "f", "[1]", 2000);
        assertThat(o.ok()).isFalse();
        assertThat(o.error()).contains("Expected comma");
        assertThat(o.error()).doesNotContain("return {a:1");
        assertThat(o.error().length()).isLessThan(180);
    }

    @Test
    void infiniteLoopTimesOut() {
        long t0 = System.currentTimeMillis();
        ExecutionOutput o = box.run(0, "function f() { while (true) {} }", "f", "[]", 500);
        assertThat(o.ok()).isFalse();
        assertThat(o.error()).containsAnyOf("시간 초과", "실행 한도");
        assertThat(System.currentTimeMillis() - t0).isLessThan(8000);
    }

    @Test
    void blocksHostAndIo() {
        for (String body : new String[]{
                "return Java.type('java.lang.System').exit(1);",
                "return typeof require === 'function' ? require('fs') : null.x;",
                "return load('/etc/passwd');",
                "return Polyglot.eval('js', '1');",
                "return typeof process !== 'undefined' ? process.env : null.x;"}) {
            ExecutionOutput o = box.run(0, "function f() { " + body + " }", "f", "[]", 2000);
            assertThat(o.ok()).as(body).isFalse();
        }
    }

    @Test
    void dangerousGlobalsAreMissing() {
        ExecutionOutput o = box.run(0, "function f() { return [typeof Java, typeof Polyglot, typeof Graal, typeof load, typeof print, typeof require, typeof process, typeof fetch]; }", "f", "[]", 2000);
        assertThat(o.result()).isEqualTo("[\"undefined\",\"undefined\",\"undefined\",\"undefined\",\"undefined\",\"undefined\",\"undefined\",\"undefined\"]");
    }

    @Test
    void missingFunctionAndBadName() {
        assertThat(box.run(0, "function g() {}", "f", "[]", 2000).error()).contains("찾을 수 없습니다");
        assertThat(box.run(0, "", "a;b", "[]", 2000).ok()).isFalse();
    }
}
