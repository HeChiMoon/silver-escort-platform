package com.silverescort.profile;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.UserMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProfileAndElderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private EscortProfileMapper escortProfileMapper;

    @Autowired
    private EscortOrderMapper escortOrderMapper;

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private OrderAccessHelper orderAccessHelper;

    @Test
    void shouldSupportEscortLifecycleAuditResubmitAndBlockBlacklistSelfUnblacklist() throws Exception {
        RegisteredAccount escort = registerAndLogin("escort_" + shortId(), UserRole.ESCORT);
        RegisteredAccount family = registerAndLogin("family_" + shortId(), UserRole.FAMILY);
        RegisteredAccount admin = createAdminAndLogin("admin_" + shortId());

        String rawIdCard = "330102198805151234";
        Map<String, Object> submitPayload = Map.of(
                "realName", "赵明远",
                "idCardNo", rawIdCard,
                "certificateNo", "HZ-CERT-2026-1001",
                "certificatePhotoUrl", "/api/v1/files/demo-cert.png",
                "serviceArea", "杭州市上城区/西湖区"
        );

        mockMvc.perform(post("/api/v1/escorts/profile")
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/escorts/profile/me")
                        .header("Authorization", "Bearer " + escort.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_FOUND.getCode()));

        MvcResult submitResult = mockMvc.perform(post("/api/v1/escorts/profile")
                        .header("Authorization", "Bearer " + escort.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.realName").value("赵明远"))
                .andExpect(jsonPath("$.data.idCardMasked").value("330102********1234"))
                .andExpect(jsonPath("$.data.auditStatus").value("PENDING"))
                .andReturn();

        Long profileId = objectMapper.readTree(submitResult.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        EscortProfileEntity stored = escortProfileMapper.selectById(profileId);
        assertThat(stored).isNotNull();
        assertThat(stored.getIdCardMasked()).isEqualTo("330102********1234");
        assertThat(stored.getIdCardMasked()).doesNotContain(rawIdCard);

        List<AuditLogEntity> escortAudits = auditLogMapper.selectList(
                new LambdaQueryWrapper<AuditLogEntity>()
                        .eq(AuditLogEntity::getResourceType, "ESCORT_PROFILE")
                        .eq(AuditLogEntity::getResourceId, String.valueOf(profileId))
        );
        assertThat(escortAudits).isNotEmpty();
        assertThat(escortAudits).allSatisfy(log -> {
            if (log.getDetail() != null) {
                assertThat(log.getDetail()).doesNotContain(rawIdCard);
            }
        });

        mockMvc.perform(get("/api/v1/escorts/profile/me")
                        .header("Authorization", "Bearer " + escort.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(profileId))
                .andExpect(jsonPath("$.data.idCardMasked").value("330102********1234"));

        AuthUser escortAuthUser = new AuthUser(escort.userId(), escort.username(), escort.username(), UserRole.ESCORT, true);
        assertThatThrownBy(() -> orderAccessHelper.requireApprovedEscort(escortAuthUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_NOT_APPROVED);

        mockMvc.perform(get("/api/v1/admin/escorts")
                        .header("Authorization", "Bearer " + escort.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/admin/escorts")
                        .param("auditStatus", "PENDING")
                        .param("page", "1")
                        .param("size", "20")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[?(@.id == " + profileId + ")].auditStatus").value("PENDING"));

        mockMvc.perform(post("/api/v1/admin/escorts/" + profileId + "/audit")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "auditStatus", "PENDING",
                                "auditRemark", "非法状态"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        mockMvc.perform(post("/api/v1/admin/escorts/" + profileId + "/audit")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "auditStatus", "APPROVED",
                                "auditRemark", "审核通过"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value("APPROVED"))
                .andExpect(jsonPath("$.data.auditedBy").value(admin.userId()))
                .andExpect(jsonPath("$.data.auditedAt").isNotEmpty());

        assertThat(orderAccessHelper.requireApprovedEscort(escortAuthUser).getAuditStatus())
                .isEqualTo(EscortAuditStatus.APPROVED);

        mockMvc.perform(post("/api/v1/admin/escorts/" + profileId + "/audit")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "auditStatus", "REJECTED",
                                "auditRemark", "证书照片模糊请重传"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value("REJECTED"))
                .andExpect(jsonPath("$.data.auditRemark").value("证书照片模糊请重传"));

        assertThatThrownBy(() -> orderAccessHelper.requireApprovedEscort(escortAuthUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_NOT_APPROVED);

        mockMvc.perform(post("/api/v1/escorts/profile")
                        .header("Authorization", "Bearer " + escort.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", "赵明远",
                                "idCardNo", rawIdCard,
                                "certificateNo", "HZ-CERT-2026-1002",
                                "certificatePhotoUrl", "/api/v1/files/clear-cert.png",
                                "serviceArea", "杭州市全城区"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value("PENDING"))
                .andExpect(jsonPath("$.data.certificateNo").value("HZ-CERT-2026-1002"))
                .andExpect(jsonPath("$.data.auditRemark").doesNotExist())
                .andExpect(jsonPath("$.data.auditedBy").doesNotExist());

        mockMvc.perform(post("/api/v1/admin/escorts/" + profileId + "/audit")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "auditStatus", "BLACKLISTED",
                                "auditRemark", "违规私下加价拉黑"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value("BLACKLISTED"));

        assertThatThrownBy(() -> orderAccessHelper.requireApprovedEscort(escortAuthUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_BLACKLISTED);

        mockMvc.perform(post("/api/v1/escorts/profile")
                        .header("Authorization", "Bearer " + escort.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(submitPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ESCORT_BLACKLISTED.getCode()));

        assertThat(escortProfileMapper.selectById(profileId).getAuditStatus())
                .isEqualTo(EscortAuditStatus.BLACKLISTED);
    }

    @Test
    void shouldEnforceElderCrudStrictCrossFamilyIdorAndBlockDeleteWhenReferencedByOrder() throws Exception {
        RegisteredAccount familyA = registerAndLogin("fam_a_" + shortId(), UserRole.FAMILY);
        RegisteredAccount familyB = registerAndLogin("fam_b_" + shortId(), UserRole.FAMILY);
        RegisteredAccount escort = registerAndLogin("esc_" + shortId(), UserRole.ESCORT);
        RegisteredAccount admin = createAdminAndLogin("adm_" + shortId());

        Map<String, Object> elderPayload = Map.of(
                "name", "孙建华",
                "age", 81,
                "phone", "13800131234",
                "emergencyContactName", "孙女士",
                "emergencyContactPhone", "13900135678",
                "careTags", "轮椅协助,听力偏弱",
                "mobilityNote", "医院内需轮椅推行"
        );

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + escort.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + escort.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + familyA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "无效年龄",
                                "age", 150,
                                "phone", "13800131234",
                                "emergencyContactName", "孙女士",
                                "emergencyContactPhone", "13900135678"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        MvcResult createFirst = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + familyA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderPayload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("孙建华"))
                .andExpect(jsonPath("$.data.phoneMasked").value("138****1234"))
                .andReturn();
        Long elder1Id = objectMapper.readTree(createFirst.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult createSecond = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + familyA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "钱桂芳",
                                "age", 76,
                                "phone", "13700138888",
                                "emergencyContactName", "孙女士",
                                "emergencyContactPhone", "13900135678",
                                "careTags", "慢病复诊"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        Long elder2Id = objectMapper.readTree(createSecond.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult createOther = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + familyB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "李国强",
                                "age", 72,
                                "phone", "13600139999",
                                "emergencyContactName", "李先生",
                                "emergencyContactPhone", "13500137777"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        Long elderBId = objectMapper.readTree(createOther.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult familyAListResult = mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + familyA.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode familyAList = objectMapper.readTree(familyAListResult.getResponse().getContentAsString()).path("data");
        assertThat(familyAList).hasSize(2);
        assertThat(familyAList.findValuesAsText("id"))
                .containsExactlyInAnyOrder(String.valueOf(elder1Id), String.valueOf(elder2Id));

        MvcResult adminListResult = mockMvc.perform(get("/api/v1/elders")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode adminList = objectMapper.readTree(adminListResult.getResponse().getContentAsString()).path("data");
        assertThat(adminList.findValuesAsText("id"))
                .contains(String.valueOf(elder1Id), String.valueOf(elder2Id), String.valueOf(elderBId));

        mockMvc.perform(get("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + familyB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(put("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + familyB.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(delete("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + familyB.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(elder1Id));

        mockMvc.perform(put("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(elderPayload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(put("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + familyA.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "孙建华（更新）",
                                "age", 82,
                                "phone", "13955556666",
                                "emergencyContactName", "孙女士",
                                "emergencyContactPhone", "13900135678",
                                "careTags", "轮椅协助,杭州方言",
                                "mobilityNote", "午间需休息"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("孙建华（更新）"))
                .andExpect(jsonPath("$.data.age").value(82))
                .andExpect(jsonPath("$.data.phoneMasked").value("139****6666"));

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(familyA.userId());
        order.setElderId(elder1Id);
        order.setHospitalName("浙大一院庆春院区");
        order.setDepartmentName("心内科");
        order.setPackageType(PackageType.HALF_DAY);
        order.setAppointmentTime(LocalDateTime.now().plusHours(4));
        order.setBaseAmount(PackageType.HALF_DAY.getBasePrice());
        order.setExtraAmount(BigDecimal.ZERO);
        order.setTotalAmount(PackageType.HALF_DAY.getBasePrice());
        order.setStatus(OrderStatus.PENDING);
        order.setVersion(0);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        escortOrderMapper.insert(order);

        mockMvc.perform(delete("/api/v1/elders/" + elder1Id)
                        .header("Authorization", "Bearer " + familyA.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        mockMvc.perform(delete("/api/v1/elders/" + elder2Id)
                        .header("Authorization", "Bearer " + familyA.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        mockMvc.perform(get("/api/v1/elders/" + elder2Id)
                        .header("Authorization", "Bearer " + familyA.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_FOUND.getCode()));
    }

    private RegisteredAccount registerAndLogin(String username, UserRole role) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026",
                                "displayName", username,
                                "phone", "13800130000",
                                "role", role.name()
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        return new RegisteredAccount(
                json.path("user").path("userId").asLong(),
                username,
                json.path("accessToken").asText()
        );
    }

    private RegisteredAccount createAdminAndLogin(String username) throws Exception {
        UserEntity admin = new UserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode("Silver@2026"));
        admin.setDisplayName(username);
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(admin);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        String token = objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
        return new RegisteredAccount(admin.getId(), username, token);
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private record RegisteredAccount(Long userId, String username, String token) {
    }
}
