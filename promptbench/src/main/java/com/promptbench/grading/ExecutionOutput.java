package com.promptbench.grading;

/**
 * 브라우저 Web Worker 가 보낸 테스트 1건의 실행 결과.
 * @param result 함수 반환값을 JSON.stringify 한 문자열 (undefined 는 null)
 * @param error  예외/시간 초과 메시지 (성공 시 null)
 */
public record ExecutionOutput(int index, boolean ok, String result, String error, Double timeMs) {}
