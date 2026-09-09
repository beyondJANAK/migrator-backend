package com.migrator.app.service.settings;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.storage.MinioService;
import com.migrator.app.core.storage.StorageBuckets;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.common.NullAwareBeanUtils;
import com.migrator.app.dto.req.settings.SystemMetadataReq;
import com.migrator.app.dto.res.settings.SystemBrandRes;
import com.migrator.app.dto.res.settings.SystemMetadataRes;
import com.migrator.app.entity.settings.SystemMetadata;
import com.migrator.app.repo.settings.SystemMetadataRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;

import static com.migrator.app.core.utils.common.StringUtils.extensionOf;

@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMetadataService {

    private final NullAwareBeanUtils nullAwareBeanUtils;

    /** What this system is called until somebody changes it. */
    public static final String DEFAULT_NAME = "Migrator";

    /** Formats a browser will render inline in a PDF. */
    private static final Set<String> LOGO_TYPES = Set.of("png", "jpg", "jpeg", "gif", "webp");

    private static final long MAX_LOGO_BYTES = 1024L * 1024;

    private final SystemMetadataRepository repository;
    private final MinioService minioService;
    private final String className = this.getClass().getName();

    /** The identity as the settings screen, the shell and the PDF builder need it — logo included. */
    public SystemMetadataRes get() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return toRes(current(), true);
    }

    public SystemBrandRes brand() {
        return repository.findCurrent()
                .map(metadata -> nullAwareBeanUtils.copy(metadata, SystemBrandRes::new))
                .orElseGet(() -> SystemBrandRes.builder().name(DEFAULT_NAME).build());
    }

    @Transactional
    public SystemMetadataRes save(SystemMetadataReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        SystemMetadata metadata = current();
        nullAwareBeanUtils.copyProperties(req, metadata);
        // The logo is deliberately untouched. It is uploaded separately, and a text save that
        // silently cleared it would be the most annoying possible behaviour.
        return toRes(repository.save(metadata), true);
    }

    @Transactional
    public SystemMetadataRes uploadLogo(MultipartFile file) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Choose an image to upload.");
        }
        String extension = extensionOf(file.getOriginalFilename());
        if (!LOGO_TYPES.contains(extension)) {
            throw new BadRequestException("The logo must be a PNG, JPG, GIF or WebP image.");
        }
        if (file.getSize() > MAX_LOGO_BYTES) {
            throw new BadRequestException("That image is " + (file.getSize() / 1024)
                    + "KB. The limit is " + (MAX_LOGO_BYTES / 1024)
                    + "KB, because the logo is embedded in every page load and every report.");
        }

        SystemMetadata metadata = current();
        String previousKey = metadata.getLogoObjectKey();
        String objectKey = "logo/" + UUID.randomUUID() + "." + extension;
        try {
            minioService.upload(StorageBuckets.BRANDING, objectKey, file.getInputStream(),
                    file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new BadRequestException("That image could not be stored: " + e.getMessage());
        }

        metadata.setLogoObjectKey(objectKey);
        metadata.setLogoContentType(file.getContentType());
        metadata.setLogoFileName(file.getOriginalFilename());
        repository.save(metadata);

        // Only after the new one is safely stored and recorded: losing the old logo because the
        // replacement failed to upload would be worse than an orphaned object in storage.
        removeQuietly(previousKey);
        return toRes(metadata, true);
    }

    @Transactional
    public SystemMetadataRes removeLogo() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        SystemMetadata metadata = current();
        String key = metadata.getLogoObjectKey();
        metadata.setLogoObjectKey(null);
        metadata.setLogoContentType(null);
        metadata.setLogoFileName(null);
        repository.save(metadata);
        removeQuietly(key);
        return toRes(metadata, false);
    }

    @Transactional
    protected SystemMetadata current() {
        return repository.findCurrent().orElseGet(() ->
                repository.save(SystemMetadata.builder().name(DEFAULT_NAME).build()));
    }

    private SystemMetadataRes toRes(SystemMetadata metadata, boolean withLogo) {
        SystemMetadataRes mappedSystemMetadataRes = nullAwareBeanUtils.copy(metadata, SystemMetadataRes::new);
        mappedSystemMetadataRes.setLogoDataUri(withLogo ? logoDataUri(metadata) : null);
        mappedSystemMetadataRes.setConfigured(metadata.getName() != null && !metadata.getName().isBlank());
        return mappedSystemMetadataRes;
    }

    private String logoDataUri(SystemMetadata metadata) {
        if (metadata.getLogoObjectKey() == null) {
            return null;
        }
        try (InputStream stream = minioService.download(StorageBuckets.BRANDING,
                metadata.getLogoObjectKey())) {
            byte[] bytes = stream.readAllBytes();
            String type = metadata.getLogoContentType() == null
                    ? "image/png" : metadata.getLogoContentType();
            return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(bytes);
        } catch (IOException | RuntimeException e) {
            log.warn("System logo could not be read: {}", e.getMessage());
            return null;
        }
    }

    private void removeQuietly(String objectKey) {
        if (objectKey == null) {
            return;
        }
        try {
            minioService.delete(StorageBuckets.BRANDING, objectKey);
        } catch (RuntimeException e) {
            log.warn("Could not remove old logo {}: {}", objectKey, e.getMessage());
        }
    }

}
