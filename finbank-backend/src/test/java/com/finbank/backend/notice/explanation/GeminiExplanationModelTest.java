package com.finbank.backend.notice.explanation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finbank.backend.notice.config.NoticeAiProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Gemini 호출 — 요청 모양(숫자만, temperature 없음)과 응답에서 글만 꺼내기 (실제 API는 부르지 않는다) */
class GeminiExplanationModelTest {

    private static final ExplanationPrompt PROMPT = new ExplanationPrompt(
            List.of(3, 4), 3, "156,200원", "312,400원", "76원", "52,000원", "11월 11일");

    private final NoticeAiProperties properties = new NoticeAiProperties(
            true, "https://gemini.test", "test-model", "test-key", 5000, "low", 1024);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private MockRestServiceServer server;
    private GeminiExplanationModel model;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://gemini.test");
        server = MockRestServiceServer.bindTo(builder).build();
        model = new GeminiExplanationModel(builder.build(), properties, objectMapper);
    }

    @Test
    @DisplayName("generateContent로 보내고, 생각 조각을 건너뛴 글만 돌려준다 — temperature는 보내지 않는다")
    void explain_sendsGenerateContent_andReturnsText() {
        server.expect(requestTo("https://gemini.test/v1beta/models/test-model:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                // 길이를 정해 보낸다 — 청크 전송(Transfer-Encoding: chunked)으로 바뀌지 않게
                .andExpect(request -> assertThat(request.getHeaders().getContentLength()).isPositive())
                .andExpect(jsonPath("$.generationConfig.temperature").doesNotExist())
                .andExpect(jsonPath("$.generationConfig.thinkingConfig.thinkingLevel").value("low"))
                .andExpect(jsonPath("$.generationConfig.maxOutputTokens").value(1024))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value(GeminiExplanationModel.SYSTEM_INSTRUCTION))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[
                            {"text":"생각 중","thought":true},
                            {"text":"  3, 4회차가 밀려 있어요. 지금 312,400원을 내면 돼요.  "}]},
                          "finishReason":"STOP"}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(model.explain(PROMPT)).isEqualTo("3, 4회차가 밀려 있어요. 지금 312,400원을 내면 돼요.");
        server.verify();
    }

    @Test
    @DisplayName("AI에 보내는 글은 계산값 JSON뿐 — 이름·이메일·계좌번호·대출 번호 칸이 없다")
    @SuppressWarnings("unchecked")
    void requestBody_containsOnlyCalculatedValues() throws Exception {
        Map<String, Object> body = model.requestBody(PROMPT);
        List<Map<String, Object>> contents = (List<Map<String, Object>>) body.get("contents");
        List<Map<String, Object>> parts = (List<Map<String, Object>>) contents.get(0).get("parts");
        JsonNode facts = objectMapper.readTree((String) parts.get(0).get("text"));

        Set<String> fields = new HashSet<>();
        facts.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("overdueInstallments", "firstPayInstallment", "firstPayAmount",
                "normalizeAmount", "dailyIncrease", "shortfallForFirst", "overdueSince");
        assertThat(facts.get("normalizeAmount").asText()).isEqualTo("312,400원");
    }

    @Test
    @DisplayName("생성이 끝까지 되지 않았으면(MAX_TOKENS) 쓰지 않는다 — 잘린 문장이 나가지 않게")
    void explain_truncated_isRejected() {
        server.expect(requestTo("https://gemini.test/v1beta/models/test-model:generateContent"))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"3, 4회차가 밀려"}]},"finishReason":"MAX_TOKENS"}]}
                        """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> model.explain(PROMPT))
                .isInstanceOf(ExplanationModelException.class)
                .hasMessageContaining("MAX_TOKENS");
    }

    @Test
    @DisplayName("후보가 없거나(안전 필터) 생각 조각뿐이면 쓰지 않는다")
    void explain_noUsableText_isRejected() {
        server.expect(requestTo("https://gemini.test/v1beta/models/test-model:generateContent"))
                .andRespond(withSuccess("{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> model.explain(PROMPT))
                .isInstanceOf(ExplanationModelException.class)
                .hasMessageContaining("SAFETY");

        server.reset();
        server.expect(requestTo("https://gemini.test/v1beta/models/test-model:generateContent"))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"생각만","thought":true}]},"finishReason":"STOP"}]}
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> model.explain(PROMPT)).isInstanceOf(ExplanationModelException.class);
    }

    @Test
    @DisplayName("한도 초과(429)는 상태 코드를 가진 예외로 — 기본 문구로 바꾸는 것은 설명 서비스가 한다")
    void explain_rateLimited_throwsWithStatus() {
        server.expect(requestTo("https://gemini.test/v1beta/models/test-model:generateContent"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> model.explain(PROMPT))
                .isInstanceOfSatisfying(RestClientResponseException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(429));
    }
}
