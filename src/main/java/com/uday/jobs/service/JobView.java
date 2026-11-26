package com.uday.jobs.service;

import com.uday.jobs.domain.Job;

public record JobView(Long id, String type, String status, int attempts, int attemptsLogged, String lastError) {
    /** Reads job.getAttemptLog(), so call it inside a transaction. */
    public static JobView of(Job job) {
        return new JobView(job.getId(), job.getType(), job.getStatus().name(), job.getAttempts(),
                job.getAttemptLog().size(), job.getLastError());
    }
}
