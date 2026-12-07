package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.config.PromptBenchProperties;
import com.promptbench.grading.ExecutionOutput;
import com.promptbench.grading.JsSandbox;
import com.promptbench.grading.PageBundle;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/** 제출 코드를 서버 샌드박스(GraalJS)에서 숨은 테스트 입력으로 다시 실행한다. */
@Service
public class GradingService {
    private static final Logger log = LoggerFactory.getLogger(GradingService.class);
    private final PromptBenchProperties.Grading cfg;
    private volatile JsSandbox sandbox;
    private volatile String unavailableReason;

    public GradingService(PromptBenchProperties props) {
        this.cfg = props.getGrading();
    }

    public boolean enabled() { return cfg.isServerEnabled(); }
    public long timeoutMs() { return cfg.getTimeoutMs(); }
    public String unavailableReason() { return unavailableReason; }

    private JsSandbox sandbox() {
        if (sandbox == null) {
            synchronized (this) {
                if (sandbox == null) sandbox = new JsSandbox(cfg.getMaxConcurrent(), cfg.getStatementLimit());
            }
        }
        return sandbox;
    }

    /** @return 서버 실행 결과. 서버 채점이 꺼졌거나 엔진을 쓸 수 없으면 null (호출자가 브라우저 결과로 대체). */
    public List<ExecutionOutput> run(String code, String functionName, JsonNode tests) {
        if (PageBundle.isBundle(code)) return renderBundle(code, tests);
        if (!enabled()) return null;
        try {
            List<String> inputs = new ArrayList<>();
            tests.forEach(t -> inputs.add(t.get("args") == null ? "[]" : t.get("args").toString()));
            return sandbox().runAll(code, functionName, inputs, cfg.getTimeoutMs());
        } catch (Throwable e) { // 엔진 로딩 실패(LinkageError 등) 포함
            unavailableReason = e.getClass().getSimpleName() + ": " + e.getMessage();
            log.warn("서버 채점을 사용할 수 없어 브라우저 결과로 채점합니다: {}", unavailableReason);
            return null;
        }
    }

    private List<ExecutionOutput> renderBundle(String code, JsonNode tests) {
        List<ExecutionOutput> out = new ArrayList<>();
        for (int i = 0; i < tests.size(); i++) {
            JsonNode args = tests.get(i).get("args");
            try {
                String html = PageBundle.render(code, args);
                out.add(new ExecutionOutput(i, true, PageBundle.jsonString(html), null, 0.0));
            } catch (RuntimeException e) {
                out.add(new ExecutionOutput(i, false, null, e.getMessage(), null));
            }
        }
        return out;
    }

    @PreDestroy
    public void shutdown() {
        if (sandbox != null) sandbox.close();
    }
}
