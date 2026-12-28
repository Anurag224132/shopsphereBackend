package com.anurag.shopsphere.service;

public interface EmailService {

    String sendHtmlEmail(String recipientEmail, String recipientName, String subject, String htmlContent);

    String sendWelcomeEmail(String recipientEmail, String recipientName);
}
