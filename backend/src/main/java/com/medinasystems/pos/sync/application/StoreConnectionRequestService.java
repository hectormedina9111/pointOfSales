package com.medinasystems.pos.sync.application;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.medinasystems.pos.organization.BranchDirectory;
import com.medinasystems.pos.security.UserDirectory;
import com.medinasystems.pos.security.UserInfo;
import com.medinasystems.pos.shared.AuditEvent;
import com.medinasystems.pos.shared.BusinessConflictException;
import com.medinasystems.pos.shared.BusinessRuleException;
import com.medinasystems.pos.shared.ResourceNotFoundException;
import com.medinasystems.pos.sync.domain.ConnectionRequestStatus;
import com.medinasystems.pos.sync.domain.StoreConnectionRequest;
import com.medinasystems.pos.sync.domain.StoreNode;
import com.medinasystems.pos.sync.domain.StoreNodeStatus;
import com.medinasystems.pos.sync.infrastructure.ConnectionRequestSpecifications;
import com.medinasystems.pos.sync.infrastructure.StoreConnectionRequestRepository;
import com.medinasystems.pos.sync.infrastructure.StoreNodeRepository;

/**
 * Central node: the administrator's decisions on the connection requests of the stores. Approving a store number that
 * is connected is a replacement: its current credential stops working at once.
 */
@Service
@Profile("central")
@Transactional
public class StoreConnectionRequestService {

    private final StoreConnectionRequestRepository requests;
    private final StoreNodeRepository nodes;
    private final BranchDirectory branches;
    private final UserDirectory users;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public StoreConnectionRequestService(StoreConnectionRequestRepository requests, StoreNodeRepository nodes,
                                         BranchDirectory branches, UserDirectory users,
                                         ApplicationEventPublisher events, Clock clock) {
        this.requests = requests;
        this.nodes = nodes;
        this.branches = branches;
        this.users = users;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<StoreConnectionRequestView> list(ConnectionRequestStatus status, Integer nodeNumber, Pageable pageable) {
        return requests.findAll(ConnectionRequestSpecifications.matching(status, nodeNumber), pageable).map(this::view);
    }

    /**
     * Approves a pending request. The store node with that number is created when it does not exist. The branch is
     * optional when the node already has one.
     *
     * @throws BusinessConflictException CONNECTION_REQUEST_NOT_PENDING when the request is not pending
     * @throws BusinessRuleException     STORE_REVOKED, BRANCH_REQUIRED, BRANCH_NOT_FOUND or DUPLICATE_STORE_BRANCH
     */
    public StoreConnectionRequestView approve(long id, Long branchId, long decidedBy) {
        StoreConnectionRequest request = find(id);
        if (!request.isPending()) {
            throw new BusinessConflictException("CONNECTION_REQUEST_NOT_PENDING", "The connection request is not pending");
        }
        Instant now = clock.instant();
        StoreNode node = nodes.findByNodeNumber((short) request.getNodeNumber())
                .orElseGet(() -> nodes.save(new StoreNode(request.getNodeNumber(), null)));
        if (node.isRevoked()) {
            throw new BusinessRuleException("STORE_REVOKED", "The store was revoked and cannot be activated again");
        }
        if (branchId == null && node.getBranchId() == null) {
            throw new BusinessRuleException("BRANCH_REQUIRED", "Choose the branch the store serves");
        }
        if (branchId != null && !branchId.equals(node.getBranchId())) {
            if (!branches.exists(branchId)) {
                throw new BusinessRuleException("BRANCH_NOT_FOUND", "One or more branch ids do not exist");
            }
            if (nodes.existsByBranchIdAndIdNot(branchId, node.getId())) {
                throw new BusinessRuleException("DUPLICATE_STORE_BRANCH", "The branch already has a store node");
            }
            Map<String, Object> before = StoreNodeSnapshot.of(node);
            node.assignBranch(branchId);
            events.publishEvent(AuditEvent.updated("STORE_NODE_BRANCH_CHANGED", "store_node", node.getId(), before,
                    StoreNodeSnapshot.of(node)));
        }
        boolean replaces = node.getStatus() == StoreNodeStatus.ACTIVE;
        if (replaces) {
            Map<String, Object> before = StoreNodeSnapshot.of(node);
            node.suspendCredential();
            events.publishEvent(AuditEvent.updated("STORE_NODE_CREDENTIAL_SUSPENDED", "store_node", node.getId(),
                    before, StoreNodeSnapshot.of(node)));
        }
        Map<String, Object> before = requestSnapshot(request);
        request.approve(decidedBy, node.getId(), replaces, now);
        events.publishEvent(AuditEvent.updated("STORE_CONNECTION_APPROVED", "store_connection_request", id, before,
                requestSnapshot(request)));
        return view(request);
    }

    /**
     * Rejects a pending request with a reason.
     *
     * @throws BusinessConflictException CONNECTION_REQUEST_NOT_PENDING when the request is not pending
     */
    public StoreConnectionRequestView reject(long id, String reason, long decidedBy) {
        StoreConnectionRequest request = find(id);
        Map<String, Object> before = requestSnapshot(request);
        request.reject(decidedBy, reason, clock.instant());
        events.publishEvent(AuditEvent.updated("STORE_CONNECTION_REJECTED", "store_connection_request", id, before,
                requestSnapshot(request)));
        return view(request);
    }

    private StoreConnectionRequestView view(StoreConnectionRequest request) {
        boolean replaces = request.isPending()
                ? nodes.findByNodeNumber((short) request.getNodeNumber())
                        .map(node -> node.getStatus() == StoreNodeStatus.ACTIVE)
                        .orElse(false)
                : request.isReplacesActiveNode();
        String decidedByName = request.getDecidedBy() == null ? null
                : users.find(request.getDecidedBy()).map(StoreConnectionRequestService::displayName).orElse(null);
        return new StoreConnectionRequestView(request.getId(), request.getNodeNumber(), request.getHostname(),
                request.getIpAddress(), request.getAppVersion(), request.getVerificationCode(), request.getStatus(),
                replaces, request.getStoreNodeId(), decidedByName, request.getDecidedAt(), request.getRejectReason(),
                request.getCreatedAt());
    }

    private static Map<String, Object> requestSnapshot(StoreConnectionRequest request) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("status", request.getStatus().name());
        values.put("storeNodeId", request.getStoreNodeId());
        values.put("replacesActiveNode", request.isReplacesActiveNode());
        values.put("rejectReason", request.getRejectReason());
        return values;
    }

    private static String displayName(UserInfo user) {
        return user.fullName() == null || user.fullName().isBlank() ? user.username() : user.fullName();
    }

    private StoreConnectionRequest find(long id) {
        return requests.findById(id).orElseThrow(() -> new ResourceNotFoundException("store connection request", id));
    }
}
