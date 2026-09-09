package com.migrator.app.core.storage;

import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

/**
 * Generic MinIO upload/download/presign/delete, ported from the reference
 * object-storage-service's MinioHelper (uniora-event-orchestration/object-storage-service).
 * Kept feature-agnostic on purpose - excelimport/report features call this directly instead
 * of each rolling their own MinIO client usage.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MinioService {

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;

    public void upload(String bucket, String objectKey, InputStream stream, long size, String contentType) {
        try {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucket)
                            .object(objectKey)
                            .contentType(contentType)
                            .stream(stream, size, -1)
                            .build());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to upload object " + objectKey + " to bucket " + bucket, e);
        }
    }

    public void upload(String bucket, String objectKey, byte[] bytes, String contentType) {
        upload(bucket, objectKey, new ByteArrayInputStream(bytes), bytes.length, contentType);
    }

    public InputStream download(String bucket, String objectKey) {
        try {
            return minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to download object " + objectKey + " from bucket " + bucket, e);
        }
    }

    public String presignedUrl(String bucket, String objectKey, int expirySeconds) {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .bucket(bucket)
                            .object(objectKey)
                            .method(Method.GET)
                            .expiry(expirySeconds)
                            .build());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to presign object " + objectKey + " in bucket " + bucket, e);
        }
    }

    public String presignedUrl(String bucket, String objectKey) {
        return presignedUrl(bucket, objectKey, minioProperties.getPresignedExpirySeconds());
    }

    public void delete(String bucket, String objectKey) {
        try {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectKey).build());
        } catch (Exception e) {
            log.error("Failed to remove object {} from bucket {}: {}", objectKey, bucket, e.getMessage());
        }
    }
}
