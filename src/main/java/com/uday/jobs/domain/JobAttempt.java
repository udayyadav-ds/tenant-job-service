package com.uday.jobs.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "job_attempts")
public class JobAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "job_id")
    private Job job;

    @Column(nullable = false)
    private int attemptNumber;

    @Column(nullable = false)
    private boolean success;

    @Column(length = 1000)
    private String error;

    @Column(nullable = false)
    private Instant at = Instant.now();

    protected JobAttempt() {}

    public JobAttempt(Job job, int attemptNumber, boolean success, String error) {
        this.job = job;
        this.attemptNumber = attemptNumber;
        this.success = success;
        this.error = error;
    }

    public Long getId() { return id; }
    public int getAttemptNumber() { return attemptNumber; }
    public boolean isSuccess() { return success; }
    public String getError() { return error; }
    public Instant getAt() { return at; }
}
