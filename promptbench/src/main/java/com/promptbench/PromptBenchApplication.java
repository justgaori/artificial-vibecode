package com.promptbench;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.ApplicationListener;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PromptBenchApplication {
    public static void main(String[] args) {
        choosePort();
        SpringApplication app = new SpringApplication(PromptBenchApplication.class);
        app.addListeners(new RunFileWriter());
        app.run(args);
    }

    /**
     * 포트 자동 선택: 기본 8080(또는 server.port / SERVER_PORT / PORT)이 이미 쓰이고 있으면 다음 빈 포트(최대 +20)를 쓴다.
     * 끄려면 -Dpromptbench.port-fallback=false.
     */
    static void choosePort() {
        if ("false".equalsIgnoreCase(System.getProperty("promptbench.port-fallback"))) return;
        String configured = System.getProperty("server.port");
        if (configured == null) configured = System.getenv("SERVER_PORT");
        if (configured == null) configured = System.getenv("PORT");
        int base;
        try { base = configured == null || configured.isBlank() ? 8080 : Integer.parseInt(configured.trim()); }
        catch (NumberFormatException e) { return; }
        if (base <= 0) return;
        for (int p = base; p <= base + 20; p++) {
            if (isFree(p)) {
                if (p != base) System.out.println("[PromptBench] 포트 " + base + " 이(가) 사용 중이라 " + p + " 포트로 시작합니다.");
                System.setProperty("server.port", String.valueOf(p));
                return;
            }
        }
    }

    static boolean isFree(int port) {
        try (ServerSocket s = new ServerSocket()) {
            s.setReuseAddress(false);
            s.bind(new InetSocketAddress(port));
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** -Dpromptbench.run-dir=run 이 있으면 준비 완료 시 port.txt·app.pid 를 써서 start.bat/stop.bat 이 읽게 한다. */
    static class RunFileWriter implements ApplicationListener<ApplicationReadyEvent> {
        @Override
        public void onApplicationEvent(ApplicationReadyEvent event) {
            String dir = System.getProperty("promptbench.run-dir");
            if (dir == null || dir.isBlank()) return;
            try {
                Path d = Path.of(dir);
                Files.createDirectories(d);
                String port = event.getApplicationContext().getEnvironment().getProperty("local.server.port", "8080");
                Files.writeString(d.resolve("app.pid"), String.valueOf(ProcessHandle.current().pid()), StandardCharsets.US_ASCII);
                Files.writeString(d.resolve("port.txt"), port, StandardCharsets.US_ASCII);
            } catch (IOException e) {
                System.err.println("[PromptBench] 실행 정보 파일을 쓰지 못했습니다: " + e.getMessage());
            }
        }
    }
}
