package com.cushion.sanction.dto;

public record PolicyResponseDTO(
    PolicyVersionDTO current,
    PolicyDefaultsDTO defaults
) {
}
