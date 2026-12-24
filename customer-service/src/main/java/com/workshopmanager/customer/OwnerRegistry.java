package com.workshopmanager.customer;

import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.BearerTokenAuthentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/** Temporary adapter while the legacy vehicle catalog still owns the owner ID sequence. */
@Component
@RequiredArgsConstructor
class OwnerRegistry {
    private final RestClient monolith;
    private record Reference(Long id) {}

    Long reserve() {
        String token = bearer();
        try {
            var reference = monolith.post().uri("/api/customers")
                    .headers(h -> h.setBearerAuth(token))
                    .body(Map.of("firstName", "External", "lastName", "Owner"))
                    .retrieve().body(Reference.class);
            if (reference == null || reference.id() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Missing owner ID");
            }
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        remove(reference.id(), token);
                    }
                }
            });
            return reference.id();
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    void release(Long id) {
        remove(id, bearer());
    }

    private void remove(Long id, String token) {
        try {
            monolith.delete().uri("/api/customers/{id}", id)
                    .headers(h -> h.setBearerAuth(token)).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.Conflict ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Customer has vehicles");
        } catch (HttpClientErrorException.NotFound ignored) {
            // A retry after a lost response may find the reference already removed.
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    private String bearer() {
        var auth = (BearerTokenAuthentication) SecurityContextHolder.getContext().getAuthentication();
        return auth.getToken().getTokenValue();
    }

    private ResponseStatusException unavailable(RestClientException ex) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Owner registry unavailable", ex);
    }
}
