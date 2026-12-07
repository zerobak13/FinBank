package com.finbank.backend.notice.explanation;

/** AI 응답을 쓸 수 없을 때 — 후보 없음, 안전 필터, 생성 중단, 빈 글 */
public class ExplanationModelException extends RuntimeException {

    public ExplanationModelException(String message) {
        super(message);
    }

    public ExplanationModelException(String message, Throwable cause) {
        super(message, cause);
    }
}
