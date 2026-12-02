package com.nhomcu.exchange.backend.modules.matching.dto;

import java.util.List;

import com.nhomcu.exchange.backend.modules.item.model.Item;

public class MatchingResponse {
    private String message;
    private List<Item> items;

    public MatchingResponse() {}

    public MatchingResponse(String message, List<Item> items) {
        this.message = message;
        this.items = items;
    }

    // Getters and Setters
    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<Item> getItems() {
        return items;
    }

    public void setItems(List<Item> items) {
        this.items = items;
    }
}