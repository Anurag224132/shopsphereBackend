package com.anurag.shopsphere.config;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "brevo")
public record BrevoProperties(

        @NotBlank
        String apiKey,

        @NotBlank
        @Email
        String fromEmail,

        @NotBlank
        String fromName
) {
}
