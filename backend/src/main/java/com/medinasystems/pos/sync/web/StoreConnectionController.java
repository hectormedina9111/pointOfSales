package com.medinasystems.pos.sync.web;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.medinasystems.pos.sync.application.StoreConnectionView;
import com.medinasystems.pos.sync.application.StoreConnector;

/**
 * The store's connection to the central node, for its own screen. Public: the store has no credentials until the
 * administrator approves its request, and the answer reveals only the verification code.
 */
@RestController
@RequestMapping("/api/v1/system/connection")
@Profile("store")
public class StoreConnectionController {

    private final StoreConnector connector;

    public StoreConnectionController(StoreConnector connector) {
        this.connector = connector;
    }

    @GetMapping
    public StoreConnectionView status() {
        return connector.view();
    }

    /** Discards the current request and sends a new one. Refused with 409 once the store is connected. */
    @PostMapping("/request")
    public StoreConnectionView request() {
        return connector.requestAgain();
    }
}
