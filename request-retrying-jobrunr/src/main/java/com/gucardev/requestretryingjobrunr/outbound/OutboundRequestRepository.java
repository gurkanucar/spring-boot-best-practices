package com.gucardev.requestretryingjobrunr.outbound;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboundRequestRepository extends JpaRepository<OutboundRequest, Long> {

    Optional<OutboundRequest> findByTypeAndReference(String type, String reference);

    List<OutboundRequest> findByReferenceOrderById(String reference);
}
