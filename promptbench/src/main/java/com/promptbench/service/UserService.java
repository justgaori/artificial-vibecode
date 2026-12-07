package com.promptbench.service;

import com.promptbench.domain.AppUser;
import com.promptbench.domain.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 가벼운 신원: 닉네임 등록 시 무작위 토큰을 한 번만 돌려주고, 서버에는 SHA-256 해시만 저장한다.
 * 비밀번호·이메일 없음. 토큰을 잃어버리면 같은 닉네임을 되찾을 수 없다(README 한계 참고).
 */
@Service
public class UserService {
    public static final String TOKEN_HEADER = "X-PB-User-Token";
    private static final Pattern NICK = Pattern.compile("[\\p{L}\\p{N}_\\-. ]{2,20}");
    private final AppUserRepository users;
    private final SecureRandom random = new SecureRandom();

    public UserService(AppUserRepository users) { this.users = users; }

    public record Registered(AppUser user, String token) {}

    public static String key(String nickname) {
        return nickname == null ? "" : nickname.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    @Transactional
    public Registered register(String nickname) {
        String nick = nickname == null ? "" : nickname.trim().replaceAll("\\s+", " ");
        if (!NICK.matcher(nick).matches()) {
            throw new BadRequestException("닉네임은 2~20자의 글자·숫자·공백·_-. 만 쓸 수 있습니다.");
        }
        if ("익명".equals(nick) || nick.endsWith("(게스트)")) throw new BadRequestException("쓸 수 없는 닉네임입니다.");
        if (users.findByNicknameKey(key(nick)).isPresent()) {
            throw new ConflictException("이미 등록된 닉네임입니다. 다른 닉네임을 쓰세요. (예: " + suggest(nick) + ")");
        }
        byte[] b = new byte[24];
        random.nextBytes(b);
        String token = "pbu_" + HexFormat.of().formatHex(b);
        AppUser u = new AppUser();
        u.setNickname(nick);
        u.setNicknameKey(key(nick));
        u.setTokenHash(hash(token));
        u.setCreatedAt(Instant.now());
        u.setLastSeenAt(u.getCreatedAt());
        return new Registered(users.save(u), token);
    }

    /** 사용 가능한 비슷한 닉네임 제안 (닉네임2, 닉네임3 ...). */
    public String suggest(String nick) {
        String base = nick.length() > 18 ? nick.substring(0, 18) : nick;
        for (int i = 2; i < 100; i++) {
            String c = base + i;
            if (users.findByNicknameKey(key(c)).isEmpty()) return c;
        }
        return base + "_" + (random.nextInt(9000) + 1000);
    }

    public Optional<AppUser> byToken(String token) {
        if (token == null || token.isBlank() || token.length() > 200) return Optional.empty();
        return users.findByTokenHash(hash(token.trim()));
    }

    public AppUser require(String token) {
        return byToken(token).orElseThrow(() -> new ApiUnauthorized("등록된 사용자 토큰이 없거나 올바르지 않습니다. 홈에서 닉네임을 등록하세요."));
    }

    @Transactional
    public AppUser touch(AppUser u) {
        u.setLastSeenAt(Instant.now());
        return users.save(u);
    }

    public boolean isRegisteredNickname(String nickname) {
        return users.findByNicknameKey(key(nickname)).isPresent();
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static class ApiUnauthorized extends RuntimeException {
        public ApiUnauthorized(String m) { super(m); }
    }
}
