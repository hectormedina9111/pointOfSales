package com.medinasystems.pos.sync.infrastructure;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.medinasystems.pos.sync.domain.ConnectionRequestStatus;
import com.medinasystems.pos.sync.domain.StoreConnectionRequest;

public interface StoreConnectionRequestRepository extends JpaRepository<StoreConnectionRequest, Long>,
        JpaSpecificationExecutor<StoreConnectionRequest> {

    Optional<StoreConnectionRequest> findByRequestKeyHash(String requestKeyHash);

    List<StoreConnectionRequest> findByNodeNumberAndStatus(short nodeNumber, ConnectionRequestStatus status);

    long countByStatus(ConnectionRequestStatus status);

    long countByNodeNumberAndStatus(short nodeNumber, ConnectionRequestStatus status);
}
