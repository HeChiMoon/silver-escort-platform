package com.silverescort.charge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.JwtTokenProvider;
import com.silverescort.charge.dto.CreateExtraChargeRequest;
import com.silverescort.charge.dto.ExtraChargeResponse;
import com.silverescort.charge.dto.ReviewExtraChargeRequest;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.OrderExtraChargeEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.ExtraChargeStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.OrderExtraChargeMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.order.OrderProgressSseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ExtraChargeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExtraChargeService extraChargeService;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private EscortProfileMapper escortProfileMapper;

    @Autowired
    private ElderProfileMapper elderProfileMapper;

    @Autowired
    private EscortOrderMapper escortOrderMapper;

    @Autowired
    private OrderExtraChargeMapper orderExtraChargeMapper;

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private OrderProgressSseService orderProgressSseService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldApproveExtraChargesAndUpdateOrderTotalsAccurately() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE, new BigDecimal("199.00"));

        MvcResult createResult1 = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "临时增加超声检查陪同超时1小时",
                                "amount", new BigDecimal("80.50"),
                                "evidencePhotoUrl", "/api/v1/files/receipt-1.jpg"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.amount").value(80.50))
                .andReturn();

        long chargeId1 = extractDataId(createResult1);

        mockMvc.perform(get("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(chargeId1));

        mockMvc.perform(get("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId1)
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewRemark", "核实无误，同意支付"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.reviewedBy").value(f.family.getId()))
                .andExpect(jsonPath("$.data.reviewRemark").value("核实无误，同意支付"));

        EscortOrderEntity afterFirst = escortOrderMapper.selectById(f.order.getId());
        assertThat(afterFirst.getBaseAmount()).isEqualByComparingTo("199.00");
        assertThat(afterFirst.getExtraAmount()).isEqualByComparingTo("80.50");
        assertThat(afterFirst.getTotalAmount()).isEqualByComparingTo("279.50");

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId1)
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        EscortOrderEntity afterDuplicate = escortOrderMapper.selectById(f.order.getId());
        assertThat(afterDuplicate.getExtraAmount()).isEqualByComparingTo("80.50");
        assertThat(afterDuplicate.getTotalAmount()).isEqualByComparingTo("279.50");

        MvcResult createResult2 = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "院内轮椅租赁押金垫付",
                                "amount", new BigDecimal("50.00")
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long chargeId2 = extractDataId(createResult2);

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId2)
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        EscortOrderEntity afterSecond = escortOrderMapper.selectById(f.order.getId());
        assertThat(afterSecond.getExtraAmount()).isEqualByComparingTo("130.50");
        assertThat(afterSecond.getTotalAmount()).isEqualByComparingTo("329.50");

        Long auditCount = auditLogMapper.selectCount(
                new LambdaQueryWrapper<AuditLogEntity>()
                        .eq(AuditLogEntity::getResourceType, "ORDER_EXTRA_CHARGE")
                        .in(AuditLogEntity::getResourceId, List.of(String.valueOf(chargeId1), String.valueOf(chargeId2)))
        );
        assertThat(auditCount).isEqualTo(4L);
    }

    @Test
    void shouldAllowExactlyOneConcurrentApprovalAndIncrementOrderAmountOnce() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE, new BigDecimal("369.00"));
        ExtraChargeResponse created = extraChargeService.createCharge(
                f.order.getId(),
                new CreateExtraChargeRequest("并发审批压测增项", new BigDecimal("120.00"), null),
                toAuthUser(f.escort)
        );

        int threads = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger(0);
        AtomicInteger conflictFailed = new AtomicInteger(0);
        List<Future<?>> futures = new ArrayList<>();

        AuthUser familyUser = toAuthUser(f.family);
        for (int i = 0; i < threads; i++) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    extraChargeService.approveCharge(
                            f.order.getId(),
                            created.id(),
                            new ReviewExtraChargeRequest("并发同意"),
                            familyUser
                    );
                    succeeded.incrementAndGet();
                } catch (BizException ex) {
                    if (ex.getErrorCode() == ErrorCode.CONFLICT) {
                        conflictFailed.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<?> future : futures) {
            future.get(10, TimeUnit.SECONDS);
        }
        executor.shutdownNow();

        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(conflictFailed.get()).isEqualTo(threads - 1);

        OrderExtraChargeEntity charge = orderExtraChargeMapper.selectById(created.id());
        assertThat(charge.getStatus()).isEqualTo(ExtraChargeStatus.APPROVED);
        assertThat(charge.getVersion()).isEqualTo(1);

        EscortOrderEntity order = escortOrderMapper.selectById(f.order.getId());
        assertThat(order.getExtraAmount()).isEqualByComparingTo("120.00");
        assertThat(order.getTotalAmount()).isEqualByComparingTo("489.00");
    }

    @Test
    void shouldRejectChargeWithoutChangingOrderAmountsAndValidateStatusesAndAmounts() throws Exception {
        TestFixture f = createFixture(OrderStatus.ARRIVED, new BigDecimal("159.00"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "金额为零测试",
                                "amount", new BigDecimal("0.00")
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "超过上限金额",
                                "amount", new BigDecimal("5000.01")
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "   ",
                                "amount", new BigDecimal("30.00")
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        MvcResult created = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "额外打车费",
                                "amount", new BigDecimal("45.00")
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long chargeId = extractDataId(created);

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/reject", f.order.getId(), chargeId)
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reviewRemark", "未提前协商"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.reviewRemark").value("未提前协商"));

        EscortOrderEntity unchanged = escortOrderMapper.selectById(f.order.getId());
        assertThat(unchanged.getExtraAmount()).isEqualByComparingTo("0.00");
        assertThat(unchanged.getTotalAmount()).isEqualByComparingTo("159.00");

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId)
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        TestFixture completedFixture = createFixture(OrderStatus.COMPLETED, new BigDecimal("99.00"));
        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", completedFixture.order.getId())
                        .header("Authorization", "Bearer " + completedFixture.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "已完成订单不可加价",
                                "amount", new BigDecimal("20.00")
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        TestFixture cancelledFixture = createFixture(OrderStatus.CANCELLED, new BigDecimal("99.00"));
        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", cancelledFixture.order.getId())
                        .header("Authorization", "Bearer " + cancelledFixture.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "已取消订单不可加价",
                                "amount", new BigDecimal("20.00")
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));
    }

    @Test
    void shouldBlockCrossFamilyAndUnassignedEscortIdor() throws Exception {
        TestFixture f = createFixture(OrderStatus.ACCEPTED, new BigDecimal("199.00"));

        MvcResult created = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "院内加急检查陪同",
                                "amount", new BigDecimal("60.00")
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long chargeId = extractDataId(created);

        mockMvc.perform(get("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId)
                        .header("Authorization", "Bearer " + f.otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/reject", f.order.getId(), chargeId)
                        .header("Authorization", "Bearer " + f.otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve", f.order.getId(), chargeId)
                        .header("Authorization", "Bearer " + f.escortToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherEscortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "越权提交",
                                "amount", new BigDecimal("30.00")
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "家属不能提交增项",
                                "amount", new BigDecimal("30.00")
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    void shouldRejectApproveChargeWhenOrderIsCancelledOrCompletedAndRollbackCleanly() throws Exception {
        TestFixture cancelledFixture = createFixture(OrderStatus.ACCEPTED, new BigDecimal("199.00"));
        MvcResult createdForCancel = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", cancelledFixture.order.getId())
                        .header("Authorization", "Bearer " + cancelledFixture.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "取消前申请的增项",
                                "amount", new BigDecimal("75.00")
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long cancelChargeId = extractDataId(createdForCancel);

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", cancelledFixture.order.getId())
                        .header("Authorization", "Bearer " + cancelledFixture.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "临时取消就诊"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve",
                        cancelledFixture.order.getId(), cancelChargeId)
                        .header("Authorization", "Bearer " + cancelledFixture.familyToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        OrderExtraChargeEntity chargeAfterCancelAttempt = orderExtraChargeMapper.selectById(cancelChargeId);
        assertThat(chargeAfterCancelAttempt.getStatus()).isEqualTo(ExtraChargeStatus.PENDING);
        assertThat(chargeAfterCancelAttempt.getVersion()).isEqualTo(0);
        assertThat(chargeAfterCancelAttempt.getReviewedBy()).isNull();

        EscortOrderEntity orderAfterCancelAttempt = escortOrderMapper.selectById(cancelledFixture.order.getId());
        assertThat(orderAfterCancelAttempt.getExtraAmount()).isEqualByComparingTo("0.00");
        assertThat(orderAfterCancelAttempt.getTotalAmount()).isEqualByComparingTo("199.00");

        TestFixture completedFixture = createFixture(OrderStatus.IN_SERVICE, new BigDecimal("299.00"));
        MvcResult createdForComplete = mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges", completedFixture.order.getId())
                        .header("Authorization", "Bearer " + completedFixture.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "reason", "结单前申请的增项",
                                "amount", new BigDecimal("60.00")
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long completeChargeId = extractDataId(createdForComplete);

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", completedFixture.order.getId())
                        .header("Authorization", "Bearer " + completedFixture.escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/extra-charges/{chargeId}/approve",
                        completedFixture.order.getId(), completeChargeId)
                        .header("Authorization", "Bearer " + completedFixture.familyToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        OrderExtraChargeEntity chargeAfterCompleteAttempt = orderExtraChargeMapper.selectById(completeChargeId);
        assertThat(chargeAfterCompleteAttempt.getStatus()).isEqualTo(ExtraChargeStatus.PENDING);
        assertThat(chargeAfterCompleteAttempt.getVersion()).isEqualTo(0);

        EscortOrderEntity orderAfterCompleteAttempt = escortOrderMapper.selectById(completedFixture.order.getId());
        assertThat(orderAfterCompleteAttempt.getExtraAmount()).isEqualByComparingTo("0.00");
        assertThat(orderAfterCompleteAttempt.getTotalAmount()).isEqualByComparingTo("299.00");
    }

    @Test
    void shouldNotEmitSseEventsWhenExtraChargeTransactionRollsBack() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE, new BigDecimal("199.00"));

        MvcResult sseInit = mockMvc.perform(get("/api/v1/orders/{orderId}/stream", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(orderProgressSseService.activeSubscriberCount(f.order.getId())).isEqualTo(1);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            extraChargeService.createCharge(
                    f.order.getId(),
                    new CreateExtraChargeRequest("将回滚的增项", new BigDecimal("40.00"), null),
                    toAuthUser(f.escort)
            );
            throw new IllegalStateException("force-rollback-for-sse-test");
        })).isInstanceOf(IllegalStateException.class);

        Long persistedCharges = orderExtraChargeMapper.selectCount(
                new LambdaQueryWrapper<OrderExtraChargeEntity>().eq(OrderExtraChargeEntity::getOrderId, f.order.getId())
        );
        assertThat(persistedCharges).isZero();

        orderProgressSseService.completeEmitters(f.order.getId());
        MvcResult sseCompleted = mockMvc.perform(asyncDispatch(sseInit))
                .andExpect(status().isOk())
                .andReturn();
        String sseBody = sseCompleted.getResponse().getContentAsString();
        assertThat(sseBody).contains("event:ORDER_SNAPSHOT");
        assertThat(sseBody).doesNotContain("EXTRA_CHARGE_EVENT");

        MvcResult sseInitCommit = mockMvc.perform(get("/api/v1/orders/{orderId}/stream", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(request().asyncStarted())
                .andReturn();

        extraChargeService.createCharge(
                f.order.getId(),
                new CreateExtraChargeRequest("成功提交的增项", new BigDecimal("40.00"), null),
                toAuthUser(f.escort)
        );

        orderProgressSseService.completeEmitters(f.order.getId());
        MvcResult sseCompletedCommit = mockMvc.perform(asyncDispatch(sseInitCommit))
                .andExpect(status().isOk())
                .andReturn();
        String committedBody = sseCompletedCommit.getResponse().getContentAsString();
        assertThat(committedBody).contains("event:ORDER_SNAPSHOT");
        assertThat(committedBody).contains("event:EXTRA_CHARGE_EVENT");
        assertThat(committedBody.indexOf("event:ORDER_SNAPSHOT"))
                .isLessThan(committedBody.indexOf("event:EXTRA_CHARGE_EVENT"));
    }

    private long extractDataId(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        return root.path("data").path("id").asLong();
    }

    private TestFixture createFixture(OrderStatus orderStatus, BigDecimal baseAmount) {
        UserEntity family = insertUser("chg_fam_" + shortId(), UserRole.FAMILY);
        UserEntity otherFamily = insertUser("chg_fam2_" + shortId(), UserRole.FAMILY);
        UserEntity escort = insertUser("chg_esc_" + shortId(), UserRole.ESCORT);
        UserEntity otherEscort = insertUser("chg_esc2_" + shortId(), UserRole.ESCORT);
        UserEntity admin = insertUser("chg_adm_" + shortId(), UserRole.ADMIN);

        insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(otherEscort.getId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(family.getId());
        elder.setName("张大伯");
        elder.setAge(77);
        elder.setPhone("13800138900");
        elder.setPhoneMasked("138****8900");
        elder.setEmergencyContactName("张女士");
        elder.setEmergencyContactPhone("13900139900");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(family.getId());
        order.setElderId(elder.getId());
        order.setEscortUserId(escort.getId());
        order.setHospitalName("浙大二院解放路院区");
        order.setDepartmentName("骨科");
        order.setPackageType(PackageType.HALF_DAY);
        order.setAppointmentTime(LocalDateTime.now().plusHours(2));
        order.setBaseAmount(baseAmount);
        order.setExtraAmount(BigDecimal.ZERO.setScale(2));
        order.setTotalAmount(baseAmount);
        order.setStatus(orderStatus);
        order.setVersion(0);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        escortOrderMapper.insert(order);

        return new TestFixture(
                family,
                escort,
                order,
                jwtTokenProvider.generateToken(family),
                jwtTokenProvider.generateToken(otherFamily),
                jwtTokenProvider.generateToken(escort),
                jwtTokenProvider.generateToken(otherEscort),
                jwtTokenProvider.generateToken(admin)
        );
    }

    private UserEntity insertUser(String username, UserRole role) {
        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode("Silver@2026"));
        user.setDisplayName(username);
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    private void insertEscortProfile(Long userId, EscortAuditStatus status) {
        EscortProfileEntity profile = new EscortProfileEntity();
        profile.setUserId(userId);
        profile.setRealName("陪诊员");
        profile.setIdCardMasked("330102********1234");
        profile.setCertificateNo("HZ-CHG-" + shortId());
        profile.setServiceArea("杭州市拱墅区");
        profile.setAuditStatus(status);
        profile.setCompletedOrders(0);
        profile.setRatingAvg(new BigDecimal("5.00"));
        profile.setRatingCount(0);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        escortProfileMapper.insert(profile);
    }

    private AuthUser toAuthUser(UserEntity user) {
        return new AuthUser(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getRole(),
                Boolean.TRUE.equals(user.getEnabled())
        );
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private record TestFixture(
            UserEntity family,
            UserEntity escort,
            EscortOrderEntity order,
            String familyToken,
            String otherFamilyToken,
            String escortToken,
            String otherEscortToken,
            String adminToken
    ) {
    }
}
