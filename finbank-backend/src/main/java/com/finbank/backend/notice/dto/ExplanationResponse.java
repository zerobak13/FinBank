package com.finbank.backend.notice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.finbank.backend.notice.explanation.FallbackReason;
import io.swagger.v3.oas.annotations.media.Schema;

/** 쉬운 설명 — 검사를 통과한 AI 문장이거나, 아니면 기본 문구와 그 이유 */
@Schema(description = "연체 안내 쉬운 설명")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ExplanationResponse(
        @Schema(description = "보여 줄 문장") String message,
        @Schema(description = "AI = 검사를 통과한 AI 설명, TEMPLATE = 기본 문구", example = "AI") String source,
        @Schema(description = "기본 문구로 바꾼 이유 (TEMPLATE일 때만)", example = "UNKNOWN_AMOUNT") String reason) {

    public static final String SOURCE_AI = "AI";
    public static final String SOURCE_TEMPLATE = "TEMPLATE";

    public static ExplanationResponse ai(String message) {
        return new ExplanationResponse(message, SOURCE_AI, null);
    }

    public static ExplanationResponse template(String message, FallbackReason reason) {
        return new ExplanationResponse(message, SOURCE_TEMPLATE, reason.name());
    }
}
