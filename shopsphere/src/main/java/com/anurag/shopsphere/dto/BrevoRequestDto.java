package com.anurag.shopsphere.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

public record BrevoRequestDto(
        Sender sender,
        List<Recipient> to,
        String subject,
        String htmlContent
) {

    public record Sender(
            String name,
            String email
    ){
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Recipient(
            String name,
            String email
    ){

    }
}
