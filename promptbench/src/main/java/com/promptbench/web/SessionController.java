package com.promptbench.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.promptbench.domain.Problem;
import com.promptbench.domain.PromptLog;
import com.promptbench.domain.SessionStatus;
import com.promptbench.domain.SolveSession;
import com.promptbench.service.PricingService;
import com.promptbench.service.ProblemService;
import com.promptbench.service.SessionService;
import com.promptbench.web.Dtos.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SessionController {
    private final SessionService sessions;
    private final ProblemService problems;
    private final PricingService pricing;

    public SessionController(SessionService sessions, ProblemService problems, PricingService pricing) {
        this.sessions = sessions;
        this.problems = problems;
        this.pricing = pricing;
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public SessionView start(@RequestBody StartRequest req,
                             @RequestHeader(value = com.promptbench.service.UserService.TOKEN_HEADER, required = false) String userToken) {
        if (req.problemId() == null) throw new IllegalArgumentException("problemId 가 필요합니다.");
        return SessionView.of(sessions.start(req.problemId(), req.nickname(), Boolean.TRUE.equals(req.shareReplay()),
                req.model(), req.reasoningEffort(), userToken));
    }

    @GetMapping("/sessions")
    public List<SessionView> recent() {
        return sessions.recent().stream().map(SessionView::of).toList();
    }

    @GetMapping("/sessions/{id}")
    public SessionView get(@PathVariable Long id) {
        return SessionView.of(sessions.get(id));
    }

    @GetMapping("/sessions/{id}/prompts")
    public List<PromptView> prompts(@PathVariable Long id) {
        sessions.get(id);
        return sessions.logs(id).stream().map(PromptView::of).toList();
    }

    @PostMapping("/sessions/{id}/chat")
    public ChatResponse chat(@PathVariable Long id, @RequestBody ChatRequest req) {
        PromptLog log = sessions.chat(id, req.message(), req.code());
        return new ChatResponse(PromptView.of(log), SessionView.of(sessions.get(id)));
    }

    /** 채점에 쓸 숨은 테스트의 입력값만 내려준다(기대값 제외). */
    @GetMapping("/sessions/{id}/test-inputs")
    public Map<String, Object> testInputs(@PathVariable Long id) {
        SolveSession s = sessions.get(id);
        return Map.of("functionName", s.getProblem().getFunctionName(), "inputs", sessions.testInputs(id));
    }

    @PostMapping("/sessions/{id}/submit")
    public SessionView submit(@PathVariable Long id, @RequestBody SubmitRequest req) {
        return SessionView.of(sessions.submit(id, req.code(), req.outputs(),
                req.pasteCount() == null ? 0 : req.pasteCount(), req.pastedChars() == null ? 0 : req.pastedChars()));
    }

    @GetMapping("/sessions/{id}/shot/{name}")
    public ResponseEntity<byte[]> shot(@PathVariable Long id, @PathVariable String name) throws java.io.IOException {
        sessions.get(id);
        if (!name.matches("[a-z0-9]+|ref")) throw new IllegalArgumentException("없는 스크린샷입니다.");
        java.nio.file.Path file = com.promptbench.grading.SiteShot.shotDir(id).resolve(name + ".png");
        if (!java.nio.file.Files.exists(file)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(java.nio.file.Files.readAllBytes(file));
    }

    @GetMapping("/sessions/{id}/report")
    public Report report(@PathVariable Long id) {
        SolveSession s = sessions.get(id);
        Problem p = s.getProblem();
        List<PromptView> timeline = sessions.logs(id).stream().map(PromptView::of).toList();
        JsonNode results = s.getStatus() == SessionStatus.SUBMITTED ? sessions.results(s) : null;
        Integer rank = null;
        if (s.getStatus() == SessionStatus.SUBMITTED) {
            List<SolveSession> board = sessions.leaderboard(p.getId());
            for (int i = 0; i < board.size(); i++) {
                if (board.get(i).getId().equals(s.getId())) { rank = s.getPassRate() >= 1.0 ? i + 1 : null; break; }
            }
        }
        List<String> notes = new ArrayList<>();
        if (s.isSimulated()) {
            notes.add("모의 데이터: API 키 없이 실행되어 토큰·비용·지연시간은 실제 LLM 값이 아닌 모의 값입니다. (토큰 = UTF-8 바이트 ÷ 4)");
        } else {
            notes.add("토큰은 AI 응답의 usage.prompt_tokens / usage.completion_tokens 값을 그대로 합산했습니다.");
        }
        if (!pricing.isRegistered(s.getModel())) notes.add("모델 단가가 등록되지 않아 비용이 0으로 표시됩니다.");
        if (s.isSimulated() && !s.getModel().startsWith("mock/")) {
            notes.add("모의 모드에서 모델 " + s.getModel() + " 을(를) 골랐습니다. 답변·토큰은 모의 값이고 비용만 그 모델의 단가로 계산했습니다.");
        }
        List<PromptLog> logList = sessions.logs(id);
        if (logList.stream().anyMatch(l -> l.getCostSource() != null && l.getCostSource().startsWith("단가표"))) {
            notes.add("비용은 실제 청구액이 아니라 단가표 기준 추정입니다(입력·출력 토큰 × 모델 단가).");
        }
        if (s.isMockFallback()) {
            notes.add("실제 AI 호출이 실패해 모의 답변으로 대신한 메시지가 있습니다. 그 답변의 토큰·비용은 모의 값이고, 이 세션은 리더보드에서 빠집니다.");
        }
        String answered = answeredModel(s, logList);
        if (answered != null) notes.add("고른 모델 " + s.getModel() + " 이(가) 응답하지 못해 " + answered + " 이(가) 대신 답했습니다.");
        if (s.isExcluded()) notes.add("이 세션은 리더보드와 내 기록에서 뺐습니다: " + (s.getExcludedReason() == null ? "관리자 제외" : s.getExcludedReason()));
        String refSource = com.promptbench.grading.SiteShot.refSourceLabel(id);
        if (refSource != null) notes.add("참고 사이트 스크린샷: " + refSource + ".");
        if (logList.stream().anyMatch(l -> "API".equals(l.getCostSource()))) {
            notes.add("비용은 OpenRouter 응답의 usage.cost(실제 청구액)를 사용했습니다.");
        }
        int reasoningTotal = logList.stream().mapToInt(PromptLog::getReasoningTokens).sum();
        int cachedTotal = logList.stream().mapToInt(PromptLog::getCachedTokens).sum();
        if (reasoningTotal > 0) notes.add("출력 토큰 중 추론(reasoning) 토큰: " + reasoningTotal + "개 (출력 토큰에 포함, 출력 단가로 과금).");
        if (cachedTotal > 0) notes.add("프롬프트 캐시에서 읽은 입력 토큰: " + cachedTotal + "개.");
        if (s.getReasoningEffort() != null) notes.add("추론 강도(reasoning.effort): " + s.getReasoningEffort());
        if ("SITE8".equals(s.getGradingSource())) {
            notes.add("채점은 머리글·메뉴·본문이 완전히 비었는지만 실패로 봅니다. 본문 위·바닥이 비거나 구간이 허전한 것은 피드백만 합니다. 참고 사이트의 상품 사진은 세지 않습니다.");
        } else if ("SITE7".equals(s.getGradingSource())) {
            notes.add("채점은 제출 화면의 머리글·메뉴·본문·바닥이 비었는지만 봅니다. 참고 사이트의 상품 사진은 세지 않습니다.");
        } else if ("SITE6".equals(s.getGradingSource())) {
            notes.add("채점은 화면에 실제로 남은 내용만 봅니다. 숨긴 글자는 세지 않고, 구역·데이터·여백·글자 크기·대비·현재 화면·홈/메뉴/상세 링크를 확인합니다. 참고 사이트와 글자를 맞추지는 않습니다.");
        } else if ("SERVER".equals(s.getGradingSource())) {
            notes.add(s.isGradeMismatch()
                    ? "서버 재채점 결과가 브라우저 미리보기와 " + s.getGradeMismatchCount() + "건 달랐습니다. 최종 결과는 서버 채점입니다. (브라우저 " + s.getBrowserPassedCount() + "/" + s.getTotalCount() + " 통과)"
                    : "서버가 제출 코드를 다시 실행해 채점했습니다(검증됨). 브라우저 미리보기와 같았습니다.");
        } else if ("BROWSER".equals(s.getGradingSource())) {
            notes.add("서버 재채점이 꺼져 있거나 사용할 수 없어 브라우저 결과로 채점했습니다(검증 안 됨).");
        }
        notes.add("소요 시간 = 제출 시각 − 시작 시각 (일시정지 없음). 앱 밖에서 사용한 AI 는 측정되지 않습니다. 종합 점수는 계산하지 않고, 피드백만 제공합니다.");
        if (s.getPasteCount() > 0) notes.add("에디터 붙여넣기 " + s.getPasteCount() + "회(" + s.getPastedChars() + "자)가 감지되었습니다. AI 채팅 응답을 붙여넣은 것도 포함됩니다.");
        return new Report(SessionView.of(s), ProblemController.view(problems, sessions, p), timeline, results,
                s.getCode(), sessions.baseline(p), pricing.isRegistered(s.getModel()), rank,
                s.isSimulated() ? "모의 데이터" : "실측 데이터", notes,
                null,
                s.getStatus() == SessionStatus.SUBMITTED ? sessions.browserResults(s) : null);
    }

    /** 규칙 기반 모델·기능·습관 추천 (모의 모드에서도 동작). */
    @GetMapping("/sessions/{id}/recommendations")
    public com.promptbench.service.RecommendationService.Result recommendations(@PathVariable Long id) {
        return sessions.recommend(id);
    }

    /** (선택) AI 코칭. 실제 키가 없으면 모의 코칭, 호출 실패 시 규칙 기반 요약. 결과는 저장되어 다시 부르면 같은 값을 준다. */
    @PostMapping("/sessions/{id}/coach")
    public CoachView coach(@PathVariable Long id) {
        return CoachView.of(sessions.coach(id));
    }

    @GetMapping("/sessions/{id}/coach")
    public ResponseEntity<CoachView> getCoach(@PathVariable Long id) {
        SolveSession s = sessions.get(id);
        return s.getCoachText() == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(CoachView.of(s));
    }

    /** 프롬프트 리플레이: 공개에 동의하고 제출을 마친 세션만. */
    @GetMapping("/sessions/{id}/replay")
    public Map<String, Object> replay(@PathVariable Long id) {
        SolveSession s = sessions.get(id);
        if (!s.isShareReplay()) throw new ApiExceptionHandler.ForbiddenException("이 세션은 프롬프트 공개에 동의하지 않았습니다.");
        if (s.getStatus() != SessionStatus.SUBMITTED) throw new ApiExceptionHandler.ForbiddenException("제출을 마친 세션만 다시 볼 수 있습니다.");
        return Map.of("session", SessionView.of(s),
                "prompts", sessions.logs(id).stream().map(PromptView::of).toList());
    }

    @GetMapping("/leaderboard")
    public Leaderboard leaderboard(@RequestParam Long problemId) {
        Problem p = problems.get(problemId);
        List<SolveSession> board = sessions.leaderboard(problemId);
        List<LeaderboardEntry> entries = new ArrayList<>();
        int rank = 0;
        for (SolveSession s : board) {
            Integer r = s.getPassRate() >= 1.0 ? ++rank : null;
            entries.add(new LeaderboardEntry(r, s.getId(), s.getNickname(), s.getModel(), s.isSimulated(),
                    s.getPassRate(), s.getTotalTokens(), s.getDurationMs(), s.getCostUsd(), s.getPromptCount(),
                    s.getEfficiencyScore(), s.isShareReplay(), s.isServerVerified(), s.isGradeMismatch(), s.getUserId() != null,
                    answeredModel(s, sessions.logs(s.getId()))));
        }
        return new Leaderboard(ProblemSummary.of(p), entries);
    }

    /** (P2 일부) 제출된 세션 전체 CSV 내보내기. 엑셀 한글 깨짐 방지를 위해 BOM 포함. */
    @GetMapping(value = "/sessions/export.csv")
    public ResponseEntity<byte[]> exportCsv() {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("session_id,problem_id,problem_title,nickname,model,data_type,started_at,submitted_at,duration_sec,prompt_count,prompt_tokens,completion_tokens,total_tokens,cost_usd,pass_rate,efficiency_score,paste_count\n");
        for (SolveSession s : sessions.allSubmitted()) {
            sb.append(s.getId()).append(',').append(s.getProblem().getId()).append(',')
                    .append(csv(s.getProblem().getTitle())).append(',').append(csv(s.getNickname())).append(',')
                    .append(csv(s.getModel())).append(',').append(s.isSimulated() ? "모의" : "실측").append(',')
                    .append(s.getStartedAt()).append(',').append(s.getSubmittedAt()).append(',')
                    .append(String.format("%.1f", s.getDurationMs() / 1000.0)).append(',')
                    .append(s.getPromptCount()).append(',').append(s.getPromptTokens()).append(',')
                    .append(s.getCompletionTokens()).append(',').append(s.getTotalTokens()).append(',')
                    .append(String.format("%.6f", s.getCostUsd())).append(',')
                    .append(String.format("%.3f", s.getPassRate())).append(',')
                    .append(s.getEfficiencyScore()).append(',').append(s.getPasteCount()).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"promptbench_sessions.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String csv(String v) {
        if (v == null) return "";
        String s = v.replace("\"", "\"\"");
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s + "\"";
    }

    /** 고른 모델과 다른(대체) 실제 응답 모델. 모의 답변은 빼고, 다른 모델이 없으면 null. */
    static String answeredModel(SolveSession s, List<PromptLog> logs) {
        String other = logs.stream().filter(l -> !l.isSimulated() && l.getModel() != null && !l.getModel().equals(s.getModel()))
                .map(PromptLog::getModel).distinct().reduce((a, b) -> a + ", " + b).orElse(null);
        return other;
    }
}
