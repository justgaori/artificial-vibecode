package com.promptbench.grading;

import com.promptbench.domain.Problem;
import com.promptbench.domain.SolveSession;
import com.promptbench.service.SessionService;
import com.promptbench.service.SiteGuide;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FixesTest {
    @Test
    void referenceFallsBackToCacheWhenSiteIsDown() throws Exception {
        long problemId = 990001, sessionId = 990001;
        String url = "http://127.0.0.1:9/";
        Path cache = Path.of("data", "refcache");
        Files.createDirectories(cache);
        Path png = cache.resolve("p" + problemId + "-home.png");
        ImageIO.write(new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB), "png", png.toFile());
        Files.writeString(cache.resolve("p" + problemId + "-home.url"), url);
        try {
            SiteShot.RefShot ref = SiteShot.captureReference(sessionId, problemId, url);
            assertNotNull(ref.image());
            assertTrue(ref.label().contains("저장본 사용"), ref.label());
            assertEquals(ref.label(), SiteShot.refSourceLabel(sessionId));
        } finally {
            Files.deleteIfExists(png);
            Files.deleteIfExists(cache.resolve("p" + problemId + "-home.url"));
            try (var w = Files.walk(SiteShot.shotDir(sessionId))) {
                w.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    @Test
    void siteGuideListsFieldNamesWithoutValues() {
        Problem p = new Problem();
        p.setReferenceSolution("{\"html\":\"\",\"css\":\"\",\"jsp\":\"\"}");
        p.setTestsJson("[{\"args\":[{\"page\":\"home\",\"cafeName\":\"비밀값\",\"items\":[{\"name\":\"a\",\"price\":\"1\"}]}]},{\"args\":[{\"page\":\"detail\",\"selectedName\":\"x\"}]}]");
        String g = SiteGuide.of(p);
        assertTrue(g.contains("${cafeName}") && g.contains("${selectedName}") && g.contains("${item.name}") && g.contains("home, detail"), g);
        assertFalse(g.contains("비밀값"));
    }

    @Test
    void leaderboardSkipsExcludedMockAndTokenlessSessions() {
        SolveSession s = new SolveSession();
        s.setPromptTokens(10);
        assertTrue(SessionService.onLeaderboard(s));
        s.setMockFallback(true);
        assertFalse(SessionService.onLeaderboard(s));
        s.setMockFallback(null); s.setExcluded(true);
        assertFalse(SessionService.onLeaderboard(s));
        SolveSession zero = new SolveSession();
        assertFalse(SessionService.onLeaderboard(zero));
    }
}