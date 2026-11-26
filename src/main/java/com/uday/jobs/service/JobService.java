package com.uday.jobs.service;

import com.uday.jobs.domain.Job;
import com.uday.jobs.repo.JobRepository;
import com.uday.jobs.tenant.TenantContext;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** All methods read the tenant from TenantContext, so callers cannot forget to scope a query. */
@Service
public class JobService {
    private final JobRepository jobs;

    public JobService(JobRepository jobs) {
        this.jobs = jobs;
    }

    @Transactional
    public JobView submit(String type, String payload) {
        return JobView.of(jobs.save(new Job(TenantContext.require(), type, payload)));
    }

    @Transactional(readOnly = true)
    public JobView get(Long id) {
        Job job = jobs.findByIdAndTenantId(id, TenantContext.require())
                .orElseThrow(() -> new NotFoundException("Job " + id + " not found"));
        return JobView.of(job);
    }

    @Transactional(readOnly = true)
    public List<JobView> list() {
        return jobs.findAllWithAttempts(TenantContext.require()).stream().map(JobView::of).toList();
    }

    @Transactional(readOnly = true)
    public List<JobView> deadLetters() {
        return jobs.findByTenantIdAndStatusOrderByIdAsc(TenantContext.require(), Job.Status.DEAD)
                .stream().map(JobView::of).toList();
    }
}
