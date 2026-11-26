package com.uday.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.uday.jobs.domain.Job;
import com.uday.jobs.domain.JobAttempt;
import com.uday.jobs.repo.JobRepository;
import com.uday.jobs.service.JobService;
import com.uday.jobs.service.JobWorker;
import com.uday.jobs.tenant.TenantContext;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class JobFlowTests {

    @Autowired MockMvc mvc;
    @Autowired JobService service;
    @Autowired JobWorker worker;
    @Autowired JobRepository jobs;
    @Autowired EntityManagerFactory emf;
    @Autowired TransactionTemplate tx;

    // ---- multi-tenant isolation -------------------------------------------------

    @Test
    void tenantCannotReadAnotherTenantsJobs() throws Exception {
        String a = "iso-a-" + System.nanoTime();
        String b = "iso-b-" + System.nanoTime();

        String body = mvc.perform(post("/api/jobs").header("X-Tenant-Id", a)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"echo\",\"payload\":\"x\"}"))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        mvc.perform(get("/api/jobs/" + id).header("X-Tenant-Id", a)).andExpect(status().isOk());
        mvc.perform(get("/api/jobs/" + id).header("X-Tenant-Id", b)).andExpect(status().isNotFound());
        mvc.perform(get("/api/jobs").header("X-Tenant-Id", b))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void requestWithoutTenantHeaderIsRejected() throws Exception {
        mvc.perform(get("/api/jobs")).andExpect(status().isBadRequest());
    }

    // ---- rate limiting ----------------------------------------------------------

    @Test
    void sixthSubmissionInTheWindowGets429WithRetryAfter() throws Exception {
        String tenant = "rl-" + System.nanoTime();
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/jobs").header("X-Tenant-Id", tenant)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"echo\"}"))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/jobs").header("X-Tenant-Id", tenant)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"echo\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"));
        // another tenant is unaffected
        mvc.perform(post("/api/jobs").header("X-Tenant-Id", tenant + "-other")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"echo\"}"))
                .andExpect(status().isAccepted());
    }

    // ---- retry, backoff, dead-letter -------------------------------------------

    @Test
    void flakyJobSucceedsAfterRetries() {
        String tenant = "flaky-" + System.nanoTime();
        TenantContext.set(tenant);
        Long id;
        try {
            id = service.submit("flaky", "p").id();
        } finally {
            TenantContext.clear();
        }
        Instant t = Instant.now();
        worker.processDue(t);                      // attempt 1 fails, retry scheduled with backoff
        assertEquals(Job.Status.PENDING, jobs.findById(id).orElseThrow().getStatus());
        assertTrue(jobs.findById(id).orElseThrow().getNextAttemptAt().isAfter(t));
        worker.processDue(t.plusSeconds(3600));    // attempt 2 fails
        worker.processDue(t.plusSeconds(7200));    // attempt 3 succeeds
        Job done = jobs.findById(id).orElseThrow();
        assertEquals(Job.Status.SUCCEEDED, done.getStatus());
        assertEquals(3, done.getAttempts());
    }

    @Test
    void poisonJobEndsInDeadLetterAfterMaxAttempts() {
        String tenant = "poison-" + System.nanoTime();
        TenantContext.set(tenant);
        try {
            Long id = service.submit("poison", "p").id();
            Instant t = Instant.now();
            for (int i = 0; i < 4; i++) {
                worker.processDue(t.plusSeconds(3600L * (i + 1)));
            }
            Job dead = jobs.findById(id).orElseThrow();
            assertEquals(Job.Status.DEAD, dead.getStatus());
            assertEquals(4, dead.getAttempts());
            assertEquals(1, service.deadLetters().size());
        } finally {
            TenantContext.clear();
        }
    }

    // ---- N+1 --------------------------------------------------------------------

    @Test
    void fetchJoinRemovesTheNPlusOneQueries() {
        String tenant = "nplus1-" + System.nanoTime();
        int jobCount = 25;
        tx.executeWithoutResult(s -> {
            for (int i = 0; i < jobCount; i++) {
                Job job = new Job(tenant, "echo", "p");
                job.setStatus(Job.Status.SUCCEEDED); // keep the background queue clear for other tests
                job.getAttemptLog().add(new JobAttempt(job, 1, false, "x"));
                job.getAttemptLog().add(new JobAttempt(job, 2, true, null));
                jobs.save(job);
            }
        });

        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);

        stats.clear();
        tx.executeWithoutResult(s -> jobs.findByTenantIdOrderByIdAsc(tenant).forEach(j -> j.getAttemptLog().size()));
        long naive = stats.getPrepareStatementCount();

        stats.clear();
        tx.executeWithoutResult(s -> jobs.findAllWithAttempts(tenant).forEach(j -> j.getAttemptLog().size()));
        long fixed = stats.getPrepareStatementCount();

        System.out.printf("RESULT: listing %d jobs with their attempts -> naive %d queries, fetch join %d query%n",
                jobCount, naive, fixed);
        assertTrue(naive >= jobCount + 1);
        assertEquals(1, fixed);
    }
}
