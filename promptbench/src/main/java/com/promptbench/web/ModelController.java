package com.promptbench.web;

import com.promptbench.config.PromptBenchProperties;
import com.promptbench.llm.LlmClient;
import com.promptbench.service.ModelCatalog;
import com.promptbench.service.ProblemService;
import com.promptbench.service.SessionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/models")
public class ModelController {
    private final ModelCatalog catalog;
    private final LlmClient llm;
    private final PromptBenchProperties props;
    private final ProblemService problems;
    private final SessionService sessions;

    public ModelController(ModelCatalog catalog, LlmClient llm, PromptBenchProperties props, ProblemService problems,
                           SessionService sessions) {
        this.catalog = catalog;
        this.llm = llm;
        this.props = props;
        this.problems = problems;
        this.sessions = sessions;
    }

    /** 추천 모델 카탈로그 + 현재 역할별 모델 설정. */
    @GetMapping
    public Map<String, Object> models() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("verifiedAt", catalog.catalog().verifiedAt());
        m.put("source", catalog.catalog().source());
        m.put("mock", llm.isMock());
        m.put("provider", llm.isMock() ? "mock" : catalog.activeProvider());
        m.put("chatProvider", catalog.activeProvider());
        m.put("defaultChatModel", llm.modelName());
        String gen = llm.isMock() ? props.getLlm().getMockModel() : props.getLlm().getGenerationModel();
        m.put("generationModel", gen);
        m.put("generationStructured", problems.useStructured(llm.isMock() ? null : gen));
        m.put("coachModel", llm.isMock() ? props.getLlm().getMockModel() : props.getLlm().getCoachModel());
        m.put("reasoningEfforts", SessionService.REASONING_EFFORTS);
        m.put("models", catalog.all());
        return m;
    }
}
