package com.finbank.backend.notice.explanation;

/**
 * 쉬운 설명을 만드는 AI — 판단·계산·근거는 하지 않고, 받은 숫자를 말로 풀기만 한다.
 *
 * <p>제공자를 바꿀 때는 구현체만 추가한다(지금은 {@link GeminiExplanationModel}). 실패는 예외로 알린다 —
 * 시간 초과는 원인에 {@code SocketTimeoutException}이 있는 {@code RestClientException}, 연결 실패는
 * {@code ResourceAccessException}, 4xx·5xx는 {@code RestClientResponseException}, 응답을 쓸 수 없으면
 * {@link ExplanationModelException}. 기본 문구로 바꾸는 것은 호출한 쪽({@code ExplanationService})이 한다.</p>
 */
public interface ExplanationModel {

    String explain(ExplanationPrompt prompt);
}
