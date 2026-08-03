package com.b1zt.authserver.config;

import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsent;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Renders the branded consent screen the authorization endpoint redirects to. The user's decision is
 * posted straight back to {@code /oauth2/authorize}, which is where Spring Authorization Server
 * records the consent and continues the flow.
 */
@Controller
public class AuthorizationConsentController {

    private final RegisteredClientRepository registeredClientRepository;
    private final OAuth2AuthorizationConsentService authorizationConsentService;

    public AuthorizationConsentController(RegisteredClientRepository registeredClientRepository,
                                          OAuth2AuthorizationConsentService authorizationConsentService) {
        this.registeredClientRepository = registeredClientRepository;
        this.authorizationConsentService = authorizationConsentService;
    }

    @GetMapping("/oauth2/consent")
    public String consent(Principal principal,
                          Model model,
                          @RequestParam(OAuth2ParameterNames.CLIENT_ID) String clientId,
                          @RequestParam(OAuth2ParameterNames.SCOPE) String scope,
                          @RequestParam(OAuth2ParameterNames.STATE) String state) {

        RegisteredClient registeredClient = registeredClientRepository.findByClientId(clientId);
        if (registeredClient == null) {
            throw new IllegalArgumentException("Unknown client: " + clientId);
        }

        OAuth2AuthorizationConsent currentConsent =
                authorizationConsentService.findById(registeredClient.getId(), principal.getName());
        Set<String> alreadyApproved = currentConsent == null ? Set.of() : currentConsent.getScopes();

        Set<String> scopesToApprove = new LinkedHashSet<>();
        Set<String> previouslyApproved = new LinkedHashSet<>();
        for (String requested : scope.split(" ")) {
            // openid is implied by using OIDC at all, so it is not something to tick a box for.
            if (OidcScopes.OPENID.equals(requested)) {
                continue;
            }
            if (alreadyApproved.contains(requested)) {
                previouslyApproved.add(requested);
            } else {
                scopesToApprove.add(requested);
            }
        }

        model.addAttribute("clientId", clientId);
        model.addAttribute("clientName", registeredClient.getClientName());
        model.addAttribute("state", state);
        model.addAttribute("scopes", withDescriptions(scopesToApprove));
        model.addAttribute("previouslyApprovedScopes", withDescriptions(previouslyApproved));
        model.addAttribute("principalName", principal.getName());

        return "consent";
    }

    private Set<ScopeWithDescription> withDescriptions(Set<String> scopes) {
        Set<ScopeWithDescription> result = new LinkedHashSet<>();
        scopes.forEach(scope -> result.add(new ScopeWithDescription(scope, describe(scope))));
        return result;
    }

    private static String describe(String scope) {
        return switch (scope) {
            case OidcScopes.PROFILE -> "Read your name and profile details";
            case OidcScopes.EMAIL -> "Read your email address";
            case "messages.read" -> "Read the messages in your account";
            case "messages.write" -> "Post new messages on your behalf";
            default -> "Access scope " + scope;
        };
    }

    public record ScopeWithDescription(String scope, String description) {
    }
}
