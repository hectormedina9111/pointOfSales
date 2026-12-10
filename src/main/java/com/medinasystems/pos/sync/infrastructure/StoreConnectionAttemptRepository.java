package com.medinasystems.pos.sync.infrastructure;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.medinasystems.pos.sync.domain.StoreConnectionAttempt;

/** Store side only: the table holds at most one row. */
public interface StoreConnectionAttemptRepository extends JpaRepository<StoreConnectionAttempt, Long> {

    Optional<StoreConnectionAttempt> findFirstByOrderByIdAsc();
}
