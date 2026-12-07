package com.promptbench.web;

import com.promptbench.domain.AppUser;
import com.promptbench.domain.SessionStatus;
import com.promptbench.domain.SolveSession;
import com.promptbench.service.ConflictException;
import com.promptbench.service.SessionService;
import com.promptbench.service.UserService;
import com.promptbench.web.Dtos.*;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

/** 가벼운 사용자(닉네임 + 브라우저 토큰)와 "내 기록". 비밀번호 없는 간이 신원이다. */
@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService users;
    private final SessionService sessions;

    public UserController(UserService users, SessionService sessions) {
        this.users = users;
        this.sessions = sessions;
    }

    /** 닉네임 등록. 토큰은 이 응답에서 한 번만 준다(브라우저 localStorage 에 저장). 중복이면 409 + 제안 닉네임. */
    @PostMapping
    public ResponseEntity<?> register(@RequestBody RegisterRequest req) {
        try {
            UserService.Registered r = users.register(req.nickname());
            AppUser u = r.user();
            return ResponseEntity.status(HttpStatus.CREATED).body(new UserView(u.getId(), u.getNickname(), u.getCreatedAt(), r.token()));
        } catch (ConflictException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", e.getMessage(),
                    "suggestion", users.suggest(req.nickname().trim())));
        }
    }

    @GetMapping("/me")
    public UserView me(@RequestHeader(value = UserService.TOKEN_HEADER, required = false) String token) {
        AppUser u = users.require(token);
        return new UserView(u.getId(), u.getNickname(), u.getCreatedAt(), null);
    }

    @GetMapping("/me/history")
    public History history(@RequestHeader(value = UserService.TOKEN_HEADER, required = false) String token) {
        AppUser u = users.require(token);
        List<SolveSession> all = sessions.history(u.getId());
        List<SolveSession> done = all.stream().filter(s -> s.getStatus() == SessionStatus.SUBMITTED).toList();
        List<Trend> trends = new ArrayList<>();
        if (done.size() >= 2) {
            trends.add(trend(done, "totalTokens", "토큰", s -> s.getTotalTokens(), true));
            trends.add(trend(done, "costUsd", "비용(USD)", SolveSession::getCostUsd, true));
            trends.add(trend(done, "durationMs", "소요 시간(ms)", s -> s.getDurationMs(), true));
            trends.add(trend(done, "passRate", "통과율", SolveSession::getPassRate, false));
        }
        List<ModelSummary> byModel = done.stream().collect(Collectors.groupingBy(SolveSession::getModel, LinkedHashMap::new, Collectors.toList()))
                .entrySet().stream().map(e -> {
                    List<SolveSession> g = e.getValue();
                    return new ModelSummary(e.getKey(), g.size(), avg(g, s -> s.getTotalTokens()), avg(g, SolveSession::getCostUsd),
                            avg(g, s -> s.getDurationMs()), avg(g, SolveSession::getPassRate), avg(g, SolveSession::getEfficiencyScore));
                }).toList();
        return new History(new UserView(u.getId(), u.getNickname(), u.getCreatedAt(), null),
                all.stream().map(HistoryItem::of).toList(), done.size(), trends, byModel);
    }

    private static double avg(List<SolveSession> g, ToDoubleFunction<SolveSession> f) {
        return g.stream().mapToDouble(f).average().orElse(0);
    }

    static Trend trend(List<SolveSession> done, String key, String label, ToDoubleFunction<SolveSession> f, boolean lowerIsBetter) {
        int half = done.size() / 2;
        double a = avg(done.subList(0, half), f);
        double b = avg(done.subList(done.size() - half, done.size()), f);
        Double pct = a == 0 ? null : Math.round((b - a) / a * 1000) / 10.0;
        return new Trend(key, label, a, b, pct, lowerIsBetter);
    }
}
