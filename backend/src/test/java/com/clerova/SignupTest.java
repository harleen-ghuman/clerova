package com.clerova;

import com.clerova.email.EmailSender;
import com.clerova.email.OutgoingEmail;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.email.postmark-server-token=test-token",
        "app.alerts.email=team@example.com",
        "app.trucking.enabled=true"
})
@AutoConfigureMockMvc
class SignupTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private EmailSender emailSender;

    private List<OutgoingEmail> teamEmails() {
        ArgumentCaptor<OutgoingEmail> sent = ArgumentCaptor.forClass(OutgoingEmail.class);
        verify(emailSender, atLeast(0)).send(sent.capture());
        return sent.getAllValues().stream().filter(email -> "team@example.com".equals(email.to())).toList();
    }

    private void recordSignup(RequestPostProcessor user, String body) throws Exception {
        mockMvc.perform(post("/api/signups").with(user).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
    }

    @Test
    void aNewAccountIsRecordedOnceWithItsSourceAndTheTeamIsEmailed() throws Exception {
        UUID id = UUID.randomUUID();
        RequestPostProcessor user = WorkItemWorkflowTest.userToken(id);

        recordSignup(user, """
                {"source":"qr_canada","industry":"TRUCKING","country":"CA","fullName":"Andrew V"}
                """);
        recordSignup(user, """
                {"source":"facebook","industry":"PROPERTY_MANAGEMENT"}
                """);

        Map<String, Object> row = jdbcTemplate.queryForMap("select * from signups where user_id = ?", id);
        assertThat(row.get("source")).as("first source wins").isEqualTo("qr_canada");
        assertThat(row.get("industry")).isEqualTo("TRUCKING");
        assertThat(row.get("country")).isEqualTo("CA");
        assertThat(row.get("workspace_created_at")).isNull();

        List<OutgoingEmail> emails = teamEmails().stream().filter(email -> email.subject().contains(id + "@example.com")).toList();
        assertThat(emails).as("one email per account").hasSize(1);
        assertThat(emails.get(0).subject()).isEqualTo("New Clerova sign-up: " + id + "@example.com");
        assertThat(emails.get(0).textBody())
                .contains("Andrew V")
                .contains("Side: Trucking")
                .contains("the Canada QR code");
    }

    @Test
    void anAccountWithNoLinkSaysTheSideIsNotChosenYet() throws Exception {
        UUID id = UUID.randomUUID();
        recordSignup(WorkItemWorkflowTest.userToken(id), "{}");

        OutgoingEmail email = teamEmails().stream().filter(e -> e.subject().contains(id.toString())).findFirst().orElseThrow();
        assertThat(email.textBody())
                .contains("not chosen yet")
                .contains("unknown (no tracking link)");
    }

    @Test
    void settingUpTheWorkspaceKeepsTheLinkSourceAndEmailsTheTeam() throws Exception {
        UUID id = UUID.randomUUID();
        RequestPostProcessor user = WorkItemWorkflowTest.userToken(id);

        recordSignup(user, """
                {"source":"email1","industry":"TRUCKING"}
                """);

        mockMvc.perform(post("/api/onboarding").with(user).contentType(MediaType.APPLICATION_JSON).content("""
                        {"organizationName":"Valley Haul","industry":"TRUCKING","companySize":"3-9"}
                        """))
                .andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject(
                "select o.referral_source from organizations o join app_users a on a.organization_id = o.id where a.id = ?",
                String.class, id)).as("link source saved on the workspace").isEqualTo("email1");
        assertThat(jdbcTemplate.queryForObject("select workspace_created_at from signups where user_id = ?", Object.class, id)).isNotNull();

        OutgoingEmail email = teamEmails().stream().filter(e -> e.subject().equals("New Clerova workspace: Valley Haul")).findFirst().orElseThrow();
        assertThat(email.textBody())
                .contains(id + "@example.com")
                .contains("Side: Trucking")
                .contains("Size: 3-9 trucks")
                .contains("Came from: email1");
    }

    @Test
    void aWorkspaceSetUpWithoutASignupRecordStillWorks() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(post("/api/onboarding").with(WorkItemWorkflowTest.userToken(id)).contentType(MediaType.APPLICATION_JSON).content("""
                        {"organizationName":"Oak Rentals","industry":"PROPERTY_MANAGEMENT","referralSource":"Google search"}
                        """))
                .andExpect(status().isCreated());

        assertThat(jdbcTemplate.queryForObject("select industry from signups where user_id = ?", String.class, id))
                .isEqualTo("PROPERTY_MANAGEMENT");
        assertThat(teamEmails().stream().anyMatch(e -> e.subject().equals("New Clerova workspace: Oak Rentals")
                && e.textBody().contains("Came from: Google search"))).isTrue();
    }

    @Test
    void signingUpNeedsAToken() throws Exception {
        mockMvc.perform(post("/api/signups").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
