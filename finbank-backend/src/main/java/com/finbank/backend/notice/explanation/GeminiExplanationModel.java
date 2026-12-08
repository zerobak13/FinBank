package com.finbank.backend.notice.explanation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.finbank.backend.notice.config.NoticeAiProperties;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Gemini API(generateContent)로 쉬운 설명을 받는다.
 *
 * <ul>
 *   <li>요청: {@code POST {base-url}/v1beta/models/{model}:generateContent}, 헤더 {@code x-goog-api-key}.
 *       사용자 글에는 {@link ExplanationPrompt}의 JSON만 넣는다 — 숫자·날짜·회차뿐, 개인정보 없음</li>
 *   <li>{@code temperature}는 보내지 않는다. Gemini 3.6 이후 모델은 이 값을 무시하고, 앞으로는 400으로 거절한다고 예고돼 있다</li>
 *   <li>생각(thinking)이 기본으로 켜져 있어 {@code thinkingLevel}을 낮게 주고, 출력 토큰 한도는 생각까지 포함해 넉넉히 둔다</li>
 *   <li>본문은 미리 바이트로 만들어 보낸다. 길이({@code Content-Length})가 정해져야 청크 전송으로 바뀌지 않는다</li>
 *   <li>응답: {@code candidates[0].content.parts[].text}(생각 조각은 건너뜀). 끝까지 생성되지 않았거나(STOP이 아님)
 *       글이 없으면 {@link ExplanationModelException}</li>
 * </ul>
 */
public class GeminiExplanationModel implements ExplanationModel {

    /** 지시문 — 숫자를 만들지 말고 받은 표기를 그대로 쓰게 한다. 지켰는지는 검사기가 다시 본다 */
    public static final String SYSTEM_INSTRUCTION = """
            당신은 은행 대출 고객에게 연체 상황을 쉬운 말로 알려 주는 안내원입니다.
            입력 JSON에 있는 값만 써서, 지금 상황과 할 일을 해요체로 3문장 이내로 설명하세요.
            - 금액·회차·날짜는 입력의 표기를 그대로 쓰세요. 새 숫자를 만들거나 더하거나 반올림하지 마세요.
            - "만 원", "천 원"처럼 단위를 바꾸지 마세요.
            - 법 조문이나 약관 조항 번호를 쓰지 마세요.
            - 겁주거나 꾸짖지 마세요.
            - normalizeAmount는 꼭 한 번 쓰세요.
            입력 항목: overdueInstallments(연체 회차), firstPayInstallment·firstPayAmount(먼저 낼 회차와 금액),
            normalizeAmount(밀린 회차를 모두 낼 때 금액), dailyIncrease(그대로 두면 하루에 늘어나는 연체이자),
            shortfallForFirst(먼저 낼 회차에 모자란 연결계좌 금액, 없으면 빠짐), overdueSince(가장 오래된 연체 회차의 납부기일).
            """;

    private static final String GENERATE_CONTENT = "/v1beta/models/{model}:generateContent";

    private final RestClient restClient;
    private final NoticeAiProperties properties;
    private final ObjectMapper objectMapper;

    public GeminiExplanationModel(RestClient restClient, NoticeAiProperties properties, ObjectMapper objectMapper) {
        this.restClient = restClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public String explain(ExplanationPrompt prompt) {
        JsonNode response = restClient.post()
                .uri(GENERATE_CONTENT, properties.model())
                .header("x-goog-api-key", properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(toJson(requestBody(prompt)))
                .retrieve()
                .body(JsonNode.class);
        return textOf(response);
    }

    /** generateContent 요청 본문 */
    Map<String, Object> requestBody(ExplanationPrompt prompt) {
        String facts = new String(toJson(prompt), StandardCharsets.UTF_8);
        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("maxOutputTokens", properties.maxOutputTokens());
        if (StringUtils.hasText(properties.thinkingLevel())) {
            generationConfig.put("thinkingConfig", Map.of("thinkingLevel", properties.thinkingLevel()));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", SYSTEM_INSTRUCTION))));
        body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", facts)))));
        body.put("generationConfig", generationConfig);
        return body;
    }

    private byte[] toJson(Object value) {
        try {
            return objectMapper.writeValueAsBytes(value);
        } catch (JsonProcessingException e) {
            throw new ExplanationModelException("AI 요청을 만들지 못했습니다.", e);
        }
    }

    /** 응답에서 글만 꺼낸다 — 쓸 수 없는 응답이면 예외 */
    static String textOf(JsonNode response) {
        JsonNode candidate = (response == null) ? null : response.path("candidates").path(0);
        if (candidate == null || candidate.isMissingNode()) {
            String blocked = (response == null) ? "" : response.path("promptFeedback").path("blockReason").asText("");
            throw new ExplanationModelException("응답에 후보가 없습니다." + (blocked.isEmpty() ? "" : " (" + blocked + ")"));
        }
        String finishReason = candidate.path("finishReason").asText("");
        if (!finishReason.isEmpty() && !"STOP".equals(finishReason)) {
            throw new ExplanationModelException("생성이 끝까지 되지 않았습니다: " + finishReason);
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode part : candidate.path("content").path("parts")) {
            if (part.path("thought").asBoolean(false)) {
                continue;
            }
            text.append(part.path("text").asText(""));
        }
        String result = text.toString().strip();
        if (result.isEmpty()) {
            throw new ExplanationModelException("응답에 글이 없습니다.");
        }
        return result;
    }
}
