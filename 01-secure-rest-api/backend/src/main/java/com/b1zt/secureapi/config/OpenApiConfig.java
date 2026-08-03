package com.b1zt.secureapi.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME = "bearerAuth";

    @Bean
    OpenAPI secureApiOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Secure REST API")
                        .version("1.0.0")
                        .description("""
                                Spring Boot REST API secured with JWT access tokens, rotating refresh tokens
                                and role based access control.

                                To try the protected endpoints: call `POST /api/auth/login` with one of the seeded
                                accounts, copy the `accessToken` from the response, then click **Authorize** and
                                paste it.
                                """)
                        .contact(new Contact().name("b1zt").url("https://github.com/b1zt"))
                        .license(new License().name("MIT").url("https://opensource.org/licenses/MIT")))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Paste the access token returned by /api/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME));
    }
}
