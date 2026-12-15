package com.nhomcu.exchange.backend.modules.item.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ItemRequest {

    @NotNull(message = "Danh mục không được để trống")
    private Integer categoryId;

    @NotBlank(message = "Tiêu đề món đồ không được để trống")
    private String title;

    @NotBlank(message = "Mô tả chi tiết không được để trống")
    private String description;

    private String brand;
    private String conditionStatus = "USED_GOOD";
    
    @NotNull(message = "Giá trị ước tính không được để trống")
    private BigDecimal estimatedValue;

    private String exchangePreference;
    private Integer preferredCategoryId;
    private String tradeMethod = "BOTH";
    private String address;
    private String district;
    private Double latitude;
    private Double longitude;
    
    @NotBlank(message = "Thành phố không được để trống")
    private String city;

    public ItemRequest() {}

    // Getters and Setters
    public Integer getCategoryId() { return categoryId; }
    public void setCategoryId(Integer categoryId) { this.categoryId = categoryId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }

    public String getConditionStatus() { return conditionStatus; }
    public void setConditionStatus(String conditionStatus) { this.conditionStatus = conditionStatus; }

    public BigDecimal getEstimatedValue() { return estimatedValue; }
    public void setEstimatedValue(BigDecimal estimatedValue) { this.estimatedValue = estimatedValue; }

    public String getExchangePreference() { return exchangePreference; }
    public void setExchangePreference(String exchangePreference) { this.exchangePreference = exchangePreference; }

    public Integer getPreferredCategoryId() { return preferredCategoryId; }
    public void setPreferredCategoryId(Integer preferredCategoryId) { this.preferredCategoryId = preferredCategoryId; }

    public String getTradeMethod() { return tradeMethod; }
    public void setTradeMethod(String tradeMethod) { this.tradeMethod = tradeMethod; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }

    public String getDistrict() { return district; }
    public void setDistrict(String district) { this.district = district; }

    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }

    public Double getLatitude() { return latitude; }
    public void setLatitude(Double latitude) { this.latitude = latitude; }

    public Double getLongitude() { return longitude; }
    public void setLongitude(Double longitude) { this.longitude = longitude; }
}