package com.clerova.signup;

import com.clerova.domain.Organization;
import com.clerova.security.CurrentUserService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Records each new account as soon as it exists, with where it came from
 * and which side (trucking or property management) the link pointed to,
 * and tells the team about it.
 */
@Service
public class SignupService {

    private static final int MAX_SOURCE = 100;

    private final SignupRepository signupRepository;
    private final CurrentUserService currentUserService;
    private final TransactionTemplate transactionTemplate;
    private final ApplicationEventPublisher events;
    private final Clock clock = Clock.systemUTC();

    public SignupService(
            SignupRepository signupRepository,
            CurrentUserService currentUserService,
            TransactionTemplate transactionTemplate,
            ApplicationEventPublisher events
    ) {
        this.signupRepository = signupRepository;
        this.currentUserService = currentUserService;
        this.transactionTemplate = transactionTemplate;
        this.events = events;
    }

    /** What the app knows about a new visitor when their account is created. */
    public record SignupDetails(String source, String industry, String country, String fullName) {
    }

    /** Once per account: later calls only fill in what was missing. */
    public void record(SignupDetails details) {
        UUID userId = currentUserService.currentUserId();
        String email = currentUserService.currentEmail();
        String source = clip(details.source());
        String industry = industry(details.industry());
        String country = "CA".equalsIgnoreCase(details.country()) ? "CA" : null;
        String fullName = clip(details.fullName());

        boolean created;

        try {
            created = Boolean.TRUE.equals(transactionTemplate.execute(status -> {
                Optional<Signup> existing = signupRepository.findById(userId);

                if (existing.isPresent()) {
                    Signup signup = existing.get();

                    if (signup.getSource() == null && source != null) {
                        signup.setSource(source);
                    }

                    if (signup.getIndustry() == null && industry != null) {
                        signup.setIndustry(industry);
                    }

                    if (signup.getFullName() == null && fullName != null) {
                        signup.setFullName(fullName);
                    }

                    return false;
                }

                Signup signup = new Signup();
                signup.setUserId(userId);
                signup.setEmail(email);
                signup.setFullName(fullName);
                signup.setSource(source);
                signup.setIndustry(industry);
                signup.setCountry(country);
                signup.setCreatedAt(clock.instant());
                signupRepository.saveAndFlush(signup);
                return true;
            }));
        } catch (DataIntegrityViolationException alreadyRecorded) {
            // Two tabs at the same moment: the other one recorded it
            created = false;
        }

        if (created) {
            events.publishEvent(new TeamNotifier.NewSignup(email, fullName, source, industry, country));
        }
    }

    /** When the workspace is made; called inside the onboarding transaction. */
    public String workspaceCreated(UUID userId, String email, Organization organization) {
        Signup signup = signupRepository.findById(userId).orElseGet(() -> {
            // An account from before sign-ups were recorded, or the app never called in
            Signup created = new Signup();
            created.setUserId(userId);
            created.setEmail(email);
            created.setCreatedAt(clock.instant());
            return created;
        });

        signup.setWorkspaceCreatedAt(clock.instant());
        signup.setIndustry(organization.getIndustry().name());
        signupRepository.save(signup);

        events.publishEvent(new TeamNotifier.WorkspaceCreated(
                email,
                organization.getName(),
                organization.getIndustry().name(),
                organization.getCountry(),
                organization.getCompanySize(),
                organization.getReferralSource() != null ? organization.getReferralSource() : signup.getSource(),
                signup.getCreatedAt()
        ));

        return signup.getSource();
    }

    private static String industry(String value) {
        if (value == null) {
            return null;
        }

        String upper = value.trim().toUpperCase(Locale.ROOT).replace('-', '_');
        return upper.equals("TRUCKING") || upper.equals("PROPERTY_MANAGEMENT") ? upper : null;
    }

    private static String clip(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String clean = value.replaceAll("\\p{Cntrl}", " ").strip();
        return clean.length() > MAX_SOURCE ? clean.substring(0, MAX_SOURCE) : clean;
    }
}
