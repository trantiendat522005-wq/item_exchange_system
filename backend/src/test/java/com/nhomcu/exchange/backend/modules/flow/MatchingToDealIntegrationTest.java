package com.nhomcu.exchange.backend.modules.flow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.nhomcu.exchange.backend.modules.deal.model.ExchangeDeal;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.notification.model.Notification;

class MatchingToDealIntegrationTest extends BackendFlowIntegrationTestSupport {

    @Test
    void candidateCanBeMatchedThenCreatedAsPersistedDeal() throws Exception {
        mockMvc.perform(post("/api/matching/candidates")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].itemId").value(requestedItem.getItemId()))
                .andExpect(jsonPath("$.data[0].canRequestExchange").value(true));

        long dealId = createDeal();
        ExchangeDeal persisted = dealRepository.findById(dealId).orElseThrow();
        assertEquals("PENDING", persisted.getStatus());
        assertEquals(requester.getId(), persisted.getRequesterId());
        assertEquals(receiver.getId(), persisted.getReceiverId());
        assertTrue(offerItemRepository.findFirstByDealId(dealId).isPresent());

        Notification notification = notificationRepository
                .findByUserIdOrderByCreatedAtDesc(receiver.getId()).get(0);
        assertEquals("DEAL_REQUEST", notification.getType());
        assertEquals(dealId, notification.getReferenceId());
    }

    @Test
    void candidateSearchFindsExactWantedTitleWithOnlyPersistedSqlItems() throws Exception {
        offeredItem.setTitle("Chuột không dây");
        offeredItem.setExchangePreference("Bàn phím");
        requestedItem.setTitle("Bàn phím cơ Keychron K2");
        requestedItem.setExchangePreference("Muốn đổi sang tai nghe chụp tai hoặc chuột không dây");
        offeredItem = itemRepository.saveAndFlush(offeredItem);
        requestedItem = itemRepository.saveAndFlush(requestedItem);

        mockMvc.perform(post("/api/matching/candidates")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].itemId").value(requestedItem.getItemId()))
                .andExpect(jsonPath("$.data[0].partnerWantedMatchesMyOffer").value(true))
                .andExpect(jsonPath("$.data[0].myOfferWantsCandidate").value(true))
                .andExpect(jsonPath("$.data[0].canRequestExchange").value(true));
    }

    @Test
    void candidateSearchUsesSqlItemsAndMatchesNaturalLanguageWithCityPrefix() throws Exception {
        offeredItem.setTitle("Chuột không dây");
        offeredItem.setExchangePreference("Bàn phím");
        offeredItem.setCity("Hồ Chí Minh");
        requestedItem.setTitle("Bàn phím cơ Keychron K2");
        requestedItem.setExchangePreference(
                "Mình muốn đổi tai nghe chụp tai cùng với chuột không dây và bàn phím cơ");
        requestedItem.setCity("TP. Hồ Chí Minh");
        itemRepository.saveAndFlush(offeredItem);
        requestedItem = itemRepository.saveAndFlush(requestedItem);
        persistCommonLanguageExamples();

        mockMvc.perform(post("/api/matching/candidates")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId()
                                + ",\"city\":\"Hồ Chí Minh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].itemId").value(requestedItem.getItemId()))
                .andExpect(jsonPath("$.data[0].partnerWantedMatchesMyOffer").value(true))
                .andExpect(jsonPath("$.data[0].myOfferWantsCandidate").value(true))
                .andExpect(jsonPath("$.data[0].canRequestExchange").value(true));
    }

    @Test
    void candidateSearchHidesOneWayMatchesEvenWhenTheWantedCategoryMatches() throws Exception {
        offeredItem.setTitle("Máy ảnh Canon");
        offeredItem.setExchangePreference("Tai nghe");
        requestedItem.setTitle("Bàn phím cơ");
        requestedItem.setExchangePreference("Máy ảnh Canon");
        requestedItem.setPreferredCategoryId(offeredItem.getCategoryId());
        itemRepository.saveAndFlush(offeredItem);
        itemRepository.saveAndFlush(requestedItem);

        mockMvc.perform(post("/api/matching/candidates")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void candidateSearchIncludesFlexibleOwnerOnlyWhenMyOfferMatchesTheirItem() throws Exception {
        offeredItem.setTitle("Tai nghe");
        offeredItem.setExchangePreference("Bàn phím");
        requestedItem.setTitle("Bàn phím cơ");
        requestedItem.setExchangePreference(null);
        itemRepository.saveAndFlush(offeredItem);
        itemRepository.saveAndFlush(requestedItem);

        mockMvc.perform(post("/api/matching/candidates")
                        .with(user(requester.getUsername()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId() + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].itemId").value(requestedItem.getItemId()))
                .andExpect(jsonPath("$.data[0].partnerWantedMatchesMyOffer").value(true))
                .andExpect(jsonPath("$.data[0].myOfferWantsCandidate").value(true))
                .andExpect(jsonPath("$.data[0].canRequestExchange").value(true));
    }

    private void persistCommonLanguageExamples() {
        for (int index = 0; index < 8; index++) {
            String unique = UUID.randomUUID().toString();
            Item item = new Item();
            item.setUserId(requester.getId());
            item.setCategoryId(offeredItem.getCategoryId());
            item.setTitle("Vật dụng trao đổi " + index);
            item.setSlug("language-corpus-" + unique);
            item.setDescription(
                    "Mình đang tìm kiếm món đồ để đổi cùng với người khác và muốn trao đổi sản phẩm phù hợp hoặc tìm thêm lựa chọn");
            item.setExchangePreference("Tôi muốn đổi món đồ với sản phẩm khác");
            item.setEstimatedValue(BigDecimal.ZERO);
            item.setConditionStatus("USED_GOOD");
            item.setTradeMethod("BOTH");
            item.setCity("Hồ Chí Minh");
            item.setDistrict("Quận 1");
            item.setStatus("AVAILABLE");
            itemRepository.save(item);
        }
        itemRepository.flush();
    }

    @Test
    void matchingAndDealEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(post("/api/matching/candidates")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"myOfferItemId\":" + offeredItem.getItemId() + "}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/deals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"offeredItemId\":1,\"requestedItemId\":2}"))
                .andExpect(status().isUnauthorized());
    }
}
