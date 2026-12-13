package com.medinasystems.pos.sync.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medinasystems.pos.shared.CentralOnly;
import com.medinasystems.pos.sync.application.SyncStatusService;
import com.medinasystems.pos.sync.application.SyncStatusView;

/**
 * Sync endpoints. Ping needs the store token. Status needs a user token and a privilege, and works on both nodes.
 * The connection requests of the stores are in {@link ConnectionRequestController}.
 */
@RestController
@RequestMapping("/api/v1/sync")
public class SyncController {

    private final SyncStatusService status;

    public SyncController(SyncStatusService status) {
        this.status = status;
    }

    /** Proves the store token works. Returns the store node id that the filter found. */
    @GetMapping("/ping")
    @CentralOnly
    public PingResponse ping(@RequestAttribute(StoreTokenAuthenticationFilter.STORE_NODE_ATTRIBUTE) long storeNodeId) {
        return new PingResponse(storeNodeId);
    }

    @GetMapping("/status")
    public SyncStatusView status() {
        return status.status();
    }

    public record PingResponse(long storeNodeId) {
    }
}
