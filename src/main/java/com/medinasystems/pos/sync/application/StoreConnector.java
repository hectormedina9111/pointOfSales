package com.medinasystems.pos.sync.application;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import com.medinasystems.pos.shared.BusinessConflictException;
import com.medinasystems.pos.shared.NodeProperties;
import com.medinasystems.pos.sync.domain.StoreConnectionAttempt;
import com.medinasystems.pos.sync.domain.StoreTokens;
import com.medinasystems.pos.sync.infrastructure.CentralConnectionClient;
import com.medinasystems.pos.sync.infrastructure.CentralConnectionClient.SubmitBody;
import com.medinasystems.pos.sync.infrastructure.StoreConnectionAttemptRepository;

/**
 * Store side: connects the store to the central node. An unconnected store keeps one connection request: it sends it
 * (again, until the central node accepts it), then asks about it every 30 seconds until an administrator decides. An
 * approved store collects its identity and credentials once, and then only adjusts its sequences at each startup. The
 * secret of the request is never logged; the verification code is logged because the administrator compares it.
 */
@Component
@Profile("store")
public class StoreConnector implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StoreConnector.class);
    /** Between two questions about a pending request. */
    static final Duration CHECK_INTERVAL = Duration.ofSeconds(30);

    private final StoreActivationService activation;
    private final StoreConnectionAttemptRepository attempts;
    private final CentralConnectionClient client;
    private final NodeProperties node;
    private final ObjectProvider<BuildProperties> buildProperties;
    private final Clock clock;

    public StoreConnector(StoreActivationService activation, StoreConnectionAttemptRepository attempts,
                          CentralConnectionClient client, NodeProperties node,
                          ObjectProvider<BuildProperties> buildProperties, Clock clock) {
        this.activation = activation;
        this.attempts = attempts;
        this.client = client;
        this.node = node;
        this.buildProperties = buildProperties;
        this.clock = clock;
    }

    /** At startup: a connected store adjusts its sequences; an unconnected one keeps a request ready to send. */
    @Override
    public synchronized void run(ApplicationArguments args) {
        if (activation.isActivated()) {
            activation.adjustSequences();
            log.info("Store node {} already connected; id sequences adjusted", node.number());
            return;
        }
        if (attempts.findFirstByOrderByIdAsc().isEmpty()) {
            attempts.save(newAttempt());
        }
        log.info("Store node {} is not connected yet; its connection request is sent by the store", node.number());
    }

    /**
     * Every 10 seconds until the store is connected: sends the request when it is not sent yet, and asks the central
     * node about it when it is pending and the last question is 30 seconds old. A rejected request waits for a new one.
     */
    @Scheduled(fixedDelay = 10_000, initialDelay = 5_000)
    public synchronized void tick() {
        if (activation.isActivated()) {
            return;
        }
        StoreConnectionAttempt attempt = attempts.findFirstByOrderByIdAsc()
                .orElseGet(() -> attempts.save(newAttempt()));
        switch (attempt.getStatus()) {
            case NOT_SENT -> send(attempt);
            case PENDING -> {
                Instant lastCheck = attempt.getLastCheckedAt();
                if (lastCheck == null || !clock.instant().isBefore(lastCheck.plus(CHECK_INTERVAL))) {
                    check(attempt);
                }
            }
            case REJECTED -> {
                // Nothing to do until the store makes a new request from its own screen.
            }
        }
    }

    /**
     * From the store's own screen: discards the current request and sends a new one, with a new secret and code.
     *
     * @throws BusinessConflictException STORE_ALREADY_CONNECTED when the store is connected
     */
    public synchronized StoreConnectionView requestAgain() {
        if (activation.isActivated()) {
            throw new BusinessConflictException("STORE_ALREADY_CONNECTED", "The store is already connected to the central node");
        }
        attempts.deleteAll();
        send(attempts.save(newAttempt()));
        return view();
    }

    /** The store's connection as its screen shows it. */
    public synchronized StoreConnectionView view() {
        if (activation.isActivated()) {
            return new StoreConnectionView("CONNECTED", null, node.number(), null, null, null, null);
        }
        return attempts.findFirstByOrderByIdAsc()
                .map(attempt -> new StoreConnectionView(attempt.getStatus().name(), attempt.getVerificationCode(),
                        node.number(), attempt.getSentAt(), attempt.getLastCheckedAt(), attempt.getLastError(),
                        attempt.getRejectReason()))
                .orElseGet(() -> new StoreConnectionView("NOT_SENT", null, node.number(), null, null, null, null));
    }

    private void send(StoreConnectionAttempt attempt) {
        Instant now = clock.instant();
        try {
            long requestId = client.submit(new SubmitBody(attempt.getRequestKey(), node.number(), hostname(),
                    appVersion(), attempt.getVerificationCode()));
            attempt.markSent(requestId, now);
            log.info("Connection request sent; verification code {}", attempt.getVerificationCode());
        } catch (HttpClientErrorException ex) {
            String code = ex.getStatusCode() == HttpStatus.TOO_MANY_REQUESTS
                    ? "TOO_MANY_CONNECTION_REQUESTS" : "CENTRAL_REFUSED";
            attempt.markError(code, now);
            log.warn("Central node refused the connection request with HTTP {}; it will be sent again",
                    ex.getStatusCode().value());
        } catch (RestClientException ex) {
            attempt.markError("CENTRAL_UNREACHABLE", now);
            log.warn("Central node not reachable; the connection request will be sent again");
        }
        attempts.save(attempt);
    }

    private void check(StoreConnectionAttempt attempt) {
        Instant now = clock.instant();
        try {
            ConnectionStatusView reply = client.check(attempt.getRequestId(), attempt.getRequestKey());
            if ("APPROVED".equals(reply.status()) && reply.activation() != null) {
                connect(attempt, reply.activation());
                return;
            }
            switch (reply.status()) {
                case "REJECTED" -> attempt.markRejected(reply.rejectReason(), now);
                case "COLLECTED" -> attempt.markRejected("ACTIVATION_NOT_DELIVERED", now);
                default -> attempt.markChecked(now);
            }
            attempts.save(attempt);
        } catch (HttpClientErrorException ex) {
            if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
                // The central node does not know the request: sent again with the same secret, as a new request.
                attempt.markNotSent("REQUEST_NOT_FOUND", now);
            } else {
                attempt.markError("CENTRAL_REFUSED", now);
            }
            attempts.save(attempt);
        } catch (RestClientException ex) {
            attempt.markError("CENTRAL_UNREACHABLE", now);
            attempts.save(attempt);
        }
    }

    /** Saves the identity received once, and removes the request: its secret is no longer needed. */
    private void connect(StoreConnectionAttempt attempt, ConnectionActivation received) {
        if (received.nodeNumber() != node.number()) {
            log.error("Central node approved store node {} but this server is configured as {}; not connected",
                    received.nodeNumber(), node.number());
            attempt.markRejected("NODE_NUMBER_MISMATCH", clock.instant());
            attempts.save(attempt);
            return;
        }
        activation.saveActivation(received, node.centralUrl());
        attempts.delete(attempt);
        log.info("Store node {} connected; ids {} to {}", received.nodeNumber(), received.idRangeStart(),
                received.idRangeEnd());
    }

    private StoreConnectionAttempt newAttempt() {
        return new StoreConnectionAttempt(StoreTokens.newRequestKey(), StoreTokens.newVerificationCode());
    }

    private static String hostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (UnknownHostException ex) {
            return "unknown";
        }
    }

    private String appVersion() {
        BuildProperties build = buildProperties.getIfAvailable();
        return build != null ? build.getVersion() : "dev";
    }
}
