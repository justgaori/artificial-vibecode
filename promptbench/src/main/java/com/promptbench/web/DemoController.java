package com.promptbench.web;

import com.promptbench.service.DemoSeedService;
import com.promptbench.service.UserService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 시연용 샘플 데이터 넣기 (리더보드·내 기록이 비어 보이지 않게). */
@RestController
public class DemoController {
    private final DemoSeedService seed;

    public DemoController(DemoSeedService seed) { this.seed = seed; }

    @PostMapping("/api/demo/seed")
    public DemoSeedService.Result seed(@RequestHeader(value = UserService.TOKEN_HEADER, required = false) String userToken) {
        return seed.seed(userToken);
    }
}
