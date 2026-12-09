package com.gucardev.modularmonolithlookup.lookup.internal;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface LookupRepository extends JpaRepository<Lookup, UUID> {

    Optional<Lookup> findByCode(String code);

    /**
     * Exclusive row lock until commit ({@code FOR UPDATE}): a schema change or delete waits for open item
     * writes, and they wait for it.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from Lookup l where l.code = :code")
    Optional<Lookup> findForUpdate(@Param("code") String code);

    /**
     * Shared row lock until commit ({@code FOR SHARE} on PostgreSQL): item writes run side by side, but not
     * during a schema change or delete of the same lookup.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select l from Lookup l where l.code = :code")
    Optional<Lookup> findForShare(@Param("code") String code);

    boolean existsByCode(String code);

    boolean existsByParentCode(String parentCode);

    /** @param pattern from {@link Like#contains}; null = all */
    @Query("""
            select l from Lookup l
            where :pattern is null
               or lower(l.name) like cast(:pattern as string) escape '\\'
               or l.code like cast(:pattern as string) escape '\\'""")
    Page<Lookup> search(@Param("pattern") String pattern, Pageable pageable);
}
