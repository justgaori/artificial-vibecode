package com.promptbench.grading;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 제출 HTML/CSS를 DOM 으로 읽고 요소마다 계산된 글자색·배경·글자 크기·너비를 구하는 가벼운 스타일 엔진(UI/UX 점수용).
 * 브라우저를 띄우지 않으므로 같은 코드는 항상 같은 결과가 나온다. 지원하는 것: 선택자(jsoup), 상속, 우선순위, !important,
 * 인라인 style, CSS 변수 var(), rem/em/%/vw, 단축 속성(background, font), rgb()/hsl()/이름 색/알파, media(너비 조건).
 * 지원하지 않는 것: 그라데이션·이미지 배경 위 글자, :hover 같은 상태, 자바스크립트로 바뀌는 스타일, 겹친 레이어.
 */
final class StyleEngine {
    static final String UNKNOWN = "\u0000";
    static final int MAXW = Integer.MAX_VALUE;

    record Rgba(int rgb, double a) {}
    record Decl(String prop, String value, boolean important) {}
    record Rule(List<String> sels, List<Decl> decls, int order, int max, int min, int origin) {}

    /** 요소 하나의 계산 결과. */
    static final class St {
        Element el;
        String desc = "";
        Rgba fg = new Rgba(0, 1);          // null = 알 수 없음
        Rgba effBg = new Rgba(0xFFFFFF, 1); // null = 알 수 없음(그라데이션·이미지 등)
        boolean ownBg;
        boolean hidden, bold, clipsInner, clipped, bgImage;
        double fs = 16;
        int textLen;
        Map<String, String> vars = new HashMap<>();
        String width, minWidth, maxWidth;
        List<Double> spacing = new ArrayList<>();
    }

    private static final String UA = "head,meta,link,style,script,title,template,noscript{display:none}"
            + "a[href]{color:#0000ee}"
            + "h1{font-size:2em;font-weight:bold}h2{font-size:1.5em;font-weight:bold}h3{font-size:1.17em;font-weight:bold}"
            + "h4{font-size:1em;font-weight:bold}h5{font-size:.83em;font-weight:bold}h6{font-size:.67em;font-weight:bold}"
            + "b,strong,th{font-weight:bold}small,sub,sup{font-size:.83em}big{font-size:1.17em}";

    private static final Map<String, Integer> NAMES = new HashMap<>();
    static {
        String all = "aliceblue f0f8ff,antiquewhite faebd7,aqua 00ffff,aquamarine 7fffd4,azure f0ffff,beige f5f5dc,bisque ffe4c4,black 000000,"
                + "blanchedalmond ffebcd,blue 0000ff,blueviolet 8a2be2,brown a52a2a,burlywood deb887,cadetblue 5f9ea0,chartreuse 7fff00,"
                + "chocolate d2691e,coral ff7f50,cornflowerblue 6495ed,cornsilk fff8dc,crimson dc143c,cyan 00ffff,darkblue 00008b,"
                + "darkcyan 008b8b,darkgoldenrod b8860b,darkgray a9a9a9,darkgreen 006400,darkgrey a9a9a9,darkkhaki bdb76b,darkmagenta 8b008b,"
                + "darkolivegreen 556b2f,darkorange ff8c00,darkorchid 9932cc,darkred 8b0000,darksalmon e9967a,darkseagreen 8fbc8f,"
                + "darkslateblue 483d8b,darkslategray 2f4f4f,darkslategrey 2f4f4f,darkturquoise 00ced1,darkviolet 9400d3,deeppink ff1493,"
                + "deepskyblue 00bfff,dimgray 696969,dimgrey 696969,dodgerblue 1e90ff,firebrick b22222,floralwhite fffaf0,forestgreen 228b22,"
                + "fuchsia ff00ff,gainsboro dcdcdc,ghostwhite f8f8ff,gold ffd700,goldenrod daa520,gray 808080,green 008000,greenyellow adff2f,"
                + "grey 808080,honeydew f0fff0,hotpink ff69b4,indianred cd5c5c,indigo 4b0082,ivory fffff0,khaki f0e68c,lavender e6e6fa,"
                + "lavenderblush fff0f5,lawngreen 7cfc00,lemonchiffon fffacd,lightblue add8e6,lightcoral f08080,lightcyan e0ffff,"
                + "lightgoldenrodyellow fafad2,lightgray d3d3d3,lightgreen 90ee90,lightgrey d3d3d3,lightpink ffb6c1,lightsalmon ffa07a,"
                + "lightseagreen 20b2aa,lightskyblue 87cefa,lightslategray 778899,lightslategrey 778899,lightsteelblue b0c4de,lightyellow ffffe0,"
                + "lime 00ff00,limegreen 32cd32,linen faf0e6,magenta ff00ff,maroon 800000,mediumaquamarine 66cdaa,mediumblue 0000cd,"
                + "mediumorchid ba55d3,mediumpurple 9370db,mediumseagreen 3cb371,mediumslateblue 7b68ee,mediumspringgreen 00fa9a,"
                + "mediumturquoise 48d1cc,mediumvioletred c71585,midnightblue 191970,mintcream f5fffa,mistyrose ffe4e1,moccasin ffe4b5,"
                + "navajowhite ffdead,navy 000080,oldlace fdf5e6,olive 808000,olivedrab 6b8e23,orange ffa500,orangered ff4500,orchid da70d6,"
                + "palegoldenrod eee8aa,palegreen 98fb98,paleturquoise afeeee,palevioletred db7093,papayawhip ffefd5,peachpuff ffdab9,peru cd853f,"
                + "pink ffc0cb,plum dda0dd,powderblue b0e0e6,purple 800080,rebeccapurple 663399,red ff0000,rosybrown bc8f8f,royalblue 4169e1,"
                + "saddlebrown 8b4513,salmon fa8072,sandybrown f4a460,seagreen 2e8b57,seashell fff5ee,sienna a0522d,silver c0c0c0,skyblue 87ceeb,"
                + "slateblue 6a5acd,slategray 708090,slategrey 708090,snow fffafa,springgreen 00ff7f,steelblue 4682b4,tan d2b48c,teal 008080,"
                + "thistle d8bfd8,tomato ff6347,turquoise 40e0d0,violet ee82ee,wheat f5deb3,white ffffff,whitesmoke f5f5f5,yellow ffff00,"
                + "yellowgreen 9acd32";
        for (String kv : all.split(",")) {
            String[] p = kv.split(" ");
            NAMES.put(p[0], Integer.parseInt(p[1], 16));
        }
    }

    /** 문서 하나와 규칙 모음. */
    static final class Sheet {
        final Document doc;
        final List<Rule> rules = new ArrayList<>();
        private final Map<String, Set<Element>> cache = new HashMap<>();
        private static final Set<Element> NONE = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

        Sheet(String htmlSource, String css) {
            this.doc = Jsoup.parse(htmlSource);
            int[] order = {0};
            parseCss(UA, 0, order, MAXW, 0, rules);
            parseCss(stripComments(css), 1, order, MAXW, 0, rules);
        }

        /** 이 선택자에 맞는 요소들. 지원하지 않는 선택자(:hover, ::before 등)면 null. */
        Set<Element> match(String sel) {
            if (cache.containsKey(sel)) return cache.get(sel);
            Set<Element> out;
            try {
                out = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
                out.addAll(doc.select(sel));
            } catch (RuntimeException e) {
                out = null;
            }
            cache.put(sel, out);
            return out;
        }

        /** 보이는 요소의 계산 결과를 문서 순서로. viewport 는 px. */
        List<St> compute(int viewport) {
            double rootFs = 16;
            List<St> out = new ArrayList<>();
            for (int pass = 0; pass < 2; pass++) {
                out = new ArrayList<>();
                IdentityHashMap<Element, St> map = new IdentityHashMap<>();
                St top = new St();
                for (Element e : doc.getAllElements()) {
                    if (e instanceof Document) continue;
                    Element pe = e.parent();
                    St ps = pe == null || pe instanceof Document ? top : map.get(pe);
                    St s = styleOf(e, ps, viewport, rootFs);
                    map.put(e, s);
                    out.add(s);
                }
                St html = out.stream().filter(s -> s.el.tagName().equals("html")).findFirst().orElse(null);
                if (html == null || Math.abs(html.fs - rootFs) < 0.01) break;
                rootFs = html.fs;
            }
            return out;
        }

        private record Match(Decl d, int level, int spec, int order) {}

        private St styleOf(Element e, St ps, int V, double rootFs) {
            St s = new St();
            s.el = e;
            s.desc = describe(e);
            s.vars = new HashMap<>(ps.vars);
            List<Match> ms = new ArrayList<>();
            for (Rule r : rules) {
                if (V > r.max() || V < r.min()) continue;
                int best = -1;
                for (String sel : r.sels()) {
                    Set<Element> hit = match(sel);
                    if (hit != null && hit.contains(e)) best = Math.max(best, spec(sel));
                }
                if (best < 0) continue;
                for (Decl d : r.decls()) {
                    int level = r.origin() == 0 ? 0 : d.important() ? 3 : 1;
                    ms.add(new Match(d, level, best, r.order()));
                }
            }
            String inline = e.attr("style");
            if (!inline.isBlank()) {
                for (Decl d : parseDecls(inline)) ms.add(new Match(d, d.important() ? 4 : 2, 1_000_000, Integer.MAX_VALUE));
            }
            ms.sort(Comparator.<Match>comparingInt(Match::level).thenComparingInt(Match::spec).thenComparingInt(Match::order));
            for (Match m : ms) if (m.d().prop().startsWith("--")) s.vars.put(m.d().prop(), m.d().value());
            Map<String, String> p = new HashMap<>();
            for (Match m : ms) {
                String prop = m.d().prop();
                if (prop.startsWith("--")) continue;
                String v = resolveVars(m.d().value(), s.vars);
                applyDecl(p, prop, v == null ? UNKNOWN : v);
            }

            String display = p.get("display");
            boolean none = display != null && display.trim().equalsIgnoreCase("none");
            String vis = p.get("visibility");
            boolean invisible = vis != null && vis.trim().equalsIgnoreCase("hidden");
            s.hidden = ps.hidden || none || invisible;

            // 글자색
            String c = p.get("color");
            if (c == null || c.equalsIgnoreCase("inherit") || c.equalsIgnoreCase("currentcolor") || c.equalsIgnoreCase("unset")) s.fg = ps.fg;
            else s.fg = UNKNOWN.equals(c) ? null : parseColor(c);

            // 글자 크기
            String fsv = p.get("font-size");
            s.fs = ps.fs;
            if (fsv != null && !UNKNOWN.equals(fsv) && !fsv.equalsIgnoreCase("inherit")) {
                Double d = lengthPx(fsv, ps.fs, rootFs, V, ps.fs);
                if (d != null) s.fs = d;
            }
            String fw = p.get("font-weight");
            if (fw == null || fw.equalsIgnoreCase("inherit") || UNKNOWN.equals(fw)) s.bold = ps.bold;
            else s.bold = isBold(fw);

            // 배경
            String bi = p.get("background-image");
            s.bgImage = bi != null && !bi.trim().equalsIgnoreCase("none");
            String bc = p.get("background-color");
            Rgba own = null;
            boolean ownUnknown = false;
            if (bc != null) {
                if (UNKNOWN.equals(bc)) ownUnknown = true;
                else if (bc.equalsIgnoreCase("inherit")) own = null;
                else {
                    Rgba parsed = parseColor(bc);
                    if (parsed == null) ownUnknown = !bc.equalsIgnoreCase("currentcolor") && !bc.equalsIgnoreCase("initial");
                    else if (parsed.a() > 0) own = parsed;
                }
            }
            s.ownBg = own != null;
            if (s.bgImage || ownUnknown) s.effBg = null;
            else if (own == null) s.effBg = ps.effBg;
            else if (own.a() >= 0.999) s.effBg = own;
            else s.effBg = ps.effBg == null ? null : blend(own, ps.effBg);

            String ov = (p.getOrDefault("overflow", "") + " " + p.getOrDefault("overflow-x", "")).toLowerCase(Locale.ROOT);
            boolean clips = ov.contains("hidden") || ov.contains("auto") || ov.contains("scroll") || ov.contains("clip");
            String tag = e.tagName();
            s.clipsInner = clips && !tag.equals("html") && !tag.equals("body");
            s.clipped = ps.clipped || ps.clipsInner;
            s.width = emptyToNull(p.get("width"));
            s.minWidth = emptyToNull(p.get("min-width"));
            s.maxWidth = emptyToNull(p.get("max-width"));
            s.textLen = e.ownText().replaceAll("[\\s\\u00a0]+", " ").trim().length();
            for (String prop : new String[]{"padding", "padding-top", "padding-right", "padding-bottom", "padding-left", "margin", "margin-top",
                    "margin-right", "margin-bottom", "margin-left", "gap", "row-gap", "column-gap"}) {
                String v = p.get(prop);
                if (v == null || UNKNOWN.equals(v)) continue;
                for (String tok : splitTop(v, ' ')) {
                    Double px = lengthPx(tok, s.fs, rootFs, V, null);
                    if (px != null && px > 0) s.spacing.add(px);
                }
            }
            return s;
        }
    }

    static String emptyToNull(String v) { return v == null || v.isBlank() || UNKNOWN.equals(v) ? null : v.trim(); }

    static boolean isBold(String w) {
        String t = w.trim().toLowerCase(Locale.ROOT);
        if (t.equals("bold") || t.equals("bolder")) return true;
        try { return Integer.parseInt(t) >= 700; } catch (NumberFormatException e) { return false; }
    }

    static String describe(Element e) {
        StringBuilder sb = new StringBuilder(e.tagName());
        if (!e.id().isEmpty()) sb.append('#').append(e.id());
        for (String c : e.classNames()) sb.append('.').append(c);
        return sb.toString();
    }

    static void applyDecl(Map<String, String> p, String prop, String v) {
        switch (prop) {
            case "background" -> {
                if (UNKNOWN.equals(v)) { p.put("background-color", UNKNOWN); p.put("background-image", UNKNOWN); return; }
                String low = v.toLowerCase(Locale.ROOT);
                p.put("background-image", low.contains("url(") || low.contains("gradient(") ? "img" : "none");
                String tok = null;
                for (String t : splitTop(v, ' ')) if (parseColor(t) != null || t.equalsIgnoreCase("currentcolor")) { tok = t; break; }
                p.put("background-color", tok == null ? "transparent" : tok);
            }
            case "font" -> {
                if (UNKNOWN.equals(v)) { p.put("font-size", UNKNOWN); return; }
                for (String t : splitTop(v, ' ')) {
                    String sz = t.contains("/") ? t.substring(0, t.indexOf('/')) : t;
                    if (sz.matches("(?i)[0-9.]+(px|rem|em|pt|%|vw)|xx-small|x-small|small|medium|large|x-large|xx-large|smaller|larger")) { p.put("font-size", sz); break; }
                    if (t.equalsIgnoreCase("bold") || t.equalsIgnoreCase("bolder") || t.matches("[1-9]00")) p.put("font-weight", t);
                }
            }
            default -> p.put(prop, v);
        }
    }

    // ---------------- CSS 읽기 ----------------

    static String stripComments(String css) {
        return css == null ? "" : css.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?i)@(import|charset|namespace)[^;]*;", "");
    }

    static void parseCss(String s, int origin, int[] order, int max, int min, List<Rule> out) {
        int i = 0;
        while (i < s.length()) {
            int brace = s.indexOf('{', i);
            if (brace < 0) break;
            String prelude = s.substring(i, brace).trim();
            int close = matchBrace(s, brace);
            if (close < 0) close = s.length() - 1;
            String body = s.substring(brace + 1, close);
            i = close + 1;
            if (prelude.startsWith("@")) {
                String low = prelude.toLowerCase(Locale.ROOT);
                if (low.startsWith("@media")) {
                    int[] mm = media(prelude);
                    if (mm != null) parseCss(body, origin, order, Math.min(max, mm[0]), Math.max(min, mm[1]), out);
                } else if (low.startsWith("@supports") || low.startsWith("@layer")) {
                    parseCss(body, origin, order, max, min, out);
                }
                continue;
            }
            List<String> sels = new ArrayList<>();
            for (String sel : splitTop(prelude, ',')) if (!sel.isBlank()) sels.add(sel.trim());
            if (!sels.isEmpty()) out.add(new Rule(sels, parseDecls(body), order[0]++, max, min, origin));
        }
    }

    /** 너비 조건만 읽는다. print, prefers-*, 높이 조건 등은 지원하지 않아 null(규칙 무시). */
    static int[] media(String prelude) {
        String q = prelude.substring(6).toLowerCase(Locale.ROOT).trim();
        if (q.contains("print") || q.contains("prefers-") || q.contains("hover") || q.contains("pointer") || q.contains("orientation")
                || q.contains("resolution") || q.contains("aspect") || q.contains("height") || q.contains("speech") || q.startsWith("not")
                || q.contains(" not ")) return null;
        int max = MAXW, min = 0;
        Matcher m = Pattern.compile("(min|max)-width\\s*:\\s*([0-9.]+)\\s*(px|em|rem)?").matcher(q);
        while (m.find()) {
            int px = (int) Math.round(Double.parseDouble(m.group(2)) * ("px".equals(m.group(3)) || m.group(3) == null ? 1 : 16));
            if (m.group(1).equals("max")) max = Math.min(max, px); else min = Math.max(min, px);
        }
        m = Pattern.compile("width\\s*(<=|<)\\s*([0-9.]+)\\s*(px|em|rem)?").matcher(q);
        while (m.find()) max = Math.min(max, (int) Math.round(Double.parseDouble(m.group(2)) * ("px".equals(m.group(3)) || m.group(3) == null ? 1 : 16)));
        m = Pattern.compile("width\\s*(>=|>)\\s*([0-9.]+)\\s*(px|em|rem)?").matcher(q);
        while (m.find()) min = Math.max(min, (int) Math.round(Double.parseDouble(m.group(2)) * ("px".equals(m.group(3)) || m.group(3) == null ? 1 : 16)));
        return new int[]{max, min};
    }

    static List<Decl> parseDecls(String body) {
        List<Decl> out = new ArrayList<>();
        for (String part : splitTop(body, ';')) {
            int colon = part.indexOf(':');
            if (colon <= 0) continue;
            String prop = part.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (prop.startsWith("--")) prop = part.substring(0, colon).trim();
            String value = part.substring(colon + 1).trim();
            boolean imp = false;
            Matcher m = Pattern.compile("(?i)\\s*!\\s*important\\s*$").matcher(value);
            if (m.find()) { imp = true; value = value.substring(0, m.start()).trim(); }
            if (!prop.isEmpty() && !value.isEmpty()) out.add(new Decl(prop, value, imp));
        }
        return out;
    }

    /** 괄호·따옴표 밖의 구분자로만 자른다. space 는 연속 공백을 하나로 본다. */
    static List<String> splitTop(String s, char sep) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) { cur.append(c); if (c == quote) quote = 0; continue; }
            if (c == '"' || c == '\'') { quote = c; cur.append(c); continue; }
            if (c == '(' || c == '[') depth++;
            if (c == ')' || c == ']') depth--;
            boolean isSep = depth == 0 && (sep == ' ' ? Character.isWhitespace(c) : c == sep);
            if (isSep) {
                if (sep != ' ' || cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
            } else cur.append(c);
        }
        if (cur.length() > 0 || sep != ' ') out.add(cur.toString());
        return out;
    }

    static int matchBrace(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        return -1;
    }

    /** 대략적인 우선순위: id × 10000 + (클래스·속성·가상 클래스) × 100 + 태그. */
    static int spec(String sel) {
        String s = sel;
        int attrs = count(Pattern.compile("\\[[^\\]]*\\]"), s);
        s = s.replaceAll("\\[[^\\]]*\\]", " ");
        int ids = count(Pattern.compile("#[^\\s.#:>+~\\[(,]+"), s);
        int classes = count(Pattern.compile("\\.[^\\s.#:>+~\\[(,]+"), s);
        int pseudos = count(Pattern.compile("(?<!:):[a-zA-Z-]+"), s);
        int tags = count(Pattern.compile("(^|[\\s>+~(,])[a-zA-Z][a-zA-Z0-9-]*"), s);
        return ids * 10000 + (classes + attrs + pseudos) * 100 + tags;
    }

    static int count(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    // ---------------- 값 읽기 ----------------

    /** var(--x, 대체값)을 풀어 쓴다. 풀 수 없으면 null. */
    static String resolveVars(String v, Map<String, String> vars) {
        String cur = v;
        for (int guard = 0; guard < 10 && cur != null && cur.contains("var("); guard++) {
            int start = cur.indexOf("var(");
            int depth = 0, end = -1;
            for (int i = start + 3; i < cur.length(); i++) {
                char c = cur.charAt(i);
                if (c == '(') depth++;
                else if (c == ')' && --depth == 0) { end = i; break; }
            }
            if (end < 0) return null;
            List<String> args = splitTop(cur.substring(start + 4, end), ',');
            String name = args.get(0).trim();
            String val = vars.get(name);
            if (val == null) {
                if (args.size() < 2) return null;
                val = String.join(",", args.subList(1, args.size())).trim();
            }
            cur = cur.substring(0, start) + val + cur.substring(end + 1);
        }
        return cur != null && cur.contains("var(") ? null : cur;
    }

    static Rgba parseColor(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ROOT);
        int bang = t.indexOf('!');
        if (bang >= 0) t = t.substring(0, bang).trim();
        if (t.isEmpty()) return null;
        if (t.equals("transparent")) return new Rgba(0, 0);
        if (t.startsWith("#")) {
            String h = t.substring(1);
            if (!h.matches("[0-9a-f]+")) return null;
            if (h.length() == 3 || h.length() == 4) {
                StringBuilder sb = new StringBuilder();
                for (char c : h.toCharArray()) sb.append(c).append(c);
                h = sb.toString();
            }
            double a = 1;
            if (h.length() == 8) { a = Integer.parseInt(h.substring(6), 16) / 255.0; h = h.substring(0, 6); }
            return h.length() == 6 ? new Rgba(Integer.parseInt(h, 16), a) : null;
        }
        Matcher m = Pattern.compile("^(rgba?|hsla?)\\((.*)\\)$").matcher(t);
        if (m.matches()) {
            String[] a = m.group(2).replace("/", " ").replace(",", " ").trim().split("\\s+");
            if (a.length < 3) return null;
            try {
                double alpha = a.length >= 4 ? num(a[3]) / (a[3].endsWith("%") ? 100 : 1) : 1;
                alpha = Math.max(0, Math.min(1, alpha));
                if (m.group(1).startsWith("rgb")) {
                    return new Rgba((ch(a[0]) << 16) | (ch(a[1]) << 8) | ch(a[2]), alpha);
                }
                double h = num(a[0].replace("deg", "")) % 360;
                if (h < 0) h += 360;
                double s = num(a[1]) / 100, l = num(a[2]) / 100;
                double c = (1 - Math.abs(2 * l - 1)) * s;
                double x = c * (1 - Math.abs((h / 60) % 2 - 1));
                double mm = l - c / 2;
                double r, g, b;
                if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; } else if (h < 180) { r = 0; g = c; b = x; }
                else if (h < 240) { r = 0; g = x; b = c; } else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
                int R = (int) Math.round((r + mm) * 255), G = (int) Math.round((g + mm) * 255), B = (int) Math.round((b + mm) * 255);
                return new Rgba((R << 16) | (G << 8) | B, alpha);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        Integer named = NAMES.get(t);
        return named == null ? null : new Rgba(named, 1);
    }

    private static double num(String s) { return Double.parseDouble(s.replace("%", "")); }

    private static int ch(String s) {
        double v = num(s);
        if (s.endsWith("%")) v = v * 2.55;
        return (int) Math.round(Math.max(0, Math.min(255, v)));
    }

    static Rgba blend(Rgba top, Rgba bottom) {
        double a = top.a();
        int r = (int) Math.round(((top.rgb() >> 16) & 255) * a + ((bottom.rgb() >> 16) & 255) * (1 - a));
        int g = (int) Math.round(((top.rgb() >> 8) & 255) * a + ((bottom.rgb() >> 8) & 255) * (1 - a));
        int b = (int) Math.round((top.rgb() & 255) * a + (bottom.rgb() & 255) * (1 - a));
        return new Rgba((r << 16) | (g << 8) | b, 1);
    }

    /** 길이를 px 로. %는 percentBase 가 있을 때만(없으면 null). calc() 는 지원하지 않아 null. */
    static Double lengthPx(String raw, double emBase, double rootFs, int viewport, Double percentBase) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty() || t.equals("auto") || t.equals("none") || t.startsWith("calc(")) return null;
        if (t.equals("0")) return 0.0;
        switch (t) {
            case "xx-small": return 9.0;
            case "x-small": return 10.0;
            case "small": return 13.0;
            case "medium": return 16.0;
            case "large": return 18.0;
            case "x-large": return 24.0;
            case "xx-large": return 32.0;
            case "smaller": return emBase / 1.2;
            case "larger": return emBase * 1.2;
            default: break;
        }
        if (t.startsWith("min(") || t.startsWith("max(") || t.startsWith("clamp(")) {
            int open = t.indexOf('(');
            if (!t.endsWith(")")) return null;
            List<Double> vals = new ArrayList<>();
            for (String a : splitTop(t.substring(open + 1, t.length() - 1), ',')) {
                Double d = lengthPx(a, emBase, rootFs, viewport, percentBase);
                if (d == null) return null;
                vals.add(d);
            }
            if (t.startsWith("min(")) return vals.stream().min(Double::compare).orElse(null);
            if (t.startsWith("max(")) return vals.stream().max(Double::compare).orElse(null);
            return vals.size() == 3 ? Math.max(vals.get(0), Math.min(vals.get(1), vals.get(2))) : null;
        }
        Matcher m = Pattern.compile("^(-?[0-9]*\\.?[0-9]+)\\s*(px|rem|em|pt|vw|vh|%|ch)?$").matcher(t);
        if (!m.matches()) return null;
        double n = Double.parseDouble(m.group(1));
        String u = m.group(2);
        if (u == null || u.equals("px")) return n;
        switch (u) {
            case "rem": return n * rootFs;
            case "em": return n * emBase;
            case "pt": return n * 96 / 72.0;
            case "vw": return n * viewport / 100.0;
            case "vh": return n * 900 / 100.0;
            case "%": return percentBase == null ? null : n * percentBase / 100.0;
            case "ch": return n * emBase * 0.5;
            default: return null;
        }
    }
}