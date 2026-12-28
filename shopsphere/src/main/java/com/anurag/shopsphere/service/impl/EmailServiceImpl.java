package com.anurag.shopsphere.service.impl;

import com.anurag.shopsphere.client.BrevoClient;
import com.anurag.shopsphere.config.BrevoProperties;
import com.anurag.shopsphere.dto.BrevoRequestDto;
import com.anurag.shopsphere.dto.BrevoResponseDto;
import com.anurag.shopsphere.enums.ErrorCode;
import com.anurag.shopsphere.exceptions.BusinessException;
import com.anurag.shopsphere.service.EmailService;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.util.List;

@Service
public class EmailServiceImpl implements EmailService {

    private final BrevoClient brevoClient;
    private final BrevoProperties brevoProperties;

    public EmailServiceImpl(BrevoClient brevoClient, BrevoProperties brevoProperties) {
        this.brevoClient = brevoClient;
        this.brevoProperties = brevoProperties;
    }

    @Override
    public String sendHtmlEmail(String recipientEmail, String recipientName, String subject, String htmlContent) {

        if (!StringUtils.hasText(recipientEmail)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Recipient email cannot be empty.");
        }

        if (!StringUtils.hasText(subject)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Email subject cannot be empty.");
        }

        if (!StringUtils.hasText(htmlContent)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, "Email content cannot be empty.");
        }

        String normalizedName = (StringUtils.hasText(recipientName)) ? recipientName.trim() : null;

        BrevoRequestDto request = new BrevoRequestDto(
                new BrevoRequestDto.Sender(brevoProperties.fromName(), brevoProperties.fromEmail()),
                List.of(new BrevoRequestDto.Recipient(normalizedName, recipientEmail.trim())),
                subject,
                htmlContent
        );

        BrevoResponseDto response = brevoClient.sendEmail(request);
        return response.messageId();
    }

    @Override
    public String sendWelcomeEmail(String recipientEmail, String recipientName) {
        String displayName = StringUtils.hasText(recipientName) ? recipientName.trim() : "Customer";
        String safeName = HtmlUtils.htmlEscape(displayName);

        String htmlContent = """
                <!DOCTYPE html>
                <html>
                <body>
                    <h1>Welcome to ShopSphere!</h1>

                    <p>Hello %s,</p>

                    <p>
                        Thank you for joining ShopSphere.
                        We are happy to have you with us.
                    </p>

                    <p>
                        Happy Shopping!
                    </p>

                    <p>Team ShopSphere</p>
                </body>
                </html>
                """.formatted(safeName);

        return sendHtmlEmail(recipientEmail, recipientName, "Welcome to ShopSphere", htmlContent);
    }
}
