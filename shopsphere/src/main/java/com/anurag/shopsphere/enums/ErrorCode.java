package com.anurag.shopsphere.enums;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.net.URI;

@Getter
public enum ErrorCode {

    // User
    USER_NOT_FOUND("user-not-found", "User not found", "The requested user was not found.", HttpStatus.NOT_FOUND),
    EMAIL_ALREADY_EXISTS("email-already-exists", "Email already exists", "An account with this email already exists.", HttpStatus.CONFLICT),

    // Product
    PRODUCT_NOT_FOUND("product-not-found", "Product not found", "The requested product was not found.", HttpStatus.NOT_FOUND),
    PRODUCT_ALREADY_EXISTS("product-already-exists", "Product already exists", "A product with the same unique details already exists.", HttpStatus.CONFLICT),

    // Inventory
    INSUFFICIENT_STOCK("insufficient-stock", "Insufficient stock", "Not enough stock is available for the requested product.", HttpStatus.CONFLICT),

    // Order
    ORDER_NOT_FOUND("order-not-found", "Order not found", "The requested order was not found.", HttpStatus.NOT_FOUND),
    ORDER_CANNOT_BE_CANCELLED("order-cannot-be-cancelled", "Order cannot be cancelled", "This order cannot be cancelled in its current state.", HttpStatus.CONFLICT),

    // Common & Auth
    VALIDATION_ERROR("validation-error", "Validation failed", "One or more fields failed validation.", HttpStatus.BAD_REQUEST),
    INVALID_REQUEST("invalid-request", "Invalid request", "The request could not be processed due to invalid syntax or parameters.", HttpStatus.BAD_REQUEST),
    RESOURCE_NOT_FOUND("resource-not-found", "Resource not found", "The requested resource was not found.", HttpStatus.NOT_FOUND),
    UNAUTHORIZED("unauthorized", "Authentication required", "Authentication is required to access this resource.", HttpStatus.UNAUTHORIZED),
    FORBIDDEN("forbidden", "Access denied", "You do not have permission to access this resource.", HttpStatus.FORBIDDEN),
    INTERNAL_SERVER_ERROR("internal-server-error", "Internal server error", "Something went wrong. Please try again later.", HttpStatus.INTERNAL_SERVER_ERROR),
    EMAIL_DELIVERY_FAILED("email-delivery-failed", "Email delivery failed", "Unable to send email at this time. Please try again later.", HttpStatus.BAD_GATEWAY);

    private static final String ERROR_TYPE_BASE = "https://shopsphere.dev/errors/";

    private final String slug;
    private final String title;
    private final String defaultDetail;
    private final HttpStatus status;

    ErrorCode(String slug, String title, String defaultDetail, HttpStatus status) {
        this.slug = slug;
        this.title = title;
        this.defaultDetail = defaultDetail;
        this.status = status;
    }

    public String getCode() {
        return name();
    }

    public URI getTypeUri() {
        return URI.create(ERROR_TYPE_BASE + slug);
    }
}
