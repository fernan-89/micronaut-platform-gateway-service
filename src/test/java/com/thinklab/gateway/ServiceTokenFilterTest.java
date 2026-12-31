package com.thinklab.gateway;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.thinklab.gateway.AuditEntryDescriber.Described;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Who the gateway says it is with the token security on (ADR-028): on its own calls, and never on what it only passes on. */
@MicronautTest
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ServiceTokenFilterTest implements TestPropertyProvider {

    private static final String TENANT = "11111111-2222-3333-4444-555555555555";

    /** The Authorization header of the last call to each path, or "none". */
    private final Map<String, String> authorizations = new ConcurrentHashMap<>();
    private HttpServer platform;

    @Override
    public Map<String, String> getProperties() {
        try {
            platform = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        platform.createContext("/", this::answer);
        platform.start();
        String url = "http://127.0.0.1:" + platform.getAddress().getPort();
        return Map.of(
                "thinklab.security.enabled", "true",
                "thinklab.security.jwks-url", url + "/jwks",
                "thinklab.security.revocation-url", url + "/revoked",
                "thinklab.security.token-url", url + "/token/service",
                "thinklab.security.client-secret", "a-secret",
                "micronaut.http.services.gateway-audit.url", url,
                "micronaut.http.services.gateway-billing.url", url,
                "gateway.routes.identity-federation", url);
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String form = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        authorizations.put(path, authorization == null ? "none" : authorization);
        boolean known = form.contains("client_id=thinklab-platform-gateway-service") && form.contains("client_secret=a-secret");
        String body = path.equals("/token/service") && known ? "{\"accessToken\":\"the-token-of-the-gateway\",\"expiresIn\":300}" : "{\"allowed\":false}";
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length());
        exchange.getResponseBody().write(body.getBytes(StandardCharsets.UTF_8));
        exchange.close();
    }

    @AfterAll
    void stop() {
        platform.stop(0);
    }

    @Inject
    AuditRecorder recorder;

    @Inject
    EntitlementGate gate;

    @Inject
    @Client("/")
    HttpClient client;

    @Test
    @DisplayName("an entry for the ledger carries the token of the gateway")
    void theLedgerKnowsTheGateway() {
        recorder.appendRequired(new Described(TENANT, "alice", "PUT /it-asset-registry/v1/{id}/control/ready", "it-asset-registry", null, "status=204")).block();

        assertEquals("Bearer the-token-of-the-gateway", authorizations.get("/compliance-audit-ledger/v1/initiate"));
    }

    @Test
    @DisplayName("a question to billing carries it too, and the no of billing counts")
    void billingKnowsTheGateway() {
        assertFalse(gate.allowed(TENANT, "audit").block());

        assertEquals("Bearer the-token-of-the-gateway", authorizations.get("/subscription-billing/v1/entitlement/evaluate"));
    }

    @Test
    @DisplayName("what the gateway only passes on never gets it: a caller without a token stays without one")
    void aRelayedCallIsNotTheGateways() {
        client.toBlocking().exchange(HttpRequest.GET("/identity-federation/v1/login/someone"));

        assertEquals("none", authorizations.get("/identity-federation/v1/login/someone"));
    }
}
