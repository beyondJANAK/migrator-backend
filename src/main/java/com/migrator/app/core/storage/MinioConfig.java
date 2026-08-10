package com.migrator.app.core.storage;

import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class MinioConfig {
    private final MinioProperties props;

    @Bean
    public MinioClient minioClient() {
        return MinioClient.builder()
                .endpoint(props.getUrl())
                .credentials(props.getAccessKey(), props.getSecretKey())
                .build();
    }

    /**
     * Creates the buckets the app writes to, if they don't exist yet.
     *
     * <p>Failures are logged, not thrown: object storage is only needed by the file-handling
     * features (Excel import, report/failed-record export), so an unreachable or
     * wrongly-credentialed MinIO must not stop the rest of the application from starting. Those
     * features surface a clear error at call time instead.</p>
     */
    @Bean
    public CommandLineRunner ensureBuckets(MinioClient client) {
        return args -> {
            try {
                for (String bucket : StorageBuckets.ALL) {
                    boolean exists = client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
                    if (!exists) {
                        client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
                        log.info("Created Minio bucket: {}", bucket);
                    }
                }
            } catch (Exception e) {
                log.warn("Could not initialise Minio buckets at {} ({}). File upload/export features "
                        + "will fail until object storage is reachable.", props.getUrl(), e.getMessage());
            }
        };
    }
}
