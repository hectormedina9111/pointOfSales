package com.medinasystems.pos.sync.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.medinasystems.pos.shared.AuditEvent;
import com.medinasystems.pos.shared.ResourceNotFoundException;
import com.medinasystems.pos.shared.TooManyRequestsException;
import com.medinasystems.pos.sync.domain.StoreConnectionRequest;
import com.medinasystems.pos.sync.domain.StoreNode;
import com.medinasystems.pos.sync.domain.StoreTokens;
import com.medinasystems.pos.sync.infrastructure.StoreConnectionRequestRepository;
import com.medinasystems.pos.sync.infrastructure.StoreNodeRepository;
import com.medinasystems.pos.sync.infrastructure.StoreUsedIds;

import static com.medinasystems.pos.sync.domain.ConnectionRequestStatus.PENDING;

/**
 * Central node: receives the connection requests of the stores and answers the stores that ask about them. A store
 * sends its request with no credentials; it proves that it is the one who sent it with the secret it keeps. The
 * credentials are issued only once, when an approved store collects them.
 */
@Service
@Profile("central")
@Transactional
public class ConnectionRequestService {

    /** Pending requests the whole node keeps at most. */
    static final long MAX_PENDING = 50;
    /** Pending requests kept for one store number. */
    static final long MAX_PENDING_PER_NODE = 5;

    private final StoreConnectionRequestRepository requests;
    private final StoreNodeRepository nodes;
    private final StoreUsedIds usedIds;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ConnectionRequestService(StoreConnectionRequestRepository requests, StoreNodeRepository nodes,
                                    StoreUsedIds usedIds, ApplicationEventPublisher events, Clock clock) {
        this.requests = requests;
        this.nodes = nodes;
        this.usedIds = usedIds;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Records a request and returns its id. The same secret sent again returns the request already recorded. A new
     * request for a store number ends the older pending ones of that number.
     *
     * @throws TooManyRequestsException TOO_MANY_CONNECTION_REQUESTS when the node or the store number has too many
     *                                  pending requests
     */
    public long submit(ConnectionSubmission submission) {
        String hash = StoreTokens.sha256Hex(submission.requestKey());
        var existing = requests.findByRequestKeyHash(hash);
        if (existing.isPresent()) {
            return existing.get().getId();
        }
        short nodeNumber = (short) submission.nodeNumber();
        if (requests.countByStatus(PENDING) >= MAX_PENDING
                || requests.countByNodeNumberAndStatus(nodeNumber, PENDING) >= MAX_PENDING_PER_NODE) {
            throw new TooManyRequestsException("TOO_MANY_CONNECTION_REQUESTS", "Too many connection requests are pending");
        }
        Instant now = clock.instant();
        requests.findByNodeNumberAndStatus(nodeNumber, PENDING).forEach(older -> older.expire("SUPERSEDED", now));
        StoreConnectionRequest saved = requests.save(new StoreConnectionRequest(hash, submission.nodeNumber(),
                submission.hostname(), submission.ipAddress(), submission.appVersion(), submission.verificationCode()));
        return saved.getId();
    }

    /**
     * Answers a store that asks about its request. The first answer after the approval carries the credentials; the
     * request is then collected and later answers carry none.
     *
     * @throws ResourceNotFoundException when the request does not exist or the secret does not match it
     */
    public ConnectionStatusView poll(long requestId, String requestKey) {
        StoreConnectionRequest request = requests.findById(requestId)
                .filter(found -> sameHash(found.getRequestKeyHash(), StoreTokens.sha256Hex(requestKey)))
                .orElseThrow(() -> new ResourceNotFoundException("connection request", requestId));
        return switch (request.getStatus()) {
            case PENDING -> new ConnectionStatusView("PENDING", null, null);
            case REJECTED -> new ConnectionStatusView("REJECTED", request.getRejectReason(), null);
            case COLLECTED -> new ConnectionStatusView("COLLECTED", null, null);
            case APPROVED -> collect(request);
        };
    }

    private ConnectionStatusView collect(StoreConnectionRequest request) {
        Instant now = clock.instant();
        StoreNode node = nodes.findById(request.getStoreNodeId())
                .orElseThrow(() -> new IllegalStateException("The approved connection request has no store node"));
        if (node.isRevoked()) {
            request.expire("STORE_REVOKED", now);
            return new ConnectionStatusView("REJECTED", "STORE_REVOKED", null);
        }
        Map<String, Object> before = StoreNodeSnapshot.of(node);
        String token = node.issueCredential(now);
        request.collect(now);
        events.publishEvent(AuditEvent.updated("STORE_NODE_CONNECTED", "store_node", node.getId(), before,
                StoreNodeSnapshot.of(node)));
        ConnectionActivation activation = new ConnectionActivation(node.getId(), node.getNodeNumber(),
                node.getBranchId(), node.getIdRangeStart(), node.getIdRangeEnd(), token,
                usedIds.within(node.getIdRangeStart(), node.getIdRangeEnd()));
        return new ConnectionStatusView("APPROVED", null, activation);
    }

    /** Compares the two hashes in constant time. */
    private static boolean sameHash(String expected, String actual) {
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
}
