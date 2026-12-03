package com.clerova.signup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.UUID;

public interface SignupRepository extends JpaRepository<Signup, UUID> {

    long countByCreatedAtAfter(Instant after);
}
