package com.silverescort.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.IdempotencyRecordEntity;
import com.silverescort.domain.entity.OrderAlertEntity;
import com.silverescort.domain.entity.OrderExtraChargeEntity;
import com.silverescort.domain.entity.OrderMilestoneEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.AlertStatus;
import com.silverescort.domain.enums.AlertType;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.ExtraChargeStatus;
import com.silverescort.domain.enums.MilestoneType;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.IdempotencyRecordMapper;
import com.silverescort.domain.mapper.OrderAlertMapper;
import com.silverescort.domain.mapper.OrderExtraChargeMapper;
import com.silverescort.domain.mapper.OrderMilestoneMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.spi.AuditLogWriter;
import com.silverescort.spi.IdempotencyExecutor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OpsFilePatrolAndAuditIntegrationTest {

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
    private ElderProfileMapper elderProfileMapper;

    @Autowired
    private EscortOrderMapper escortOrderMapper;

    @Autowired
    private OrderMilestoneMapper orderMilestoneMapper;

    @Autowired
    private CustodyItemMapper custodyItemMapper;

    @Autowired
    private OrderAlertMapper orderAlertMapper;

    @Autowired
    private OrderExtraChargeMapper orderExtraChargeMapper;

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private IdempotencyRecordMapper idempotencyRecordMapper;

    @Autowired
    private AppProperties appProperties;

    @Autowired
    private FileStorageService fileStorageService;

    @Autowired
    private AuditLogWriter auditLogWriter;

    @Autowired
    private IdempotencyExecutor idempotencyExecutor;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void shouldUploadMagicByteValidatedImagesDownloadSafelyAndRejectFakeFilesAndTraversal() throws Exception {
        RegisteredAccount user = registerAndLogin("file_usr_" + shortId(), UserRole.FAMILY);

        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };
        MockMultipartFile pngFile = new MockMultipartFile("file", "evidence.png", "image/png", pngBytes);

        MvcResult pngUpload = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(pngFile)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.contentType").value("image/png"))
                .andExpect(jsonPath("$.data.size").value(pngBytes.length))
                .andExpect(jsonPath("$.data.sha256").value(HashUtils.sha256Hex(pngBytes)))
                .andReturn();

        JsonNode pngData = objectMapper.readTree(pngUpload.getResponse().getContentAsString()).path("data");
        String pngFileName = pngData.path("fileName").asText();
        assertThat(pngFileName).endsWith(".png");
        assertThat(pngData.path("url").asText()).isEqualTo("/api/v1/files/" + pngFileName);

        mockMvc.perform(get("/api/v1/files/" + pngFileName))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        mockMvc.perform(get("/api/v1/files/" + pngFileName)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pngBytes));

        mockMvc.perform(get("/api/v1/files/" + pngFileName)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(pngBytes));

        byte[] jpegBytes = new byte[]{
                (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0,
                0x00, 0x10, 0x4A, 0x46, 0x49, 0x46
        };
        MockMultipartFile jpegFile = new MockMultipartFile("file", "photo.jpg", "image/jpeg", jpegBytes);
        MvcResult jpegUpload = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(jpegFile)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.data.sha256").value(HashUtils.sha256Hex(jpegBytes)))
                .andReturn();
        String jpegFileName = objectMapper.readTree(jpegUpload.getResponse().getContentAsString())
                .path("data").path("fileName").asText();
        assertThat(jpegFileName).endsWith(".jpg");

        byte[] webpBytes = new byte[]{
                'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00,
                'W', 'E', 'B', 'P', 'V', 'P', '8', ' '
        };
        MockMultipartFile webpFile = new MockMultipartFile("file", "clip.webp", "image/webp", webpBytes);
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(webpFile)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.contentType").value("image/webp"))
                .andExpect(jsonPath("$.data.sha256").value(HashUtils.sha256Hex(webpBytes)));

        MockMultipartFile fakePngHtml = new MockMultipartFile(
                "file",
                "evil.png",
                "image/png",
                "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(fakePngHtml)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        MockMultipartFile mimeMismatch = new MockMultipartFile("file", "trick.png", "image/png", jpegBytes);
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(mimeMismatch)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        MockMultipartFile emptyFile = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(emptyFile)
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        mockMvc.perform(get("/api/v1/files/..secret.png")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        mockMvc.perform(get("/api/v1/files/not-found-" + shortId() + ".png")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.NOT_FOUND.getCode()));

        AuthUser authUser = new AuthUser(user.userId(), user.username(), user.username(), UserRole.FAMILY, true);
        assertThatThrownBy(() -> fileStorageService.loadFile(pngFileName, null))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
        assertThatThrownBy(() -> fileStorageService.loadFile("../etc/passwd", authUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> fileStorageService.loadFile("sub/dir.png", authUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
        assertThatThrownBy(() -> fileStorageService.loadFile("..", authUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BAD_REQUEST);
    }

    @Test
    void shouldEnforceFileDownloadObjectAuthorizationAndStrictMagicBytes() throws Exception {
        RegisteredAccount orderFamily = registerAndLogin("fauth_fam_" + shortId(), UserRole.FAMILY);
        RegisteredAccount otherFamily = registerAndLogin("fauth_fam2_" + shortId(), UserRole.FAMILY);
        RegisteredAccount uploaderEscort = registerAndLogin("fauth_esc_" + shortId(), UserRole.ESCORT);
        RegisteredAccount otherEscort = registerAndLogin("fauth_esc2_" + shortId(), UserRole.ESCORT);
        RegisteredAccount admin = createAdminAndLogin("fauth_adm_" + shortId());

        insertEscortProfile(uploaderEscort.userId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(otherEscort.userId(), EscortAuditStatus.APPROVED);

        ElderProfileEntity elder = insertElder(orderFamily.userId(), "孙爷爷");
        EscortOrderEntity order = insertOrder(
                orderFamily.userId(),
                elder.getId(),
                uploaderEscort.userId(),
                "浙大一院庆春院区-" + shortId(),
                OrderStatus.IN_SERVICE,
                LocalDateTime.now().plusHours(1),
                LocalDateTime.now().minusHours(1),
                LocalDateTime.now().minusMinutes(30)
        );

        byte[] pngBytes = new byte[]{
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52
        };

        String milestoneFileName = uploadPngAndReturnFileName(uploaderEscort.token(), pngBytes);
        String milestoneUrl = "/api/v1/files/" + milestoneFileName;

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + uploaderEscort.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(pngBytes));

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + otherFamily.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + otherEscort.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + orderFamily.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(pngBytes));

        OrderMilestoneEntity milestone = new OrderMilestoneEntity();
        milestone.setOrderId(order.getId());
        milestone.setMilestoneType(MilestoneType.ARRIVED);
        milestone.setActorUserId(uploaderEscort.userId());
        milestone.setPhotoUrl(milestoneUrl);
        milestone.setPhotoSha256(HashUtils.sha256Hex(pngBytes));
        milestone.setOccurredAt(LocalDateTime.now());
        milestone.setCreatedAt(LocalDateTime.now());
        orderMilestoneMapper.insert(milestone);

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + orderFamily.token()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(pngBytes));

        mockMvc.perform(get(milestoneUrl)
                        .header("Authorization", "Bearer " + otherFamily.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        String custodyFileName = uploadPngAndReturnFileName(uploaderEscort.token(), pngBytes);
        String custodyUrl = "/api/v1/files/" + custodyFileName;
        CustodyItemEntity item = new CustodyItemEntity();
        item.setOrderId(order.getId());
        item.setItemType(CustodyItemType.ID_CARD);
        item.setItemName("身份证");
        item.setStatus(CustodyItemStatus.IN_CUSTODY);
        item.setHandoverPhotoUrl(custodyUrl);
        item.setVersion(0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        custodyItemMapper.insert(item);

        mockMvc.perform(get(custodyUrl)
                        .header("Authorization", "Bearer " + orderFamily.token()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pngBytes));

        mockMvc.perform(get(custodyUrl)
                        .header("Authorization", "Bearer " + otherEscort.token()))
                .andExpect(status().isForbidden());

        String chargeFileName = uploadPngAndReturnFileName(uploaderEscort.token(), pngBytes);
        String chargeUrl = "/api/v1/files/" + chargeFileName;
        OrderExtraChargeEntity charge = new OrderExtraChargeEntity();
        charge.setOrderId(order.getId());
        charge.setRequestedBy(uploaderEscort.userId());
        charge.setReason("超时费用凭证");
        charge.setAmount(new BigDecimal("40.00"));
        charge.setEvidencePhotoUrl(chargeUrl);
        charge.setStatus(ExtraChargeStatus.PENDING);
        charge.setVersion(0);
        charge.setCreatedAt(LocalDateTime.now());
        charge.setUpdatedAt(LocalDateTime.now());
        orderExtraChargeMapper.insert(charge);

        mockMvc.perform(get(chargeUrl)
                        .header("Authorization", "Bearer " + orderFamily.token()))
                .andExpect(status().isOk())
                .andExpect(content().bytes(pngBytes));

        mockMvc.perform(get(chargeUrl)
                        .header("Authorization", "Bearer " + otherFamily.token()))
                .andExpect(status().isForbidden());

        String fakeFileName = "spoofed-" + shortId() + ".png";
        Path uploadRoot = Path.of(appProperties.getUpload().getDir()).toAbsolutePath().normalize();
        Files.createDirectories(uploadRoot);
        Path fakeFilePath = uploadRoot.resolve(fakeFileName);
        Files.write(fakeFilePath, "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
        try {
            mockMvc.perform(get("/api/v1/files/" + fakeFileName)
                            .header("Authorization", "Bearer " + admin.token()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));
        } finally {
            Files.deleteIfExists(fakeFilePath);
        }
    }

    @Test
    void shouldDetectAllThreePatrolAnomaliesIdempotentlyHandleAlertsAndExposeAuditAndDashboard() throws Exception {
        assertThat(auditLogWriter).isInstanceOf(AuditLogService.class);
        assertThat(idempotencyExecutor).isInstanceOf(IdempotencyService.class);

        RegisteredAccount family = registerAndLogin("ops_fam_" + shortId(), UserRole.FAMILY);
        RegisteredAccount escort = registerAndLogin("ops_esc_" + shortId(), UserRole.ESCORT);
        RegisteredAccount escortPending = registerAndLogin("ops_pend_" + shortId(), UserRole.ESCORT);
        RegisteredAccount admin = createAdminAndLogin("ops_adm_" + shortId());

        insertEscortProfile(escort.userId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(escortPending.userId(), EscortAuditStatus.PENDING);

        ElderProfileEntity elder = insertElder(family.userId(), "吴大伯");
        LocalDateTime now = LocalDateTime.now();

        EscortOrderEntity lateOrder = insertOrder(
                family.userId(),
                elder.getId(),
                escort.userId(),
                "浙大一院庆春院区-" + shortId(),
                OrderStatus.ACCEPTED,
                now.minusMinutes(35),
                now.minusHours(2),
                null
        );

        EscortOrderEntity stagnantOrder = insertOrder(
                family.userId(),
                elder.getId(),
                escort.userId(),
                "浙大二院解放路院区-" + shortId(),
                OrderStatus.IN_SERVICE,
                now.minusHours(3),
                now.minusHours(4),
                now.minusHours(3)
        );
        insertMilestone(stagnantOrder.getId(), MilestoneType.ELDER_MET, escort.userId(), now.minusMinutes(120));

        EscortOrderEntity finishedCustodyOrder = insertOrder(
                family.userId(),
                elder.getId(),
                escort.userId(),
                "邵逸夫医院庆春院区-" + shortId(),
                OrderStatus.IN_SERVICE,
                now.minusHours(1),
                now.minusHours(2),
                now.minusHours(1)
        );
        insertMilestone(finishedCustodyOrder.getId(), MilestoneType.ESCORT_FINISHED, escort.userId(), now.minusMinutes(10));
        insertCustodyItem(finishedCustodyOrder.getId(), CustodyItemStatus.IN_CUSTODY, "杭州市医保卡");

        EscortOrderEntity overdueCustodyOrder = insertOrder(
                family.userId(),
                elder.getId(),
                escort.userId(),
                "浙江省人民医院朝晖院区-" + shortId(),
                OrderStatus.IN_SERVICE,
                now.minusHours(6),
                now.minusHours(7),
                now.minusHours(6)
        );
        insertMilestone(overdueCustodyOrder.getId(), MilestoneType.EXAM_ASSIST, escort.userId(), now.minusMinutes(10));
        insertCustodyItem(overdueCustodyOrder.getId(), CustodyItemStatus.IN_CUSTODY, "病理切片样本");

        EscortOrderEntity healthyOrder = insertOrder(
                family.userId(),
                elder.getId(),
                escort.userId(),
                "杭州市第一人民医院-" + shortId(),
                OrderStatus.ACCEPTED,
                now.plusHours(3),
                now.minusMinutes(15),
                null
        );
        insertCustodyItem(healthyOrder.getId(), CustodyItemStatus.RETURNED, "居民身份证");

        mockMvc.perform(post("/api/v1/admin/patrol/run")
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.FORBIDDEN.getCode()));

        mockMvc.perform(get("/api/v1/admin/alerts")
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + family.token()))
                .andExpect(status().isForbidden());

        MvcResult firstPatrol = mockMvc.perform(post("/api/v1/admin/patrol/run")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andReturn();
        JsonNode firstSummary = objectMapper.readTree(firstPatrol.getResponse().getContentAsString()).path("data");
        assertThat(firstSummary.path("lateArrivalCreated").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(firstSummary.path("milestoneStagnantCreated").asInt()).isGreaterThanOrEqualTo(1);
        assertThat(firstSummary.path("unreturnedCustodyCreated").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(firstSummary.path("totalCreated").asInt()).isGreaterThanOrEqualTo(4);

        OrderAlertEntity lateAlert = findAlertByKey("LATE_ARRIVAL:" + lateOrder.getId());
        OrderAlertEntity stagnantAlert = findAlertByKey("MILESTONE_STAGNANT:" + stagnantOrder.getId());
        OrderAlertEntity finishedCustodyAlert = findAlertByKey("UNRETURNED_CUSTODY:" + finishedCustodyOrder.getId());
        OrderAlertEntity overdueCustodyAlert = findAlertByKey("UNRETURNED_CUSTODY:" + overdueCustodyOrder.getId());

        assertThat(lateAlert).isNotNull();
        assertThat(lateAlert.getAlertType()).isEqualTo(AlertType.LATE_ARRIVAL);
        assertThat(lateAlert.getSeverity()).isEqualTo("HIGH");
        assertThat(lateAlert.getStatus()).isEqualTo(AlertStatus.OPEN);

        assertThat(stagnantAlert).isNotNull();
        assertThat(stagnantAlert.getAlertType()).isEqualTo(AlertType.MILESTONE_STAGNANT);
        assertThat(stagnantAlert.getSeverity()).isEqualTo("WARN");

        assertThat(finishedCustodyAlert).isNotNull();
        assertThat(finishedCustodyAlert.getAlertType()).isEqualTo(AlertType.UNRETURNED_CUSTODY);
        assertThat(finishedCustodyAlert.getSeverity()).isEqualTo("CRITICAL");

        assertThat(overdueCustodyAlert).isNotNull();
        assertThat(overdueCustodyAlert.getAlertType()).isEqualTo(AlertType.UNRETURNED_CUSTODY);
        assertThat(overdueCustodyAlert.getSeverity()).isEqualTo("CRITICAL");

        Long healthyAlertCount = orderAlertMapper.selectCount(
                new LambdaQueryWrapper<OrderAlertEntity>().eq(OrderAlertEntity::getOrderId, healthyOrder.getId())
        );
        assertThat(healthyAlertCount).isZero();

        mockMvc.perform(post("/api/v1/admin/patrol/run")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lateArrivalCreated").value(0))
                .andExpect(jsonPath("$.data.milestoneStagnantCreated").value(0))
                .andExpect(jsonPath("$.data.unreturnedCustodyCreated").value(0))
                .andExpect(jsonPath("$.data.totalCreated").value(0))
                .andExpect(jsonPath("$.data.lateArrivalScanned").value(0))
                .andExpect(jsonPath("$.data.milestoneStagnantScanned").value(0))
                .andExpect(jsonPath("$.data.unreturnedCustodyScanned").value(0));

        mockMvc.perform(get("/api/v1/admin/alerts")
                        .param("status", "OPEN")
                        .param("alertType", "UNRETURNED_CUSTODY")
                        .param("page", "1")
                        .param("size", "20")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[?(@.id == " + finishedCustodyAlert.getId() + ")].severity").value("CRITICAL"));

        mockMvc.perform(post("/api/v1/admin/alerts/" + finishedCustodyAlert.getId() + "/handle")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "HANDLED",
                                "handledNote", "已联系陪诊员并核实医保卡归还中"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("HANDLED"))
                .andExpect(jsonPath("$.data.handledBy").value(admin.userId()))
                .andExpect(jsonPath("$.data.handledNote").value("已联系陪诊员并核实医保卡归还中"))
                .andExpect(jsonPath("$.data.handledAt").isNotEmpty());

        mockMvc.perform(post("/api/v1/admin/alerts/" + lateAlert.getId() + "/handle")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "RESOLVED",
                                "handledNote", "已确认到达院区"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("HANDLED"));

        mockMvc.perform(post("/api/v1/admin/alerts/" + stagnantAlert.getId() + "/handle")
                        .header("Authorization", "Bearer " + admin.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "status", "OPEN",
                                "handledNote", "非法状态"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BAD_REQUEST.getCode()));

        MvcResult dashboardResult = mockMvc.perform(get("/api/v1/admin/dashboard/summary")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.escortCountsByAuditStatus.APPROVED").isNumber())
                .andExpect(jsonPath("$.data.orderCountsByStatus.IN_SERVICE").isNumber())
                .andReturn();
        JsonNode dashboard = objectMapper.readTree(dashboardResult.getResponse().getContentAsString()).path("data");
        assertThat(dashboard.path("escortCountsByAuditStatus").path("APPROVED").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(dashboard.path("escortCountsByAuditStatus").path("PENDING").asLong()).isGreaterThanOrEqualTo(1L);
        assertThat(dashboard.path("orderCountsByStatus").path("IN_SERVICE").asLong()).isGreaterThanOrEqualTo(3L);
        assertThat(dashboard.path("openAlertsCount").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(dashboard.path("unreturnedCustodyCount").asLong()).isGreaterThanOrEqualTo(2L);
        assertThat(dashboard.path("hospitalOrderCounts").findValuesAsText("hospitalName"))
                .contains(lateOrder.getHospitalName(), finishedCustodyOrder.getHospitalName());

        MvcResult auditLogsResult = mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .param("action", "ALERT_HANDLE")
                        .param("resourceType", "ORDER_ALERT")
                        .param("actorUserId", String.valueOf(admin.userId()))
                        .param("page", "1")
                        .param("size", "10")
                        .header("Authorization", "Bearer " + admin.token()))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode auditRecords = objectMapper.readTree(auditLogsResult.getResponse().getContentAsString())
                .path("data").path("records");
        assertThat(auditRecords).hasSizeGreaterThanOrEqualTo(2);
        long firstLogId = auditRecords.get(0).path("id").asLong();
        long secondLogId = auditRecords.get(1).path("id").asLong();
        assertThat(firstLogId).isGreaterThan(secondLogId);
    }

    @Test
    void shouldReplayIdempotentRequestsRejectConflictsHandleExpiredAndProtectOuterTransactions() {
        long userId = 9001L;
        String path = "/api/v1/orders";
        String key = "idem-ops-" + shortId();
        Map<String, Object> payload = Map.of("hospital", "浙大一院庆春院区", "amount", 199);

        AtomicInteger counter = new AtomicInteger(0);
        String first = idempotencyExecutor.execute(
                userId,
                path,
                key,
                payload,
                String.class,
                () -> "order-" + counter.incrementAndGet()
        );
        String replayed = idempotencyExecutor.execute(
                userId,
                path,
                key,
                payload,
                String.class,
                () -> "order-" + counter.incrementAndGet()
        );
        assertThat(first).isEqualTo("order-1");
        assertThat(replayed).isEqualTo("order-1");
        assertThat(counter.get()).isEqualTo(1);

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                key,
                Map.of("hospital", "浙大二院解放路院区", "amount", 369),
                String.class,
                () -> "should-not-run"
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);

        TransactionTemplate outerTx = new TransactionTemplate(transactionManager);
        outerTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        String txMarker = "outer-tx-" + shortId();
        String outerReplay = outerTx.execute(status -> {
            String res = idempotencyExecutor.execute(
                    userId,
                    path,
                    key,
                    payload,
                    String.class,
                    () -> "never-run"
            );
            auditLogWriter.record(userId, "FAMILY", "OUTER_TX_VERIFY", "ORDER", txMarker, "outer-ok");
            return res;
        });
        assertThat(outerReplay).isEqualTo("order-1");
        Long persistedOuterLog = auditLogMapper.selectCount(
                new LambdaQueryWrapper<AuditLogEntity>().eq(AuditLogEntity::getResourceId, txMarker)
        );
        assertThat(persistedOuterLog).isEqualTo(1L);

        String processingKey = "idem-proc-" + shortId();
        IdempotencyRecordEntity processingRecord = new IdempotencyRecordEntity();
        processingRecord.setIdempotencyKey(processingKey);
        processingRecord.setUserId(userId);
        processingRecord.setRequestPath(path);
        processingRecord.setRequestHash(HashUtils.sha256Hex("{\"step\":1}"));
        processingRecord.setStatus("PROCESSING");
        processingRecord.setExpiresAt(LocalDateTime.now().plusHours(1));
        processingRecord.setCreatedAt(LocalDateTime.now());
        idempotencyRecordMapper.insert(processingRecord);

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                processingKey,
                Map.of("step", 1),
                String.class,
                () -> "blocked"
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);

        String expiredKey = "idem-exp-" + shortId();
        IdempotencyRecordEntity expiredRecord = new IdempotencyRecordEntity();
        expiredRecord.setIdempotencyKey(expiredKey);
        expiredRecord.setUserId(userId);
        expiredRecord.setRequestPath(path);
        expiredRecord.setRequestHash("old-hash");
        expiredRecord.setStatus("COMPLETED");
        expiredRecord.setResponseStatus(200);
        expiredRecord.setResponseBody("\"stale-response\"");
        expiredRecord.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        expiredRecord.setCreatedAt(LocalDateTime.now().minusHours(25));
        idempotencyRecordMapper.insert(expiredRecord);

        String freshResult = idempotencyExecutor.execute(
                userId,
                path,
                expiredKey,
                Map.of("fresh", true),
                String.class,
                () -> "fresh-after-expiry"
        );
        assertThat(freshResult).isEqualTo("fresh-after-expiry");

        String failKey = "idem-fail-" + shortId();
        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                failKey,
                Map.of("try", 1),
                String.class,
                () -> {
                    throw new BizException(ErrorCode.BAD_REQUEST, "模拟失败");
                }
        )).isInstanceOf(BizException.class);

        String retryAfterFailure = idempotencyExecutor.execute(
                userId,
                path,
                failKey,
                Map.of("try", 1),
                String.class,
                () -> "recovered"
        );
        assertThat(retryAfterFailure).isEqualTo("recovered");
    }

    @Test
    void shouldUseShortProcessingLeasePreserveRuntimeExceptionAndReclaimExpiredProcessingRecord() {
        long userId = 9002L;
        String path = "/api/v1/orders";

        String leaseKey = "idem-lease-" + shortId();
        LocalDateTime beforeExec = LocalDateTime.now();
        AtomicReference<LocalDateTime> processingExpiresAt = new AtomicReference<>();
        String leaseResult = idempotencyExecutor.execute(
                userId,
                path,
                leaseKey,
                Map.of("lease", true),
                String.class,
                () -> {
                    IdempotencyRecordEntity inFlight = idempotencyRecordMapper.selectOne(
                            new LambdaQueryWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getUserId, userId)
                                    .eq(IdempotencyRecordEntity::getRequestPath, path)
                                    .eq(IdempotencyRecordEntity::getIdempotencyKey, leaseKey)
                    );
                    assertThat(inFlight).isNotNull();
                    assertThat(inFlight.getStatus()).isEqualTo("PROCESSING");
                    processingExpiresAt.set(inFlight.getExpiresAt());
                    return "lease-ok";
                }
        );
        assertThat(leaseResult).isEqualTo("lease-ok");
        assertThat(processingExpiresAt.get()).isNotNull();
        assertThat(processingExpiresAt.get()).isBefore(beforeExec.plusMinutes(5));

        IdempotencyRecordEntity completed = idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, userId)
                        .eq(IdempotencyRecordEntity::getRequestPath, path)
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, leaseKey)
        );
        assertThat(completed).isNotNull();
        assertThat(completed.getStatus()).isEqualTo("COMPLETED");
        assertThat(completed.getExpiresAt()).isAfter(beforeExec.plusHours(23));

        String runtimeFailKey = "idem-rt-fail-" + shortId();
        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                runtimeFailKey,
                Map.of("attempt", 1),
                String.class,
                () -> {
                    throw new IllegalStateException("downstream-boom");
                }
        )).isInstanceOf(IllegalStateException.class)
                .hasMessage("downstream-boom");

        String retriedResult = idempotencyExecutor.execute(
                userId,
                path,
                runtimeFailKey,
                Map.of("attempt", 1),
                String.class,
                () -> "retried-ok"
        );
        assertThat(retriedResult).isEqualTo("retried-ok");

        String expiredProcessingKey = "idem-proc-exp-" + shortId();
        IdempotencyRecordEntity staleProcessing = new IdempotencyRecordEntity();
        staleProcessing.setIdempotencyKey(expiredProcessingKey);
        staleProcessing.setUserId(userId);
        staleProcessing.setRequestPath(path);
        staleProcessing.setRequestHash(HashUtils.sha256Hex("{\"reclaim\":true}"));
        staleProcessing.setStatus("PROCESSING");
        staleProcessing.setExpiresAt(LocalDateTime.now().minusSeconds(10));
        staleProcessing.setCreatedAt(LocalDateTime.now().minusMinutes(3));
        idempotencyRecordMapper.insert(staleProcessing);

        String reclaimed = idempotencyExecutor.execute(
                userId,
                path,
                expiredProcessingKey,
                Map.of("reclaim", true),
                String.class,
                () -> "reclaimed-after-lease-expiry"
        );
        assertThat(reclaimed).isEqualTo("reclaimed-after-lease-expiry");
    }

    @Test
    void shouldMarkUncertainOnPostActionPersistenceFailureAndFenceReclaimedRows() {
        long userId = 9003L;
        String path = "/api/v1/orders";

        String uncertainKey = "idem-uncertain-" + shortId();
        Map<String, Object> uncertainPayload = Map.of("op", "create-order", "amount", 299);
        AtomicInteger actionExecutions = new AtomicInteger(0);
        LocalDateTime beforeRun = LocalDateTime.now();

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                uncertainKey,
                uncertainPayload,
                Object.class,
                () -> {
                    actionExecutions.incrementAndGet();
                    Map<String, Object> cyclic = new HashMap<>();
                    cyclic.put("self", cyclic);
                    return cyclic;
                }
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INTERNAL_ERROR);

        assertThat(actionExecutions.get()).isEqualTo(1);
        IdempotencyRecordEntity uncertainRecord = idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, userId)
                        .eq(IdempotencyRecordEntity::getRequestPath, path)
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, uncertainKey)
        );
        assertThat(uncertainRecord).isNotNull();
        assertThat(uncertainRecord.getStatus()).isEqualTo("UNCERTAIN");
        assertThat(uncertainRecord.getExpiresAt()).isAfter(beforeRun.plusHours(23));

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                uncertainKey,
                uncertainPayload,
                Object.class,
                () -> {
                    actionExecutions.incrementAndGet();
                    return "must-not-reexecute";
                }
        )).isInstanceOf(BizException.class)
                .hasMessage("请求可能已执行，请查询结果确认，切勿重复提交")
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);
        assertThat(actionExecutions.get()).isEqualTo(1);

        String fenceKey = "idem-fence-" + shortId();
        Map<String, Object> fencePayload = Map.of("op", "fence-reclaim");
        AtomicReference<Long> firstRecordId = new AtomicReference<>();
        AtomicReference<Long> reclaimedRecordId = new AtomicReference<>();

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                fenceKey,
                fencePayload,
                String.class,
                () -> {
                    IdempotencyRecordEntity inFlight = idempotencyRecordMapper.selectOne(
                            new LambdaQueryWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getUserId, userId)
                                    .eq(IdempotencyRecordEntity::getRequestPath, path)
                                    .eq(IdempotencyRecordEntity::getIdempotencyKey, fenceKey)
                    );
                    assertThat(inFlight).isNotNull();
                    assertThat(inFlight.getStatus()).isEqualTo("PROCESSING");
                    firstRecordId.set(inFlight.getId());

                    idempotencyRecordMapper.update(
                            null,
                            new LambdaUpdateWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getId, inFlight.getId())
                                    .set(IdempotencyRecordEntity::getExpiresAt, LocalDateTime.now().minusSeconds(10))
                    );

                    String newOwnerResult = idempotencyExecutor.execute(
                            userId,
                            path,
                            fenceKey,
                            fencePayload,
                            String.class,
                            () -> "new-owner-result"
                    );
                    assertThat(newOwnerResult).isEqualTo("new-owner-result");

                    IdempotencyRecordEntity reclaimedRow = idempotencyRecordMapper.selectOne(
                            new LambdaQueryWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getUserId, userId)
                                    .eq(IdempotencyRecordEntity::getRequestPath, path)
                                    .eq(IdempotencyRecordEntity::getIdempotencyKey, fenceKey)
                    );
                    assertThat(reclaimedRow).isNotNull();
                    assertThat(reclaimedRow.getId()).isNotEqualTo(inFlight.getId());
                    reclaimedRecordId.set(reclaimedRow.getId());

                    return "stale-worker-result";
                }
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);

        IdempotencyRecordEntity afterStaleFinish = idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, userId)
                        .eq(IdempotencyRecordEntity::getRequestPath, path)
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, fenceKey)
        );
        assertThat(afterStaleFinish).isNotNull();
        assertThat(afterStaleFinish.getId()).isEqualTo(reclaimedRecordId.get());
        assertThat(afterStaleFinish.getId()).isNotEqualTo(firstRecordId.get());
        assertThat(afterStaleFinish.getStatus()).isEqualTo("COMPLETED");
        assertThat(afterStaleFinish.getResponseBody()).isEqualTo("\"new-owner-result\"");

        String replayedWinner = idempotencyExecutor.execute(
                userId,
                path,
                fenceKey,
                fencePayload,
                String.class,
                () -> "never-run"
        );
        assertThat(replayedWinner).isEqualTo("new-owner-result");

        String statusFenceKey = "idem-status-fence-" + shortId();
        Map<String, Object> statusFencePayload = Map.of("op", "status-fence");
        assertThatThrownBy(() -> idempotencyExecutor.execute(
                userId,
                path,
                statusFenceKey,
                statusFencePayload,
                String.class,
                () -> {
                    IdempotencyRecordEntity inFlight = idempotencyRecordMapper.selectOne(
                            new LambdaQueryWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getUserId, userId)
                                    .eq(IdempotencyRecordEntity::getRequestPath, path)
                                    .eq(IdempotencyRecordEntity::getIdempotencyKey, statusFenceKey)
                    );
                    assertThat(inFlight).isNotNull();
                    idempotencyRecordMapper.update(
                            null,
                            new LambdaUpdateWrapper<IdempotencyRecordEntity>()
                                    .eq(IdempotencyRecordEntity::getId, inFlight.getId())
                                    .set(IdempotencyRecordEntity::getStatus, "COMPLETED")
                                    .set(IdempotencyRecordEntity::getResponseStatus, 200)
                                    .set(IdempotencyRecordEntity::getResponseBody, "\"already-finalized\"")
                                    .set(IdempotencyRecordEntity::getExpiresAt, LocalDateTime.now().plusHours(24))
                    );
                    return "stale-same-id-overwrite";
                }
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);

        IdempotencyRecordEntity statusFencedRow = idempotencyRecordMapper.selectOne(
                new LambdaQueryWrapper<IdempotencyRecordEntity>()
                        .eq(IdempotencyRecordEntity::getUserId, userId)
                        .eq(IdempotencyRecordEntity::getRequestPath, path)
                        .eq(IdempotencyRecordEntity::getIdempotencyKey, statusFenceKey)
        );
        assertThat(statusFencedRow).isNotNull();
        assertThat(statusFencedRow.getStatus()).isEqualTo("COMPLETED");
        assertThat(statusFencedRow.getResponseBody()).isEqualTo("\"already-finalized\"");
    }

    private String uploadPngAndReturnFileName(String token, byte[] pngBytes) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "proof.png", "image/png", pngBytes);
        MvcResult result = mockMvc.perform(multipart("/api/v1/files/upload")
                        .file(file)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .path("data").path("fileName").asText();
    }

    private OrderAlertEntity findAlertByKey(String alertKey) {
        return orderAlertMapper.selectOne(
                new LambdaQueryWrapper<OrderAlertEntity>().eq(OrderAlertEntity::getAlertKey, alertKey)
        );
    }

    private void insertEscortProfile(Long userId, EscortAuditStatus status) {
        EscortProfileEntity profile = new EscortProfileEntity();
        profile.setUserId(userId);
        profile.setRealName("陪诊师-" + userId);
        profile.setIdCardMasked("330102********1234");
        profile.setCertificateNo("HZ-OPS-" + shortId());
        profile.setServiceArea("杭州市");
        profile.setAuditStatus(status);
        profile.setCompletedOrders(0);
        profile.setRatingAvg(new BigDecimal("5.00"));
        profile.setRatingCount(0);
        profile.setCreatedAt(LocalDateTime.now());
        profile.setUpdatedAt(LocalDateTime.now());
        escortProfileMapper.insert(profile);
    }

    private ElderProfileEntity insertElder(Long familyUserId, String name) {
        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(familyUserId);
        elder.setName(name);
        elder.setAge(79);
        elder.setPhone("13800130001");
        elder.setPhoneMasked("138****0001");
        elder.setEmergencyContactName("吴女士");
        elder.setEmergencyContactPhone("13900130002");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);
        return elder;
    }

    private EscortOrderEntity insertOrder(
            Long familyUserId,
            Long elderId,
            Long escortUserId,
            String hospitalName,
            OrderStatus status,
            LocalDateTime appointmentTime,
            LocalDateTime acceptedAt,
            LocalDateTime arrivedAt
    ) {
        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(familyUserId);
        order.setElderId(elderId);
        order.setEscortUserId(escortUserId);
        order.setHospitalName(hospitalName);
        order.setDepartmentName("内科");
        order.setPackageType(PackageType.HALF_DAY);
        order.setAppointmentTime(appointmentTime);
        order.setBaseAmount(PackageType.HALF_DAY.getBasePrice());
        order.setExtraAmount(BigDecimal.ZERO);
        order.setTotalAmount(PackageType.HALF_DAY.getBasePrice());
        order.setStatus(status);
        order.setVersion(0);
        order.setAcceptedAt(acceptedAt);
        order.setArrivedAt(arrivedAt);
        order.setCreatedAt(LocalDateTime.now().minusHours(8));
        order.setUpdatedAt(LocalDateTime.now());
        escortOrderMapper.insert(order);
        return order;
    }

    private void insertMilestone(Long orderId, MilestoneType type, Long actorUserId, LocalDateTime occurredAt) {
        OrderMilestoneEntity milestone = new OrderMilestoneEntity();
        milestone.setOrderId(orderId);
        milestone.setMilestoneType(type);
        milestone.setActorUserId(actorUserId);
        milestone.setOccurredAt(occurredAt);
        milestone.setCreatedAt(occurredAt);
        orderMilestoneMapper.insert(milestone);
    }

    private void insertCustodyItem(Long orderId, CustodyItemStatus status, String itemName) {
        CustodyItemEntity item = new CustodyItemEntity();
        item.setOrderId(orderId);
        item.setItemType(CustodyItemType.MEDICAL_INSURANCE_CARD);
        item.setItemName(itemName);
        item.setStatus(status);
        item.setVersion(0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        custodyItemMapper.insert(item);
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
