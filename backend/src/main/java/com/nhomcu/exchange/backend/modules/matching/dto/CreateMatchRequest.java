package com.nhomcu.exchange.backend.modules.matching.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotNull;

public record CreateMatchRequest(
        @NotNull Long offeredItemId,
        @NotNull @JsonAlias("targetItemId") Long requestedItemId
) {
}
