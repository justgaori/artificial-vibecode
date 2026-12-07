package com.promptbench.domain;

import jakarta.persistence.*;

import java.time.Instant;

/** 가벼운 사용자: 닉네임 + 브라우저에 저장된 무작위 토큰(서버에는 SHA-256 해시만). 비밀번호 없음. */
@Entity
@Table(name = "app_user", uniqueConstraints = {
        @UniqueConstraint(columnNames = "nicknameKey"), @UniqueConstraint(columnNames = "tokenHash")})
public class AppUser {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String nickname;
    /** 중복 검사용: 앞뒤 공백 제거 + 소문자. */
    private String nicknameKey;
    private String tokenHash;
    private Instant createdAt;
    private Instant lastSeenAt;

    public Long getId() { return id; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getNicknameKey() { return nicknameKey; }
    public void setNicknameKey(String nicknameKey) { this.nicknameKey = nicknameKey; }
    public String getTokenHash() { return tokenHash; }
    public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Instant lastSeenAt) { this.lastSeenAt = lastSeenAt; }
}
