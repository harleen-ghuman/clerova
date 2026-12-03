package com.clerova.signup;

import com.clerova.email.EmailProperties;
import com.clerova.email.EmailSender;
import com.clerova.email.OutgoingEmail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Emails the Clerova team (the alert address) when someone creates an account
 * and when they finish setting up their workspace. Logged either way.
 */
@Component
public class TeamNotifier {

    /** A safety cap in case sign-ups are ever scripted. */
    static final int MAX_PER_DAY = 50;

    private static final Logger log = LoggerFactory.getLogger(TeamNotifier.class);

    public record NewSignup(String email, String fullName, String source, String industry, String country) {
    }

    public record WorkspaceCreated(String email, String workspace, String industry, String country,
                                   String size, String source, Instant signedUpAt) {
    }

    private final EmailSender emailSender;
    private final EmailProperties emailProperties;
    private final String teamAddress;
    private LocalDate day;
    private int sentToday;

    public TeamNotifier(
            EmailSender emailSender,
            EmailProperties emailProperties,
            @Value("${app.alerts.email:}") String teamAddress
    ) {
        this.emailSender = emailSender;
        this.emailProperties = emailProperties;
        this.teamAddress = teamAddress == null ? "" : teamAddress.trim();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onNewSignup(NewSignup signup) {
        log.info("SIGNUP new account {} side={} source={}", signup.email(), signup.industry(), signup.source());

        send("New Clerova sign-up: " + signup.email(), String.join("\n",
                "Someone created a Clerova account.",
                "",
                "Name: " + orUnknown(signup.fullName()),
                "Email: " + signup.email(),
                "Side: " + side(signup.industry(), "not chosen yet (came straight to the app)"),
                "Came from: " + source(signup.source()),
                "CA".equals(signup.country()) ? "Canadian sign-up link" : "",
                "",
                "They haven't set up their workspace yet. You'll get another email when they do.",
                "If they don't within a day, a short personal email from hello@ usually helps."
        ).replace("\n\n\n", "\n\n"));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onWorkspaceCreated(WorkspaceCreated workspace) {
        log.info("SIGNUP workspace set up {} side={} source={}", workspace.email(), workspace.industry(), workspace.source());

        String took = workspace.signedUpAt() == null ? "" :
                " (" + minutes(Duration.between(workspace.signedUpAt(), Instant.now())) + " after creating the account)";

        send("New Clerova workspace: " + workspace.workspace(), String.join("\n",
                workspace.email() + " set up their workspace" + took + ".",
                "",
                "Workspace: " + workspace.workspace(),
                "Side: " + side(workspace.industry(), "unknown"),
                "Size: " + orUnknown(workspace.size()) + ("TRUCKING".equals(workspace.industry()) ? " trucks" : " units"),
                "Country: " + ("CA".equals(workspace.country()) ? "Canada" : "US"),
                "Came from: " + source(workspace.source()),
                "",
                "Next for them: pick a plan and forward their first email."
        ));
    }

    private void send(String subject, String body) {
        if (teamAddress.isBlank() || !emailProperties.isSendingEnabled() || !takeTurn()) {
            return;
        }

        try {
            emailSender.send(new OutgoingEmail(
                    "Clerova <alerts@" + emailProperties.getInboundDomain() + ">",
                    null,
                    teamAddress,
                    subject,
                    body,
                    null,
                    null
            ));
        } catch (RuntimeException e) {
            log.warn("Could not send the team email \"{}\": {}", subject, e.getMessage());
        }
    }

    private synchronized boolean takeTurn() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        if (!today.equals(day)) {
            day = today;
            sentToday = 0;
        }

        return sentToday++ < MAX_PER_DAY;
    }

    static String side(String industry, String unknown) {
        if ("TRUCKING".equals(industry)) {
            return "Trucking";
        }

        if ("PROPERTY_MANAGEMENT".equals(industry)) {
            return "Property management";
        }

        return unknown;
    }

    static String source(String source) {
        if (source == null || source.isBlank()) {
            return "unknown (no tracking link)";
        }

        return switch (source) {
            case "website" -> "the website";
            case "qr" -> "a QR code (US)";
            case "qr_canada" -> "the Canada QR code";
            case "google_business" -> "the Google Business Profile";
            default -> source;
        };
    }

    private static String orUnknown(String value) {
        return value == null || value.isBlank() ? "not given" : value;
    }

    private static String minutes(Duration duration) {
        long minutes = Math.max(0, duration.toMinutes());

        if (minutes < 1) {
            return "under a minute";
        }

        if (minutes < 120) {
            return minutes + " minute" + (minutes == 1 ? "" : "s");
        }

        long hours = minutes / 60;
        return hours < 48 ? hours + " hours" : (hours / 24) + " days";
    }
}
