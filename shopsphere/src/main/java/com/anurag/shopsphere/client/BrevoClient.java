package com.anurag.shopsphere.client;

import com.anurag.shopsphere.dto.BrevoRequestDto;
import com.anurag.shopsphere.dto.BrevoResponseDto;
import com.anurag.shopsphere.exceptions.EmailSendingException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class BrevoClient {

    private final RestClient restClient;

    public BrevoClient(RestClient brevoRestClient) {
        this.restClient = brevoRestClient;
    }

    public BrevoResponseDto sendEmail(BrevoRequestDto request) {
        try {
            BrevoResponseDto response = restClient
                    .post()
                    .uri("/smtp/email")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(BrevoResponseDto.class);

            if (response == null || response.messageId() == null || response.messageId().isBlank()) {
                throw new EmailSendingException("Brevo returned an empty email response.");
            }

            return response;
        } catch (RestClientResponseException ex) {
            throw new EmailSendingException(
                    "Brevo API rejected the email request. HTTP status: " + ex.getStatusCode().value(),
                    ex
            );

        } catch (ResourceAccessException ex) {
            throw new EmailSendingException("Unable to connect to Brevo API.", ex);
        }
    }
}
