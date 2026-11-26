package com.uday.jobs.service;

import com.uday.jobs.domain.Job;
import com.uday.jobs.domain.JobAttempt;
import com.uday.jobs.repo.JobRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Polls for due jobs and runs them one at a time, each in its own transaction.
 * Failure policy: retry with exponential backoff; after maxAttempts the job is parked as DEAD (dead-letter).
 * Single-instance on purpose: running several workers would need row claiming (SELECT ... FOR UPDATE SKIP LOCKED).
 */
@Component
public class JobWorker {
    private final JobRepository jobs;
    private final TransactionTemplate tx;
    private final int maxAttempts;
    private final Backoff backoff;

    public JobWorker(JobRepository jobs, TransactionTemplate tx,
                     @Value("${app.jobs.max-attempts:4}") int maxAttempts,
                     @Value("${app.jobs.backoff-base-ms:1000}") long backoffBaseMs,
                     @Value("${app.jobs.backoff-cap-ms:60000}") long backoffCapMs) {
        this.jobs = jobs;
        this.tx = tx;
        this.maxAttempts = maxAttempts;
        this.backoff = new Backoff(backoffBaseMs, backoffCapMs);
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-ms:500}")
    public void poll() {
        processDue(Instant.now());
    }

    /** Runs every job that is due at {@code now}; returns how many were attempted. Public so tests can drive time. */
    public int processDue(Instant now) {
        List<Long> dueIds = tx.execute(status ->
                jobs.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(Job.Status.PENDING, now, PageRequest.of(0, 100))
                        .stream().map(Job::getId).toList());
        if (dueIds == null) {
            return 0;
        }
        for (Long id : dueIds) {
            tx.executeWithoutResult(status -> runOne(id, now));
        }
        return dueIds.size();
    }

    private void runOne(Long id, Instant now) {
        Job job = jobs.findById(id).orElse(null);
        if (job == null || job.getStatus() != Job.Status.PENDING) {
            return;
        }
        int attemptNumber = job.getAttempts() + 1;
        job.setAttempts(attemptNumber);
        try {
            execute(job, attemptNumber);
            job.setStatus(Job.Status.SUCCEEDED);
            job.setLastError(null);
            job.getAttemptLog().add(new JobAttempt(job, attemptNumber, true, null));
        } catch (Exception e) {
            String message = String.valueOf(e.getMessage());
            job.setLastError(message);
            job.getAttemptLog().add(new JobAttempt(job, attemptNumber, false, message));
            if (attemptNumber >= maxAttempts) {
                job.setStatus(Job.Status.DEAD);
            } else {
                job.setNextAttemptAt(now.plusMillis(backoff.delayMillis(attemptNumber)));
            }
        }
    }

    /** Demo handlers. Replace with real work (send email, call an API, ...). */
    private void execute(Job job, int attemptNumber) {
        switch (job.getType()) {
            case "echo" -> { /* always succeeds */ }
            case "flaky" -> {
                if (attemptNumber <= 2) {
                    throw new IllegalStateException("simulated transient failure on attempt " + attemptNumber);
                }
            }
            case "poison" -> throw new IllegalStateException("simulated permanent failure");
            default -> throw new IllegalArgumentException("unknown job type: " + job.getType());
        }
    }
}
