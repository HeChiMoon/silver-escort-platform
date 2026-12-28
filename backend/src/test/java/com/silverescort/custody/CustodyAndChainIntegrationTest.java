package com.silverescort.custody;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.JwtTokenProvider;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.custody.dto.ConfirmHandoverRequest;
import com.silverescort.custody.dto.ConfirmReturnRequest;
import com.silverescort.custody.dto.CustodyChainLogResponse;
import com.silverescort.custody.dto.CustodyChainVerifyResponse;
import com.silverescort.custody.dto.CustodyItemResponse;
import com.silverescort.custody.dto.RegisterCustodyItemRequest;
import com.silverescort.custody.dto.RequestReturnRequest;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.CustodyChainAction;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.order.OrderProgressSseService;
import com.silverescort.spi.CustodyCompletionGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
class CustodyAndChainIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustodyService custodyService;

    @Autowired
    private CustodyChainService custodyChainService;

    @Autowired
    private CustodyCompletionGuard custodyCompletionGuard;

    @Autowired
    private CustodyItemMapper custodyItemMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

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
    private OrderProgressSseService orderProgressSseService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldCompleteFullLifecycleVerifySha256ChainEnforceGuardAndSupportReissue() throws Exception {
        assertThat(custodyCompletionGuard).isInstanceOf(CustodyCompletionGuardImpl.class);

        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        String handoverPhotoHash = HashUtils.sha256Hex("handover-photo-bytes");
        String returnPhotoHash = HashUtils.sha256Hex("return-photo-bytes");

        MvcResult regResult = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "MEDICAL_INSURANCE_CARD",
                                "itemName", "杭州市医保卡",
                                "description", "蓝色卡套内含医保卡一张",
                                "handoverPhotoUrl", "/api/v1/files/card-handover.jpg",
                                "handoverPhotoSha256", handoverPhotoHash
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.status").value("PENDING_HANDOVER"))
                .andExpect(jsonPath("$.data.handoverCode").isNotEmpty())
                .andReturn();

        JsonNode regData = objectMapper.readTree(regResult.getResponse().getContentAsString()).path("data");
        long itemId = regData.path("id").asLong();
        String handoverCode = regData.path("handoverCode").asText();
        assertThat(handoverCode).matches("\\d{6}");

        assertThat(custodyCompletionGuard.countUnreturnedItems(f.order.getId())).isEqualTo(1L);
        assertThatThrownBy(() -> custodyCompletionGuard.assertOrderCanComplete(f.order.getId()))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNRETURNED_CUSTODY_ITEMS);

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), itemId)
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", handoverCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"))
                .andExpect(jsonPath("$.data.handoverCode").doesNotExist())
                .andExpect(jsonPath("$.data.handoverConfirmedBy").value(f.family.getId()))
                .andExpect(jsonPath("$.data.handoverPhotoSha256").value(handoverPhotoHash));

        assertThat(custodyCompletionGuard.countUnreturnedItems(f.order.getId())).isEqualTo(1L);
        assertThatThrownBy(() -> custodyCompletionGuard.assertOrderCanComplete(f.order.getId()))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNRETURNED_CUSTODY_ITEMS);

        MvcResult returnReqResult = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/request-return", f.order.getId(), itemId)
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "photoUrl", "/api/v1/files/card-return.jpg",
                                "photoSha256", returnPhotoHash
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"))
                .andExpect(jsonPath("$.data.returnCode").isNotEmpty())
                .andReturn();

        String returnCode = objectMapper.readTree(returnReqResult.getResponse().getContentAsString())
                .path("data").path("returnCode").asText();
        assertThat(returnCode).matches("\\d{6}");

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", f.order.getId(), itemId)
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", returnCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETURNED"))
                .andExpect(jsonPath("$.data.returnCode").doesNotExist())
                .andExpect(jsonPath("$.data.returnConfirmedBy").value(f.family.getId()));

        assertThat(custodyCompletionGuard.countUnreturnedItems(f.order.getId())).isEqualTo(0L);
        custodyCompletionGuard.assertOrderCanComplete(f.order.getId());

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain", f.order.getId())
                        .header("Authorization", "Bearer " + f.adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data[0].seqNo").value(1))
                .andExpect(jsonPath("$.data[0].action").value("CREATED"))
                .andExpect(jsonPath("$.data[0].prevHash").value(CustodyChainService.GENESIS_HASH))
                .andExpect(jsonPath("$.data[1].seqNo").value(2))
                .andExpect(jsonPath("$.data[1].action").value("HANDOVER_CONFIRMED"))
                .andExpect(jsonPath("$.data[2].seqNo").value(3))
                .andExpect(jsonPath("$.data[2].action").value("RETURN_CODE_ISSUED"))
                .andExpect(jsonPath("$.data[3].seqNo").value(4))
                .andExpect(jsonPath("$.data[3].action").value("RETURN_CONFIRMED"));

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain/verify", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.valid").value(true))
                .andExpect(jsonPath("$.data.totalBlocks").value(4))
                .andExpect(jsonPath("$.data.brokenSeqNo").doesNotExist());

        CustodyChainVerifyResponse verifyResponse = custodyChainService.verifyChain(f.order.getId());
        assertThat(verifyResponse.valid()).isTrue();
        List<CustodyChainLogResponse> blocks = verifyResponse.blocks();
        for (int i = 0; i < blocks.size(); i++) {
            CustodyChainLogResponse b = blocks.get(i);
            assertThat(b.seqNo()).isEqualTo(i + 1);
            assertThat(b.prevHash()).isEqualTo(i == 0 ? CustodyChainService.GENESIS_HASH : blocks.get(i - 1).currentHash());
            assertThat(b.currentHash()).hasSize(64);
        }

        TestFixture f2 = createFixture(OrderStatus.ACCEPTED);
        CustodyItemResponse item2 = custodyService.registerItem(
                f2.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.PATHOLOGY_SLIDE, "病理切片盒", "防震盒装", null, null),
                toAuthUser(f2.escort)
        );
        String originalCode = item2.handoverCode();
        MvcResult reissueResult = mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/reissue-handover-code", f2.order.getId(), item2.id())
                        .header("Authorization", "Bearer " + f2.escortToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.handoverCode").isNotEmpty())
                .andReturn();
        String reissuedCode = objectMapper.readTree(reissueResult.getResponse().getContentAsString())
                .path("data").path("handoverCode").asText();

        assertThat(reissuedCode).isNotEqualTo(originalCode);
        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f2.order.getId(), item2.id())
                        .header("Authorization", "Bearer " + f2.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", originalCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f2.order.getId(), item2.id())
                        .header("Authorization", "Bearer " + f2.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", reissuedCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"));

        CustodyChainVerifyResponse reissueVerify = custodyChainService.verifyChain(f2.order.getId());
        assertThat(reissueVerify.valid()).isTrue();
        assertThat(reissueVerify.blocks())
                .extracting(CustodyChainLogResponse::action)
                .containsExactly(
                        CustodyChainAction.CREATED,
                        CustodyChainAction.HANDOVER_CODE_ISSUED,
                        CustodyChainAction.HANDOVER_CONFIRMED
                );
    }

    @Test
    void shouldAllowExactlyOneConcurrentHandoverAndReturnConfirmation() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);
        AuthUser familyUser = toAuthUser(f.family);

        CustodyItemResponse created = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "老人身份证", "原件", null, null),
                escortUser
        );
        String handoverCode = created.handoverCode();

        int threads = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch handoverReady = new CountDownLatch(threads);
        CountDownLatch handoverStart = new CountDownLatch(1);
        AtomicInteger handoverSuccess = new AtomicInteger(0);
        AtomicInteger handoverCodeRejected = new AtomicInteger(0);
        List<Future<?>> handoverFutures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            handoverFutures.add(executor.submit(() -> {
                handoverReady.countDown();
                try {
                    handoverStart.await();
                    custodyService.confirmHandover(
                            f.order.getId(),
                            created.id(),
                            new ConfirmHandoverRequest(handoverCode, null, null),
                            familyUser
                    );
                    handoverSuccess.incrementAndGet();
                } catch (BizException ex) {
                    if (ex.getErrorCode() == ErrorCode.CODE_INVALID_OR_EXPIRED) {
                        handoverCodeRejected.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        assertThat(handoverReady.await(5, TimeUnit.SECONDS)).isTrue();
        handoverStart.countDown();
        for (Future<?> future : handoverFutures) {
            future.get(10, TimeUnit.SECONDS);
        }

        assertThat(handoverSuccess.get()).isEqualTo(1);
        assertThat(handoverCodeRejected.get()).isEqualTo(threads - 1);

        CustodyItemEntity afterHandover = custodyItemMapper.selectById(created.id());
        assertThat(afterHandover.getStatus()).isEqualTo(CustodyItemStatus.IN_CUSTODY);
        assertThat(afterHandover.getHandoverCode()).isNull();
        assertThat(afterHandover.getVersion()).isEqualTo(1);

        CustodyItemResponse returnRequested = custodyService.requestReturn(
                f.order.getId(),
                created.id(),
                new RequestReturnRequest("/api/v1/files/id-return.jpg", HashUtils.sha256Hex("id-return")),
                escortUser
        );
        String returnCode = returnRequested.returnCode();

        CountDownLatch returnReady = new CountDownLatch(threads);
        CountDownLatch returnStart = new CountDownLatch(1);
        AtomicInteger returnSuccess = new AtomicInteger(0);
        AtomicInteger returnCodeRejected = new AtomicInteger(0);
        List<Future<?>> returnFutures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            returnFutures.add(executor.submit(() -> {
                returnReady.countDown();
                try {
                    returnStart.await();
                    custodyService.confirmReturn(
                            f.order.getId(),
                            created.id(),
                            new ConfirmReturnRequest(returnCode, null, null),
                            familyUser
                    );
                    returnSuccess.incrementAndGet();
                } catch (BizException ex) {
                    if (ex.getErrorCode() == ErrorCode.CODE_INVALID_OR_EXPIRED) {
                        returnCodeRejected.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        assertThat(returnReady.await(5, TimeUnit.SECONDS)).isTrue();
        returnStart.countDown();
        for (Future<?> future : returnFutures) {
            future.get(10, TimeUnit.SECONDS);
        }
        executor.shutdownNow();

        assertThat(returnSuccess.get()).isEqualTo(1);
        assertThat(returnCodeRejected.get()).isEqualTo(threads - 1);

        CustodyItemEntity afterReturn = custodyItemMapper.selectById(created.id());
        assertThat(afterReturn.getStatus()).isEqualTo(CustodyItemStatus.RETURNED);
        assertThat(afterReturn.getReturnCode()).isNull();
        assertThat(afterReturn.getVersion()).isEqualTo(3);

        CustodyChainVerifyResponse verify = custodyChainService.verifyChain(f.order.getId());
        assertThat(verify.valid()).isTrue();
        assertThat(verify.totalBlocks()).isEqualTo(4);
    }

    @Test
    void shouldSerializeConcurrentChainAppendsAcrossItemsWithoutForking() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);

        int threads = 6;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<CustodyItemResponse>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i + 1;
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return custodyService.registerItem(
                        f.order.getId(),
                        new RegisterCustodyItemRequest(
                                CustodyItemType.IMAGING_FILM,
                                "核磁共振胶片-" + idx,
                                "并发链序列化验证",
                                null,
                                HashUtils.sha256Hex("film-" + idx)
                        ),
                        escortUser
                );
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();
        for (Future<CustodyItemResponse> future : futures) {
            assertThat(future.get(10, TimeUnit.SECONDS).id()).isNotNull();
        }
        executor.shutdownNow();

        CustodyChainVerifyResponse verify = custodyChainService.verifyChain(f.order.getId());
        assertThat(verify.valid()).isTrue();
        assertThat(verify.totalBlocks()).isEqualTo(threads);
        assertThat(verify.blocks()).extracting(CustodyChainLogResponse::seqNo).containsExactly(1, 2, 3, 4, 5, 6);
    }

    @Test
    void shouldRejectWrongExpiredAndReusedCodes() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);

        CustodyItemResponse item = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.MEDICAL_RECORD, "门诊病历本", null, null, null),
                escortUser
        );
        String validHandoverCode = item.handoverCode();
        String wrongCode = validHandoverCode.equals("000000") ? "999999" : "000000";

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/request-return", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.escortToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CONFLICT.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", wrongCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        jdbcTemplate.update(
                "UPDATE custody_items SET handover_code_expires_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(5),
                item.id()
        );

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", validHandoverCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        jdbcTemplate.update(
                "UPDATE custody_items SET handover_code_expires_at = ? WHERE id = ?",
                LocalDateTime.now().plusMinutes(20),
                item.id()
        );

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", validHandoverCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_CUSTODY"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", validHandoverCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        CustodyItemResponse returnReq = custodyService.requestReturn(f.order.getId(), item.id(), null, escortUser);
        String validReturnCode = returnReq.returnCode();
        String wrongReturnCode = validReturnCode.equals("111111") ? "222222" : "111111";

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", wrongReturnCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        jdbcTemplate.update(
                "UPDATE custody_items SET return_code_expires_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(5),
                item.id()
        );

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", validReturnCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));

        jdbcTemplate.update(
                "UPDATE custody_items SET return_code_expires_at = ? WHERE id = ?",
                LocalDateTime.now().plusMinutes(20),
                item.id()
        );

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", validReturnCode))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETURNED"));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-return", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("returnCode", validReturnCode))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.CODE_INVALID_OR_EXPIRED.getCode()));
    }

    @Test
    void shouldDetectTamperingOnPayloadSummaryPhotoHashPrevHashAndDeletedBlock() {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);
        AuthUser familyUser = toAuthUser(f.family);

        CustodyItemResponse item = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(
                        CustodyItemType.PATHOLOGY_SLIDE,
                        "病理切片3号",
                        "防篡改测试",
                        "/api/v1/files/slide-1.jpg",
                        HashUtils.sha256Hex("slide-1")
                ),
                escortUser
        );
        custodyService.confirmHandover(
                f.order.getId(),
                item.id(),
                new ConfirmHandoverRequest(item.handoverCode(), null, null),
                familyUser
        );
        CustodyItemResponse ret = custodyService.requestReturn(
                f.order.getId(),
                item.id(),
                new RequestReturnRequest("/api/v1/files/slide-2.jpg", HashUtils.sha256Hex("slide-2")),
                escortUser
        );
        custodyService.confirmReturn(
                f.order.getId(),
                item.id(),
                new ConfirmReturnRequest(ret.returnCode(), null, null),
                familyUser
        );

        CustodyChainVerifyResponse initial = custodyChainService.verifyChain(f.order.getId());
        assertThat(initial.valid()).isTrue();
        assertThat(initial.totalBlocks()).isEqualTo(4);

        String originalSummary2 = jdbcTemplate.queryForObject(
                "SELECT payload_summary FROM custody_chain_logs WHERE order_id = ? AND seq_no = 2",
                String.class,
                f.order.getId()
        );
        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET payload_summary = ? WHERE order_id = ? AND seq_no = 2",
                "TAMPERED_PAYLOAD",
                f.order.getId()
        );
        CustodyChainVerifyResponse payloadTampered = custodyChainService.verifyChain(f.order.getId());
        assertThat(payloadTampered.valid()).isFalse();
        assertThat(payloadTampered.brokenSeqNo()).isEqualTo(2);

        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET payload_summary = ? WHERE order_id = ? AND seq_no = 2",
                originalSummary2,
                f.order.getId()
        );
        assertThat(custodyChainService.verifyChain(f.order.getId()).valid()).isTrue();

        String originalPhotoHash3 = jdbcTemplate.queryForObject(
                "SELECT photo_sha256 FROM custody_chain_logs WHERE order_id = ? AND seq_no = 3",
                String.class,
                f.order.getId()
        );
        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET photo_sha256 = ? WHERE order_id = ? AND seq_no = 3",
                HashUtils.sha256Hex("forged-photo"),
                f.order.getId()
        );
        CustodyChainVerifyResponse photoTampered = custodyChainService.verifyChain(f.order.getId());
        assertThat(photoTampered.valid()).isFalse();
        assertThat(photoTampered.brokenSeqNo()).isEqualTo(3);

        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET photo_sha256 = ? WHERE order_id = ? AND seq_no = 3",
                originalPhotoHash3,
                f.order.getId()
        );
        assertThat(custodyChainService.verifyChain(f.order.getId()).valid()).isTrue();

        String originalPrevHash4 = jdbcTemplate.queryForObject(
                "SELECT prev_hash FROM custody_chain_logs WHERE order_id = ? AND seq_no = 4",
                String.class,
                f.order.getId()
        );
        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET prev_hash = ? WHERE order_id = ? AND seq_no = 4",
                "f".repeat(64),
                f.order.getId()
        );
        CustodyChainVerifyResponse prevHashTampered = custodyChainService.verifyChain(f.order.getId());
        assertThat(prevHashTampered.valid()).isFalse();
        assertThat(prevHashTampered.brokenSeqNo()).isEqualTo(4);

        jdbcTemplate.update(
                "UPDATE custody_chain_logs SET prev_hash = ? WHERE order_id = ? AND seq_no = 4",
                originalPrevHash4,
                f.order.getId()
        );
        assertThat(custodyChainService.verifyChain(f.order.getId()).valid()).isTrue();

        jdbcTemplate.update(
                "DELETE FROM custody_chain_logs WHERE order_id = ? AND seq_no = 2",
                f.order.getId()
        );
        CustodyChainVerifyResponse deletedMiddle = custodyChainService.verifyChain(f.order.getId());
        assertThat(deletedMiddle.valid()).isFalse();
        assertThat(deletedMiddle.totalBlocks()).isEqualTo(3);
        assertThat(deletedMiddle.brokenSeqNo()).isEqualTo(2);
    }

    @Test
    void shouldEnforceAntiIdorAndOrderStatusRestrictions() throws Exception {
        TestFixture f = createFixture(OrderStatus.ARRIVED);

        CustodyItemResponse item = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.MEDICAL_INSURANCE_CARD, "医保卡", null, null, null),
                toAuthUser(f.escort)
        );

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-items", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherFamilyToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/orders/{orderId}/custody-chain/verify", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherEscortToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.otherFamilyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", item.handoverCode()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", f.order.getId(), item.id())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("handoverCode", item.handoverCode()))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", f.order.getId())
                        .header("Authorization", "Bearer " + f.otherEscortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "ID_CARD",
                                "itemName", "越权登记物件"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "ID_CARD",
                                "itemName", "家属无权登记"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        TestFixture completedFixture = createFixture(OrderStatus.COMPLETED);
        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", completedFixture.order.getId())
                        .header("Authorization", "Bearer " + completedFixture.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "ID_CARD",
                                "itemName", "已完成订单禁止登记"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_STATE_TRANSITION.getCode()));
    }

    @Test
    void shouldDetectTailAndFullChainDeletionValidatePhotoSha256AndClearCodeExpiries() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);
        AuthUser familyUser = toAuthUser(f.family);

        mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items", f.order.getId())
                        .header("Authorization", "Bearer " + f.escortToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "itemType", "ID_CARD",
                                "itemName", "非法摘要注入测试",
                                "handoverPhotoSha256", "abc|def|123"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        assertThatThrownBy(() -> custodyChainService.computeBlockHash(
                f.order.getId(),
                1L,
                1,
                CustodyChainAction.CREATED,
                escortUser.userId(),
                "abc|def",
                "summary",
                CustodyChainService.GENESIS_HASH,
                1000L
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);

        String hash1 = custodyChainService.computeBlockHash(
                1L, 2L, 1, CustodyChainAction.CREATED, 3L, null, "a|b", CustodyChainService.GENESIS_HASH, 100L
        );
        String hash2 = custodyChainService.computeBlockHash(
                1L, 2L, 1, CustodyChainAction.CREATED, 3L, null, "a", "b|" + CustodyChainService.GENESIS_HASH, 100L
        );
        assertThat(hash1).isNotEqualTo(hash2);

        String upperPhotoHash = HashUtils.sha256Hex("upper-case-hash").toUpperCase();
        CustodyItemResponse item = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(
                        CustodyItemType.MEDICAL_INSURANCE_CARD,
                        "尾部删除校验医保卡",
                        "测试存证完整性",
                        "/api/v1/files/card-tail.jpg",
                        upperPhotoHash
                ),
                escortUser
        );
        assertThat(item.handoverPhotoSha256()).isEqualTo(upperPhotoHash.toLowerCase());

        custodyService.confirmHandover(
                f.order.getId(),
                item.id(),
                new ConfirmHandoverRequest(item.handoverCode(), null, null),
                familyUser
        );
        CustodyItemEntity afterHandover = custodyItemMapper.selectById(item.id());
        assertThat(afterHandover.getHandoverCode()).isNull();
        assertThat(afterHandover.getHandoverCodeExpiresAt()).isNull();

        CustodyItemResponse retReq = custodyService.requestReturn(
                f.order.getId(),
                item.id(),
                new RequestReturnRequest("/api/v1/files/card-ret.jpg", HashUtils.sha256Hex("card-ret")),
                escortUser
        );
        custodyService.confirmReturn(
                f.order.getId(),
                item.id(),
                new ConfirmReturnRequest(retReq.returnCode(), null, null),
                familyUser
        );
        CustodyItemEntity afterReturn = custodyItemMapper.selectById(item.id());
        assertThat(afterReturn.getReturnCode()).isNull();
        assertThat(afterReturn.getReturnCodeExpiresAt()).isNull();

        assertThat(custodyChainService.verifyChain(f.order.getId()).valid()).isTrue();

        jdbcTemplate.update(
                "DELETE FROM custody_chain_logs WHERE order_id = ? AND action = 'RETURN_CONFIRMED'",
                f.order.getId()
        );
        CustodyChainVerifyResponse tailDeleted = custodyChainService.verifyChain(f.order.getId());
        assertThat(tailDeleted.valid()).isFalse();
        assertThat(tailDeleted.brokenSeqNo()).isEqualTo(4);
        assertThat(tailDeleted.reason()).contains("归还确认区块");

        jdbcTemplate.update(
                "DELETE FROM custody_chain_logs WHERE order_id = ?",
                f.order.getId()
        );
        CustodyChainVerifyResponse fullDeleted = custodyChainService.verifyChain(f.order.getId());
        assertThat(fullDeleted.valid()).isFalse();
        assertThat(fullDeleted.totalBlocks()).isZero();
        assertThat(fullDeleted.brokenSeqNo()).isEqualTo(1);
    }

    @Test
    void shouldDetectMissingReturnCodeIssuedBlockAndOrphanForeignItemBlock() {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);
        AuthUser familyUser = toAuthUser(f.family);

        CustodyItemResponse item = custodyService.registerItem(
                f.order.getId(),
                new RegisterCustodyItemRequest(
                        CustodyItemType.MEDICAL_INSURANCE_CARD,
                        "归还签发校验医保卡",
                        "测试归还码签发完整性",
                        "/api/v1/files/ret-code-check.jpg",
                        HashUtils.sha256Hex("ret-code-check")
                ),
                escortUser
        );
        custodyService.confirmHandover(
                f.order.getId(),
                item.id(),
                new ConfirmHandoverRequest(item.handoverCode(), null, null),
                familyUser
        );
        custodyService.requestReturn(
                f.order.getId(),
                item.id(),
                new RequestReturnRequest("/api/v1/files/ret-code-req.jpg", HashUtils.sha256Hex("ret-code-req")),
                escortUser
        );
        assertThat(custodyChainService.verifyChain(f.order.getId()).valid()).isTrue();

        jdbcTemplate.update(
                "DELETE FROM custody_chain_logs WHERE order_id = ? AND action = 'RETURN_CODE_ISSUED'",
                f.order.getId()
        );
        CustodyChainVerifyResponse missingReturnCodeBlock = custodyChainService.verifyChain(f.order.getId());
        assertThat(missingReturnCodeBlock.valid()).isFalse();
        assertThat(missingReturnCodeBlock.totalBlocks()).isEqualTo(2);
        assertThat(missingReturnCodeBlock.brokenSeqNo()).isEqualTo(3);
        assertThat(missingReturnCodeBlock.reason()).isEqualTo("存证链缺失归还核销码签发区块: itemId=" + item.id());

        TestFixture orderA = createFixture(OrderStatus.IN_SERVICE);
        TestFixture orderB = createFixture(OrderStatus.IN_SERVICE);
        CustodyItemResponse itemA = custodyService.registerItem(
                orderA.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "订单A身份证", null, null, null),
                toAuthUser(orderA.escort)
        );
        CustodyItemResponse itemB = custodyService.registerItem(
                orderB.order.getId(),
                new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "订单B身份证", null, null, null),
                toAuthUser(orderB.escort)
        );
        assertThat(itemA.id()).isNotEqualTo(itemB.id());

        custodyChainService.appendBlock(
                orderA.order.getId(),
                itemB.id(),
                CustodyChainAction.CREATED,
                orderA.escort.getId(),
                null,
                "foreign-item-block"
        );
        CustodyChainVerifyResponse orphanBlockResult = custodyChainService.verifyChain(orderA.order.getId());
        assertThat(orphanBlockResult.valid()).isFalse();
        assertThat(orphanBlockResult.totalBlocks()).isEqualTo(2);
        assertThat(orphanBlockResult.brokenSeqNo()).isEqualTo(2);
        assertThat(orphanBlockResult.reason()).isEqualTo("存证链存在缺失或孤立托管物件记录: itemId=" + itemB.id());
    }

    @Test
    void shouldNotEmitSseEventsWhenCustodyTransactionRollsBack() throws Exception {
        TestFixture f = createFixture(OrderStatus.IN_SERVICE);
        AuthUser escortUser = toAuthUser(f.escort);

        MvcResult sseInit = mockMvc.perform(get("/api/v1/orders/{orderId}/stream", f.order.getId())
                        .header("Authorization", "Bearer " + f.familyToken))
                .andExpect(request().asyncStarted())
                .andReturn();
        assertThat(orderProgressSseService.activeSubscriberCount(f.order.getId())).isEqualTo(1);

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            custodyService.registerItem(
                    f.order.getId(),
                    new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "回滚物件", null, null, null),
                    escortUser
            );
            throw new IllegalStateException("force-custody-rollback");
        })).isInstanceOf(IllegalStateException.class);

        orderProgressSseService.completeEmitters(f.order.getId());
        MvcResult sseCompleted = mockMvc.perform(asyncDispatch(sseInit))
                .andExpect(status().isOk())
                .andReturn();
        String sseBody = sseCompleted.getResponse().getContentAsString();
        assertThat(sseBody).contains("event:ORDER_SNAPSHOT");
        assertThat(sseBody).doesNotContain("CUSTODY_EVENT");
    }

    private String resourceTicket(String type, String id, String token) throws Exception {
        var result = mockMvc.perform(post("/api/v1/auth/resource-tickets").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(Map.of("resourceType", type, "resourceId", id))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsByteArray()).at("/data/ticket").asText();
    }

    @Test
    void stage4TicketsMessagesAndEvidenceReport() throws Exception {
        var fixture = createFixture(OrderStatus.IN_SERVICE);
        String id = fixture.order.getId().toString();
        String path = "/api/v1/orders/" + id;
        String bearer = "Bearer " + fixture.familyToken;
        mockMvc.perform(post("/api/v1/auth/resource-tickets").header("Authorization", "Bearer " + fixture.otherFamilyToken)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(Map.of("resourceType", "ORDER_STREAM", "resourceId", id))))
                .andExpect(status().isForbidden());
        String streamTicket = resourceTicket("ORDER_STREAM", id, fixture.familyToken);
        var sse = mockMvc.perform(get(path + "/stream").param("ticket", streamTicket)).andExpect(request().asyncStarted()).andReturn();
        mockMvc.perform(get(path + "/stream").param("ticket", streamTicket)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40103));
        byte[] message = objectMapper.writeValueAsBytes(Map.of("messageType", "MEETUP", "content", "门诊大厅见"));
        var sent = mockMvc.perform(post(path + "/messages").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(message))
                .andExpect(status().isOk()).andReturn();
        long messageId = objectMapper.readTree(sent.getResponse().getContentAsByteArray()).at("/data/id").asLong();
        mockMvc.perform(get(path + "/messages").header("Authorization", bearer)).andExpect(jsonPath("$.data.messages[0].id").value(messageId));
        mockMvc.perform(get(path + "/messages").param("afterId", Long.toString(messageId)).header("Authorization", bearer)).andExpect(jsonPath("$.data.messages").isEmpty());
        for (String outsider : List.of(fixture.otherFamilyToken, fixture.otherEscortToken)) {
            mockMvc.perform(post(path + "/messages").header("Authorization", "Bearer " + outsider).contentType(MediaType.APPLICATION_JSON).content(message)).andExpect(status().isForbidden());
        }
        orderProgressSseService.completeEmitters(fixture.order.getId());
        assertThat(mockMvc.perform(asyncDispatch(sse)).andReturn().getResponse().getContentAsString()).contains("event:ORDER_MESSAGE");
        String pdf = path + "/evidence-report.pdf";
        String ticket = resourceTicket("EVIDENCE_PDF", id, fixture.familyToken);
        mockMvc.perform(get(pdf).header("Authorization", "Bearer " + fixture.otherFamilyToken)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders/0/evidence-report.pdf").param("ticket", ticket)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40103));
        custodyService.registerItem(fixture.order.getId(), new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "医保卡", null, null, null), toAuthUser(fixture.escort));
        for (String verdict : List.of("VALID", "BROKEN")) {
            var response = mockMvc.perform(get(pdf).param("ticket", ticket)).andExpect(status().isOk()).andReturn().getResponse();
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            byte[] bytes = response.getContentAsByteArray();
            assertThat(new String(bytes, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
            try (var document = org.apache.pdfbox.Loader.loadPDF(bytes)) {
                assertThat(document.getNumberOfPages()).isPositive();
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document)).contains(fixture.order.getOrderNo(), fixture.order.getTotalAmount().toString(), verdict);
            }
            jdbcTemplate.update("UPDATE custody_chain_logs SET payload_summary = ? WHERE order_id = ?", "altered", fixture.order.getId());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM audit_logs WHERE action = 'EVIDENCE_PDF_EXPORTED' AND resource_id = ?", Long.class, id)).isEqualTo(2L);
        for (String closed : List.of("COMPLETED", "CANCELLED")) {
            jdbcTemplate.update("UPDATE escort_orders SET status = ? WHERE id = ?", closed, fixture.order.getId());
            mockMvc.perform(post(path + "/messages").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(message)).andExpect(status().isConflict());
        }
    }

    @Test
    void stage4CustodyAndLoginLockouts() throws Exception {
        var fixture = createFixture(OrderStatus.IN_SERVICE);
        var item = custodyService.registerItem(fixture.order.getId(), new RegisterCustodyItemRequest(CustodyItemType.ID_CARD, "医保卡", null, null, null), toAuthUser(fixture.escort));
        String wrong = item.handoverCode().equals("000000") ? "999999" : "000000";
        for (int attempt = 1; attempt <= 6; attempt++) {
            mockMvc.perform(post("/api/v1/orders/{orderId}/custody-items/{itemId}/confirm-handover", fixture.order.getId(), item.id())
                            .header("Authorization", "Bearer " + fixture.familyToken).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsBytes(Map.of("handoverCode", attempt == 6 ? item.handoverCode() : wrong))))
                    .andExpect(jsonPath("$.code").value(attempt < 5 ? 40906 : 42901));
        }
        for (int attempt = 1; attempt <= 11; attempt++) {
            mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(Map.of(
                            "username", fixture.family.getUsername(), "password", attempt == 11 ? "Silver@2026" : "incorrect"))))
                    .andExpect(jsonPath("$.code").value(attempt < 10 ? 40102 : 42900));
        }
    }

    @Test
    void stage4DisputeFileGrantsAndOrderQuota() throws Exception {
        var fixture = createFixture(OrderStatus.IN_SERVICE);
        String path = "/api/v1/orders/" + fixture.order.getId();
        byte[] png = {(byte) 0x89, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 13, 73, 72, 68, 82};
        var upload = new org.springframework.mock.web.MockMultipartFile("file", "proof.png", "image/png", png);
        var result = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/files/upload")
                        .file(upload).header("Authorization", "Bearer " + fixture.escortToken)).andExpect(status().isOk()).andReturn();
        var data = objectMapper.readTree(result.getResponse().getContentAsByteArray()).path("data");
        String url = data.path("url").asText();
        String filename = data.path("fileName").asText();
        String ticket = resourceTicket("FILE", filename, fixture.escortToken);
        mockMvc.perform(get(url).param("ticket", ticket)).andExpect(status().isOk());
        mockMvc.perform(get(url + "x").param("ticket", ticket)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value(40103));
        mockMvc.perform(post("/api/v1/auth/resource-tickets").header("Authorization", "Bearer " + fixture.otherFamilyToken)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(Map.of("resourceType", "FILE", "resourceId", filename))))
                .andExpect(status().isForbidden());
        var evidence = Map.of("photoUrl", url, "photoSha256", data.path("sha256").asText(), "caption", "资料交接");
        mockMvc.perform(post(path + "/dispute").header("Authorization", "Bearer " + fixture.escortToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(Map.of("disputeReason", "复核交接记录", "evidences", List.of(evidence))))).andExpect(status().isOk());
        mockMvc.perform(post(path + "/dispute-evidences").header("Authorization", "Bearer " + fixture.familyToken).contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(evidence))).andExpect(status().isOk());
        mockMvc.perform(get(path + "/dispute-evidences").header("Authorization", "Bearer " + fixture.adminToken)).andExpect(jsonPath("$.data.length()").value(2));
        for (String authorized : List.of(fixture.adminToken, fixture.familyToken)) mockMvc.perform(get(url).header("Authorization", "Bearer " + authorized)).andExpect(status().isOk());
        mockMvc.perform(get(url).header("Authorization", "Bearer " + fixture.otherFamilyToken)).andExpect(status().isForbidden());
        for (int number = 1; number <= 11; number++) {
            mockMvc.perform(post("/api/v1/orders").header("Authorization", "Bearer " + fixture.familyToken).header("Idempotency-Key", UUID.randomUUID().toString())
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsBytes(Map.of("elderId", fixture.order.getElderId(), "hospitalName", "市医院",
                                    "departmentName", "内科", "packageType", "FULL_DAY", "appointmentTime", LocalDateTime.now().plusDays(1).toString()))))
                    .andExpect(jsonPath("$.code").value(number <= 10 ? 0 : 42900));
        }
    }

    private TestFixture createFixture(OrderStatus orderStatus) {
        UserEntity family = insertUser("cus_fam_" + shortId(), UserRole.FAMILY);
        UserEntity otherFamily = insertUser("cus_fam2_" + shortId(), UserRole.FAMILY);
        UserEntity escort = insertUser("cus_esc_" + shortId(), UserRole.ESCORT);
        UserEntity otherEscort = insertUser("cus_esc2_" + shortId(), UserRole.ESCORT);
        UserEntity admin = insertUser("cus_adm_" + shortId(), UserRole.ADMIN);

        insertEscortProfile(escort.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(otherEscort.getId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(family.getId());
        elder.setName("陈奶奶");
        elder.setAge(81);
        elder.setPhone("13800138800");
        elder.setPhoneMasked("138****8800");
        elder.setEmergencyContactName("陈女士");
        elder.setEmergencyContactPhone("13900139800");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(family.getId());
        order.setElderId(elder.getId());
        order.setEscortUserId(escort.getId());
        order.setHospitalName("浙大一院庆春院区");
        order.setDepartmentName("心血管内科");
        order.setPackageType(PackageType.FULL_DAY);
        order.setAppointmentTime(LocalDateTime.now().plusHours(1));
        order.setBaseAmount(PackageType.FULL_DAY.getBasePrice());
        order.setExtraAmount(BigDecimal.ZERO.setScale(2));
        order.setTotalAmount(PackageType.FULL_DAY.getBasePrice());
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
        profile.setRealName("陪诊师");
        profile.setIdCardMasked("330102********5678");
        profile.setCertificateNo("HZ-CUS-" + shortId());
        profile.setServiceArea("杭州市西湖区");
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
