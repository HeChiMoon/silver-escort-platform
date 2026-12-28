package com.silverescort.ops;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.entity.AuditLogEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.AuditLogMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.ops.dto.FileUploadResponse;
import com.silverescort.ops.mapper.OpsPatrolMapper;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class FileStorageService {

    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");
    private static final Set<String> ALLOWED_MIME_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final AppProperties appProperties;
    private final AuditLogWriter auditLogWriter;
    private final AuditLogMapper auditLogMapper;
    private final EscortProfileMapper escortProfileMapper;
    private final OpsPatrolMapper opsPatrolMapper;
    private final OrderAccessHelper orderAccessHelper;

    public FileStorageService(
            AppProperties appProperties,
            AuditLogWriter auditLogWriter,
            AuditLogMapper auditLogMapper,
            EscortProfileMapper escortProfileMapper,
            OpsPatrolMapper opsPatrolMapper,
            OrderAccessHelper orderAccessHelper
    ) {
        this.appProperties = appProperties;
        this.auditLogWriter = auditLogWriter;
        this.auditLogMapper = auditLogMapper;
        this.escortProfileMapper = escortProfileMapper;
        this.opsPatrolMapper = opsPatrolMapper;
        this.orderAccessHelper = orderAccessHelper;
    }

    public FileUploadResponse upload(AuthUser currentUser, MultipartFile file) {
        if (currentUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        long maxBytes = appProperties.getUpload().getMaxBytes();
        if (file.getSize() > maxBytes) {
            throw new BizException(ErrorCode.PAYLOAD_TOO_LARGE, "上传文件超出最大限制");
        }

        String declaredMime = normalizeMimeType(file.getContentType());
        if (declaredMime == null || !ALLOWED_MIME_TYPES.contains(declaredMime)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅支持上传 JPG、PNG 或 WEBP 格式图片");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取上传文件失败", ex);
        }

        if (bytes.length == 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        if (bytes.length > maxBytes) {
            throw new BizException(ErrorCode.PAYLOAD_TOO_LARGE, "上传文件超出最大限制");
        }

        DetectedImage detected = detectImageByMagicBytes(bytes);
        if (detected == null || !detected.contentType().equals(declaredMime)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "文件二进制内容校验失败，仅允许真实图片文件");
        }

        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + detected.extension();
        String sha256 = HashUtils.sha256Hex(bytes);

        Path rootDir = resolveUploadRoot();
        Path targetPath = resolveSafeTargetPath(rootDir, fileName);
        try {
            Files.createDirectories(rootDir);
            Files.write(targetPath, bytes);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "保存上传文件失败", ex);
        }

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "FILE_UPLOAD",
                "FILE",
                fileName,
                "contentType=" + detected.contentType() + ",size=" + bytes.length + ",sha256=" + sha256
        );

        return new FileUploadResponse(
                fileName,
                "/api/v1/files/" + fileName,
                sha256,
                detected.contentType(),
                bytes.length
        );
    }

    public Path assertFileAccessible(String fileName, AuthUser currentUser) {
        if (currentUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        validateSafeFileName(fileName);
        Path rootDir = resolveUploadRoot();
        Path targetPath = resolveSafeTargetPath(rootDir, fileName);
        if (!Files.exists(targetPath) || !Files.isRegularFile(targetPath)) {
            throw new BizException(ErrorCode.NOT_FOUND, "文件不存在");
        }

        assertCanAccessFile(fileName, currentUser);
        return targetPath;
    }

    public StoredFile loadFile(String fileName, AuthUser currentUser) {
        Path targetPath = assertFileAccessible(fileName, currentUser);

        byte[] bytes;
        try {
            bytes = Files.readAllBytes(targetPath);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "读取文件失败", ex);
        }

        DetectedImage detected = detectImageByMagicBytes(bytes);
        if (detected == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不允许下载非图片类型文件");
        }
        return new StoredFile(fileName, detected.contentType(), bytes);
    }

    private void assertCanAccessFile(String fileName, AuthUser currentUser) {
        if (currentUser.role() == UserRole.ADMIN) {
            return;
        }
        Long uploadCount = auditLogMapper.selectCount(
                new LambdaQueryWrapper<AuditLogEntity>()
                        .eq(AuditLogEntity::getAction, "FILE_UPLOAD")
                        .eq(AuditLogEntity::getResourceType, "FILE")
                        .eq(AuditLogEntity::getResourceId, fileName)
                        .eq(AuditLogEntity::getActorUserId, currentUser.userId())
        );
        if (uploadCount != null && uploadCount > 0L) {
            return;
        }

        String fileUrl = "/api/v1/files/" + fileName;
        Long certRefCount = escortProfileMapper.selectCount(
                new LambdaQueryWrapper<EscortProfileEntity>()
                        .eq(EscortProfileEntity::getUserId, currentUser.userId())
                        .eq(EscortProfileEntity::getCertificatePhotoUrl, fileUrl)
        );
        if (certRefCount != null && certRefCount > 0L) {
            return;
        }

        List<Long> referencedOrderIds = opsPatrolMapper.findOrderIdsReferencingFileUrl(fileUrl);
        if (referencedOrderIds != null) {
            for (Long orderId : referencedOrderIds) {
                if (orderId == null) {
                    continue;
                }
                try {
                    orderAccessHelper.requireOrderAccessible(orderId, currentUser);
                    return;
                } catch (BizException ignored) {
                }
            }
        }

        throw new BizException(ErrorCode.FORBIDDEN, "无权访问该文件");
    }

    private void validateSafeFileName(String fileName) {
        if (fileName == null
                || fileName.isBlank()
                || fileName.contains("..")
                || !SAFE_FILENAME_PATTERN.matcher(fileName).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法文件名");
        }
    }

    private Path resolveUploadRoot() {
        String configuredDir = appProperties.getUpload().getDir();
        String dir = (configuredDir == null || configuredDir.isBlank()) ? "./uploads" : configuredDir.trim();
        return Path.of(dir).toAbsolutePath().normalize();
    }

    private Path resolveSafeTargetPath(Path rootDir, String fileName) {
        Path candidate = rootDir.resolve(fileName).normalize();
        if (!candidate.startsWith(rootDir) || !Objects.equals(candidate.getParent(), rootDir)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "非法文件路径");
        }
        return candidate;
    }

    private String normalizeMimeType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            return null;
        }
        int semicolon = rawContentType.indexOf(';');
        String base = semicolon >= 0 ? rawContentType.substring(0, semicolon) : rawContentType;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private DetectedImage detectImageByMagicBytes(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return new DetectedImage("image/jpeg", "jpg");
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return new DetectedImage("image/png", "png");
        }
        if (bytes.length >= 12
                && bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return new DetectedImage("image/webp", "webp");
        }
        return null;
    }

    private record DetectedImage(String contentType, String extension) {
    }

    public record StoredFile(String fileName, String contentType, byte[] bytes) {
    }
}
