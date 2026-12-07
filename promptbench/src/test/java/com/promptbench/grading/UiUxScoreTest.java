package com.promptbench.grading;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UiUxScoreTest {
    private static ScoreCalculator.Part named(List<ScoreCalculator.Part> items, String name) {
        return items.stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow();
    }

    private static final String VP = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width\"></head><body><p>글</p></body></html>";
    private static final String GOOD = "body{color:#222;background:#fff;font-size:16px;margin:0;padding:16px}p{margin:8px}@media(max-width:600px){p{padding:12px}}";

    @Test
    void 좋은_CSS는_다섯_항목_모두_통과() {
        var p = UiUxScore.part(VP, GOOD);
        assertEquals(15.0, p.points());
        assertEquals(5, p.items().size());
        p.items().forEach(i -> assertEquals(3.0, i.points(), i.name() + " " + i.reason()));
    }

    @Test
    void 대비율이_낮으면_글자_대비_0점() {
        var items = UiUxScore.items("<body>글</body>", "body{color:#777;background:#888;font-size:16px}");
        var c = named(items, "글자 대비");
        assertEquals(0, c.points());
        assertTrue(c.reason().contains("4.5:1"), c.reason());
    }

    @Test
    void 본문이_14px_미만이면_글자_크기_0점() {
        var items = UiUxScore.items("<body>글</body>", "body{color:#000;background:#fff;font-size:12px}");
        var f = named(items, "글자 크기");
        assertEquals(0, f.points());
        assertTrue(f.reason().contains("14px"), f.reason());
    }

    @Test
    void 열두_픽셀_미만_글자가_있으면_0점() {
        var items = UiUxScore.items("<body>글</body>", "body{color:#000;background:#fff;font-size:16px}small{font-size:10px}");
        var f = named(items, "글자 크기");
        assertEquals(0, f.points());
        assertTrue(f.reason().contains("10px") || f.reason().contains("12px"), f.reason());
    }

    @Test
    void 고정_너비가_375를_넘으면_가로_넘침_실패() {
        var items = UiUxScore.items("<body>글</body>", "body{color:#000;background:#fff;font-size:16px}.wrap{width:600px}");
        var o = named(items, "가로 넘침");
        assertEquals(0, o.points());
        assertTrue(o.reason().contains("375"), o.reason());
        assertTrue(o.reason().contains("600"), o.reason());
    }

    @Test
    void max_width_100퍼센트면_고정_너비를_허용한다() {
        var items = UiUxScore.items(VP, "body{color:#000;background:#fff;font-size:16px;padding:16px}.wrap{width:600px;max-width:100%}@media(max-width:600px){body{padding:8px}}");
        assertEquals(3.0, named(items, "가로 넘침").points(), named(items, "가로 넘침").reason());
        assertEquals(3.0, named(items, "반응형").points(), named(items, "반응형").reason());
    }

    @Test
    void viewport와_media가_없으면_반응형_실패() {
        var items = UiUxScore.items("<body>글</body>", "body{color:#000;background:#fff;font-size:16px;padding:8px}");
        var r = named(items, "반응형");
        assertEquals(0, r.points());
        assertTrue(r.reason().contains("viewport") || r.reason().contains("media"), r.reason());
    }

    @Test
    void 고유_색이_많으면_일관성_감점() {
        String css = "body{color:#000;background:#fff;font-size:16px;padding:8px}"
                + ".a{color:#ff0000}.b{color:#00aa00}.c{color:#0000ff}.d{color:#ffcc00}.e{color:#aa00aa}.f{color:#00cccc}.g{color:#ff7f00}";
        var items = UiUxScore.items(VP, css + "@media(max-width:600px){body{padding:12px}}");
        var c = named(items, "색·간격 일관성");
        assertTrue(c.points() < 3, c.reason());
        assertTrue(c.reason().contains("색"), c.reason());
    }

    @Test
    void 빈_페이지는_모든_항목_0점() {
        var p = UiUxScore.part("", "");
        assertEquals(0, p.points());
        p.items().forEach(i -> assertEquals(0, i.points()));
    }

    @Test
    void 조상_배경을_써서_대비를_본다() {
        String css = "body{color:#222;background:#fff;font-size:16px}footer{background:#3e2723;color:#f5e6d3}footer strong{color:#fff}";
        var items = UiUxScore.items("<body><footer><strong>x</strong></footer></body>", css);
        assertEquals(3.0, named(items, "글자 대비").points(), named(items, "글자 대비").reason());
    }

    @Test
    void 기본_검정_흰_배경은_대비_통과() {
        var items = UiUxScore.items("<body><p>글</p></body>", "body{font-size:16px}");
        assertEquals(3.0, named(items, "글자 대비").points(), named(items, "글자 대비").reason());
    }

    @Test
    void 같은_CSS면_같은_결과() {
        assertEquals(UiUxScore.part(VP, GOOD), UiUxScore.part(VP, GOOD));
    }
}