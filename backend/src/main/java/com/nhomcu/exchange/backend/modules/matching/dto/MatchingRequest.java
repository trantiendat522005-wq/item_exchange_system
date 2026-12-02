package com.nhomcu.exchange.backend.modules.matching.dto;

import java.math.BigDecimal;

public class MatchingRequest {
    private Integer categoryId;
    private String city;
    private String district;
    private BigDecimal minEstimatedValue;
    private BigDecimal maxEstimatedValue;
    private String conditionStatus;
    private String tradeMethod;

    public MatchingRequest() {}

    public MatchingRequest(Integer categoryId, String city, String district, 
                           BigDecimal minEstimatedValue, BigDecimal maxEstimatedValue, 
                           String conditionStatus, String tradeMethod) {
        this.categoryId = categoryId;
        this.city = city;
        this.district = district;
        this.minEstimatedValue = minEstimatedValue;
        this.maxEstimatedValue = maxEstimatedValue;
        this.conditionStatus = conditionStatus;
        this.tradeMethod = tradeMethod;
    }

    // Getters and Setters
    public Integer getCategoryId() { return categoryId; }
    public void setCategoryId(Integer categoryId) { this.categoryId = categoryId; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }

    public BigDecimal getMinEstimatedValue() { return minEstimatedValue; }
    public void setMinEstimatedValue(BigDecimal minEstimatedValue) { this.minEstimatedValue = minEstimatedValue; }

    public BigDecimal getMaxEstimatedValue() { return maxEstimatedValue; }
    public void setMaxEstimatedValue(BigDecimal maxEstimatedValue) { this.maxEstimatedValue = maxEstimatedValue; }

    public String getConditionStatus() { return conditionStatus; }
    public void setConditionStatus(String conditionStatus) { this.conditionStatus = conditionStatus; }

    public String getTradeMethod() { return tradeMethod; }
    public void setTradeMethod(String tradeMethod) { this.tradeMethod = tradeMethod; }
}