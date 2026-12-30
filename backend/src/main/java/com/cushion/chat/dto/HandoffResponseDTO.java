package com.cushion.chat.dto;

import java.time.LocalDateTime;

public record HandoffResponseDTO (Long chatId, String status, LocalDateTime queuedAt) {

}
