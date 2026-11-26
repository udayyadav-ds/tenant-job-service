package com.uday.jobs.web;

import com.uday.jobs.ratelimit.RateLimitedException;
import com.uday.jobs.ratelimit.SlidingWindowRateLimiter;
import com.uday.jobs.service.JobService;
import com.uday.jobs.service.JobView;
import com.uday.jobs.tenant.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/jobs")
public class JobController {

    public record SubmitRequest(@NotBlank String type, String payload) {}

    private final JobService service;
    private final SlidingWindowRateLimiter limiter;

    public JobController(JobService service, SlidingWindowRateLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
    }

    @PostMapping
    public ResponseEntity<JobView> submit(@Valid @RequestBody SubmitRequest request) {
        String tenant = TenantContext.require();
        if (!limiter.tryAcquire(tenant)) {
            throw new RateLimitedException(limiter.retryAfterMillis(tenant));
        }
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(service.submit(request.type(), request.payload()));
    }

    @GetMapping
    public List<JobView> list() {
        return service.list();
    }

    @GetMapping("/dead")
    public List<JobView> dead() {
        return service.deadLetters();
    }

    @GetMapping("/{id}")
    public JobView get(@PathVariable Long id) {
        return service.get(id);
    }
}
