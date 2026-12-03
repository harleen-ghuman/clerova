package com.clerova.signup;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The app calls this once a new account exists, before workspace setup. */
@RestController
public class SignupController {

    private final SignupService signupService;

    public SignupController(SignupService signupService) {
        this.signupService = signupService;
    }

    @PostMapping("/api/signups")
    public ResponseEntity<Void> record(@RequestBody(required = false) SignupService.SignupDetails details) {
        signupService.record(details == null ? new SignupService.SignupDetails(null, null, null, null) : details);
        return ResponseEntity.noContent().build();
    }
}
