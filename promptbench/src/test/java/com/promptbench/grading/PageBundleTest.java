package com.promptbench.grading;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PageBundleTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void 세_파일을_합치고_예시_값을_넣는다() throws Exception {
        String code = """
                {"html":"<!doctype html><html><head><title>가게</title></head><body><h1>${shop}</h1></body></html>","css":"h1{color:red}","jsp":"<p>${page}</p>"}
                """;
        String html = PageBundle.render(code, mapper.readTree("[{\"shop\":\"온기\",\"page\":\"list\"}]"));
        assertThat(html).contains("<h1>온기</h1>");
        assertThat(html).contains("<p>list</p>");
        assertThat(html).contains("h1{color:red}");
        assertThat(html.indexOf("<p>list</p>")).isLessThan(html.indexOf("</body>"));
    }

    @Test
    void 페이지와_목록에_따라_문구가_바뀐다() throws Exception {
        String code = """
                {"html":"<!doctype html><html><head></head><body></body></html>","css":"","jsp":"<% if page == \\"list\\" %><% if empty items %>없음<% end %><% for item in items %>${item.name}<% end %><% else %>홈<% end %>"}
                """;
        assertThat(PageBundle.render(code, mapper.readTree("[{\"page\":\"list\",\"items\":[]}]"))).contains("없음").doesNotContain("홈");
        assertThat(PageBundle.render(code, mapper.readTree("[{\"page\":\"list\",\"items\":[{\"name\":\"커피\"}]}]"))).contains("커피").doesNotContain("없음");
        assertThat(PageBundle.render(code, mapper.readTree("[{\"page\":\"home\",\"items\":[]}]"))).contains("홈").doesNotContain("없음");
    }

    @Test
    void 목록이_비면_안내_문구가_남는다() throws Exception {
        String html = """
                <!doctype html><html><body>
                <% if page == "list" %>
                <h2>메뉴 목록</h2>
                <% if empty items %><p>등록된 메뉴가 없습니다</p><% end %>
                <% for item in items %><p>${item.name} ${item.price}원</p><% end %>
                <% end %>
                </body></html>
                """;
        String code = mapper.writeValueAsString(java.util.Map.of("html", html, "css", "", "jsp", ""));
        String out = PageBundle.render(code, mapper.readTree("[{\"page\":\"list\",\"items\":[]}]"));
        assertThat(out).contains("등록된 메뉴가 없습니다");
        String priced = PageBundle.render(code, mapper.readTree("[{\"page\":\"list\",\"items\":[{\"name\":\"라떼\",\"price\":4500}]}]"));
        assertThat(priced).contains("4500원").doesNotContain("등록된 메뉴가 없습니다");
    }

    @Test
    void 기준_페이지에_없는_글이_있으면_불일치() throws Exception {
        var diff = com.promptbench.grading.PageCompare.judge(
                "<header>솔바람</header><main>소개</main>",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(diff.passed()).isFalse();
        assertThat(diff.missing()).contains("메뉴").contains("푸터");
        var ok = com.promptbench.grading.PageCompare.judge(
                "<header><h1>솔바람</h1></header><nav><a href=\"#\">홈</a><a href=\"#\">메뉴</a><a href=\"#\">상세</a></nav><main><h2>소개</h2></main><footer>안내</footer><style>body{font-size:16px;padding:16px;color:#222;background:#fff}</style>",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(ok.passed()).isTrue();
        var cheat = com.promptbench.grading.PageCompare.judge(
                "<header><h1>솔바람</h1></header><nav><a>홈</a><a>메뉴</a></nav><main>소개</main><footer>안내</footer><!-- padding font color -->",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(cheat.passed()).isFalse();
        assertThat(cheat.missing()).contains("여백").contains("글꼴").contains("색");
        var tiny = com.promptbench.grading.PageCompare.judge(
                "<header><h1>솔바람</h1></header><nav><a>홈</a><a>메뉴</a></nav><main>소개</main><footer>안내</footer><style>body{padding:1px;font-size:1px;color:#fff;background:#fff}</style>",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(tiny.passed()).isFalse();
        assertThat(tiny.missing()).contains("여백").contains("글꼴").contains("대비");
        var dump = com.promptbench.grading.PageCompare.judge(
                "<header><h1>솔바람</h1></header><nav><a>홈</a><a>메뉴</a></nav><main>소개 비어 있습니다</main><footer>안내</footer><style>body{padding:16px;font-size:16px;color:#222;background:#fff}</style>",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(dump.missing()).contains("다른 화면");
        var hidden = com.promptbench.grading.PageCompare.judge(
                "<header><h1>솔바람</h1></header><nav><a>홈</a><a>메뉴</a><a>상세</a></nav><main><div class=\"hide\">소개</div></main><footer>안내</footer><style>body{padding:16px;font-size:16px;color:#222;background:#fff}.hide{display:none}</style>",
                mapper.readTree("{\"page\":\"home\",\"cafeName\":\"솔바람\",\"notice\":\"소개\"}"));
        assertThat(hidden.passed()).isFalse();
        assertThat(hidden.missing()).contains("소개");
    }
}
