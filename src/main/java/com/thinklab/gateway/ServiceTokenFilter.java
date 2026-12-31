package com.thinklab.gateway;

import com.thinklab.kit.security.ServiceTokenProvider;
import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.annotation.ClientFilter;
import io.micronaut.http.annotation.RequestFilter;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import jakarta.inject.Inject;

/**
 * Says who the gateway is on the calls it makes for itself (ADR-028): the entries for the compliance ledger and the questions to billing carry a
 * {@code SERVICE} token of its own.
 *
 * <p>Never on {@code gateway-upstream}. That client carries what somebody outside asked for, and a service token acts for any organisation: there it
 * would let every caller in, with or without a token.
 */
@ClientFilter(serviceId = {"gateway-audit", "gateway-billing"})
@Requires(property = "thinklab.security.enabled", value = "true")
public class ServiceTokenFilter {

    private final ServiceTokenProvider tokens;

    @Inject
    public ServiceTokenFilter(ServiceTokenProvider tokens) {
        this.tokens = tokens;
    }

    /** Getting a token can take a blocking HTTP call, which must never hold the event loop that makes the request. */
    @RequestFilter
    @ExecuteOn(TaskExecutors.BLOCKING)
    public void addServiceToken(MutableHttpRequest<?> request) {
        request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + tokens.token());
    }
}
