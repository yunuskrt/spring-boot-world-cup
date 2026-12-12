package com.dreamgames.backendengineeringcasestudy.user;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotNull @Size(min = 3, max = 20) @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "may contain only letters, digits and underscores") String username) {}
