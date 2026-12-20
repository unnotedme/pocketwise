package com.pocketwise.user.dto;

import com.pocketwise.user.entity.ConsentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ConsentRequest(@NotNull ConsentType type, @NotNull Boolean granted, @NotBlank @Size(max = 20) String version) {}
