package com.finbank.backend.notice.dev;

import com.finbank.backend.exception.BusinessException;
import com.finbank.backend.exception.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.batch.core.repository.JobInstanceAlreadyCompleteException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 데모용 — 기존 연체 감지·가산 배치를 주어진 기준일로 돌린다. 오늘 실행한 대출에 미래 기준일을 주면 그 사이 납부기일이
 * 지난 회차가 실제 배치 코드로 연체가 된다(가짜 INSERT 없음).
 *
 * <p><b>{@code app.dev.demo-enabled=true}일 때만 빈이 등록된다(기본 꺼짐).</b> {@code @Profile("local")}로는 막을 수 없다 —
 * application.yml의 기본 프로필이 local이라 CI·배포에서도 local이 켜진다. 모든 대출의 데이터를 바꾸므로 운영에서는 켜지 않는다.</p>
 *
 * <p>Spring Batch는 같은 기준일의 재실행을 거부한다(이미 완료된 JobInstance) — 다시 하려면 다른 날짜를 넣는다.</p>
 */
@Tag(name = "Dev", description = "데모용 — app.dev.demo-enabled=true일 때만 등록")
@RestController
@RequestMapping("/api/dev")
@ConditionalOnProperty(prefix = "app.dev", name = "demo-enabled", havingValue = "true")
public class DevBatchController {

    private final JobLauncher jobLauncher;
    private final Job overdueDetectionJob;
    private final Job overdueInterestAccrualJob;

    public DevBatchController(JobLauncher jobLauncher, Job overdueDetectionJob, Job overdueInterestAccrualJob) {
        this.jobLauncher = jobLauncher;
        this.overdueDetectionJob = overdueDetectionJob;
        this.overdueInterestAccrualJob = overdueInterestAccrualJob;
    }

    @Operation(summary = "[데모] 연체 배치를 기준일로 실행",
            description = "감지 → 가산 순서(새벽 2시 배치와 같다). 예: baseDate=2027-03-01. 같은 날짜는 한 번만 된다.")
    @PostMapping("/batch/overdue")
    public Map<String, Object> runOverdueBatch(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate baseDate) throws Exception {
        JobParameters params = new JobParametersBuilder()
                .addString("baseDate", baseDate.toString())
                .toJobParameters();
        try {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("baseDate", baseDate.toString());
            result.put("detection", jobLauncher.run(overdueDetectionJob, params).getStatus().name());
            result.put("accrual", jobLauncher.run(overdueInterestAccrualJob, params).getStatus().name());
            return result;
        } catch (JobInstanceAlreadyCompleteException e) {
            throw new BusinessException(ErrorCode.INVALID_STATE, "이 기준일로는 이미 배치를 돌렸어요. 다른 날짜로 다시 실행하세요.");
        }
    }
}
