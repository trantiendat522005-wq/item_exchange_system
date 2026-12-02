package com.nhomcu.exchange.backend.modules.deal.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotNull;

public record CreateDealRequest(
        @NotNull Long offeredItemId,
        @NotNull @JsonAlias("targetItemId") Long requestedItemId,
        String note
) {
}
