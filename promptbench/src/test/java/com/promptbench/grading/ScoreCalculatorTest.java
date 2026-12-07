package com.promptbench.grading;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScoreCalculatorTest {

    /** 글자처럼 검은·흰 세로줄이 촘촘한 칸을 from~to 높이에 그린다. */
    private static void text(BufferedImage img, double from, double to) {
        int y0 = (int) (img.getHeight() * from), y1 = (int) (img.getHeight() * to);
        for (int y = y0; y < y1; y++) for (int x = 0; x < img.getWidth(); x++)
            img.setRGB(x, y, (x / 4) % 2 == 0 ? 0x000000 : 0xFFFFFF);
    }

    private static BufferedImage blank() {
        BufferedImage img = new BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 600);
        g.dispose();
        return img;
    }

    private static BufferedImage full() {
        BufferedImage img = blank();
        text(img, 0, 1);
        return img;
    }

    private static List<ScoreCalculator.Screen> six(BufferedImage img, boolean passed) {
        return List.of(new ScoreCalculator.Screen("detail", passed, img), new ScoreCalculator.Screen("list", passed, img),
                new ScoreCalculator.Screen("home", passed, img), new ScoreCalculator.Screen("list", passed, img),
                new ScoreCalculator.Screen("detail", passed, img), new ScoreCalculator.Screen("list", passed, img));
    }

    private static final String GOOD_HTML = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"></head><body><h1>카페</h1><p>소개</p></body></html>";
    private static final String GOOD_CSS = "body{color:#222;background:#fff;font-size:16px;margin:0;padding:16px}p{font-size:16px;margin:8px 0}h1{font-size:24px}@media(max-width:600px){body{padding:12px}}";

    @Test
    void 꽉_찬_화면과_좋은_CSS면_100점() {
        var r = ScoreCalculator.score(six(full(), true), GOOD_HTML, GOOD_CSS);
        assertEquals(100.0, r.total());
        assertEquals("후보 우수", r.grade());
        assertEquals("SCORE3", r.version());
        assertEquals(3, r.parts().size());
        assertEquals(40.0, r.parts().get(0).points());
        assertEquals(20.0, r.parts().get(1).points());
        assertEquals(40.0, r.parts().get(2).points());
        r.parts().get(2).items().forEach(i -> assertEquals(8.0, i.max()));
        assertEquals(5, r.parts().get(2).items().size());
    }

    @Test
    void 빈_화면과_빈_코드는_0점() {
        var r = ScoreCalculator.score(six(blank(), false), "", "");
        assertEquals(0.0, r.parts().get(0).points());
        assertEquals(0.0, r.parts().get(1).points());
        assertEquals(0.0, r.parts().get(2).points());
        assertEquals("보완 필요", r.grade());
        assertTrue(r.parts().get(0).reason().contains("0/6"));
        assertTrue(r.parts().get(2).reason().contains("비어"));
    }

    @Test
    void 화면_통과는_화면_수로_나눈다() {
        BufferedImage img = full();
        var screens = List.of(new ScoreCalculator.Screen("home", true, img), new ScoreCalculator.Screen("list", true, img),
                new ScoreCalculator.Screen("detail", false, img));
        assertEquals(26.7, ScoreCalculator.screenPart(screens).points());
        assertTrue(ScoreCalculator.screenPart(screens).reason().contains("detail(3번)"));
    }

    @Test
    void 허전한_구간은_반점() {
        assertEquals(0, ScoreCalculator.zoneCredit(0.1));
        assertEquals(0.5, ScoreCalculator.zoneCredit(0.5));
        assertEquals(1, ScoreCalculator.zoneCredit(0.9));
        BufferedImage img = blank();
        text(img, 0, 0.82);
        assertEquals(16.0, ScoreCalculator.zonePart(six(img, true)).points());
        assertTrue(ScoreCalculator.zonePart(six(img, true)).reason().contains("바닥 없음 6화면"));
    }

    @Test
    void 같은_입력이면_같은_점수() {
        BufferedImage img = blank();
        text(img, 0, 0.3);
        text(img, 0.6, 0.7);
        var a = ScoreCalculator.score(six(img, true), GOOD_HTML, GOOD_CSS);
        var b = ScoreCalculator.score(six(img, true), GOOD_HTML, GOOD_CSS);
        assertEquals(a, b);
    }

    @Test
    void 등급_경계() {
        assertEquals("후보 우수", ScoreCalculator.grade(90));
        assertEquals("통과", ScoreCalculator.grade(89.9));
        assertEquals("통과", ScoreCalculator.grade(70));
        assertEquals("보완 필요", ScoreCalculator.grade(69.9));
    }

    @Test
    void 참고_화면은_점수에_넣지_않는다() {
        var withCss = ScoreCalculator.score(six(full(), true), GOOD_HTML, GOOD_CSS);
        assertTrue(withCss.parts().stream().noneMatch(p -> p.name().contains("유사")));
        assertEquals("UI/UX 디자인", withCss.parts().get(2).name());
    }
}