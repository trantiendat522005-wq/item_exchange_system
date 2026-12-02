package com.nhomcu.exchange.backend.modules.matching.service;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.nhomcu.exchange.backend.modules.item.model.Category;
import com.nhomcu.exchange.backend.modules.item.model.Item;
import com.nhomcu.exchange.backend.modules.item.repository.CategoryRepository;

@Component
public class MatchingPolicy {

    // Ngưỡng tối thiểu để từ khóa hoặc mô tả được xem là khớp nhau.
    private static final double MIN_TEXT_MATCH_SCORE = 0.5;

    private final CategoryRepository categoryRepository;

    public MatchingPolicy(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public MatchingContext createContext(List<Item> items) {
        Map<Integer, String> categoryNames = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(Category::getCategoryId, Category::getCategoryName, (first, second) -> first));
        List<Set<String>> documents = items.stream()
                .filter(Objects::nonNull)
                .map(item -> tokens(documentText(item, categoryNames)))
                .filter(document -> !document.isEmpty())
                .toList();
        Map<String, Integer> documentFrequency = new HashMap<>();
        documents.forEach(document -> document.forEach(token ->
                documentFrequency.merge(token, 1, Integer::sum)));
        return new MatchingContext(documents.size(), Map.copyOf(documentFrequency), Map.copyOf(categoryNames));
    }

    public boolean wants(Item wanted, Item offered) {
        return wants(wanted, offered, MatchingContext.empty());
    }

    public boolean wants(Item wanted, Item offered, MatchingContext context) {
        if (wanted.getPreferredCategoryId() != null
                && !wanted.getPreferredCategoryId().equals(offered.getCategoryId())) {
            return false;
        }

        String preference = normalize(wanted.getExchangePreference());
        if (preference.isBlank() || isFlexiblePreference(preference)) {
            return true;
        }

        if (titleCoverage(preference, offered.getTitle()) >= MIN_TEXT_MATCH_SCORE) {
            return true;
        }
        return textMatchScore(
                preference,
                searchableText(offered, context),
                context) >= MIN_TEXT_MATCH_SCORE;
    }

    public boolean tradeMethodsCompatibleForExchange(String first, String second) {
        return supportsExchange(first) && supportsExchange(second);
    }

    public boolean keywordMatchesItem(String keyword, Item item) {
        return keywordMatchesItem(keyword, item, MatchingContext.empty());
    }

    public boolean keywordMatchesItem(String keyword, Item item, MatchingContext context) {
        return titleCoverage(keyword, item.getTitle()) >= MIN_TEXT_MATCH_SCORE
                || textMatchScore(keyword, searchableText(item, context), context) >= MIN_TEXT_MATCH_SCORE;
    }

    public double textMatchScore(String query, String candidateText) {
        return textMatchScore(query, candidateText, MatchingContext.empty());
    }

    public double textMatchScore(String query, String candidateText, MatchingContext context) {
        Set<String> queryTokens = tokens(query);
        Set<String> candidateTokens = tokens(candidateText);
        if (queryTokens.isEmpty() || candidateTokens.isEmpty()) {
            return 0;
        }

        Set<String> informativeQueryTokens = informativeTokens(queryTokens, context, true);
        double queryCoverage = weightedCoverage(informativeQueryTokens, candidateTokens, context);
        if (context.documentFrequency().isEmpty()) {
            return queryCoverage;
        }
        Set<String> informativeCandidateTokens = informativeTokens(candidateTokens, context, false);
        double candidateCoverage = informativeCandidateTokens.isEmpty()
                ? 0
                : weightedCoverage(informativeCandidateTokens, queryTokens, context);
        return Math.max(queryCoverage, candidateCoverage);
    }

    public String normalizeLocation(String value) {
        String normalized = normalize(value)
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim()
                .replaceAll("\\s+", " ")
                .replaceFirst("^(tp|quan|huyen|thi xa|thi tran|thanh pho|tinh)\\s+", "");
        if ("hcm".equals(normalized) || "tphcm".equals(normalized) || "sai gon".equals(normalized)) {
            return "ho chi minh";
        }
        return normalized;
    }

    private String searchableText(Item item, MatchingContext context) {
        String categoryName = context.categoryNames().get(item.getCategoryId());
        if (categoryName == null) {
            categoryName = categoryRepository.findById(item.getCategoryId())
                    .map(Category::getCategoryName)
                    .orElse("");
        }
        return String.join(" ",
                safe(item.getTitle()),
                safe(item.getDescription()),
                safe(item.getBrand()),
                categoryName);
    }

    private String documentText(Item item, Map<Integer, String> categoryNames) {
        return String.join(" ",
                safe(item.getTitle()),
                safe(item.getDescription()),
                safe(item.getBrand()),
                safe(item.getExchangePreference()),
                categoryNames.getOrDefault(item.getCategoryId(), ""));
    }

    private Set<String> tokens(String value) {
        return Arrays.stream(normalize(value).split("[^\\p{L}\\p{N}]+"))
                .filter(token -> token.length() > 1)
                .collect(Collectors.toSet());
    }

    private double weightedCoverage(Set<String> sourceTokens, Set<String> targetTokens, MatchingContext context) {
        double totalWeight = sourceTokens.stream().mapToDouble(token -> weight(token, context)).sum();
        if (totalWeight == 0) {
            return 0;
        }
        double matchedWeight = sourceTokens.stream()
                .filter(sourceToken -> targetTokens.stream().anyMatch(targetToken ->
                        targetToken.equals(sourceToken)
                                || (Math.min(targetToken.length(), sourceToken.length()) >= 4
                                        && (targetToken.startsWith(sourceToken)
                                                || sourceToken.startsWith(targetToken)))))
                .mapToDouble(token -> weight(token, context))
                .sum();
        return matchedWeight / totalWeight;
    }

    private double titleCoverage(String query, String itemTitle) {
        Set<String> titleTokens = tokens(itemTitle);
        Set<String> queryTokens = tokens(query);
        if (titleTokens.isEmpty() || queryTokens.isEmpty()) {
            return 0;
        }
        long matchingTokens = titleTokens.stream()
                .filter(titleToken -> queryTokens.stream().anyMatch(queryToken ->
                        queryToken.equals(titleToken)
                                || (Math.min(queryToken.length(), titleToken.length()) >= 4
                                        && (queryToken.startsWith(titleToken)
                                                || titleToken.startsWith(queryToken)))))
                .count();
        return (double) matchingTokens / titleTokens.size();
    }

    private Set<String> informativeTokens(
            Set<String> tokens,
            MatchingContext context,
            boolean retainAllWhenNoInformativeTokens) {
        if (context.documentFrequency().isEmpty()) {
            return retainAllWhenNoInformativeTokens ? tokens : Set.of();
        }
        Set<String> informative = tokens.stream()
                .filter(token -> weight(token, context) > context.medianWeight())
                .collect(Collectors.toSet());
        return informative.isEmpty() && retainAllWhenNoInformativeTokens ? tokens : informative;
    }

    private double weight(String token, MatchingContext context) {
        return context.weight(token);
    }

    private String normalize(String value) {
        String normalized = Normalizer.normalize(safe(value).toLowerCase(Locale.ROOT).replace('đ', 'd'),
                Normalizer.Form.NFD);
        return normalized.replaceAll("\\p{M}+", "").replaceAll("\\s+", " ").trim();
    }

    private boolean isFlexiblePreference(String preference) {
        return preference.contains("linh hoat")
                || preference.contains("bat ky")
                || preference.contains("tuy y")
                || preference.contains("khong bat buoc")
                || preference.contains("khong yeu cau cu the");
    }

    private boolean supportsExchange(String tradeMethod) {
        String method = normalize(tradeMethod).toUpperCase(Locale.ROOT);
        return method.isEmpty() || "BOTH".equals(method) || "EXCHANGE".equals(method);
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }

    public static final class MatchingContext {
        private final int documentCount;
        private final Map<String, Integer> documentFrequency;
        private final Map<Integer, String> categoryNames;
        private final Map<String, Double> weights;
        private final double medianWeight;

        public MatchingContext(
                int documentCount,
                Map<String, Integer> documentFrequency,
                Map<Integer, String> categoryNames) {
            this.documentCount = documentCount;
            this.documentFrequency = Map.copyOf(documentFrequency);
            this.categoryNames = Map.copyOf(categoryNames);
            this.weights = documentFrequency.keySet().stream().collect(Collectors.toUnmodifiableMap(
                    token -> token,
                    token -> Math.log((documentCount + 1.0) / (documentFrequency.get(token) + 1.0)) + 0.1));
            double[] corpusWeights = weights.values().stream().mapToDouble(Double::doubleValue).sorted().toArray();
            this.medianWeight = corpusWeights.length == 0 ? 0 : corpusWeights[corpusWeights.length / 2];
        }

        int documentCount() {
            return documentCount;
        }

        Map<String, Integer> documentFrequency() {
            return documentFrequency;
        }

        Map<Integer, String> categoryNames() {
            return categoryNames;
        }

        private double medianWeight() {
            return medianWeight;
        }

        private double weight(String token) {
            if (documentCount == 0) {
                return 1;
            }
            return weights.getOrDefault(
                    token,
                    Math.log((documentCount + 1.0) / 1.0) + 0.1);
        }

        private static MatchingContext empty() {
            return new MatchingContext(0, Map.of(), Map.of());
        }
    }
}
