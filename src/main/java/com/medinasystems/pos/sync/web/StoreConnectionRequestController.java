package com.medinasystems.pos.sync.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.medinasystems.pos.shared.CentralOnly;
import com.medinasystems.pos.shared.web.PageResponse;
import com.medinasystems.pos.sync.application.StoreConnectionRequestService;
import com.medinasystems.pos.sync.application.StoreConnectionRequestView;
import com.medinasystems.pos.sync.domain.ConnectionRequestStatus;

/**
 * The administrator's list of connection requests from the stores, and their approval or rejection. Central node only.
 */
@RestController
@RequestMapping("/api/v1/store-connection-requests")
@Profile("central")
@CentralOnly
public class StoreConnectionRequestController {

    private final StoreConnectionRequestService requests;

    public StoreConnectionRequestController(StoreConnectionRequestService requests) {
        this.requests = requests;
    }

    @GetMapping
    public PageResponse<StoreConnectionRequestView> list(
            @RequestParam(required = false) ConnectionRequestStatus status,
            @RequestParam(required = false) Integer nodeNumber,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.from(requests.list(status, nodeNumber, pageable));
    }

    /** The body is optional; without a branch the store keeps the one it already has. */
    @PostMapping("/{id}/approve")
    public StoreConnectionRequestView approve(@PathVariable long id,
                                              @RequestBody(required = false) ApproveRequest request,
                                              @AuthenticationPrincipal Jwt user) {
        return requests.approve(id, request == null ? null : request.branchId(), userId(user));
    }

    @PostMapping("/{id}/reject")
    public StoreConnectionRequestView reject(@PathVariable long id, @Valid @RequestBody RejectRequest request,
                                             @AuthenticationPrincipal Jwt user) {
        return requests.reject(id, request.reason(), userId(user));
    }

    /** The user id is in the {@code uid} claim of the access token. */
    private static long userId(Jwt user) {
        if (user.getClaim("uid") instanceof Number uid) {
            return uid.longValue();
        }
        throw new IllegalStateException("The request has no signed-in user");
    }

    public record ApproveRequest(Long branchId) {
    }

    public record RejectRequest(@NotBlank @Size(max = 300) String reason) {
    }
}
