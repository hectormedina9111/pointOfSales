package com.medinasystems.pos.sync.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.medinasystems.pos.shared.CentralOnly;
import com.medinasystems.pos.sync.application.ConnectionRequestService;
import com.medinasystems.pos.sync.application.ConnectionStatusView;
import com.medinasystems.pos.sync.application.ConnectionSubmission;

/**
 * Connection requests of the stores. Public on purpose: a store that is not connected has no credentials yet. The
 * request is proved by its secret, which is never stored in clear here. Central node only.
 */
@RestController
@RequestMapping("/api/v1/sync/connection-requests")
@Profile("central")
@CentralOnly
public class ConnectionRequestController {

    static final String REQUEST_KEY_HEADER = "X-Request-Key";

    private final ConnectionRequestService requests;

    public ConnectionRequestController(ConnectionRequestService requests) {
        this.requests = requests;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubmittedRequest submit(@Valid @RequestBody SubmitRequest request, HttpServletRequest http) {
        long requestId = requests.submit(new ConnectionSubmission(request.requestKey(), request.nodeNumber(),
                request.hostname(), clientAddress(http), request.appVersion(), request.verificationCode()));
        return new SubmittedRequest(requestId);
    }

    @GetMapping("/{id}")
    public ConnectionStatusView poll(@PathVariable long id, @RequestHeader(REQUEST_KEY_HEADER) String requestKey) {
        return requests.poll(id, requestKey);
    }

    /** The first address of X-Forwarded-For when the call came through a proxy, otherwise the remote address. */
    static String clientAddress(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].strip();
        }
        return http.getRemoteAddr();
    }

    public record SubmitRequest(
            @NotBlank @Size(min = 32, max = 100) String requestKey,
            @NotNull @Min(1) @Max(999) Integer nodeNumber,
            @Size(max = 120) String hostname,
            @Size(max = 40) String appVersion,
            @NotNull @Pattern(regexp = "^[A-Z0-9]{6}$") String verificationCode) {
    }

    public record SubmittedRequest(long requestId) {
    }
}
