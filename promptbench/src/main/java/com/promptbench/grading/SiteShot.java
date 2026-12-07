package com.promptbench.grading;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 문제와 같은 분야의 실제 사이트를 찾고, 제출 페이지와 함께 스크린샷을 찍는다. */
public final class SiteShot {
    private static final Path ROOT = Path.of("data", "shots");
    private static final String CHROME = "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";

    private SiteShot() {}

    public static Path shotDir(long sessionId) {
        return ROOT.resolve(Long.toString(sessionId));
    }

    public static String search(String category, String title) {
        String query = "할리스 커피 공식 홈페이지";
        if (category != null && (category.contains("쇼핑") || category.toLowerCase().contains("shop"))) query = "무신사 공식 홈페이지";
        else if (category != null && category.contains("블로그")) query = "네이버 블로그 공식";
        else if (category != null && category.contains("예약")) query = "네이버 예약 공식";
        else if (title != null && !title.isBlank() && !title.contains("카페")) query = title + " 공식 홈페이지";
        try {
            String url = "https://lite.duckduckgo.com/lite/?q=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "Mozilla/5.0")
                    .GET().build();
            String body = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString()).body();
            Matcher m = Pattern.compile("uddg=([^&\"']+)").matcher(body);
            while (m.find()) {
                String found = URLDecoder.decode(m.group(1), StandardCharsets.UTF_8);
                if (!found.startsWith("http") || found.contains("duckduckgo.")) continue;
                String lower = found.toLowerCase();
                if (lower.contains("제작") || lower.contains("homepage") || lower.contains("jd8")
                        || lower.contains("imweb") || lower.contains("sixshop") || lower.contains("wix.com")) continue;
                return found;
            }
        } catch (Exception ignored) {
            /* 검색이 막히면 분야별 기본 사이트를 쓴다. */
        }
        return fallback(category);
    }

    public static String fallback(String category) {
        String c = category == null ? "" : category;
        if (c.contains("쇼핑") || c.toLowerCase().contains("shop")) return "https://www.musinsa.com/";
        if (c.contains("블로그")) return "https://section.blog.naver.com/";
        if (c.contains("예약")) return "https://booking.naver.com/";
        return "https://www.hollys.co.kr/";
    }

    public static BufferedImage captureHtml(long sessionId, String name, String html) {
        try {
            Path dir = Files.createDirectories(shotDir(sessionId));
            Path file = dir.resolve(name + ".html");
            Files.writeString(file, html == null ? "" : html, StandardCharsets.UTF_8);
            Path png = dir.resolve(name + ".png");
            if (shoot(file.toUri().toString(), png)) return ImageIO.read(png.toFile());
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    public static BufferedImage captureUrl(long sessionId, String url) {
        try {
            Path dir = Files.createDirectories(shotDir(sessionId));
            Path png = dir.resolve("ref.png");
            Path note = dir.resolve("ref.url");
            if (Files.exists(png) && Files.exists(note) && url.equals(Files.readString(note).trim())) {
                return ImageIO.read(png.toFile());
            }
            Files.writeString(note, url);
            if (shoot(url, png)) return ImageIO.read(png.toFile());
        } catch (IOException ignored) {
            return null;
        }
        return null;
    }

    private static final Path CACHE = Path.of("data", "refcache");

    /** 참고 사이트 스크린샷과 그 출처(실시간 캡처 / 저장본). */
    public record RefShot(BufferedImage image, String label) {}

    /**
     * 참고 사이트를 찍는다. 성공하면 문제별 저장본(data/refcache/p{문제}-home.png)을 갱신하고,
     * 접속·캡처가 실패하거나 시간이 넘으면 저장본을 쓴다. 출처는 세션 폴더의 ref.source 에 남긴다.
     */
    public static RefShot captureReference(long sessionId, long problemId, String url) {
        try {
            Path dir = Files.createDirectories(shotDir(sessionId));
            Path png = dir.resolve("ref.png");
            Path note = dir.resolve("ref.url");
            Path source = dir.resolve("ref.source");
            if (Files.exists(png) && Files.exists(note) && url.equals(Files.readString(note).trim())) {
                String label = Files.exists(source) ? Files.readString(source, StandardCharsets.UTF_8).trim() : "실시간 캡처";
                return new RefShot(ImageIO.read(png.toFile()), label);
            }
            Files.writeString(note, url);
            Files.createDirectories(CACHE);
            Path cachePng = CACHE.resolve("p" + problemId + "-home.png");
            Path cacheUrl = CACHE.resolve("p" + problemId + "-home.url");
            Files.deleteIfExists(png);
            boolean cached = Files.exists(cachePng) && Files.exists(cacheUrl) && url.equals(Files.readString(cacheUrl).trim());
            boolean up = reachable(url);
            if ((up || !cached) && shoot(url, png)) {
                if (up) {
                    Files.copy(png, cachePng, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Files.writeString(cacheUrl, url);
                }
                Files.writeString(source, "실시간 캡처", StandardCharsets.UTF_8);
                return new RefShot(ImageIO.read(png.toFile()), "실시간 캡처");
            }
            if (cached) {
                Files.copy(cachePng, png, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                String when = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
                        .withZone(java.time.ZoneId.systemDefault())
                        .format(Files.getLastModifiedTime(cachePng).toInstant());
                String label = "실시간 캡처 실패, 저장본 사용(" + when + " 캡처)";
                Files.writeString(source, label, StandardCharsets.UTF_8);
                return new RefShot(ImageIO.read(png.toFile()), label);
            }
            Files.writeString(source, "캡처 실패, 저장본 없음", StandardCharsets.UTF_8);
            return new RefShot(null, "캡처 실패, 저장본 없음");
        } catch (IOException e) {
            return new RefShot(null, "캡처 실패");
        }
    }

    /** 리포트용: 세션의 참고 스크린샷 출처. 기록이 없으면 null. */
    public static String refSourceLabel(long sessionId) {
        try {
            Path source = shotDir(sessionId).resolve("ref.source");
            return Files.exists(source) ? Files.readString(source, StandardCharsets.UTF_8).trim() : null;
        } catch (IOException e) {
            return null;
        }
    }

    /** 사이트가 응답하는지 먼저 본다(꺼진 사이트를 찍으면 오류 화면이 찍히므로). */
    static boolean reachable(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8))
                    .header("User-Agent", "Mozilla/5.0").GET().build();
            int code = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(5)).build()
                    .send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
            return code < 400;
        } catch (Exception e) {
            return false;
        } 
    }

    private static boolean shoot(String target, Path png) {
        if (!Files.exists(Path.of(CHROME))) return false;
        Path profile = png.getParent().resolve("profile-" + png.getFileName());
        try {
            Files.createDirectories(profile);
            Process process = new ProcessBuilder(
                    CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                    "--no-first-run", "--no-default-browser-check",
                    "--user-data-dir=" + profile.toAbsolutePath(),
                    "--window-size=1280,900", "--virtual-time-budget=8000",
                    "--screenshot=" + png.toAbsolutePath(), target)
                    .redirectErrorStream(true)
                    .start();
            boolean done = process.waitFor(25, java.util.concurrent.TimeUnit.SECONDS);
            if (!done) process.destroyForcibly();
            return done && process.exitValue() == 0 && Files.exists(png) && Files.size(png) > 1000;
        } catch (Exception e) {
            return false;
        } finally {
            try (var walk = Files.walk(profile)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }
}
