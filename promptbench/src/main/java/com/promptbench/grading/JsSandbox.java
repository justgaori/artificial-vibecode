package com.promptbench.grading;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.EnvironmentAccess;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.PolyglotAccess;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.ResourceLimits;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.IOAccess;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.regex.Pattern;

/**
 * 제출 코드를 서버에서 다시 실행하는 JavaScript 샌드박스 (GraalJS, 인터프리터 모드).
 * - 테스트 1건마다 새 Context: 호스트(Java) 접근·클래스 조회·파일/네트워크 IO·스레드·프로세스·네이티브·환경 변수·다른 언어 접근 모두 차단.
 * - 시간 제한: 감시 스레드가 제한 시간이 지나면 context.close(true) 로 강제 취소.
 * - 문장 수 제한(ResourceLimits.statementLimit)으로 무한 루프를 한 번 더 막는다.
 * - 메모리 상한은 GraalJS 커뮤니티판에서 지원하지 않아(sandbox.MaxHeapMemory 는 Oracle GraalVM 전용) 코드 길이·동시 실행 수만 제한한다.
 */
public class JsSandbox implements AutoCloseable {
    private static final Pattern IDENT = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]{0,63}");
    private static final String WRAPPER = """
            (function (code, fn, argsJson) {
              const logs = [];
              const console = { log: (...a) => { if (logs.length < 50) logs.push(a.map(String).join(' ')); } };
              console.error = console.log; console.warn = console.log; console.info = console.log;
              const f = new Function('console', code + '\\n;return (typeof ' + fn + ' === "function") ? ' + fn + ' : undefined;')(console);
              if (typeof f !== 'function') throw new Error('함수 ' + fn + ' 를 찾을 수 없습니다. 함수 이름을 확인하세요.');
              const r = f(...JSON.parse(argsJson));
              let out;
              try { out = JSON.stringify(r === undefined ? null : r); } catch (err) { throw new Error('반환값을 JSON 으로 바꿀 수 없습니다: ' + err.message); }
              return out === undefined ? 'null' : out;
            })""";

    private final Engine engine;
    private final ExecutorService workers;
    private final ScheduledExecutorService watchdog;
    private final Semaphore slots;
    private final long statementLimit;

    public JsSandbox(int maxConcurrent, long statementLimit) {
        this.engine = Engine.newBuilder("js")
                .option("engine.WarnInterpreterOnly", "false")
                .out(OutputStream.nullOutputStream()).err(OutputStream.nullOutputStream())
                .build();
        this.workers = Executors.newFixedThreadPool(Math.max(1, maxConcurrent), r -> daemon(r, "js-grader"));
        this.watchdog = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "js-grader-watchdog"));
        this.slots = new Semaphore(Math.max(1, maxConcurrent));
        this.statementLimit = statementLimit;
    }

    private static Thread daemon(Runnable r, String name) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        return t;
    }

    /** inputs: 테스트별 args(JSON 배열 문자열). 반환: 브라우저와 같은 형식의 실행 결과. */
    public List<ExecutionOutput> runAll(String code, String fn, List<String> inputs, long timeoutMs) {
        List<ExecutionOutput> outs = new ArrayList<>();
        for (int i = 0; i < inputs.size(); i++) outs.add(run(i, code, fn, inputs.get(i), timeoutMs));
        return outs;
    }

    public ExecutionOutput run(int index, String code, String fn, String argsJson, long timeoutMs) {
        if (fn == null || !IDENT.matcher(fn).matches()) return new ExecutionOutput(index, false, null, "함수 이름이 올바르지 않습니다.", null);
        try {
            slots.acquire();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ExecutionOutput(index, false, null, "채점이 중단되었습니다.", null);
        }
        try {
            Future<ExecutionOutput> f = workers.submit(() -> execute(index, code == null ? "" : code, fn, argsJson, timeoutMs));
            return f.get(timeoutMs + 10_000, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            return new ExecutionOutput(index, false, null, "서버 채점 오류: " + (e.getCause() == null ? e : e.getCause()), null);
        } finally {
            slots.release();
        }
    }

    private ExecutionOutput execute(int index, String code, String fn, String argsJson, long timeoutMs) {
        ResourceLimits limits = ResourceLimits.newBuilder().statementLimit(statementLimit, null).build();
        Context ctx = Context.newBuilder("js")
                .engine(engine)
                .allowHostAccess(HostAccess.NONE)
                .allowHostClassLookup(name -> false)
                .allowHostClassLoading(false)
                .allowIO(IOAccess.NONE)
                .allowCreateThread(false)
                .allowCreateProcess(false)
                .allowNativeAccess(false)
                .allowEnvironmentAccess(EnvironmentAccess.NONE)
                .allowPolyglotAccess(PolyglotAccess.NONE)
                .allowExperimentalOptions(false)
                .resourceLimits(limits)
                .option("js.load", "false")
                .option("js.print", "false")
                .option("js.graal-builtin", "false")
                .build();
        ScheduledFuture<?> killer = null;
        long t0 = 0;
        try {
            // 호스트 접근은 이미 막혀 있지만, 남아 있는 Java/Polyglot 전역 객체도 지운다.
            ctx.eval(Source.create("js", "delete globalThis.Java; delete globalThis.Polyglot;"));
            Value wrapper = ctx.eval(Source.create("js", WRAPPER));
            t0 = System.nanoTime();
            killer = watchdog.schedule(() -> { try { ctx.close(true); } catch (Exception ignored) { } }, timeoutMs, TimeUnit.MILLISECONDS);
            Value r = wrapper.execute(code, fn, argsJson);
            double ms = (System.nanoTime() - t0) / 1e6;
            return new ExecutionOutput(index, true, r.isString() ? r.asString() : "null", null, ms);
        } catch (PolyglotException e) {
            if (e.isCancelled()) return new ExecutionOutput(index, false, null, "시간 초과 (" + timeoutMs + "ms)", null);
            if (e.isResourceExhausted()) return new ExecutionOutput(index, false, null, "실행 한도 초과 (반복이 너무 많거나 메모리 부족)", null);
            return new ExecutionOutput(index, false, null, briefError(e.getMessage()), null);
        } catch (Exception e) {
            return new ExecutionOutput(index, false, null, "서버 채점 오류: " + e.getClass().getSimpleName(), null);
        } finally {
            if (killer != null) killer.cancel(false);
            try { ctx.close(true); } catch (Exception ignored) { }
        }
    }

    /**
     * GraalJS 오류는 진단 문장 뒤에 소스 전체를 붙인다. 화면에는 진단만 남긴다.
     * 예: {@code SyntaxError: <function>:1:1417 Expected comma but found } function foo...}
     */
    public static String briefError(String message) {
        if (message == null || message.isBlank()) return "실행 오류";
        String line = message;
        int nl = line.indexOf('\n');
        if (nl >= 0) line = line.substring(0, nl);
        int src = line.indexOf(" function ");
        if (src > 20) line = line.substring(0, src).trim();
        if (line.length() > 180) line = line.substring(0, 180);
        return line;
    }

    @Override
    public void close() {
        workers.shutdownNow();
        watchdog.shutdownNow();
        try { engine.close(true); } catch (Exception ignored) { }
    }
}
