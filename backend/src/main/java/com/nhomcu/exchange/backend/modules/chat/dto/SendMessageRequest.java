package com.nhomcu.exchange.backend.modules.chat.dto;

import jakarta.validation.constraints.NotBlank;

public class SendMessageRequest {

    private Long receiverId;

    private Long dealId;

    private String messageType = "TEXT";

    @NotBlank(message = "Nội dung tin nhắn không được để trống")
    private String content;

    public SendMessageRequest() {
    }

    public Long getReceiverId() {
        return receiverId;
    }

    public void setReceiverId(Long receiverId) {
        this.receiverId = receiverId;
    }

    public Long getDealId() {
        return dealId;
    }

    public void setDealId(Long dealId) {
        this.dealId = dealId;
    }

    public String getMessageType() {
        return messageType;
    }

    public void setMessageType(String messageType) {
        this.messageType = messageType;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
}