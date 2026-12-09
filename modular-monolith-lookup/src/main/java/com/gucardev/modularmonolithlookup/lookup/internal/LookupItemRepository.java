package com.gucardev.modularmonolithlookup.lookup.internal;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface LookupItemRepository extends JpaRepository<LookupItem, UUID> {

    Optional<LookupItem> findByLookupIdAndValue(UUID lookupId, String value);

    List<LookupItem> findByLookupIdAndValueIn(UUID lookupId, Collection<String> values);

    List<LookupItem> findByLookupId(UUID lookupId);

    long countByLookupId(UUID lookupId);

    /**
     * Items of one lookup filtered by parent, active flag and text (label contains it, or the value equals
     * it); null filters are ignored.
     */
    @Query("""
            select i from LookupItem i
            where i.lookupId = :lookupId
              and (:parent is null or i.parentValue = :parent)
              and (:active is null or i.active = :active)
              and (:pattern is null or lower(i.label) like cast(:pattern as string) escape '\\'
                   or i.value = :exact)""")
    Page<LookupItem> search(@Param("lookupId") UUID lookupId, @Param("parent") String parent,
                            @Param("active") Boolean active, @Param("pattern") String pattern,
                            @Param("exact") String exact, Pageable pageable);
}
