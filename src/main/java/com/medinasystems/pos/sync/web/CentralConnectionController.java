package com.medinasystems.pos.sync.web;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The central node is not connected to anything: its status is always CENTRAL. */
@RestController
@RequestMapping("/api/v1/system/connection")
@Profile("central")
public class CentralConnectionController {

    public record CentralConnection(String status) {
    }

    @GetMapping
    public CentralConnection status() {
        return new CentralConnection("CENTRAL");
    }
}
