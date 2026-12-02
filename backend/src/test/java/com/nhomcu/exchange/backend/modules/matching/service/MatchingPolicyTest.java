package com.nhomcu.exchange.backend.modules.matching.service;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.nhomcu.exchange.backend.modules.item.model.Category;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;

@ExtendWith(MockitoExtension.class)
class MatchingPolicyTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private MatchingPolicy policy;

    @Test
    void matchesVietnameseKeywordsWithoutDiacriticsAndPartialTokens() {
        Item item = item("Tai nghe Bluetooth không dây", "Âm thanh chất lượng cao", 4);

        assertTrue(policy.keywordMatchesItem("tai nghe bluet", item));
    }

    @Test
    void matchesByDatabaseCategoryWhenThePreferenceIsACategory() {
        Category category = new Category();
        category.setCategoryName("Thiết bị điện tử");
        when(categoryRepository.findById(4)).thenReturn(Optional.of(category));
        Item item = item("Tai nghe", "Thiết bị nghe nhạc", 4);

        assertTrue(policy.keywordMatchesItem("thiet bi dien tu", item));
    }

    @Test
    void matchesOneOfSeveralExchangeAlternativesInNaturalLanguagePreference() {
        Item wanted = item("Bàn phím cơ Keychron K2", "Brown switch", 3);
        wanted.setExchangePreference("Muốn đổi sang tai nghe chụp tai hoặc chuột không dây");
        Item offered = item("chuột không dây", "Pin dùng bền", 3);
        MatchingPolicy.MatchingContext context = trainedContext(wanted, offered);

        assertTrue(policy.wants(wanted, offered, context));
    }

    @Test
    void matchesAnExactWantedItemTitleEvenWhenTheSqlCorpusIsSmall() {
        Item wanted = item("Bàn phím cơ Keychron K2", "", 3);
        wanted.setExchangePreference("Muốn đổi sang tai nghe chụp tai hoặc chuột không dây");
        Item offered = item("Chuột không dây", "", 4);
        MatchingPolicy.MatchingContext smallContext = policy.createContext(List.of(wanted, offered));

        assertTrue(policy.wants(wanted, offered, smallContext));
        assertTrue(policy.keywordMatchesItem(
                "Mình đang tìm bàn phím cơ hoặc chuột không dây",
                offered,
                smallContext));
    }

    @Test
    void explicitWantedItemTakesPrecedenceOverItsPreferredCategory() {
        Item wanted = item("Tai nghe", "", 3);
        wanted.setExchangePreference("Bàn phím");
        wanted.setPreferredCategoryId(4);
        Item camera = item("Máy ảnh Canon", "", 4);
        Item keyboard = item("Bàn phím cơ", "", 4);
        MatchingPolicy.MatchingContext context = policy.createContext(List.of(wanted, camera, keyboard));

        assertFalse(policy.wants(wanted, camera, context));
        assertTrue(policy.wants(wanted, keyboard, context));
    }

    @Test
    void missingWantedItemIsFlexibleButStillHonorsPreferredCategory() {
        Item wanted = item("Máy ảnh", "", 3);
        wanted.setPreferredCategoryId(4);
        wanted.setExchangePreference(null);
        MatchingPolicy.MatchingContext context = policy.createContext(List.of(wanted));

        assertTrue(policy.wants(wanted, item("Bàn phím", "", 4), context));
        assertFalse(policy.wants(wanted, item("Bàn phím", "", 3), context));
        assertTrue(policy.wants(item("Máy ảnh", "", 3), item("Bàn phím", "", 4), context));
    }

    @Test
    void flexibleExchangeMethodDoesNotAllowSellOnlyItems() {
        assertTrue(policy.tradeMethodsCompatibleForExchange("BOTH", "EXCHANGE"));
        assertFalse(policy.tradeMethodsCompatibleForExchange("SELL", "BOTH"));
    }

    @Test
    void matchesWantedItemsAcrossVietnameseConjunctionsAndFillerWords() {
        Item wanted = item("Bàn phím cơ", "", 3);
        wanted.setExchangePreference(
                "Mình muốn đổi tai nghe chụp tai cùng với chuột không dây và bàn phím cơ");
        Item offered = item("Chuột không dây", "", 4);
        MatchingPolicy.MatchingContext context = trainedContext(wanted, offered);

        assertTrue(policy.wants(wanted, offered, context));
        assertTrue(policy.keywordMatchesItem(
                "Mình đang tìm bàn phím cơ hoặc chuột không dây",
                offered,
                context));
    }

    @Test
    void normalizesCityPrefixAndCommonHoChiMinhAbbreviations() {
        assertEquals(policy.normalizeLocation("Hồ Chí Minh"),
                policy.normalizeLocation("TP. Hồ Chí Minh"));
        assertEquals(policy.normalizeLocation("Hồ Chí Minh"),
                policy.normalizeLocation("TP.HCM"));
    }

    private Item item(String title, String description, Integer categoryId) {
        Item item = new Item();
        item.setTitle(title);
        item.setDescription(description);
        item.setCategoryId(categoryId);
        return item;
    }

    private MatchingPolicy.MatchingContext trainedContext(Item... currentItems) {
        List<Item> corpus = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            Item commonLanguageItem = item(
                    "Vật dụng trao đổi",
                    "Mình đang tìm kiếm món đồ để đổi cùng với người khác và muốn trao đổi sản phẩm phù hợp hoặc tìm thêm lựa chọn",
                    3);
            commonLanguageItem.setExchangePreference("Tôi muốn đổi món đồ với sản phẩm khác");
            corpus.add(commonLanguageItem);
        }
        corpus.addAll(List.of(currentItems));
        return policy.createContext(corpus);
    }
}
