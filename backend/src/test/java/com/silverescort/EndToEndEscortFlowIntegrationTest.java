package com.silverescort;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.custody.CustodyCompletionGuardImpl;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.IdempotencyRecordEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.IdempotencyRecordMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.ops.AuditLogService;
import com.silverescort.ops.IdempotencyService;
import com.silverescort.order.OrderProgressSseService;
import com.silverescort.spi.AuditLogWriter;
import com.silverescort.spi.CustodyCompletionGuard;
import com.silverescort.spi.IdempotencyExecutor;
import com.silverescort.spi.OrderProgressEventPublisher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EndToEndEscortFlowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private EscortOrderMapper escortOrderMapper;

    @Autowired
    private IdempotencyRecordMapper idempotencyRecordMapper;

    @Autowired
    private CustodyCompletionGuard custodyCompletionGuard;

    @Autowired
    private AuditLogWriter auditLogWriter;

    @Autowired
    private IdempotencyExecutor idempotencyExecutor;

    @Autowired
    private OrderProgressEventPublisher orderProgressEventPublisher;

    @Autowired
    private OrderProgressSseService orderProgressSseService;

    @Test
    void shouldWireRealSpiBeansInsteadOfFallbacks() {
        assertThat(custodyCompletionGuard).isInstanceOf(CustodyCompletionGuardImpl.class);
        assertThat(auditLogWriter).isInstanceOf(AuditLogService.class);
        assertThat(idempotencyExecutor).isInstanceOf(IdempotencyService.class);
        assertThat(orderProgressEventPublisher).isInstanceOf(OrderProgressSseService.class);
    }

    @Test
    void shouldExecuteFullCrossModuleEscortLifecycleEndToEnd() throws Exception {
        assertThat(custodyCompletionGuard).isInstanceOf(CustodyCompletionGuardImpl.class);
        assertThat(auditLogWriter).isInstanceOf(AuditLogService.class);
        assertThat(idempotencyExecutor).isInstanceOf(IdempotencyService.class);
        assertThat(orderProgressEventPublisher).isInstanceOf(OrderProgressSseService.class);

        Account family = registerAccount("e2e_fam_" + shortId(), "杭州家属林女士", UserRole.FAMILY);
        Account escort1 = registerAccount("e2e_esc1_" + shortId(), "陪诊师张明", UserRole.ESCORT);
        Account escort2 = registerAccount("e2e_esc2_" + shortId(), "陪诊师陈敏", UserRole.ESCORT);
        Account admin = createAdminAndLogin("e2e_adm_" + shortId());

        long profile1Id = submitEscortProfile(escort1.token(), "张明", "330102198603121234", "HZ-E2E-1-" + shortId());
        long profile2Id = submitEscortProfile(escort2.token(), "陈敏", "330106198907245678", "HZ-E2E-2-" + shortId());

        auditEscortProfile(admin.token(), profile1Id, "APPROVED", "E2E资质审核通过");
        auditEscortProfile(admin.token(), profile2Id, "APPROVED", "E2E资质审核通过");

        String rawElderPhone = "13899001122";
        String rawEmergencyPhone = "13999002233";
        MvcResult elderResult = mockMvc.perform(post("/api/v1/elders")
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "name", "林建国",
                                "age", 80,
                                "phone", rawElderPhone,
                                "emergencyContactName", "林女士",
                                "emergencyContactPhone", rawEmergencyPhone,
                                "careTags", "轮椅协助,高血压复诊",
                                "mobilityNote", "医院大厅入口处需要轮椅"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.phoneMasked").value("138****1122"))
                .andReturn();
        long elderId = objectMapper.readTree(elderResult.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        String idemKey = "e2e-order-idem-" + shortId();
        String uniqueHospital = "浙大一院庆春院区-E2E-" + shortId();
        Map<String, Object> createOrderBody = new LinkedHashMap<>();
        createOrderBody.put("elderId", elderId);
        createOrderBody.put("hospitalName", uniqueHospital);
        createOrderBody.put("hospitalCampus", "庆春院区");
        createOrderBody.put("departmentName", "心血管内科");
        createOrderBody.put("packageType", "HALF_DAY");
        createOrderBody.put("appointmentTime", LocalDateTime.now().plusHours(4).withNano(0).toString());
        createOrderBody.put("serviceNote", "E2E全链路陪诊订单");

        MvcResult firstCreateRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + family.token())
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createOrderBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.baseAmount").value(199.00))
                .andExpect(jsonPath("$.data.extraAmount").value(0.00))
                .andExpect(jsonPath("$.data.totalAmount").value(199.00))
                .andReturn();
        JsonNode firstOrderData = objectMapper.readTree(firstCreateRes.getResponse().getContentAsString()).path("data");
        long orderId = firstOrderData.path("orderId").asLong();
        String orderNo = firstOrderData.path("orderNo").asText();
        BigDecimal baseAmount = new BigDecimal(firstOrderData.path("baseAmount").asText());

        MvcResult replayCreateRes = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + family.token())
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createOrderBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andExpect(jsonPath("$.data.orderNo").value(orderNo))
                .andReturn();
        JsonNode replayOrderData = objectMapper.readTree(replayCreateRes.getResponse().getContentAsString()).path("data");
        assertThat(replayOrderData.path("orderId").asLong()).isEqualTo(orderId);
        assertThat(replayOrderData.path("orderNo").asText()).isEqualTo(orderNo);

        Long familyOrderCount = escortOrderMapper.selectCount(
                new LambdaQueryWrapper<EscortOrderEntity>().eq(EscortOrderEntity::getFamilyUserId, family.userId())
        );
        assertThat(familyOrderCount).isEqualTo(1L);
        IdempotencyRecordEntity idemRecord = idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, family.userId())
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, idemKey)
        );
        assertThat(idemRecord).isNotNull();
        assertThat(idemRecord.getStatus()).isEqualTo("COMPLETED");

        assertHallShowsOrderWithoutRawPhone(escort1.token(), orderId, rawElderPhone, rawEmergencyPhone);
        assertHallShowsOrderWithoutRawPhone(escort2.token(), orderId, rawElderPhone, rawEmergencyPhone);

        GrabOutcome[] grabOutcomes = executeConcurrentGrabs(orderId, escort1, profile1Id, escort2, profile2Id);
        GrabOutcome winnerOutcome = null;
        GrabOutcome loserOutcome = null;
        for (GrabOutcome outcome : grabOutcomes) {
            if (outcome.httpStatus() == 200 && outcome.bizCode() == 0) {
                assertThat(winnerOutcome).isNull();
                winnerOutcome = outcome;
            } else {
                assertThat(outcome.httpStatus()).isEqualTo(409);
                assertThat(outcome.bizCode()).isEqualTo(ErrorCode.ORDER_ALREADY_TAKEN.getCode());
                loserOutcome = outcome;
            }
        }
        assertThat(winnerOutcome).isNotNull();
        assertThat(loserOutcome).isNotNull();

        Account winner = winnerOutcome.escort();
        long winnerProfileId = winnerOutcome.profileId();
        Account loser = loserOutcome.escort();

        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01
        };
        String expectedPngSha256 = HashUtils.sha256Hex(pngBytes);
        MockMultipartFile pngUploadFile = new MockMultipartFile("file", "checkin-proof.png", "image/png", pngBytes);

        MvcResult uploadRes = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(pngUploadFile)
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.contentType").value("image/png"))
                .andExpect(jsonPath("$.data.sha256").value(expectedPngSha256))
                .andReturn();
        JsonNode uploadData = objectMapper.readTree(uploadRes.getResponse().getContentAsString()).path("data");
        String uploadedFileName = uploadData.path("fileName").asText();
        String uploadedUrl = uploadData.path("url").asText();
        String uploadedSha256 = uploadData.path("sha256").asText();
        assertThat(uploadedFileName).endsWith(".png");
        assertThat(uploadedUrl).isEqualTo("/api/v1/files/" + uploadedFileName);
        assertThat(uploadedSha256).isEqualTo(expectedPngSha256);

        mockMvc.perform(get("/api/v1/files/" + uploadedFileName)
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pngBytes));

        MvcResult sseInit = mockMvc.perform(get("/api/v1/orders/{orderId}/stream", orderId)
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(orderProgressSseService.activeSubscriberCount(orderId)).isEqualTo(1);

        MvcResult arrivedRes = mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ARRIVED",
                                "photoUrl", uploadedUrl,
                                "photoSha256", uploadedSha256,
                                "remark", "已抵达庆春院区门诊大厅签到"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.milestoneType").value("ARRIVED"))
                .andExpect(jsonPath("$.data.photoUrl").value(uploadedUrl))
                .andExpect(jsonPath("$.data.photoSha256").value(uploadedSha256))
                .andReturn();
        long arrivedMilestoneId = objectMapper.readTree(arrivedRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        MvcResult elderMetRes = mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ELDER_MET",
                                "photoUrl", uploadedUrl,
                                "photoSha256", uploadedSha256,
                                "remark", "已与老人会合并确认轮椅"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.milestoneType").value("ELDER_MET"))
                .andReturn();
        long elderMetMilestoneId = objectMapper.readTree(elderMetRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        orderProgressSseService.completeEmitters(orderId);
        MvcResult sseCompleted = mockMvc.perform(asyncDispatch(sseInit))
                .andExpect(status().isOk())
                .andReturn();
        String sseBody = sseCompleted.getResponse().getContentAsString();
        assertThat(sseBody).contains("event:ORDER_SNAPSHOT");
        assertThat(sseBody).contains("event:MILESTONE_RECORDED");
        assertThat(sseBody).contains("ARRIVED");
        assertThat(sseBody).contains("ELDER_MET");
        assertThat(orderProgressSseService.activeSubscriberCount(orderId)).isZero();

        mockMvc.perform(get("/api/v1/orders/{orderId}/milestones/incremental", orderId)
                        .param("afterId", String.valueOf(arrivedMilestoneId))
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andExpect(jsonPath("$.data.orderStatus").value("IN_SERVICE"))
                .andExpect(jsonPath("$.data.latestMilestoneId").value(elderMetMilestoneId))
                .andExpect(jsonPath("$.data.milestones.length()").value(1))
                .andExpect(jsonPath("$.data.milestones[0].id").value(elderMetMilestoneId))
                .andExpect(jsonPath("$.data.milestones[0].milestoneType").value("ELDER_MET"))
                .andExpect(jsonPath("$.data.milestones[0].photoSha256").value(uploadedSha256));

        MvcResult registerItemRes = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", orderId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "MEDICAL_INSURANCE_CARD",
                                "itemName", "杭州市市民医保卡",
                                "description", "透明卡套内含医保卡一张",
                                "handoverPhotoUrl", uploadedUrl,
                                "handoverPhotoSha256", uploadedSha256
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_HANDOVER"))
                .andExpect(jsonPath("$.data.handoverCode").isNotEmpty())
                .andReturn();
        JsonNode itemData = objectMapper.readTree(registerItemRes.getResponse().getContentAsString()).path("data");
        long custodyItemId = itemData.path("id").asLong();
        String handoverCode = itemData.path("handoverCode").asText();
        assertThat(handoverCode).matches("\\d{6}");

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", orderId, custodyItemId)
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", handoverCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"))
                .andExpect(jsonPath("$.data.handoverConfirmedBy").value(family.userId()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ESCORT_FINISHED",
                                "remark", "已完成全部就诊陪护"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.milestoneType").value("ESCORT_FINISHED"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNRETURNED_CUSTODY_ITEMS.getCode()));

        MvcResult chargeRes = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", orderId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "院内加急超声检查加时半小时",
                                "amount", new BigDecimal("50.00"),
                                "evidencePhotoUrl", uploadedUrl
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amount").value(50.00))
                .andReturn();
        long chargeId = objectMapper.readTree(chargeRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", orderId, chargeId)
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewRemark", "核对无误，同意支付"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        MvcResult orderAfterChargeRes = mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode orderAfterCharge = objectMapper.readTree(orderAfterChargeRes.getResponse().getContentAsString()).path("data");
        BigDecimal extraAmount = new BigDecimal(orderAfterCharge.path("extraAmount").asText());
        BigDecimal totalAmount = new BigDecimal(orderAfterCharge.path("totalAmount").asText());
        assertThat(extraAmount).isEqualByComparingTo("50.00");
        assertThat(totalAmount).isEqualByComparingTo(baseAmount.add(new BigDecimal("50.00")));

        MvcResult requestReturnRes = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/request-return", orderId, custodyItemId)
                        .header("Authorization", "Bearer " + winner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "photoUrl", uploadedUrl,
                                "photoSha256", uploadedSha256
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"))
                .andExpect(jsonPath("$.data.returnCode").isNotEmpty())
                .andReturn();
        String returnCode = objectMapper.readTree(requestReturnRes.getResponse().getContentAsString())
                .path("data").path("returnCode").asText();
        assertThat(returnCode).matches("\\d{6}");

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", orderId, custodyItemId)
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", returnCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETURNED"))
                .andExpect(jsonPath("$.data.returnConfirmedBy").value(family.userId()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.completedAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId)
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "score", 5,
                                "comment", "全程履约透明可信，物件交接规范"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ratingScore").value(5));

        MvcResult winnerProfileRes = mockMvc.perform(get("/api/v1/escorts/profile/me")
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completedOrders").value(1))
                .andExpect(jsonPath("$.data.ratingCount").value(1))
                .andReturn();
        JsonNode winnerProfileData = objectMapper.readTree(winnerProfileRes.getResponse().getContentAsString()).path("data");
        assertThat(new BigDecimal(winnerProfileData.path("ratingAvg").asText())).isEqualByComparingTo("5.00");

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain/verify", orderId)
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true))
                .andExpect(jsonPath("$.data.totalBlocks").value(4))
                .andExpect(jsonPath("$.data.brokenSeqNo").doesNotExist());

        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET payload_summary = ? WHERE order_id = ? AND seq_no = 2",
                "TAMPERED_BLOCK_2_SUMMARY",
                orderId
        );

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain/verify", orderId)
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(false))
                .andExpect(jsonPath("$.data.totalBlocks").value(4))
                .andExpect(jsonPath("$.data.brokenSeqNo").value(2));

        long overdueUnreturnedOrderId = createOrderViaHttp(
                family.token(),
                elderId,
                uniqueHospital,
                "神经内科",
                "EXAM_ESCORT",
                LocalDateTime.now().minusHours(6).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", overdueUnreturnedOrderId)
                        .header("Authorization", "Bearer " + loser.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", overdueUnreturnedOrderId)
                        .header("Authorization", "Bearer " + loser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ARRIVED"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", overdueUnreturnedOrderId)
                        .header("Authorization", "Bearer " + loser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ELDER_MET"))))
                .andExpect(status().isOk());
        MvcResult patrolItemRes = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", overdueUnreturnedOrderId)
                        .header("Authorization", "Bearer " + loser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "ID_CARD",
                                "itemName", "老人身份证原件"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode patrolItemData = objectMapper.readTree(patrolItemRes.getResponse().getContentAsString()).path("data");
        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover",
                        overdueUnreturnedOrderId, patrolItemData.path("id").asLong())
                        .header("Authorization", "Bearer " + family.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "handoverCode", patrolItemData.path("handoverCode").asText()
                        ))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", overdueUnreturnedOrderId)
                        .header("Authorization", "Bearer " + loser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ESCORT_FINISHED"))))
                .andExpect(status().isOk());

        long lateArrivalOrderId = createOrderViaHttp(
                family.token(),
                elderId,
                uniqueHospital,
                "呼吸内科",
                "REPORT_PICKUP",
                LocalDateTime.now().minusMinutes(45).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", lateArrivalOrderId)
                        .header("Authorization", "Bearer " + loser.token()))
                .andExpect(status().isOk());

        MvcResult patrol1Res = mockMvc.perform(post("/api/v1/admin/patrol/run")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode patrol1Data = objectMapper.readTree(patrol1Res.getResponse().getContentAsString()).path("data");
        assertThat(patrol1Data.path("lateArrivalCreated").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(patrol1Data.path("unreturnedCustodyCreated").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(patrol1Data.path("totalCreated").asInt()).isGreaterThanOrEqualTo(2);

        mockMvc.perform(post("/api/v1/admin/patrol/run")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lateArrivalCreated").value(0))
                .andExpect(jsonPath("$.data.milestoneStagnantCreated").value(0))
                .andExpect(jsonPath("$.data.unreturnedCustodyCreated").value(0))
                .andExpect(jsonPath("$.data.totalCreated").value(0));

        MvcResult alertsRes = mockMvc.perform(get("/api/v1/admin/alerts")
                        .param("status", "OPEN")
                        .param("page", "1")
                        .param("size", "100")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andReturn();
        List<String> alertKeys = objectMapper.readTree(alertsRes.getResponse().getContentAsString())
                .path("data").path("records").findValuesAsText("alertKey");
        assertThat(alertKeys).contains(
                "UNRETURNED_CUSTODY:" + overdueUnreturnedOrderId,
                "LATE_ARRIVAL:" + lateArrivalOrderId
        );

        MvcResult auditLogsRes = mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("actorUserId", String.valueOf(admin.userId()))
                        .param("page", "1")
                        .param("size", "20")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andReturn();
        List<String> adminActions = objectMapper.readTree(auditLogsRes.getResponse().getContentAsString())
                .path("data").path("records").findValuesAsText("action");
        assertThat(adminActions).contains("ESCORT_PROFILE_AUDIT", "PATROL_RUN");

        MvcResult dashboardRes = mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode dashboard = objectMapper.readTree(dashboardRes.getResponse().getContentAsString()).path("data");
        assertThat(dashboard.path("escortCountsByAuditStatus").path("APPROVED").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(dashboard.path("orderCountsByStatus").path("COMPLETED").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(dashboard.path("openAlertsCount").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(dashboard.path("unreturnedCustodyCount").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(dashboard.path("hospitalOrderCounts").findValuesAsText("hospitalName")).contains(uniqueHospital);

        auditEscortProfile(admin.token(), winnerProfileId, "BLACKLISTED", "E2E风控违规立即拉黑");

        mockMvc.perform(get("/api/v1/orders/hall")
                        .header("Authorization", "Bearer " + winner.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ESCORT_BLACKLISTED.getCode()));
    }

    private void assertHallShowsOrderWithoutRawPhone(
            String escortToken,
            long orderId,
            String rawElderPhone,
            String rawEmergencyPhone
    ) throws Exception {
        MvcResult hallRes = mockMvc.perform(get("/api/v1/orders/hall")
                        .param("page", "1")
                        .param("size", "100")
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String rawBody = hallRes.getResponse().getContentAsString();
        assertThat(rawBody).doesNotContain(rawElderPhone);
        assertThat(rawBody).doesNotContain(rawEmergencyPhone);

        JsonNode records = objectMapper.readTree(rawBody).path("data").path("records");
        JsonNode found = null;
        for (JsonNode item : records) {
            if (item.path("orderId").asLong() == orderId) {
                found = item;
                break;
            }
        }
        assertThat(found).isNotNull();
        assertThat(found.path("elderPhoneMasked").asText()).isEqualTo("138****1122");
        assertThat(found.has("elderPhone")).isFalse();
        assertThat(found.has("emergencyContactPhone")).isFalse();
    }

    private GrabOutcome[] executeConcurrentGrabs(
            long orderId,
            Account escort1,
            long profile1Id,
            Account escort2,
            long profile2Id
    ) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<GrabOutcome> f1 = pool.submit(() -> performGrab(orderId, escort1, profile1Id, ready, start));
            Future<GrabOutcome> f2 = pool.submit(() -> performGrab(orderId, escort2, profile2Id, ready, start));
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return new GrabOutcome[]{f1.get(15, TimeUnit.SECONDS), f2.get(15, TimeUnit.SECONDS)};
        } finally {
            pool.shutdownNow();
        }
    }

    private GrabOutcome performGrab(
            long orderId,
            Account escort,
            long profileId,
            CountDownLatch ready,
            CountDownLatch start
    ) throws Exception {
        ready.countDown();
        assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
        MvcResult result = mockMvc.perform(post("/api/v1/orders/{orderId}/grab", orderId)
                        .header("Authorization", "Bearer " + escort.token()))
                .andReturn();
        int httpStatus = result.getResponse().getStatus();
        int bizCode = objectMapper.readTree(result.getResponse().getContentAsString()).path("code").asInt();
        return new GrabOutcome(escort, profileId, httpStatus, bizCode);
    }

    private Account registerAccount(String username, String displayName, UserRole role) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026",
                                "displayName", displayName,
                                "phone", "13800130099",
                                "role", role.name()
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode data = objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
        return new Account(
                data.path("user").path("userId").asLong(),
                username,
                data.path("accessToken").asText()
        );
    }

    private Account createAdminAndLogin(String username) throws Exception {
        UserEntity admin = new UserEntity();
        admin.setUsername(username);
        admin.setPasswordHash(passwordEncoder.encode("Silver@2026"));
        admin.setDisplayName("平台风控管理员");
        admin.setRole(UserRole.ADMIN);
        admin.setEnabled(true);
        admin.setCreatedAt(LocalDateTime.now());
        admin.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(admin);

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        String token = objectMapper.readTree(loginRes.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();
        return new Account(admin.getId(), username, token);
    }

    private long submitEscortProfile(String token, String realName, String idCardNo, String certNo) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/escorts/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "realName", realName,
                                "idCardNo", idCardNo,
                                "certificateNo", certNo,
                                "certificatePhotoUrl", "/api/v1/files/demo-cert.png",
                                "serviceArea", "杭州市上城区/西湖区"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value("PENDING"))
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    private void auditEscortProfile(String adminToken, long profileId, String auditStatus, String remark) throws Exception {
        mockMvc.perform(post("/api/v1/admin/escorts/{profileId}/audit", profileId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "auditStatus", auditStatus,
                                "auditRemark", remark
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.auditStatus").value(auditStatus));
    }

    private long createOrderViaHttp(
            String familyToken,
            long elderId,
            String hospitalName,
            String departmentName,
            String packageType,
            LocalDateTime appointmentTime
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", elderId,
                                "hospitalName", hospitalName,
                                "hospitalCampus", "主院区",
                                "departmentName", departmentName,
                                "packageType", packageType,
                                "appointmentTime", appointmentTime.toString(),
                                "serviceNote", "巡检测试订单"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("orderId").asLong();
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private record Account(Long userId, String username, String token) {
    }

    private record GrabOutcome(Account escort, long profileId, int httpStatus, int bizCode) {
    }
}
