package com.promptbench.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.promptbench.domain.Difficulty;
import com.promptbench.domain.Problem;
import com.promptbench.domain.ProblemRepository;
import com.promptbench.domain.ProblemStatus;
import com.promptbench.grading.CaseResult;
import com.promptbench.grading.ExecutionOutput;
import com.promptbench.grading.Grader;
import com.promptbench.llm.*;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class ProblemService {

    public static final String EMPTY_SITE = """
            {"html":"<!doctype html>\\n<html lang=\\"ko\\">\\n<head>\\n<meta charset=\\"utf-8\\">\\n<title></title>\\n</head>\\n<body>\\n\\n</body>\\n</html>\\n","css":"body {\\n  font-family: sans-serif;\\n  margin: 0;\\n}\\n","jsp":""}""";

    static final String GENERATION_SYSTEM_PROMPT = """
            너는 웹 제작 과제를 내는 출제자다. 위젯이나 함수 문제가 아니라, HTML·CSS·JSP 세 파일로 작은 웹사이트 한 개를 만드는 과제를 낸다.
            starterCode 와 referenceSolution 은 각각 {"html":"...","css":"...","jsp":"..."} 형태의 JSON 문자열이다. JavaScript 함수를 쓰지 않는다.
            JSP 본문은 페이지 body 끝에 붙는다. 값 출력은 ${필드}, ${item.name} 만 된다.
            조건과 반복은 이 태그만 쓴다. <% if page == "list" %> ... <% else %> ... <% end %>
            <% if empty items %> ... <% end %>  <% if not empty items %> ... <% end %>
            <% for item in items %>${item.name}<% end %>
            페이지마다 다른 문구는 해당 if 안에만 넣고, mustInclude 그 문구가 그 분기에 글자 그대로 있어야 한다. if 밖에 두면 다른 페이지 채점에서 실패한다.
            반드시 아래 형식의 JSON 객체 하나만 출력하고, 다른 설명은 쓰지 않는다.
            {
              "title": "문제 제목(한국어)",
              "description": "사이트 소개와 구역별 요구사항(한국어). 헤더·내비·페이지별 본문·푸터를 번호로 적는다",
              "functionName": "site",
              "starterCode": "{\\"html\\":\\"<!doctype html><html><head><meta charset=\\\\\\"utf-8\\\\\\"></head><body></body></html>\\",\\"css\\":\\"\\",\\"jsp\\":\\"\\"}",
              "referenceSolution": "{\\"html\\":\\"전체 문서\\",\\"css\\":\\"스타일\\",\\"jsp\\":\\"${page} 에 따라 바뀌는 본문\\"}",
              "examples": [],
              "tests": [ { "args": [데이터], "expected": { "mustInclude": ["문구"], "mustNotInclude": [] } } ]
            }
            규칙:
            - args 는 사이트 데이터 객체 하나를 담은 배열이다. 예: [{ "page": "list", "shopName": "온기", "items": [{ "name": "커피", "price": 3000 }] }]
            - expected 는 HTML 전체가 아니다. mustInclude 에 있는 문자열이 반환 HTML 에 모두 들어 있어야 통과하고, mustNotInclude 에 있는 문자열은 없어야 한다.
            - 케이스마다 서로 다른 page 를 쓰고, mustInclude 는 그 페이지에서만 보여야 하는 문구로 잡는다. 다른 페이지 문구는 mustNotInclude 에 넣는다.
            - description 은 머리글, 메뉴, 홈, 목록, 빈 목록, 상세, 푸터가 무엇을 보여 줘야 하는지만 적는다. 채점용 문장을 답안처럼 나열하지 않는다. 화면의 이름·가격·공지는 예시 데이터에서 온다.
            - examples 는 빈 배열 [] 로 둔다. 학생에게 예시 데이터를 보여 주지 않는다.
            - tests 는 6~8개(home, list, detail, 빈 목록)로 만든다. 이 입력은 학생에게 공개하지 않는다.
            - description 은 구역이 무엇을 보여 주는지만 적는다. 고정 문구, ${필드} 이름, 정답 HTML 은 적지 않는다.
            - referenceSolution 은 모든 검사를 통과하는 {"html","css","jsp"} JSON 문자열이다. 함수, 마크다운 펜스, 설명 문장을 넣지 않는다.
            - 알고리즘(회문, 정렬, 부분합 등) 문제를 내지 않는다.
            - 실행 시간은 테스트당 1초 이내여야 한다.
            """;

    static final String STRUCTURED_NOTE = """

            (구조화 출력 모드) examples/tests 의 각 케이스는 argsJson(인자 배열을 JSON 문자열로), expectedJson(기대값을 JSON 문자열로) 필드로 쓴다.
            예: {"argsJson": "[[1,2], 3]", "expectedJson": "[0,1]"}
            """;

    /** structured outputs(strict) 용 문제 스키마. strict 모드는 임의 타입을 허용하지 않아 케이스 값은 JSON 문자열로 받는다. */
    static final String PROBLEM_SCHEMA = """
            {"type":"object","additionalProperties":false,
             "required":["title","description","functionName","starterCode","referenceSolution","examples","tests"],
             "properties":{
               "title":{"type":"string","description":"문제 제목(한국어)"},
               "description":{"type":"string","description":"웹 화면 요구사항(한국어). 보여야 하는 문구와 빈 화면을 포함한다"},
               "functionName":{"type":"string","description":"site 로 고정"},
               "starterCode":{"type":"string","description":"빈 사이트 JSON 문자열. 키는 html, css, jsp"},
               "referenceSolution":{"type":"string","description":"정답 사이트 JSON 문자열. 키는 html, css, jsp. 데이터는 ${필드}"},
               "examples":{"type":"array","maxItems":0,"items":{"$ref":"#/$defs/case"}},
               "tests":{"type":"array","items":{"$ref":"#/$defs/case"}}
             },
             "$defs":{"case":{"type":"object","additionalProperties":false,"required":["argsJson","expectedJson"],
               "properties":{"argsJson":{"type":"string","description":"함수에 넘길 인자 배열의 JSON. 예: [{\\"title\\":\\"장바구니\\"}]"},
                             "expectedJson":{"type":"string","description":"{\\"mustInclude\\":[\\"화면에 있을 문구\\"],\\"mustNotInclude\\":[]} 형태의 JSON 문자열"}}}}}
            """;

    private final ProblemRepository problems;
    private final LlmClient llm;
    private final PricingService pricing;
    private final ModelCatalog catalog;
    private final com.promptbench.config.PromptBenchProperties props;
    private final ObjectMapper mapper = new ObjectMapper();
    private final JsonNode problemSchema;

    public ProblemService(ProblemRepository problems, LlmClient llm, PricingService pricing, ModelCatalog catalog,
                          com.promptbench.config.PromptBenchProperties props) {
        this.problems = problems;
        this.llm = llm;
        this.pricing = pricing;
        this.catalog = catalog;
        this.props = props;
        try {
            this.problemSchema = mapper.readTree(PROBLEM_SCHEMA);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public JsonNode problemSchema() { return problemSchema; }

    /** 문제 생성에 쓸 모델 (모의 모드면 null → 모의 모델). */
    public String generationModel() { return llm.isMock() ? null : props.getLlm().getGenerationModel(); }

    /** 이 모델로 생성할 때 structured outputs 를 쓸지 (설정 on + 카탈로그상 지원). */
    public boolean useStructured(String model) {
        return model != null && props.getLlm().isStructuredGeneration() && catalog.supportsStructured(model);
    }

    /** LLM 으로 문제를 생성해 PENDING_VALIDATION 상태로 저장한다. 구조 검증 실패 시 최대 2번 시도. */
    public Problem generate(String category) {
        String cat = category == null || category.isBlank() ? "카페 쇼핑몰" : category.trim();
        String user = "분야: " + cat;
        int totalPt = 0, totalCt = 0;
        long totalLatency = 0;
        double apiCostSum = 0;
        boolean apiCostSeen = false;
        String lastError = null;
        String model = generationModel();
        boolean structured = useStructured(model);
        for (int attempt = 0; attempt < 3; attempt++) {
            String ask = lastError == null ? user
                    : user + "\n\n이전 시도는 출제하지 않았다. 이유: " + lastError
                    + "\nreferenceSolution 을 {\\\"html\\\",\\\"css\\\",\\\"jsp\\\"} JSON 문자열로 다시 쓰고, ${필드} 로 넣은 화면이 모든 케이스를 통과하게 고치라.";
            String system = structured ? GENERATION_SYSTEM_PROMPT + STRUCTURED_NOTE : GENERATION_SYSTEM_PROMPT;
            LlmResponse r = llm.complete(new LlmRequest(LlmPurpose.PROBLEM_GENERATION,
                    List.of(ChatMessage.system(system), ChatMessage.user(ask)),
                    Map.of("category", cat, "difficulty", "MEDIUM",
                            "seq", String.valueOf(problems.count() + attempt)),
                    model, null, null, structured ? problemSchema : null));
            totalPt += r.promptTokens();
            totalCt += r.completionTokens();
            totalLatency += r.latencyMs();
            if (r.apiCostUsd() != null) { apiCostSum += r.apiCostUsd(); apiCostSeen = true; }
            try {
                ProblemJsonParser.Parsed p = ProblemJsonParser.parse(r.content());
                Problem e = new Problem();
                e.setTitle(p.title());
                e.setDescription(p.description());
                e.setFunctionName(p.functionName());
                e.setStarterCode(com.promptbench.grading.PageBundle.isBundle(p.referenceSolution())
                        ? EMPTY_SITE : p.starterCode());
                e.setReferenceSolution(p.referenceSolution());
                e.setExamplesJson(p.examples().toString());
                e.setTestsJson(p.tests().toString());
                e.setCategory(cat);
                e.setDifficulty(Difficulty.MEDIUM);
                e.setSimulated(r.simulated());
                e.setModel(r.model());
                e.setGenPromptTokens(totalPt);
                e.setGenCompletionTokens(totalCt);
                e.setGenLatencyMs(totalLatency);
                e.setGenCostUsd(apiCostSeen ? apiCostSum : pricing.cost(r.model(), totalPt, totalCt));
                e.setGenerationStructured(r.structured());
                e.setBaselineTokens(EfficiencyCalculator.baselineFor(null));
                e.setStatus(ProblemStatus.PENDING_VALIDATION);
                String runError = referenceRunError(e);
                if (runError != null) {
                    lastError = runError;
                    continue;
                }
                return problems.save(e);
            } catch (ProblemJsonParser.InvalidProblemException ex) {
                lastError = ex.getMessage();
            }
        }
        throw new LlmException("AI가 만든 문제 형식이 올바르지 않습니다: " + lastError);
    }

    public Problem get(Long id) {
        return problems.findById(id).orElseThrow(() -> new NotFoundException("문제를 찾을 수 없습니다: " + id));
    }

    public List<Problem> list() { return problems.findAllByOrderByIdDesc(); }

    /** 예시 + 숨은 테스트를 합친 전체 케이스 (검증용). */
    public JsonNode allCases(Problem p) {
        ArrayNode all = mapper.createArrayNode();
        all.addAll((ArrayNode) read(p.getExamplesJson()));
        all.addAll((ArrayNode) read(p.getTestsJson()));
        return all;
    }

    public JsonNode tests(Problem p) { return read(p.getTestsJson()); }

    public JsonNode examples(Problem p) { return read(p.getExamplesJson()); }

    /** 학생에게는 예시를 내려주지 않는다. 채점은 숨은 테스트만 쓴다. */
    public JsonNode visibleExamples(Problem p) {
        return mapper.createArrayNode();
    }

    private GradingService grading;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setGrading(GradingService grading) { this.grading = grading; }

    /**
     * 2차 검증: 참조 해답을 실행한 결과를 기대값과 비교한다.
     * 서버 채점이 켜져 있으면 서버가 참조 해답을 직접 실행한 결과를 쓰고, 브라우저 결과는 무시한다.
     */
    public Problem applyValidation(Long id, List<ExecutionOutput> outputs) {
        Problem p = get(id);
        if (p.getStatus() != ProblemStatus.PENDING_VALIDATION) {
            throw new ConflictException("이미 검증이 끝난 문제입니다. (상태: " + p.getStatus() + ")");
        }
        List<ExecutionOutput> server = grading == null ? null
                : grading.run(p.getReferenceSolution(), p.getFunctionName(), allCases(p));
        List<CaseResult> results = Grader.grade(allCases(p), server != null ? server : outputs);
        long failed = results.stream().filter(r -> !r.passed()).count();
        if (failed == 0) {
            p.setStatus(ProblemStatus.VALIDATED);
            p.setValidationMessage("참조 해답이 " + results.size() + "개 케이스를 모두 통과했습니다." + (server != null ? " (서버 실행)" : " (브라우저 실행)"));
        } else {
            p.setStatus(ProblemStatus.REJECTED);
            String detail = results.stream().filter(r -> !r.passed()).findFirst().map(r -> {
                String err = r.error() == null ? "" : " 오류=" + com.promptbench.grading.JsSandbox.briefError(r.error());
                return " 예: 케이스 " + r.index() + " 기대=" + clip(String.valueOf(r.expected()), 60) + " 실제=" + clip(r.actual(), 40) + err;
            }).orElse("");
            p.setValidationMessage("참조 해답이 " + failed + "/" + results.size() + "개 케이스에서 실패해 출제하지 않습니다." + detail);
        }
        p.setValidatedAt(Instant.now());
        return problems.save(p);
    }

    /** 서버 채점이 켜져 있으면 저장 전에 참조 해답을 실행한다. 실패 이유(한 줄) 또는 통과 시 null. */
    private String referenceRunError(Problem e) {
        if (grading == null || !grading.enabled()) return null;
        List<ExecutionOutput> outs = grading.run(e.getReferenceSolution(), e.getFunctionName(), allCases(e));
        if (outs == null) return null;
        List<CaseResult> results = Grader.grade(allCases(e), outs);
        long failed = results.stream().filter(r -> !r.passed()).count();
        if (failed == 0) return null;
        CaseResult r = results.stream().filter(c -> !c.passed()).findFirst().orElseThrow();
        String err = r.error() == null ? "" : " 오류=" + com.promptbench.grading.JsSandbox.briefError(r.error());
        return failed + "/" + results.size() + "개 실패. 케이스 " + r.index()
                + " 기대=" + clip(String.valueOf(r.expected()), 80) + " 실제=" + clip(String.valueOf(r.actual()), 40) + err;
    }

    private static String clip(String s, int n) {
        if (s == null) return "";
        String t = s.replace('\n', ' ');
        return t.length() <= n ? t : t.substring(0, n) + "…";
    }

    private JsonNode read(String json) {
        try {
            return mapper.readTree(json == null ? "[]" : json);
        } catch (Exception e) {
            throw new IllegalStateException("저장된 테스트 JSON 이 손상되었습니다.", e);
        }
    }
}
