package com.finbank.backend.notice.controller;

import com.finbank.backend.notice.content.OverdueNoticeRenderer;
import com.finbank.backend.notice.dto.ExplanationResponse;
import com.finbank.backend.notice.dto.OverdueNoticeResponse;
import com.finbank.backend.notice.service.ExplanationService;
import com.finbank.backend.notice.service.NoticeQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 확인할 일 API — 불이익이 커지기 전에 먼저 보여 준다(1단계: 연체 안내).
 *
 * <p>돈이 움직이지 않는 조회라 멱등키가 없다. 인증은 기존 보안 설정(모든 요청 인증)이 그대로 적용된다.</p>
 */
@Tag(name = "Notices", description = "확인할 일 — 연체 안내")
@RestController
@RequestMapping("/api/notices")
public class NoticeController {

    private final NoticeQueryService noticeQueryService;
    private final OverdueNoticeRenderer renderer;
    private final ExplanationService explanationService;

    public NoticeController(NoticeQueryService noticeQueryService, OverdueNoticeRenderer renderer,
                            ExplanationService explanationService) {
        this.noticeQueryService = noticeQueryService;
        this.renderer = renderer;
        this.explanationService = explanationService;
    }

    @Operation(summary = "확인할 일 목록",
            description = "연체 중인 내 대출마다 안내 한 장 — 정상화 금액, 하루 증가 연체이자, 피하는 방법, 근거. "
                    + "금액은 회차 상환이 실제로 빼 가는 금액과 같은 계산이다. 연체가 없으면 빈 배열.")
    @GetMapping
    public List<OverdueNoticeResponse> myNotices() {
        return noticeQueryService.myOverdueFacts().stream().map(renderer::render).toList();
    }

    @Operation(summary = "연체 안내 쉬운 설명",
            description = "서버가 숫자를 다시 계산해 숫자만 AI에 보내고, AI 문장 속 금액·회차·날짜를 코드로 검사한다. "
                    + "AI가 꺼져 있거나 실패·검사 탈락이면 기본 문구와 이유(reason)를 돌려준다 — 화면은 깨지지 않는다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "source = AI(검사 통과) 또는 TEMPLATE(기본 문구)"),
            @ApiResponse(responseCode = "403", description = "남의 대출"),
            @ApiResponse(responseCode = "404", description = "없는 대출"),
            @ApiResponse(responseCode = "409", description = "연체 중인 대출이 아님")
    })
    @PostMapping("/overdue/{loanId}/explanation")
    public ExplanationResponse explain(@PathVariable Long loanId) {
        return explanationService.explain(loanId);
    }
}
