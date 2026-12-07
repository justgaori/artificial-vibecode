package com.promptbench.domain;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByNicknameKey(String nicknameKey);
    Optional<AppUser> findByTokenHash(String tokenHash);
}
