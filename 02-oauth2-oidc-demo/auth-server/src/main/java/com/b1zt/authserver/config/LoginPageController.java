package com.b1zt.authserver.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.ArrayList;
import java.util.List;

@Controller
public class LoginPageController {

    private final ObjectProvider<ClientRegistrationRepository> clientRegistrations;

    public LoginPageController(ObjectProvider<ClientRegistrationRepository> clientRegistrations) {
        this.clientRegistrations = clientRegistrations;
    }

    @GetMapping("/login")
    public String login(Model model) {
        model.addAttribute("socialProviders", socialProviders());
        return "login";
    }

    /**
     * Lists the upstream providers that were actually configured, so the login page only shows a
     * "Continue with GitHub" button when GitHub credentials are present.
     */
    private List<SocialProvider> socialProviders() {
        ClientRegistrationRepository repository = clientRegistrations.getIfAvailable();
        List<SocialProvider> providers = new ArrayList<>();
        if (repository instanceof InMemoryClientRegistrationRepository inMemory) {
            for (ClientRegistration registration : inMemory) {
                providers.add(new SocialProvider(
                        registration.getRegistrationId(),
                        registration.getClientName(),
                        "/oauth2/authorization/" + registration.getRegistrationId()));
            }
        }
        return providers;
    }

    public record SocialProvider(String id, String name, String authorizationUri) {
    }
}
