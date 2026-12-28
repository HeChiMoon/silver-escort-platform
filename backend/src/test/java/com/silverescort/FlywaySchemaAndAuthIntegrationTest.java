package com.silverescort;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.JwtTokenProvider;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.MaskingUtils;
import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.domain.enums.PackageType;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.CustodyChainLogMapper;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.IdempotencyRecordMapper;
import com.silverescort.domain.mapper.OrderAlertMapper;
import com.silverescort.domain.mapper.OrderExtraChargeMapper;
import com.silverescort.domain.mapper.OrderMilestoneMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.spi.CustodyCompletionGuard;
import com.silverescort.spi.IdempotencyExecutor;
import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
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

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class FlywaySchemaAndAuthIntegrationTest {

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
    private CustodyChainLogMapper custodyChainLogMapper;

    @Autowired
    private OrderExtraChargeMapper orderExtraChargeMapper;

    @Autowired
    private OrderAlertMapper orderAlertMapper;

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private IdempotencyRecordMapper idempotencyRecordMapper;

    @Autowired
    private OrderAccessHelper orderAccessHelper;

    @Autowired
    private CustodyCompletionGuard custodyCompletionGuard;

    @Autowired
    private IdempotencyExecutor idempotencyExecutor;

    @Test
    void shouldCreateAllElevenTablesViaFlywayV1() {
        assertThat(userMapper.selectCount(null)).isNotNull();
        assertThat(escortProfileMapper.selectCount(null)).isNotNull();
        assertThat(elderProfileMapper.selectCount(null)).isNotNull();
        assertThat(escortOrderMapper.selectCount(null)).isNotNull();
        assertThat(orderMilestoneMapper.selectCount(null)).isNotNull();
        assertThat(custodyItemMapper.selectCount(null)).isNotNull();
        assertThat(custodyChainLogMapper.selectCount(null)).isNotNull();
        assertThat(orderExtraChargeMapper.selectCount(null)).isNotNull();
        assertThat(orderAlertMapper.selectCount(null)).isNotNull();
        assertThat(auditLogMapper.selectCount(null)).isNotNull();
        assertThat(idempotencyRecordMapper.selectCount(null)).isNotNull();
    }

    @Test
    void shouldRunV2HangzhouDemoSeedCleanlyOnH2WithVerifiedBcryptPassword() {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:silver_escort_seed_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");
        dataSource.setPassword("");

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration", "classpath:db/seed")
                .load();
        flyway.migrate();

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        List<Map<String, Object>> users = jdbc.queryForList("SELECT username, password_hash, role FROM users ORDER BY id");
        assertThat(users).extracting(row -> row.get("username"))
                .containsExactlyInAnyOrder("admin", "family_hangzhou", "escort_zhang", "escort_pending");
        for (Map<String, Object> row : users) {
            String hash = (String) row.get("password_hash");
            assertThat(passwordEncoder.matches("Silver@2026", hash))
                    .as("BCrypt hash for %s must match Silver@2026", row.get("username"))
                    .isTrue();
        }

        List<String> escortStatuses = jdbc.queryForList("SELECT audit_status FROM escort_profiles", String.class);
        assertThat(escortStatuses).containsExactlyInAnyOrder("APPROVED", "PENDING");

        Integer elderCount = jdbc.queryForObject("SELECT COUNT(*) FROM elder_profiles", Integer.class);
        assertThat(elderCount).isGreaterThanOrEqualTo(1);

        List<String> hospitals = jdbc.queryForList("SELECT hospital_name FROM escort_orders", String.class);
        assertThat(hospitals).contains(
                "浙大一院庆春院区",
                "浙大二院解放路院区",
                "邵逸夫医院庆春院区",
                "浙江省人民医院朝晖院区"
        );
    }

    @Test
    void shouldRegisterLoginBlockAdminAndRejectDisabledUserTokenImmediately() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String username = "family_" + suffix;

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", "admin_" + suffix,
                                "password", "Silver@2026",
                                "displayName", "非法管理员",
                                "role", "ADMIN"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ADMIN_REGISTER_FORBIDDEN.getCode()));

        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026",
                                "displayName", "杭州家属",
                                "phone", "13812345678",
                                "role", "FAMILY"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.user.username").value(username))
                .andExpect(jsonPath("$.data.user.phoneMasked").value("138****5678"))
                .andExpect(jsonPath("$.data.user.role").value("FAMILY"))
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registerResult.getResponse().getContentAsString());
        Long userId = registerJson.path("data").path("user").path("userId").asLong();

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026",
                                "displayName", "重复账号"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(ErrorCode.USERNAME_EXISTS.getCode()));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "WrongPass123"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_CREDENTIALS.getCode()));

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", "Silver@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        mockMvc.perform(get("/api/v1/files/private-photo.jpg"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(userId))
                .andExpect(jsonPath("$.data.username").value(username));

        mockMvc.perform(get("/api/v1/orders/999999/stream").param("token", token))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/files/private-photo.jpg").param("token", token))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());

        UserEntity toDisable = userMapper.selectById(userId);
        toDisable.setEnabled(false);
        userMapper.updateById(toDisable);

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCOUNT_DISABLED.getCode()));

        mockMvc.perform(get("/api/v1/orders/999999/evidence-report.pdf").param("token", token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHORIZED.getCode()));

        Long auditCount = auditLogMapper.selectCount(
                new LambdaQueryWrapper<AuditLogEntity>().eq(AuditLogEntity::getActorUserId, userId)
        );
        assertThat(auditCount).isGreaterThanOrEqualTo(2L);
    }

    @Test
    void shouldIssueIsomorphicJwtForWeChatCode2SessionAndBlockAdminSelfBinding() throws Exception {
        String code = "wx-demo-code-" + UUID.randomUUID().toString().substring(0, 8);

        mockMvc.perform(post("/api/v1/auth/wechat-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", code,
                                "role", "ADMIN"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ADMIN_REGISTER_FORBIDDEN.getCode()));

        MvcResult firstLogin = mockMvc.perform(post("/api/v1/auth/wechat-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "code", code,
                                "displayName", "微信子女"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.role").value("FAMILY"))
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(firstLogin.getResponse().getContentAsString());
        String wxToken = firstJson.path("data").path("accessToken").asText();
        long wxUserId = firstJson.path("data").path("user").path("userId").asLong();

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + wxToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(wxUserId))
                .andExpect(jsonPath("$.data.displayName").value("微信子女"));

        MvcResult secondLogin = mockMvc.perform(post("/api/v1/auth/wechat-login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("code", code))))
                .andExpect(status().isOk())
                .andReturn();
        long secondUserId = objectMapper.readTree(secondLogin.getResponse().getContentAsString())
                .path("data").path("user").path("userId").asLong();
        assertThat(secondUserId).isEqualTo(wxUserId);
    }

    @Test
    void shouldEnforceOrderAccessAntiIdorAndImmediateBlacklistBlock() {
        UserEntity familyA = insertUser("fam_a_" + shortId(), UserRole.FAMILY);
        UserEntity familyB = insertUser("fam_b_" + shortId(), UserRole.FAMILY);
        UserEntity escortAssigned = insertUser("esc_a_" + shortId(), UserRole.ESCORT);
        UserEntity escortOther = insertUser("esc_b_" + shortId(), UserRole.ESCORT);
        UserEntity escortPending = insertUser("esc_p_" + shortId(), UserRole.ESCORT);
        UserEntity admin = insertUser("adm_" + shortId(), UserRole.ADMIN);

        EscortProfileEntity assignedProfile = insertEscortProfile(escortAssigned.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(escortOther.getId(), EscortAuditStatus.APPROVED);
        insertEscortProfile(escortPending.getId(), EscortAuditStatus.PENDING);

        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(familyA.getId());
        elder.setName("王大爷");
        elder.setAge(79);
        elder.setPhone("13900001111");
        elder.setPhoneMasked("139****1111");
        elder.setEmergencyContactName("王先生");
        elder.setEmergencyContactPhone("13900002222");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(familyA.getId());
        order.setElderId(elder.getId());
        order.setEscortUserId(escortAssigned.getId());
        order.setHospitalName("浙大一院庆春院区");
        order.setDepartmentName("心内科");
        order.setPackageType(PackageType.HALF_DAY);
        order.setAppointmentTime(LocalDateTime.now().plusHours(2));
        order.setBaseAmount(PackageType.HALF_DAY.getBasePrice());
        order.setExtraAmount(BigDecimal.ZERO);
        order.setTotalAmount(PackageType.HALF_DAY.getBasePrice());
        order.setStatus(OrderStatus.ACCEPTED);
        order.setVersion(0);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        escortOrderMapper.insert(order);

        AuthUser famAUser = toAuthUser(familyA);
        AuthUser famBUser = toAuthUser(familyB);
        AuthUser assignedEscortUser = toAuthUser(escortAssigned);
        AuthUser otherEscortUser = toAuthUser(escortOther);
        AuthUser pendingEscortUser = toAuthUser(escortPending);
        AuthUser adminUser = toAuthUser(admin);

        assertThat(orderAccessHelper.requireOrderFamilyOwner(order.getId(), famAUser).getId()).isEqualTo(order.getId());
        assertThat(orderAccessHelper.requireOrderAccessible(order.getId(), famAUser).getId()).isEqualTo(order.getId());
        assertThat(orderAccessHelper.requireOrderAssignedEscort(order.getId(), assignedEscortUser).getId()).isEqualTo(order.getId());
        assertThat(orderAccessHelper.requireOrderAccessible(order.getId(), assignedEscortUser).getId()).isEqualTo(order.getId());
        assertThat(orderAccessHelper.requireOrderAccessible(order.getId(), adminUser).getId()).isEqualTo(order.getId());
        orderAccessHelper.requireAdmin(adminUser);

        assertThatThrownBy(() -> orderAccessHelper.requireOrderAccessible(order.getId(), famBUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        assertThatThrownBy(() -> orderAccessHelper.requireOrderAccessible(order.getId(), otherEscortUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        assertThatThrownBy(() -> orderAccessHelper.requireApprovedEscort(pendingEscortUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_NOT_APPROVED);

        assertThatThrownBy(() -> orderAccessHelper.requireAdmin(famAUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        assignedProfile.setAuditStatus(EscortAuditStatus.BLACKLISTED);
        escortProfileMapper.updateById(assignedProfile);

        assertThatThrownBy(() -> orderAccessHelper.requireApprovedEscort(assignedEscortUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_BLACKLISTED);

        assertThatThrownBy(() -> orderAccessHelper.requireOrderAssignedEscort(order.getId(), assignedEscortUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_BLACKLISTED);

        assertThatThrownBy(() -> orderAccessHelper.requireOrderAccessible(order.getId(), assignedEscortUser))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.ESCORT_BLACKLISTED);
    }

    @Test
    void shouldSupportFallbackSpisAndOptimisticLocking() {
        UserEntity family = insertUser("spi_fam_" + shortId(), UserRole.FAMILY);
        ElderProfileEntity elder = new ElderProfileEntity();
        elder.setFamilyUserId(family.getId());
        elder.setName("周奶奶");
        elder.setAge(75);
        elder.setPhone("13700001111");
        elder.setPhoneMasked("137****1111");
        elder.setEmergencyContactName("周女士");
        elder.setEmergencyContactPhone("13700002222");
        elder.setCreatedAt(LocalDateTime.now());
        elder.setUpdatedAt(LocalDateTime.now());
        elderProfileMapper.insert(elder);

        EscortOrderEntity order = new EscortOrderEntity();
        order.setOrderNo("SE" + UUID.randomUUID().toString().replace("-", "").substring(0, 14));
        order.setFamilyUserId(family.getId());
        order.setElderId(elder.getId());
        order.setHospitalName("邵逸夫医院庆春院区");
        order.setDepartmentName("神经内科");
        order.setPackageType(PackageType.EXAM_ESCORT);
        order.setAppointmentTime(LocalDateTime.now().plusHours(3));
        order.setBaseAmount(PackageType.EXAM_ESCORT.getBasePrice());
        order.setExtraAmount(BigDecimal.ZERO);
        order.setTotalAmount(PackageType.EXAM_ESCORT.getBasePrice());
        order.setStatus(OrderStatus.IN_SERVICE);
        order.setVersion(0);
        order.setCreatedAt(LocalDateTime.now());
        order.setUpdatedAt(LocalDateTime.now());
        escortOrderMapper.insert(order);

        EscortOrderEntity firstCopy = escortOrderMapper.selectById(order.getId());
        EscortOrderEntity staleCopy = escortOrderMapper.selectById(order.getId());
        firstCopy.setServiceNote("first-update");
        assertThat(escortOrderMapper.updateById(firstCopy)).isEqualTo(1);
        staleCopy.setServiceNote("stale-update");
        assertThat(escortOrderMapper.updateById(staleCopy)).isEqualTo(0);

        CustodyItemEntity item = new CustodyItemEntity();
        item.setOrderId(order.getId());
        item.setItemType(CustodyItemType.MEDICAL_INSURANCE_CARD);
        item.setItemName("杭州市医保卡");
        item.setStatus(CustodyItemStatus.IN_CUSTODY);
        item.setVersion(0);
        item.setCreatedAt(LocalDateTime.now());
        item.setUpdatedAt(LocalDateTime.now());
        custodyItemMapper.insert(item);

        assertThat(custodyCompletionGuard.countUnreturnedItems(order.getId())).isEqualTo(1L);
        assertThatThrownBy(() -> custodyCompletionGuard.assertOrderCanComplete(order.getId()))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNRETURNED_CUSTODY_ITEMS);

        item.setStatus(CustodyItemStatus.RETURNED);
        custodyItemMapper.updateById(item);
        assertThat(custodyCompletionGuard.countUnreturnedItems(order.getId())).isEqualTo(0L);
        custodyCompletionGuard.assertOrderCanComplete(order.getId());

        String idemKey = "idem-" + shortId();
        AtomicInteger executions = new AtomicInteger(0);
        String first = idempotencyExecutor.execute(
                family.getId(),
                "/api/v1/orders",
                idemKey,
                Map.of("elderId", elder.getId()),
                String.class,
                () -> "created-" + executions.incrementAndGet()
        );
        String replay = idempotencyExecutor.execute(
                family.getId(),
                "/api/v1/orders",
                idemKey,
                Map.of("elderId", elder.getId()),
                String.class,
                () -> "created-" + executions.incrementAndGet()
        );
        assertThat(first).isEqualTo("created-1");
        assertThat(replay).isEqualTo("created-1");
        assertThat(executions.get()).isEqualTo(1);

        assertThatThrownBy(() -> idempotencyExecutor.execute(
                family.getId(),
                "/api/v1/orders",
                idemKey,
                Map.of("elderId", elder.getId() + 1),
                String.class,
                () -> "conflict"
        )).isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.IDEMPOTENCY_CONFLICT);

        Page<UserEntity> pageResult = userMapper.selectPage(new Page<>(1, 1), null);
        assertThat(pageResult.getRecords()).hasSize(1);
        assertThat(pageResult.getTotal()).isGreaterThanOrEqualTo(1L);

        assertThat(HashUtils.sha256Hex("silver-escort")).hasSize(64);
        assertThat(MaskingUtils.maskPhone("13800138001")).isEqualTo("138****8001");
        assertThat(MaskingUtils.maskIdCard("330102198501011234")).isEqualTo("330102********1234");

        AppProperties shortSecretProps = new AppProperties();
        shortSecretProps.getJwt().setSecret("too-short");
        assertThatThrownBy(() -> new JwtTokenProvider(shortSecretProps))
                .isInstanceOf(IllegalStateException.class);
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

    private EscortProfileEntity insertEscortProfile(Long userId, EscortAuditStatus status) {
        EscortProfileEntity profile = new EscortProfileEntity();
        profile.setUserId(userId);
        profile.setRealName("测试陪诊员");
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
