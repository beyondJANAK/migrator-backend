package com.migrator.app.service.settings;

import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.storage.MinioService;
import com.migrator.app.core.storage.StorageBuckets;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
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
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What this system calls itself, everywhere it says so.
 *
 * <p>The sidebar, the browser tab and every exported report read from here. The name is
 * {@code Migrator} because that is what it is seeded as on first start, not because it is hardcoded
 * anywhere - an installation that renames itself gets the new name in all three places without a
 * rebuild, which is the whole reason this is a row rather than a constant.</p>
 *
 * <p>One row, created on first start so the application always has an identity to show. What
 * happens when it is <em>not</em> filled in is the interesting case: reports still export, with the
 * letterhead simply thinner. A platform that refused to produce a report until somebody entered an
 * address would be holding real work hostage to a cosmetic setting.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemMetadataService {

    /** What this system is called until somebody changes it. */
    public static final String DEFAULT_NAME = "Migrator";

    /** Formats a browser will render inline in a PDF. */
    private static final Set<String> LOGO_TYPES = Set.of("png", "jpg", "jpeg", "gif", "webp");

    /**
     * The largest logo accepted.
     *
     * <p>Small on purpose. It is embedded as base64 in the metadata response every page load reads,
     * and again in every PDF - so a five-megabyte photograph would be carried around constantly to
     * be drawn at about forty pixels high. A logo that will not fit in this is not a logo.</p>
     */
    private static final long MAX_LOGO_BYTES = 1024L * 1024;

    private final SystemMetadataRepository repository;
    private final MinioService minioService;
    private final String className = this.getClass().getName();

    /** The identity as the settings screen, the shell and the PDF builder need it — logo included. */
    public SystemMetadataRes get() {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return toRes(current(), true);
    }

    /**
     * The identity as text, for embedding in a report.
     *
     * <p>Never null, so every consumer renders it the same way instead of each inventing its own
     * null check.</p>
     */
    public SystemBrandRes brand() {
        SystemMetadata metadata = repository.findCurrent().orElse(null);
        if (metadata == null) {
            return SystemBrandRes.builder().name(DEFAULT_NAME).build();
        }
        return SystemBrandRes.builder()
                .name(metadata.getName())
                .address(metadata.getAddress())
                .email(metadata.getEmail())
                .phone(metadata.getPhone())
                .website(metadata.getWebsite())
                .reportFooter(metadata.getReportFooter())
                .build();
    }

    @Transactional
    public SystemMetadataRes save(SystemMetadataReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        SystemMetadata metadata = current();
        metadata.setName(req.getName());
        metadata.setAddress(req.getAddress());
        metadata.setEmail(req.getEmail());
        metadata.setPhone(req.getPhone());
        metadata.setWebsite(req.getWebsite());
        metadata.setReportFooter(req.getReportFooter());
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

    // --- internals -------------------------------------------------------------------------------

    /**
     * The row, created with the default name if this installation has never had one.
     *
     * <p>Created rather than returned-as-null so the sidebar always has something to show and the
     * logo upload never has to be ordered after a text save. A fresh installation is called
     * {@link #DEFAULT_NAME} and works.</p>
     */
    @Transactional
    protected SystemMetadata current() {
        return repository.findCurrent().orElseGet(() ->
                repository.save(SystemMetadata.builder().name(DEFAULT_NAME).build()));
    }

    private SystemMetadataRes toRes(SystemMetadata metadata, boolean withLogo) {
        return SystemMetadataRes.builder()
                .id(metadata.getId())
                .name(metadata.getName())
                .address(metadata.getAddress())
                .email(metadata.getEmail())
                .phone(metadata.getPhone())
                .website(metadata.getWebsite())
                .reportFooter(metadata.getReportFooter())
                .logoFileName(metadata.getLogoFileName())
                .logoDataUri(withLogo ? logoDataUri(metadata) : null)
                .configured(metadata.getName() != null && !metadata.getName().isBlank())
                .build();
    }

    /**
     * The logo as a {@code data:} URI.
     *
     * <p>Failure here returns null rather than throwing. A missing image in object storage means a
     * sidebar without a picture; it is not a reason for every page load to 500, and certainly not a
     * reason a report cannot be exported.</p>
     */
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

    private String extensionOf(String fileName) {
        if (fileName == null) {
            return "";
        }
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
