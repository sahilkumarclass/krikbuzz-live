package com.sahilkumar.krikbuzz.auth.service;

import com.sahilkumar.krikbuzz.auth.AuthExceptions.EmailDeliveryException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class VerificationMailer {
    private final JavaMailSender sender;
    private final MailProperties settings;

    public void send(String address, String code, int minutes) {
        if (!StringUtils.hasText(settings.getUsername()) || !StringUtils.hasText(settings.getPassword())) {
            log.warn("Email delivery is not configured. Set GMAIL_ADDRESS and GMAIL_APP_PASSWORD.");
            throw new EmailDeliveryException();
        }
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(settings.getUsername());
        mail.setTo(address);
        mail.setSubject("Verify your Krikbuzz email");
        mail.setText("""
                Enter this code in Krikbuzz to verify your email address.

                %s

                This code expires in %d minutes. Keep it private.
                If you didn't request this code, you can ignore this email.
                """.formatted(code, minutes));
        try {
            sender.send(mail);
        } catch (MailException e) {
            // JavaMail exceptions may contain recipients or message contents.
            log.warn("Verification email delivery failed ({})", e.getClass().getSimpleName());
            throw new EmailDeliveryException();
        }
    }
}
