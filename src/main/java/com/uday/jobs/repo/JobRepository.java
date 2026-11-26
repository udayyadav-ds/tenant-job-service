package com.uday.jobs.repo;

import com.uday.jobs.domain.Job;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Every tenant-facing query takes tenantId. Only the background worker's findDue(...) spans tenants. */
public interface JobRepository extends JpaRepository<Job, Long> {

    Optional<Job> findByIdAndTenantId(Long id, String tenantId);

    List<Job> findByTenantIdAndStatusOrderByIdAsc(String tenantId, Job.Status status);

    /** Naive version: attemptLog is lazy, so touching it per job issues one extra query each (the N+1 problem). */
    List<Job> findByTenantIdOrderByIdAsc(String tenantId);

    /** Fixed version: one query loads jobs and their attempts together. */
    @Query("select distinct j from Job j left join fetch j.attemptLog where j.tenantId = :tenantId order by j.id")
    List<Job> findAllWithAttempts(@Param("tenantId") String tenantId);

    List<Job> findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(Job.Status status, Instant now, Pageable page);
}
