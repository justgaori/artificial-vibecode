package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.domain.Problem;
import com.promptbench.service.ProblemService;
import com.promptbench.service.SessionService;
import com.promptbench.web.Dtos.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/problems")
public class ProblemController {
    private final ProblemService problems;
    private final SessionService sessions;

    public ProblemController(ProblemService problems, SessionService sessions) {
        this.problems = problems;
        this.sessions = sessions;
    }

    @GetMapping
    public List<ProblemSummary> list() {
        return problems.list().stream().map(ProblemSummary::of).toList();
    }

    @PostMapping("/generate")
    @ResponseStatus(HttpStatus.CREATED)
    public GenerationResult generate(@RequestBody GenerateRequest req) {
        Problem p = problems.generate(req.category());
        return new GenerationResult(ProblemSummary.of(p), p.getGenPromptTokens(), p.getGenCompletionTokens(),
                p.getGenCostUsd(), p.getGenLatencyMs(), p.isSimulated());
    }

    @GetMapping("/{id}")
    public ProblemView get(@PathVariable Long id) {
        return view(problems, sessions, problems.get(id));
    }

    /** 브라우저 검증기가 참조 해답을 실행하기 위한 데이터. (검증 대기 상태에서만 제공) */
    @GetMapping("/{id}/validation-payload")
    public ValidationPayload validationPayload(@PathVariable Long id) {
        Problem p = problems.get(id);
        if (p.getStatus() != com.promptbench.domain.ProblemStatus.PENDING_VALIDATION) {
            throw new ApiExceptionHandler.ForbiddenException("검증 대기 중인 문제만 참조 해답을 내려줍니다.");
        }
        List<JsonNode> inputs = new ArrayList<>();
        problems.allCases(p).forEach(c -> inputs.add(c.get("args")));
        return new ValidationPayload(p.getId(), p.getFunctionName(), p.getReferenceSolution(), inputs);
    }

    @PostMapping("/{id}/validation")
    public ProblemSummary validate(@PathVariable Long id, @RequestBody ValidationRequest req) {
        return ProblemSummary.of(problems.applyValidation(id, req.outputs()));
    }

    static ProblemView view(ProblemService problems, SessionService sessions, Problem p) {
        String guide = com.promptbench.service.SiteGuide.of(p);
        return new ProblemView(ProblemSummary.of(p), guide.isEmpty() ? p.getDescription() : p.getDescription() + "\n\n" + guide, p.getFunctionName(), p.getStarterCode(),
                problems.visibleExamples(p), problems.tests(p).size(), sessions.baseline(p));
    }
}
