package org.example.portfoliotracker.auth;

import org.example.portfoliotracker.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sends verification / password-reset emails asynchronously, after the DB transaction commits. */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);

    private final JavaMailSender sender;
    private final AppProperties props;

    public MailService(JavaMailSender sender, AppProperties props) {
        this.sender = sender;
        this.props = props;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTokenEmailRequested(TokenEmailRequested event) {
        boolean verification = event.type() == TokenType.EMAIL_VERIFICATION;
        String link = props.baseUrl() + (verification ? "/verify" : "/reset-password") + "?token=" + event.rawToken();

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(props.mail().from());
        message.setTo(event.to());
        if (verification) {
            message.setSubject("Verify your Portfolio Tracker account");
            message.setText("Welcome to Portfolio Tracker.\n\nPlease verify your email address by opening this link:\n\n"
                    + link + "\n\nThe link expires in " + props.auth().verificationTokenTtl().toHours()
                    + " hours. If you did not register, you can ignore this email.");
        } else {
            message.setSubject("Reset your Portfolio Tracker password");
            message.setText("We received a request to reset your password. Open this link to choose a new one:\n\n"
                    + link + "\n\nThe link expires in " + props.auth().resetTokenTtl().toMinutes()
                    + " minutes. If you did not request this, you can ignore this email.");
        }

        if (props.mail().logLinks()) {
            log.warn("DEV link ({}) for {}: {}", event.type(), event.to(), link);
        }
        try {
            sender.send(message);
        } catch (MailException e) {
            log.error("Failed to send {} email to {}: {}", event.type(), event.to(), e.getMessage());
        }
    }
}
