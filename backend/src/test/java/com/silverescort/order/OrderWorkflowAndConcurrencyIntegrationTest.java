package com.silverescort.order;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.JwtTokenProvider;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.MilestoneType;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.order.dto.OrderDetailResponse;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OrderWorkflowAndConcurrencyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private EscortProfileMapper escortProfileMapper;

    @Autowired
    private ElderProfileMapper elderProfileMapper;

    @Autowired
    private EscortOrderMapper escortOrderMapper;

    @Autowired
    private CustodyItemMapper custodyItemMapper;

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private OrderService orderService;

    @Autowired
    private OrderProgressSseService orderProgressSseService;

    @Test
    void shouldSupportIdempotentOrderCreationAndEnforceElderOwnership() throws Exception {
        UserEntity familyA = insertUser("ord_fam_a_" + shortId(), UserRole.FAMILY);
        UserEntity familyB = insertUser("ord_fam_b_" + shortId(), UserRole.FAMILY);
        UserEntity escort = insertUser("ord_esc_" + shortId(), UserRole.ESCORT);
        insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elderA = insertElder(familyA.getId(), "钱爷爷", "13811112222", "13911113333");
        String tokenA = jwtTokenProvider.generateToken(familyA);
        String tokenB = jwtTokenProvider.generateToken(familyB);
        String tokenEscort = jwtTokenProvider.generateToken(escort);

        String idemKey = "idem-order-" + shortId();
        LocalDateTime appointment = LocalDateTime.now().plusDays(1).withNano(0);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("elderId", elderA.getId());
        payload.put("hospitalName", "浙大一院庆春院区");
        payload.put("hospitalCampus", "庆春院区");
        payload.put("departmentName", "心血管内科");
        payload.put("packageType", "HALF_DAY");
        payload.put("appointmentTime", appointment.toString());
        payload.put("serviceNote", "需提前借用轮椅");

        MvcResult firstCreate = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.baseAmount").value(199.00))
                .andExpect(jsonPath("$.data.extraAmount").value(0.00))
                .andExpect(jsonPath("$.data.totalAmount").value(199.00))
                .andExpect(jsonPath("$.data.elderPhone").value("13811112222"))
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(firstCreate.getResponse().getContentAsString()).path("data");
        long orderId = firstJson.path("orderId").asLong();
        String orderNo = firstJson.path("orderNo").asText();
        assertThat(orderNo).startsWith("SEP");

        long countAfterFirst = escortOrderMapper.selectCount(
                new LambdaQueryWrapper<EscortOrderEntity>().eq(EscortOrderEntity::getFamilyUserId, familyA.getId())
        );
        assertThat(countAfterFirst).isEqualTo(1L);

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andExpect(jsonPath("$.data.orderNo").value(orderNo));

        long countAfterReplay = escortOrderMapper.selectCount(
                new LambdaQueryWrapper<EscortOrderEntity>().eq(EscortOrderEntity::getFamilyUserId, familyA.getId())
        );
        assertThat(countAfterReplay).isEqualTo(1L);

        Map<String, Object> mismatchedPayload = new LinkedHashMap<>(payload);
        mismatchedPayload.put("packageType", "FULL_DAY");
        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + tokenA)
                        .header("Idempotency-Key", idemKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mismatchedPayload)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.IDEMPOTENCY_CONFLICT.getCode()));

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + tokenEscort)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));
    }

    @Test
    void shouldMaskPhoneInOrderHallAndBlockUnapprovedOrBlacklistedEscorts() throws Exception {
        UserEntity family = insertUser("hall_fam_" + shortId(), UserRole.FAMILY);
        UserEntity escortApproved = insertUser("hall_esc_ok_" + shortId(), UserRole.ESCORT);
        UserEntity escortPending = insertUser("hall_esc_pend_" + shortId(), UserRole.ESCORT);
        UserEntity escortRejected = insertUser("hall_esc_rej_" + shortId(), UserRole.ESCORT);
        UserEntity escortBlacklisted = insertUser("hall_esc_blk_" + shortId(), UserRole.ESCORT);

        insertEscortProfile(escortApproved.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(escortPending.getId(), EscortAuditStatus.PENDING);
        insertEscortProfile(escortRejected.getId(), EscortAuditStatus.REJECTED);
        insertEscortProfile(escortBlacklisted.getId(), EscortAuditStatus.BLACKLISTED);

        String rawElderPhone = "13888881234";
        String rawEmergencyPhone = "13999995678";
        ElderProfileEntity elder = insertElder(family.getId(), "孙奶奶", rawElderPhone, rawEmergencyPhone);

        String famToken = jwtTokenProvider.generateToken(family);
        long orderId = createOrderViaHttp(
                famToken,
                elder.getId(),
                "邵逸夫医院庆春院区",
                "呼吸与危重症医学科",
                PackageType.EXAM_ESCORT,
                LocalDateTime.now().plusHours(4).withNano(0)
        );

        mockMvc.perform(get("/api/v1/orders/hall")
                        .header("Authorization", "Bearer " + jwtTokenProvider.generateToken(escortPending)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ESCORT_NOT_APPROVED.getCode()));

        mockMvc.perform(get("/api/v1/orders/hall")
                        .header("Authorization", "Bearer " + jwtTokenProvider.generateToken(escortRejected)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ESCORT_NOT_APPROVED.getCode()));

        mockMvc.perform(get("/api/v1/orders/hall")
                        .header("Authorization", "Bearer " + jwtTokenProvider.generateToken(escortBlacklisted)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ESCORT_BLACKLISTED.getCode()));

        mockMvc.perform(get("/api/v1/orders/hall")
                        .header("Authorization", "Bearer " + famToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        MvcResult hallResult = mockMvc.perform(get("/api/v1/orders/hall")
                        .param("page", "1")
                        .param("size", "50")
                        .header("Authorization", "Bearer " + jwtTokenProvider.generateToken(escortApproved)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();

        String rawBody = hallResult.getResponse().getContentAsString();
        assertThat(rawBody).doesNotContain(rawElderPhone);
        assertThat(rawBody).doesNotContain(rawEmergencyPhone);

        JsonNode records = objectMapper.readTree(rawBody).path("data").path("records");
        JsonNode matched = null;
        for (JsonNode item : records) {
            if (item.path("orderId").asLong() == orderId) {
                matched = item;
                break;
            }
        }
        assertThat(matched).isNotNull();
        assertThat(matched.path("elderPhoneMasked").asText()).isEqualTo("138****1234");
        assertThat(matched.path("elderAge").asInt()).isEqualTo(77);
        assertThat(matched.path("careTags").asText()).isEqualTo("轮椅协助,听力偏弱");
        assertThat(matched.path("hospitalName").asText()).isEqualTo("邵逸夫医院庆春院区");
        assertThat(matched.path("packageType").asText()).isEqualTo("EXAM_ESCORT");
        assertThat(matched.path("version").asInt()).isEqualTo(0);
        assertThat(matched.has("elderPhone")).isFalse();
        assertThat(matched.has("emergencyContactPhone")).isFalse();
    }

    @Test
    void shouldAllowOnlyOneWinnerUnderTenThreadConcurrentOrderGrab() throws Exception {
        UserEntity family = insertUser("race_fam_" + shortId(), UserRole.FAMILY);
        ElderProfileEntity elder = insertElder(family.getId(), "李大爷", "13712345678", "13612345678");
        long orderId = createOrderViaHttp(
                jwtTokenProvider.generateToken(family),
                elder.getId(),
                "浙大二院解放路院区",
                "骨科",
                PackageType.FULL_DAY,
                LocalDateTime.now().plusHours(5).withNano(0)
        );

        int threads = 10;
        List<AuthUser> escorts = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            UserEntity escort = insertUser("race_esc_" + i + "_" + shortId(), UserRole.ESCORT);
            insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);
            escorts.add(toAuthUser(escort));
        }

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch readyLatch = new CountDownLatch(threads);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger conflictCount = new AtomicInteger(0);
        AtomicReference<Long> winnerUserId = new AtomicReference<>();
        List<Throwable> unexpectedErrors = new CopyOnWriteArrayList<>();

        List<Future<?>> futures = new ArrayList<>();
        for (AuthUser escortUser : escorts) {
            futures.add(pool.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await(10, TimeUnit.SECONDS);
                    OrderDetailResponse grabbed = orderService.grabOrder(orderId, escortUser);
                    if (grabbed != null && grabbed.status() == OrderStatus.ACCEPTED) {
                        successCount.incrementAndGet();
                        winnerUserId.set(escortUser.userId());
                    }
                } catch (BizException ex) {
                    if (ex.getErrorCode() == ErrorCode.ORDER_ALREADY_TAKEN) {
                        conflictCount.incrementAndGet();
                    } else {
                        unexpectedErrors.add(ex);
                    }
                } catch (Throwable t) {
                    unexpectedErrors.add(t);
                }
            }));
        }

        assertThat(readyLatch.await(10, TimeUnit.SECONDS)).isTrue();
        startLatch.countDown();
        for (Future<?> future : futures) {
            future.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        assertThat(unexpectedErrors).isEmpty();
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(conflictCount.get()).isEqualTo(threads - 1);
        assertThat(winnerUserId.get()).isNotNull();

        EscortOrderEntity persisted = escortOrderMapper.selectById(orderId);
        assertThat(persisted.getStatus()).isEqualTo(OrderStatus.ACCEPTED);
        assertThat(persisted.getEscortUserId()).isEqualTo(winnerUserId.get());
        assertThat(persisted.getAcceptedAt()).isNotNull();
        assertThat(persisted.getVersion()).isEqualTo(1);

        UserEntity lateEscort = insertUser("race_late_" + shortId(), UserRole.ESCORT);
        insertEscortProfile(lateEscort.getId(), EscortAuditStatus.APPROVED);
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", orderId)
                        .header("Authorization", "Bearer " + jwtTokenProvider.generateToken(lateEscort)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.ORDER_ALREADY_TAKEN.getCode()));
    }

    @Test
    void shouldEnforceIdorMilestonesIncrementalPollingSseCustodyGuardAndAccurateRating() throws Exception {
        UserEntity familyOwner = insertUser("flow_fam_" + shortId(), UserRole.FAMILY);
        UserEntity otherFamily = insertUser("flow_fam_other_" + shortId(), UserRole.FAMILY);
        UserEntity escort = insertUser("flow_esc_" + shortId(), UserRole.ESCORT);
        UserEntity otherEscort = insertUser("flow_esc_other_" + shortId(), UserRole.ESCORT);
        UserEntity admin = insertUser("flow_adm_" + shortId(), UserRole.ADMIN);

        insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(otherEscort.getId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elder = insertElder(familyOwner.getId(), "赵奶奶", "13866667777", "13966668888");
        String familyToken = jwtTokenProvider.generateToken(familyOwner);
        String otherFamilyToken = jwtTokenProvider.generateToken(otherFamily);
        String escortToken = jwtTokenProvider.generateToken(escort);
        String otherEscortToken = jwtTokenProvider.generateToken(otherEscort);
        String adminToken = jwtTokenProvider.generateToken(admin);

        long orderId = createOrderViaHttp(
                familyToken,
                elder.getId(),
                "浙江省人民医院朝晖院区",
                "老年医学科",
                PackageType.HALF_DAY,
                LocalDateTime.now().plusHours(3).withNano(0)
        );

        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", orderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.data.escortUserId").value(escort.getId()))
                .andExpect(jsonPath("$.data.elderPhone").value("13866667777"))
                .andExpect(jsonPath("$.data.emergencyContactPhone").value("13966668888"));

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + otherEscortToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/orders/{orderId}/milestones/incremental", orderId)
                        .header("Authorization", "Bearer " + otherFamilyToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + otherEscortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ARRIVED"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/orders/{orderId}", orderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId));

        mockMvc.perform(get("/api/v1/orders")
                        .param("status", "ACCEPTED")
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(get("/api/v1/orders")
                        .param("status", "ACCEPTED")
                        .header("Authorization", "Bearer " + otherFamilyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mockMvc.perform(get("/api/v1/orders")
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ELDER_MET"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        MvcResult sseInit = mockMvc.perform(get("/api/v1/orders/{orderId}/stream", orderId)
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(orderProgressSseService.activeSubscriberCount(orderId)).isEqualTo(1);

        MvcResult arrivedRes = mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ARRIVED",
                                "photoUrl", "/api/v1/files/arrived.jpg",
                                "photoSha256", HashUtils.sha256Hex("arrived"),
                                "remark", "已抵达门诊一楼签到"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.milestoneType").value("ARRIVED"))
                .andReturn();
        long arrivedId = objectMapper.readTree(arrivedRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        orderProgressSseService.completeEmitters(orderId);
        MvcResult sseCompleted = mockMvc.perform(asyncDispatch(sseInit))
                .andExpect(status().isOk())
                .andReturn();
        String sseBody = sseCompleted.getResponse().getContentAsString();
        assertThat(sseBody).contains("event:ORDER_SNAPSHOT");
        assertThat(sseBody).contains("event:MILESTONE_RECORDED");
        assertThat(orderProgressSseService.activeSubscriberCount(orderId)).isEqualTo(0);

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ARRIVED"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "REGISTERED"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        MvcResult elderMetRes = mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ELDER_MET",
                                "remark", "已在医院东门接到老人"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.milestoneType").value("ELDER_MET"))
                .andReturn();
        long elderMetId = objectMapper.readTree(elderMetRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "REGISTERED",
                                "remark", "完成挂号取号"
                        ))))
                .andExpect(status().isOk());

        MvcResult finishMilestoneRes = mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "milestoneType", "ESCORT_FINISHED",
                                "remark", "陪诊全部完成"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        long finishMilestoneId = objectMapper.readTree(finishMilestoneRes.getResponse().getContentAsString())
                .path("data").path("id").asLong();

        mockMvc.perform(get("/api/v1/orders/{orderId}/milestones/incremental", orderId)
                        .param("afterId", String.valueOf(elderMetId))
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orderId").value(orderId))
                .andExpect(jsonPath("$.data.orderStatus").value("IN_SERVICE"))
                .andExpect(jsonPath("$.data.latestMilestoneId").value(finishMilestoneId))
                .andExpect(jsonPath("$.data.hasMore").value(false))
                .andExpect(jsonPath("$.data.milestones.length()").value(2))
                .andExpect(jsonPath("$.data.milestones[0].milestoneType").value("REGISTERED"))
                .andExpect(jsonPath("$.data.milestones[1].milestoneType").value("ESCORT_FINISHED"));

        assertThat(arrivedId).isLessThan(elderMetId);

        mockMvc.perform(get("/api/v1/orders/{orderId}/milestones/incremental", orderId)
                        .param("afterId", String.valueOf(finishMilestoneId))
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.latestMilestoneId").value(finishMilestoneId))
                .andExpect(jsonPath("$.data.milestones.length()").value(0));

        CustodyItemEntity custodyItem = insertCustodyItem(orderId, CustodyItemStatus.IN_CUSTODY);

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNRETURNED_CUSTODY_ITEMS.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNRETURNED_CUSTODY_ITEMS.getCode()));

        custodyItem.setStatus(CustodyItemStatus.RETURNED);
        custodyItemMapper.updateById(custodyItem);

        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.completedAt").isNotEmpty());

        EscortProfileEntity profileAfterFirstComplete = findEscortProfile(escort.getId());
        assertThat(profileAfterFirstComplete.getCompletedOrders()).isEqualTo(1);

        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId)
                        .header("Authorization", "Bearer " + otherFamilyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("score", 5, "comment", "越权评价"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("score", 4, "comment", "准时且细心"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ratingScore").value(4))
                .andExpect(jsonPath("$.data.ratingComment").value("准时且细心"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("score", 5, "comment", "重复评价"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        EscortProfileEntity profileAfterRate1 = findEscortProfile(escort.getId());
        assertThat(profileAfterRate1.getRatingCount()).isEqualTo(1);
        assertThat(profileAfterRate1.getRatingAvg()).isEqualByComparingTo(new BigDecimal("4.00"));

        long orderId2 = createAndCompleteOrder(familyToken, escortToken, elder.getId());
        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId2)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("score", 5, "comment", "非常满意"))))
                .andExpect(status().isOk());

        EscortProfileEntity profileAfterRate2 = findEscortProfile(escort.getId());
        assertThat(profileAfterRate2.getCompletedOrders()).isEqualTo(2);
        assertThat(profileAfterRate2.getRatingCount()).isEqualTo(2);
        assertThat(profileAfterRate2.getRatingAvg()).isEqualByComparingTo(new BigDecimal("4.50"));

        long orderId3 = createAndCompleteOrder(familyToken, escortToken, elder.getId());
        mockMvc.perform(post("/api/v1/orders/{orderId}/rate", orderId3)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("score", 4, "comment", "整体不错"))))
                .andExpect(status().isOk());

        EscortProfileEntity profileAfterRate3 = findEscortProfile(escort.getId());
        assertThat(profileAfterRate3.getCompletedOrders()).isEqualTo(3);
        assertThat(profileAfterRate3.getRatingCount()).isEqualTo(3);
        assertThat(profileAfterRate3.getRatingAvg()).isEqualByComparingTo(new BigDecimal("4.33"));
    }

    @Test
    void shouldHandleCancellationDisputeAndAdminArbitrationWithCustodyGuardAndForceClose() throws Exception {
        UserEntity family = insertUser("disp_fam_" + shortId(), UserRole.FAMILY);
        UserEntity escort = insertUser("disp_esc_" + shortId(), UserRole.ESCORT);
        UserEntity admin = insertUser("disp_adm_" + shortId(), UserRole.ADMIN);
        insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elder = insertElder(family.getId(), "周大爷", "13511112222", "13511113333");
        String familyToken = jwtTokenProvider.generateToken(family);
        String escortToken = jwtTokenProvider.generateToken(escort);
        String adminToken = jwtTokenProvider.generateToken(admin);

        long cancelOrderId = createOrderViaHttp(
                familyToken,
                elder.getId(),
                "浙大一院庆春院区",
                "内分泌科",
                PackageType.REPORT_PICKUP,
                LocalDateTime.now().plusHours(6).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", cancelOrderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "临时改期"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelReason").value("临时改期"));

        long disputeCompleteOrderId = createOrderViaHttp(
                familyToken,
                elder.getId(),
                "浙大二院解放路院区",
                "神经内科",
                PackageType.HALF_DAY,
                LocalDateTime.now().plusHours(7).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ARRIVED"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ELDER_MET"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "服务中不可直接取消"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/dispute", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "等待时间存在争议"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISPUTED"))
                .andExpect(jsonPath("$.data.disputeReason").value("等待时间存在争议"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/cancel", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));

        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/arbitrate", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "COMPLETED",
                                "resolution", "家属无权仲裁"
                        ))))
                .andExpect(status().isForbidden());

        insertCustodyItem(disputeCompleteOrderId, CustodyItemStatus.IN_CUSTODY);

        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/arbitrate", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "COMPLETED",
                                "resolution", "普通仲裁结单",
                                "forceClose", false
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNRETURNED_CUSTODY_ITEMS.getCode()));

        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/arbitrate", disputeCompleteOrderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "COMPLETED",
                                "resolution", "核实线下已归还并强制结单",
                                "forceClose", true
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.disputeResolution").value("核实线下已归还并强制结单"));

        List<AuditLogEntity> arbitrationLogs = auditLogMapper.selectList(
                new LambdaQueryWrapper<AuditLogEntity>()
                        .eq(AuditLogEntity::getAction, "ORDER_ARBITRATED")
                        .eq(AuditLogEntity::getResourceId, String.valueOf(disputeCompleteOrderId))
        );
        assertThat(arbitrationLogs).hasSize(1);
        assertThat(arbitrationLogs.get(0).getDetail()).contains("forceClose=true").contains("unreturnedCustody=1");

        long disputeCancelOrderId = createOrderViaHttp(
                familyToken,
                elder.getId(),
                "邵逸夫医院庆春院区",
                "消化内科",
                PackageType.HALF_DAY,
                LocalDateTime.now().plusHours(8).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", disputeCancelOrderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/dispute", disputeCancelOrderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("reason", "现场无法联系家属"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISPUTED"));
        mockMvc.perform(post("/api/v1/admin/orders/{orderId}/arbitrate", disputeCancelOrderId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "targetStatus", "CANCELLED",
                                "resolution", "核实情况后仲裁取消订单"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.disputeResolution").value("核实情况后仲裁取消订单"));
    }

    private long createAndCompleteOrder(String familyToken, String escortToken, Long elderId) throws Exception {
        long orderId = createOrderViaHttp(
                familyToken,
                elderId,
                "浙江省人民医院朝晖院区",
                "康复医学科",
                PackageType.EXAM_ESCORT,
                LocalDateTime.now().plusHours(4).withNano(0)
        );
        mockMvc.perform(post("/api/v1/orders/{orderId}/grab", orderId)
                        .header("Authorization", "Bearer " + escortToken))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ARRIVED"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/milestones", orderId)
                        .header("Authorization", "Bearer " + escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("milestoneType", "ELDER_MET"))))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/orders/{orderId}/complete", orderId)
                        .header("Authorization", "Bearer " + familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        return orderId;
    }

    private long createOrderViaHttp(
            String familyToken,
            Long elderId,
            String hospitalName,
            String departmentName,
            PackageType packageType,
            LocalDateTime appointmentTime
    ) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/orders")
                        .header("Authorization", "Bearer " + familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "elderId", elderId,
                                "hospitalName", hospitalName,
                                "hospitalCampus", "主院区",
                                "departmentName", departmentName,
                                "packageType", packageType.name(),
                                "appointmentTime", appointmentTime.toString(),
                                "serviceNote", "测试陪诊订单"
                        ))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("orderId").asLong();
    }

    private UserEntity insertUser(String username, UserRole role) {
        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode("Silver@2026"));
        user.setDisplayName(username);
        user.setPhoneMasked("138****0001");
        user.setRole(role);
        user.setEnabled(true);
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        userMapper.insert(user);
        return user;
    }

    private EscortProfileEntity insertEscortProfile(Long userId, EscortAuditStatus status) {
        EscortProfileEntity profile = new EscortProfileEntity();
        profile.setUserId(userId);
        profile.setRealName("陪诊师_" + shortId());
        profile.setIdCardMasked("330102********1234");
        profile.setCertificateNo("HZ-CERT-" + shortId());
        profile.setServiceArea("杭州市上城区");
        profile.setAuditStatus(status);
        profile.setCompletedOrders(0);
        profile.setRatingAvg(new BigDecimal("5.00"));
        profile.setRatingCount(0);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        escortProfileMapper.insert(profile);
        return profile;
    }

    private ElderProfileEntity insertElder(Long familyUserId, String name, String phone, String emergencyPhone) {
        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(familyUserId);
        elder.setName(name);
        elder.setAge(77);
        elder.setPhone(phone);
        elder.setPhoneMasked(phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4));
        elder.setEmergencyContactName("家属联系人");
        elder.setEmergencyContactPhone(emergencyPhone);
        elder.setCareTags("轮椅协助,听力偏弱");
        elder.setMobilityNote("院内需要轮椅协助");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);
        return elder;
    }

    private CustodyItemEntity insertCustodyItem(Long orderId, CustodyItemStatus status) {
        CustodyItemEntity item = new CustodyItemEntity();
        item.setOrderId(orderId);
        item.setItemType(CustodyItemType.MEDICAL_INSURANCE_CARD);
        item.setItemName("杭州市医保卡");
        item.setStatus(status);
        item.setVersion(0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        custodyItemMapper.insert(item);
        return item;
    }

    private EscortProfileEntity findEscortProfile(Long escortUserId) {
        return escortProfileMapper.selectOne(
                new LambdaQueryWrapper<EscortProfileEntity>().eq(EscortProfileEntity::getUserId, escortUserId)
        );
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
}
