package com.streaming.app.service;

import com.streaming.app.dto.ContactForm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    @Value("${app.email.support:support@fluxmedia.in}")
    private String supportEmail;

    // FROM must be same as authenticated SMTP user for GoDaddy
    @Value("${spring.mail.username}")
    private String fromEmail;

    public void sendContactFormEmail(ContactForm form) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();

            message.setTo(supportEmail);
            message.setSubject("New Contact Form Submission - fluxmedia");

            // GoDaddy requires FROM == authenticated mailbox
            message.setFrom(fromEmail);

            // Reply-to should be user's email
            message.setReplyTo(form.getEmail());

            String emailBody = String.format("""
                New contact form submission from fluxmedia website:
                
                Name: %s
                Email: %s
                
                Message:
                %s
                
                ---
                This is an automated message from fluxmedia contact form.
                """,
                    form.getName(),
                    form.getEmail(),
                    form.getMessage()
            );

            message.setText(emailBody);
            mailSender.send(message);

            log.info("Contact form email sent from {}", form.getEmail());

        } catch (Exception e) {
            log.error("Failed to send contact form email from {}", form.getEmail(), e);
            throw new RuntimeException("Failed to send email. Please try again later.", e);
        }
    }

    public void sendVerificationEmail(String to, String name, String link) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setFrom(fromEmail);
        message.setSubject("Verify your email - fluxmedia");
        message.setText(String.format("""
                Hi %s,

                Welcome to fluxmedia! Please confirm your email address by opening this link:

                %s

                The link is valid for 24 hours. If you didn't create a fluxmedia account,
                you can ignore this email.

                Best regards,
                fluxmedia Team
                """, name, link));
        mailSender.send(message);
        log.info("Verification email sent to {}", to);
    }

    public void sendPasswordResetEmail(String to, String name, String link) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(to);
        message.setFrom(fromEmail);
        message.setSubject("Reset your password - fluxmedia");
        message.setText(String.format("""
                Hi %s,

                We received a request to reset your fluxmedia password. Open this link to
                choose a new one:

                %s

                The link is valid for 1 hour. If you didn't request a reset, you can ignore
                this email — your password stays unchanged.

                Best regards,
                fluxmedia Team
                """, name, link));
        mailSender.send(message);
        log.info("Password reset email sent to {}", to);
    }

    public void sendConfirmationEmail(ContactForm form) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();

            message.setTo(form.getEmail());
            message.setSubject("We received your message - fluxmedia");

            // FROM must still match authenticated mailbox
            message.setFrom(fromEmail);

            String emailBody = String.format("""
                Hi %s,
                
                Thank you for contacting fluxmedia! We have received your message and will get back to you soon.
                
                Your message:
                %s
                
                Best regards,
                fluxmedia Team
                
                ---
                This is an automated confirmation email.
                """,
                    form.getName(),
                    form.getMessage()
            );

            message.setText(emailBody);
            mailSender.send(message);

            log.info("Contact confirmation email sent to {}", form.getEmail());

        } catch (Exception e) {
            log.warn("Failed to send contact confirmation email to {}", form.getEmail(), e);
            // confirmation email is optional, no need to throw
        }
    }
}