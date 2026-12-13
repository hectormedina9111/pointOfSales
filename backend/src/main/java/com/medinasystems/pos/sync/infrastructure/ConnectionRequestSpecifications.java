package com.medinasystems.pos.sync.infrastructure;

import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.criteria.Predicate;

import org.springframework.data.jpa.domain.Specification;

import com.medinasystems.pos.sync.domain.ConnectionRequestStatus;
import com.medinasystems.pos.sync.domain.StoreConnectionRequest;

/** Filters for the list of connection requests. A null filter does not restrict the result. */
public final class ConnectionRequestSpecifications {

    private ConnectionRequestSpecifications() {
    }

    public static Specification<StoreConnectionRequest> matching(ConnectionRequestStatus status, Integer nodeNumber) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (nodeNumber != null) {
                predicates.add(cb.equal(root.get("nodeNumber"), nodeNumber.shortValue()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
