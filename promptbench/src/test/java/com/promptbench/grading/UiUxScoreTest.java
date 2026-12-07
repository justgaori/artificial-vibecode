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
        assertEquals(40.0, p.points());
        assertEquals(5, p.items().size());
        p.items().forEach(i -> assertEquals(8.0, i.points(), i.name() + " " + i.reason()));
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
        var items = UiUxScore.items("<body><p>글</p></body>", "body{color:#000;background:#fff;font-size:12px}");
        var f = named(items, "글자 크기");
        assertEquals(0, f.points());
        assertTrue(f.reason().contains("14px"), f.reason());
    }

    @Test
    void 열두_픽셀_미만_글자가_있으면_0점() {
        var items = UiUxScore.items("<body><p>본문 글이 길게 이어집니다 본문 글이 길게 이어집니다</p><small>작음</small></body>",
                "body{color:#000;background:#fff;font-size:16px}small{font-size:10px}");
        var f = named(items, "글자 크기");
        assertEquals(0, f.points());
        assertTrue(f.reason().contains("10px") || f.reason().contains("12px"), f.reason());
    }

    @Test
    void 고정_너비가_375를_넘으면_가로_넘침_실패() {
        var items = UiUxScore.items("<body><div class=\"wrap\">글</div></body>", "body{color:#000;background:#fff;font-size:16px}.wrap{width:600px}");
        var o = named(items, "가로 넘침");
        assertEquals(0, o.points());
        assertTrue(o.reason().contains("375"), o.reason());
        assertTrue(o.reason().contains("600"), o.reason());
    }

    @Test
    void max_width_100퍼센트면_고정_너비를_허용한다() {
        String html = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width\"></head><body><div class=\"wrap\">글</div></body></html>";
        var items = UiUxScore.items(html, "body{color:#000;background:#fff;font-size:16px;padding:16px}.wrap{width:600px;max-width:100%}@media(max-width:600px){body{padding:8px}}");
        assertEquals(8.0, named(items, "가로 넘침").points(), named(items, "가로 넘침").reason());
        assertEquals(8.0, named(items, "반응형").points(), named(items, "반응형").reason());
    }

    @Test
    void viewport와_media가_없으면_반응형_실패() {
        var items = UiUxScore.items("<body><p>글</p></body>", "body{color:#000;background:#fff;font-size:16px;padding:8px}");
        var r = named(items, "반응형");
        assertEquals(0, r.points());
        assertTrue(r.reason().contains("viewport") || r.reason().contains("media"), r.reason());
    }

    @Test
    void 고유_색이_많으면_일관성_감점() {
        String html = VP.replace("<p>글</p>", "<p class=\"a\">a</p><p class=\"b\">b</p><p class=\"c\">c</p><p class=\"d\">d</p><p class=\"e\">e</p><p class=\"f\">f</p><p class=\"g\">g</p>");
        String css = "body{color:#000;background:#fff;font-size:16px;padding:8px}"
                + ".a{color:#ff0000}.b{color:#00aa00}.c{color:#0000ff}.d{color:#ffcc00}.e{color:#aa00aa}.f{color:#00cccc}.g{color:#ff7f00}";
        var c = named(UiUxScore.items(html, css + "@media(max-width:600px){body{padding:12px}}"), "색·간격 일관성");
        assertTrue(c.points() < 8, c.reason());
        assertTrue(c.reason().contains("색"), c.reason());
    }

    @Test
    void 빈_페이지는_모든_항목_0점() {
        var p = UiUxScore.part("", "");
        assertEquals(0, p.points());
        p.items().forEach(i -> assertEquals(0, i.points()));
    }

    @Test
    void 기본_검정_흰_배경은_대비_통과() {
        var items = UiUxScore.items("<body><p>글</p></body>", "body{font-size:16px}");
        assertEquals(8.0, named(items, "글자 대비").points(), named(items, "글자 대비").reason());
    }

    @Test
    void 같은_CSS면_같은_결과() {
        assertEquals(UiUxScore.part(VP, GOOD), UiUxScore.part(VP, GOOD));
    }

    // ---- 형식 점검(2026-12-07)에서 찾은 오판 ----

    @Test
    void 조상_배경을_써서_대비를_본다_클래스_하나짜리_선택자도() {
        // 예전에는 .footer-strong 만 보고 흰 글자 / 페이지 흰 배경(1.1:1)이라 실패로 읽었다.
        String html = "<body><div class=\"site-footer\"><strong class=\"footer-strong\">가게</strong></div></body>";
        String css = "body{color:#222;background:#fff;font-size:16px}.site-footer{background:#3e2723;color:#f5e6d3}.footer-strong{color:#fff}";
        assertEquals(8.0, named(UiUxScore.items(html, css), "글자 대비").points(), named(UiUxScore.items(html, css), "글자 대비").reason());
    }

    @Test
    void style_태그와_JSP의_인라인_스타일도_읽는다() {
        String html = "<html><head><meta name=\"viewport\" content=\"width=device-width\"><style>body{color:#000;background:#fff;font-size:16px}@media(max-width:600px){body{padding:8px}}</style></head><body><p>글</p>";
        assertEquals(8.0, named(UiUxScore.items(html, "", "</body></html>"), "반응형").points());
        String jsp = "<p style=\"color:#999;background:#aaa\">연한 글자</p></body></html>";
        var c = named(UiUxScore.items(html, "", jsp), "글자 대비");
        assertEquals(0, c.points(), c.reason());
    }

    @Test
    void body_인라인_스타일의_어두운_배경에서_밝은_글자는_통과() {
        String html = "<html><body style=\"background:#111;color:#eee;font-size:16px\"><p>밝은 글</p></body></html>";
        assertEquals(8.0, named(UiUxScore.items(html, ""), "글자 대비").points(), named(UiUxScore.items(html, ""), "글자 대비").reason());
    }

    @Test
    void CSS_변수와_hsl_이름_색으로_숨긴_낮은_대비도_잡는다() {
        String html = "<body><p>글</p></body>";
        String bad = ":root{--fg:hsl(0,0%,55%);--bg:hsl(0,0%,80%)}body{color:var(--fg);background:var(--bg);font-size:16px}";
        var c = named(UiUxScore.items(html, bad), "글자 대비");
        assertEquals(0, c.points(), c.reason());
        String good = ":root{--fg:rgb(27,43,38);--bg:hsl(150,22%,95%)}body{color:var(--fg);background:var(--bg);font-size:16px}p{color:navy}";
        assertEquals(8.0, named(UiUxScore.items(html, good), "글자 대비").points(), named(UiUxScore.items(html, good), "글자 대비").reason());
        assertEquals(8.0, named(UiUxScore.items(html, "body{color:white;background:black;font-size:16px}p{color:#fff}"), "글자 대비").points());
        // 대체값이 있는 var()
        assertEquals(0, named(UiUxScore.items(html, "body{color:var(--none,#999);background:#aaa;font-size:16px}"), "글자 대비").points());
    }

    @Test
    void 알파가_있는_색은_배경과_섞어서_본다() {
        String html = "<body><p>글</p></body>";
        assertEquals(0, named(UiUxScore.items(html, "body{background:#fff;color:rgba(0,0,0,0.3);font-size:16px}"), "글자 대비").points());
        assertEquals(8.0, named(UiUxScore.items(html, "body{background:#fff;color:rgba(0,0,0,0.9);font-size:16px}"), "글자 대비").points());
    }

    @Test
    void 큰_글자는_3대1이면_통과() {
        String html = "<body><h2>큰 제목</h2></body>";
        // #888 / #fff = 3.5:1: 본문 크기면 실패, 제목(1.5em=24px)이면 통과
        assertEquals(8.0, named(UiUxScore.items(html, "body{background:#fff;font-size:16px}h2{color:#888;margin:0}"), "글자 대비").points());
        assertEquals(0, named(UiUxScore.items("<body><p>작은 글</p></body>", "body{background:#fff;font-size:16px}p{color:#888}"), "글자 대비").points());
    }

    @Test
    void 링크의_기본_파란색도_배경과_비교한다() {
        String html = "<body><a href=\"#\">링크</a></body>";
        assertEquals(0, named(UiUxScore.items(html, "body{background:#111;color:#eee;font-size:16px}"), "글자 대비").points());
        assertEquals(8.0, named(UiUxScore.items(html, "body{background:#111;color:#eee;font-size:16px}a{color:#9cf}"), "글자 대비").points());
    }

    @Test
    void em_퍼센트_rem_글자_크기를_px로_바꿔_본다() {
        String p = "<body><p>본문입니다 본문입니다 본문입니다</p></body>";
        assertEquals(8.0, named(UiUxScore.items(p, "body{color:#000;background:#fff;font-size:100%}p{font-size:1.1em}"), "글자 크기").points());
        assertEquals(0, named(UiUxScore.items(p, "body{color:#000;background:#fff;font-size:100%}p{font-size:80%}"), "글자 크기").points());   // 12.8px < 14px
        assertEquals(0, named(UiUxScore.items(p, "html{font-size:10px}body{color:#000;background:#fff}p{font-size:1.2rem}"), "글자 크기").points()); // 12px < 14px
        assertEquals(8.0, named(UiUxScore.items(p, "body{color:#000;background:#fff;font:15px/1.5 sans-serif}"), "글자 크기").points());
        assertEquals(0, named(UiUxScore.items(p, "body{color:#000;background:#fff;font:13px/1.5 sans-serif}"), "글자 크기").points());
    }

    @Test
    void 제목_기본_크기와_부모_기준_em을_따른다() {
        String html = "<body><div class=\"box\"><span>가나다 라마바 사아자</span></div></body>";
        // box 14px, span 0.8em = 11.2px
        assertEquals(0, named(UiUxScore.items(html, "body{color:#000;background:#fff;font-size:16px}.box{font-size:14px}span{font-size:0.8em}"), "글자 크기").points());
    }

    @Test
    void 너비_vw_퍼센트_min_은_넘침이_아니다() {
        String html = "<body><div class=\"a\">글</div></body>";
        String base = "body{color:#000;background:#fff;font-size:16px}";
        assertEquals(8.0, named(UiUxScore.items(html, base + ".a{width:1100px;max-width:94vw}"), "가로 넘침").points());
        assertEquals(8.0, named(UiUxScore.items(html, base + ".a{width:min(1100px,100%)}"), "가로 넘침").points());
        assertEquals(8.0, named(UiUxScore.items(html, base + ".a{width:90%}"), "가로 넘침").points());
        assertEquals(0, named(UiUxScore.items(html, base + ".a{width:1100px}"), "가로 넘침").points());
        assertEquals(0, named(UiUxScore.items(html, base + ".a{min-width:600px}"), "가로 넘침").points());
    }

    @Test
    void 스크롤_상자_안의_넓은_표는_넘침이_아니다() {
        String html = "<body><div class=\"scroll\"><div class=\"wide\">글</div></div></body>";
        String css = "body{color:#000;background:#fff;font-size:16px}.scroll{overflow-x:auto}.wide{width:900px}";
        assertEquals(8.0, named(UiUxScore.items(html, css), "가로 넘침").points());
    }

    @Test
    void 좁은_화면_media에서_고친_너비는_375에서_통과() {
        String html = "<body><div class=\"a\">글</div></body>";
        String css = "body{color:#000;background:#fff;font-size:16px}.a{width:800px}@media(max-width:600px){.a{width:100%}}";
        var o = named(UiUxScore.items(html, css), "가로 넘침");
        assertEquals(8.0, o.points(), o.reason());   // 1280 에서는 800px 이 화면 안이고, 375 는 100% 로 줄어든다
    }

    @Test
    void print_와_prefers_media_는_적용하지_않는다() {
        String html = "<body><p>글</p></body>";
        String css = "body{color:#000;background:#fff;font-size:16px}@media print{body{color:#fff}}@media (prefers-color-scheme:dark){body{background:#000}}";
        assertEquals(8.0, named(UiUxScore.items(html, css), "글자 대비").points());
    }

    @Test
    void import_문이_첫_규칙을_삼키지_않는다() {
        String html = "<body><p>글</p></body>";
        String css = "@import url(\"x.css\");\n@charset \"utf-8\";\nbody{color:#999;background:#aaa;font-size:16px}";
        assertEquals(0, named(UiUxScore.items(html, css), "글자 대비").points());
    }

    @Test
    void 우선순위와_important를_따른다() {
        String html = "<body><p class=\"x\" id=\"y\">글</p></body>";
        String base = "body{background:#fff;font-size:16px}";
        assertEquals(8.0, named(UiUxScore.items(html, base + "#y{color:#000}.x{color:#aaa}"), "글자 대비").points());          // id 가 이긴다
        assertEquals(0, named(UiUxScore.items(html, base + ".x{color:#aaa!important}#y{color:#000}"), "글자 대비").points());   // important 가 이긴다
    }

    @Test
    void 그라데이션_배경_위_글자는_판단에서_뺀다() {
        String html = "<body><p>글</p></body>";
        var c = named(UiUxScore.items(html, "body{background:linear-gradient(#000,#fff);color:#777;font-size:16px}"), "글자 대비");
        assertEquals(8.0, c.points(), c.reason());
        assertTrue(c.reason().contains("판단에서 뺐습니다"), c.reason());
    }
}