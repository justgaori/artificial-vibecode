package com.promptbench.grading;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Random;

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

    @Test
    void 꽉_찬_화면이_참고와_같으면_100점() {
        var r = ScoreCalculator.score(six(full(), true), full(), "테스트");
        assertEquals(100.0, r.total());
        assertEquals("후보 우수", r.grade());
        assertEquals("SCORE1", r.version());
        assertEquals(3, r.parts().size());
        assertEquals(60.0, r.parts().get(0).points());
        assertEquals(25.0, r.parts().get(1).points());
        assertEquals(15.0, r.parts().get(2).points());
        assertTrue(r.parts().get(2).reason().contains("테스트"));
    }

    @Test
    void 빈_화면은_통과와_구간_0점() {
        var r = ScoreCalculator.score(six(blank(), false), full(), "테스트");
        assertEquals(0.0, r.parts().get(0).points());
        assertEquals(0.0, r.parts().get(1).points());
        assertEquals(0.0, r.parts().get(2).points()); // 빈 분포 vs 꽉 찬 분포: 1 - 1 = 0
        assertEquals("보완 필요", r.grade());
        assertTrue(r.parts().get(0).reason().contains("0/6"));
    }

    @Test
    void 화면_통과는_화면_수로_나눈다() {
        BufferedImage img = full();
        var screens = List.of(new ScoreCalculator.Screen("home", true, img), new ScoreCalculator.Screen("list", true, img),
                new ScoreCalculator.Screen("detail", false, img));
        assertEquals(40.0, ScoreCalculator.screenPart(screens).points());
        assertTrue(ScoreCalculator.screenPart(screens).reason().contains("detail(3번)"));
    }

    @Test
    void 허전한_구간은_반점() {
        assertEquals(0, ScoreCalculator.zoneCredit(0.1));
        assertEquals(0.5, ScoreCalculator.zoneCredit(0.5));
        assertEquals(1, ScoreCalculator.zoneCredit(0.9));
        // 바닥만 비운 화면: 5구간 중 4구간 → 20점
        BufferedImage img = blank();
        text(img, 0, 0.82);
        assertEquals(20.0, ScoreCalculator.zonePart(six(img, true)).points());
        assertTrue(ScoreCalculator.zonePart(six(img, true)).reason().contains("바닥 없음 6화면"));
    }

    @Test
    void 참고_화면이_없으면_유사도_0점과_이유() {
        var p = ScoreCalculator.similarityPart(six(full(), true), null, "저장본 없음");
        assertEquals(0.0, p.points());
        assertTrue(p.reason().contains("참고 사이트 화면이 없어"));
    }

    @Test
    void 유사도는_홈_화면만_본다() {
        BufferedImage ref = full();
        var screens = List.of(new ScoreCalculator.Screen("home", true, full()), new ScoreCalculator.Screen("list", true, blank()));
        assertEquals(15.0, ScoreCalculator.similarityPart(screens, ref, "x").points());
    }

    @Test
    void 사진처럼_색이_많은_칸은_밀도에_넣지_않는다() {
        BufferedImage photo = blank();
        Random rnd = new Random(1);
        for (int y = 0; y < 600; y++) for (int x = 0; x < 800; x++) photo.setRGB(x, y, rnd.nextInt(0xFFFFFF));
        assertTrue(ShotCompare.detail(photo, 0, 1) > 50);
        assertEquals(0.0, ShotCompare.textDensity(photo, 0, 1));
        assertTrue(ShotCompare.textDensity(full(), 0, 1) > 20);
    }

    @Test
    void 같은_입력이면_같은_점수() {
        BufferedImage img = blank();
        text(img, 0, 0.3);
        text(img, 0.6, 0.7);
        var a = ScoreCalculator.score(six(img, true), full(), "x");
        var b = ScoreCalculator.score(six(img, true), full(), "x");
        assertEquals(a, b);
    }

    @Test
    void 빈_홈_화면은_참고가_반쯤_비어도_유사도_0점() {
        BufferedImage ref = blank();
        text(ref, 0, 0.24); // 참고는 위쪽만 빽빽: 빈 분포와의 차이가 작아도 점수를 주면 안 된다
        var p = ScoreCalculator.similarityPart(List.of(new ScoreCalculator.Screen("home", false, blank())), ref, "x");
        assertEquals(0.0, p.points());
        assertTrue(p.reason().contains("거의 빈 홈 화면 1장"));
    }

    @Test
    void 등급_경계() {
        assertEquals("후보 우수", ScoreCalculator.grade(90));
        assertEquals("통과", ScoreCalculator.grade(89.9));
        assertEquals("통과", ScoreCalculator.grade(70));
        assertEquals("보완 필요", ScoreCalculator.grade(69.9));
    }
}