package com.silverescort.domain.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.silverescort.domain.enums.*;
import java.time.LocalDateTime;

@TableName("order_messages")
public class OrderMessageEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long senderUserId;
    private UserRole senderRole;
    private OrderMessageType messageType;
    private String content;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Long getSenderUserId() { return senderUserId; }
    public void setSenderUserId(Long senderUserId) { this.senderUserId = senderUserId; }

    public UserRole getSenderRole() { return senderRole; }
    public void setSenderRole(UserRole senderRole) { this.senderRole = senderRole; }

    public OrderMessageType getMessageType() { return messageType; }
    public void setMessageType(OrderMessageType messageType) { this.messageType = messageType; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
