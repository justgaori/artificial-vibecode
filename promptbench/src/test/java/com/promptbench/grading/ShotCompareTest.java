package com.promptbench.grading;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class ShotCompareTest {
    private static BufferedImage rgb(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    }

    private static void fill(Graphics2D g, Color c, int x, int y, int w, int h) {
        g.setColor(c);
        g.fillRect(x, y, w, h);
    }

    /** 머리글·메뉴·본문(아래쪽)·바닥이 있는 일반적인 카페 화면. */
    private static BufferedImage cafeFull() {
        BufferedImage im = rgb(200, 100);
        Graphics2D s = im.createGraphics();
        fill(s, new Color(80, 50, 30), 0, 0, 200, 14);
        fill(s, new Color(180, 160, 140), 0, 14, 200, 10);
        fill(s, new Color(250, 245, 235), 0, 24, 200, 76);
        s.setColor(Color.BLACK);
        s.drawString("카페", 8, 12);
        s.drawString("홈 메뉴", 8, 22);
        s.drawString("소개와 공지", 8, 40);
        s.drawString("아메리카노 4500", 8, 70);
        s.drawString("안내", 8, 94);
        s.dispose();
        return im;
    }

    private static BufferedImage blank() {
        BufferedImage im = rgb(200, 100);
        Graphics2D b = im.createGraphics();
        b.setColor(Color.WHITE);
        b.fillRect(0, 0, 200, 100);
        b.dispose();
        return im;
    }

    private static BufferedImage noisy() {
        BufferedImage noisy = rgb(200, 100);
        for (int y = 0; y < 100; y++) for (int x = 0; x < 200; x++) noisy.setRGB(x, y, (x * 17 + y * 31) | 0xff000000);
        return noisy;
    }

    @Test
    void 빈_화면은_참고보다_비어_있다고_적는다() {
        BufferedImage full = rgb(200, 100);
        Graphics2D g = full.createGraphics();
        for (int y = 0; y < 100; y++) {
            g.setColor(new Color(y * 2, 40, 80 + y));
            g.drawLine(0, y, 200, y);
            g.setColor(Color.WHITE);
            g.drawString("menu item " + y, 8, y);
        }
        g.dispose();
        ShotCompare.Review review = ShotCompare.compare(blank(), full);
        assertThat(review.passed()).isFalse();
        assertThat(review.text()).contains("없는 부분").contains("머리글").contains("메뉴").contains("본문")
                .contains("상품 사진은 보지 않았습니다");
        ShotCompare.Review ok = ShotCompare.compare(cafeFull(), noisy());
        assertThat(ok.passed()).isTrue();
        assertThat(ok.text()).contains("상품 사진은 보지 않았습니다");
    }

    @Test
    void 본문이_위쪽에만_있어도_통과하고_바닥이_없으면_피드백만_한다() {
        BufferedImage im = rgb(200, 100);
        Graphics2D s = im.createGraphics();
        fill(s, new Color(80, 50, 30), 0, 0, 200, 14);
        fill(s, new Color(180, 160, 140), 0, 14, 200, 10);
        fill(s, new Color(250, 245, 235), 0, 24, 200, 76);
        s.setColor(Color.BLACK);
        s.drawString("카페", 8, 12);
        s.drawString("홈 메뉴", 8, 22);
        s.drawString("소개와 공지", 8, 40);
        s.dispose();
        ShotCompare.Review review = ShotCompare.compare(im, noisy());
        assertThat(review.passed()).isTrue();
        assertThat(review.text()).contains("상품 사진은 보지 않았습니다");
        assertThat(review.text()).doesNotContain("없는 부분");
        assertThat(review.text()).contains("부족한 부분").contains("바닥");
    }

    @Test
    void 머리글과_메뉴만_있고_본문이_없으면_실패한다() {
        BufferedImage im = rgb(200, 100);
        Graphics2D s = im.createGraphics();
        fill(s, new Color(80, 50, 30), 0, 0, 200, 14);
        fill(s, new Color(180, 160, 140), 0, 14, 200, 10);
        fill(s, new Color(250, 245, 235), 0, 24, 200, 76);
        s.setColor(Color.BLACK);
        s.drawString("카페", 8, 12);
        s.drawString("홈 메뉴", 8, 22);
        s.dispose();
        ShotCompare.Review review = ShotCompare.compare(im, noisy());
        assertThat(review.passed()).isFalse();
        assertThat(review.text()).contains("없는 부분").contains("본문").contains("상품 사진은 보지 않았습니다");
        assertThat(review.text()).doesNotContain("없는 부분: 머리글");
    }
}
