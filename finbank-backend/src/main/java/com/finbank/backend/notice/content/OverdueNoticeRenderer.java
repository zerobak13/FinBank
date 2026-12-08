package com.finbank.backend.notice.content;

import com.finbank.backend.notice.domain.OverdueFacts;
import com.finbank.backend.notice.dto.OverdueNoticeResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 계산값을 사람이 쓴 문구 틀({@link OverdueNoticeContent})에 넣어 안내 한 장을 만든다.
 *
 * <p>문구 파일은 서버가 뜰 때 한 번 검사한다 — 모르는 자리 이름, 빈 문구, 중복된 근거 ID가 있으면 바로 실패해서
 * 고객 화면에 "{normalizeAmount}" 같은 글자가 그대로 나가는 일을 막는다.</p>
 */
@Component
public class OverdueNoticeRenderer {

    /** 문구 틀에 쓸 수 있는 자리 이름 */
    public static final Set<String> PLACEHOLDERS = Set.of(
            "installments", "firstPayInstallment", "firstPayAmount", "normalizeAmount",
            "dailyIncrease", "shortfallForFirst", "overdueSince");

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z]+)}");

    private final OverdueNoticeContent content;

    public OverdueNoticeRenderer(OverdueNoticeContent content) {
        validate(content);
        this.content = content;
    }

    public OverdueNoticeResponse render(OverdueFacts facts) {
        Map<String, String> values = values(facts);
        List<String> actions = content.actions().stream()
                .filter(action -> applies(action.when(), facts))
                .map(action -> fill(action.text(), values))
                .toList();
        List<OverdueNoticeResponse.Basis> bases = content.bases().stream()
                .map(b -> new OverdueNoticeResponse.Basis(b.id(), b.source(), b.summary(), b.url()))
                .toList();
        return OverdueNoticeResponse.of(facts, fill(content.message(), values), actions, bases);
    }

    /** 기본 문구 — AI가 꺼졌거나 실패·검사 탈락일 때 보여 준다 */
    public String message(OverdueFacts facts) {
        return fill(content.message(), values(facts));
    }

    private static boolean applies(OverdueNoticeContent.Condition when, OverdueFacts facts) {
        if (when == null) {
            return true;
        }
        return switch (when) {
            case SHORTFALL_FOR_FIRST -> facts.shortfallForFirst().signum() > 0;
            case MULTIPLE_INSTALLMENTS -> facts.installments().size() > 1;
        };
    }

    private static Map<String, String> values(OverdueFacts f) {
        return Map.of(
                "installments", NoticeFormat.installments(f.installmentNos()),
                "firstPayInstallment", String.valueOf(f.firstPay().no()),
                "firstPayAmount", NoticeFormat.won(f.firstPay().amount()),
                "normalizeAmount", NoticeFormat.won(f.normalizeAmount()),
                "dailyIncrease", NoticeFormat.won(f.dailyIncrease()),
                "shortfallForFirst", NoticeFormat.won(f.shortfallForFirst()),
                "overdueSince", NoticeFormat.monthDay(f.overdueSince()));
    }

    private static String fill(String template, Map<String, String> values) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(values.get(matcher.group(1))));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 문구 파일 검사 — 실패하면 서버가 뜨지 않는다 */
    static void validate(OverdueNoticeContent c) {
        if (c == null || !StringUtils.hasText(c.message())) {
            throw invalid("message가 비어 있습니다.");
        }
        checkPlaceholders("message", c.message());
        if (c.actions() == null || c.actions().isEmpty()) {
            throw invalid("actions가 비어 있습니다.");
        }
        for (int i = 0; i < c.actions().size(); i++) {
            OverdueNoticeContent.Action action = c.actions().get(i);
            if (action == null || !StringUtils.hasText(action.text())) {
                throw invalid("actions[" + i + "].text가 비어 있습니다.");
            }
            checkPlaceholders("actions[" + i + "]", action.text());
        }
        if (c.bases() == null || c.bases().isEmpty()) {
            throw invalid("bases가 비어 있습니다.");
        }
        Set<String> ids = new HashSet<>();
        for (OverdueNoticeContent.Basis basis : c.bases()) {
            if (basis == null || !StringUtils.hasText(basis.id())
                    || !StringUtils.hasText(basis.source()) || !StringUtils.hasText(basis.summary())) {
                throw invalid("bases의 id·source·summary는 비울 수 없습니다.");
            }
            if (!ids.add(basis.id())) {
                throw invalid("bases의 id가 중복됩니다: " + basis.id());
            }
        }
    }

    private static void checkPlaceholders(String where, String template) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            if (!PLACEHOLDERS.contains(matcher.group(1))) {
                throw invalid(where + "에 모르는 자리 {" + matcher.group(1) + "}가 있습니다.");
            }
        }
    }

    private static IllegalStateException invalid(String reason) {
        return new IllegalStateException("연체 안내 문구(notice/overdue.yml) 오류: " + reason);
    }
}
