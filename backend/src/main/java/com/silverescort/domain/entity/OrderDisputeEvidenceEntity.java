package com.silverescort.domain.entity;

import com.baomidou.mybatisplus.annotation.*;
import com.silverescort.domain.enums.*;
import java.time.LocalDateTime;

@TableName("order_dispute_evidences")
public class OrderDisputeEvidenceEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long uploaderUserId;
    private UserRole uploaderRole;
    private String photoUrl;
    private String photoSha256;
    private String caption;
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Long getUploaderUserId() { return uploaderUserId; }
    public void setUploaderUserId(Long uploaderUserId) { this.uploaderUserId = uploaderUserId; }

    public UserRole getUploaderRole() { return uploaderRole; }
    public void setUploaderRole(UserRole uploaderRole) { this.uploaderRole = uploaderRole; }

    public String getPhotoUrl() { return photoUrl; }
    public void setPhotoUrl(String photoUrl) { this.photoUrl = photoUrl; }

    public String getPhotoSha256() { return photoSha256; }
    public void setPhotoSha256(String photoSha256) { this.photoSha256 = photoSha256; }

    public String getCaption() { return caption; }
    public void setCaption(String caption) { this.caption = caption; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
