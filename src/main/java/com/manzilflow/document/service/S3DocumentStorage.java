package com.manzilflow.document.service;

import java.net.URI;
import java.util.UUID;

import com.manzilflow.document.exception.DocumentStorageException;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Keeps files in an S3-compatible bucket (for example Neon object storage).
 * Keys come from AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY.
 */
@Component
@ConditionalOnProperty(name = "app.documents.storage", havingValue = "s3")
public class S3DocumentStorage implements DocumentStorage {

    private final S3Client client;
    private final String bucket;

    public S3DocumentStorage(@Value("${app.documents.s3.endpoint}") String endpoint,
                             @Value("${app.documents.s3.region}") String region,
                             @Value("${app.documents.s3.bucket}") String bucket) {
        if (endpoint.isBlank() || bucket.isBlank()) {
            throw new IllegalStateException(
                    "Set AWS_ENDPOINT_URL_S3 and S3_BUCKET to use S3 document storage");
        }
        this.bucket = bucket;
        this.client = S3Client.builder()
                .endpointOverride(URI.create(endpoint))
                .region(Region.of(region))
                .forcePathStyle(true)
                // Many S3-compatible services reject the newer optional checksums.
                .requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED)
                .responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .build();
    }

    @Override
    public String store(Long companyId, String extension, byte[] content) {
        String storageFileName = UUID.randomUUID() + extension;
        try {
            client.putObject(request -> request.bucket(bucket)
                    .key(key(companyId, storageFileName)), RequestBody.fromBytes(content));
            return storageFileName;
        } catch (SdkException exception) {
            throw new DocumentStorageException("Could not store document", exception);
        }
    }

    @Override
    public Resource load(Long companyId, String storageFileName) {
        try {
            return new ByteArrayResource(client.getObjectAsBytes(request -> request.bucket(bucket)
                    .key(key(companyId, storageFileName))).asByteArray());
        } catch (SdkException exception) {
            throw new DocumentStorageException("Stored document is unavailable", exception);
        }
    }

    @Override
    public void delete(Long companyId, String storageFileName) {
        try {
            client.deleteObject(request -> request.bucket(bucket)
                    .key(key(companyId, storageFileName)));
        } catch (SdkException exception) {
            throw new DocumentStorageException("Could not delete document", exception);
        }
    }

    @PreDestroy
    void close() {
        client.close();
    }

    private String key(Long companyId, String storageFileName) {
        return companyId + "/" + storageFileName;
    }
}
