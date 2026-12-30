package com.cushion.sanction.dto;

import com.cushion.sanction.entity.SanctionStatus;

public record SanctionReleaseResponseDTO(
    Long sanctionId,
    SanctionStatus status,
    long violationCount,
    SanctionReleaseDTO release
) {
}
