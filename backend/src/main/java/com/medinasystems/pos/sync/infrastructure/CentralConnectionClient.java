package com.medinasystems.pos.sync.infrastructure;

import java.time.Duration;

import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import com.medinasystems.pos.shared.NodeProperties;
import com.medinasystems.pos.sync.application.ConnectionStatusView;

/**
 * Store side only: calls the connection endpoints of the central node. The store always starts the calls, and it sends
 * no credentials: the request secret travels in the body or in a header, and is never put in a URL.
 */
@Component
@Profile("store")
public class CentralConnectionClient {

    static final String REQUEST_KEY_HEADER = "X-Request-Key";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private final RestClient restClient;

    public CentralConnectionClient(NodeProperties node) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) CONNECT_TIMEOUT.toMillis());
        factory.setReadTimeout((int) READ_TIMEOUT.toMillis());
        this.restClient = RestClient.builder().baseUrl(node.centralUrl()).requestFactory(factory).build();
    }

    /**
     * Sends the connection request and returns the id the central node gave it.
     *
     * @throws org.springframework.web.client.HttpClientErrorException when the central node refuses the request
     * @throws org.springframework.web.client.RestClientException when the central node cannot be reached
     */
    public long submit(SubmitBody body) {
        return restClient.post()
                .uri("/api/v1/sync/connection-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(SubmittedId.class)
                .requestId();
    }

    /**
     * Asks the central node about the request. The secret goes in a header.
     *
     * @throws org.springframework.web.client.HttpClientErrorException 404 when the central node does not know the request
     * @throws org.springframework.web.client.RestClientException when the central node cannot be reached
     */
    public ConnectionStatusView check(long requestId, String requestKey) {
        return restClient.get()
                .uri("/api/v1/sync/connection-requests/{id}", requestId)
                .header(REQUEST_KEY_HEADER, requestKey)
                .retrieve()
                .body(ConnectionStatusView.class);
    }

    /** The body of a connection request, as the central node reads it. */
    public record SubmitBody(String requestKey, int nodeNumber, String hostname, String appVersion,
                             String verificationCode) {
    }

    /** The answer to a connection request: the id the central node gave it. */
    public record SubmittedId(long requestId) {
    }
}
