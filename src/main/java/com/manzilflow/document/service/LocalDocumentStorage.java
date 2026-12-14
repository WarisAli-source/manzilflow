package com.manzilflow.document.service;


import com.manzilflow.document.entity.Document;
import com.manzilflow.document.exception.DocumentStorageException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.documents.storage", havingValue = "local", matchIfMissing = true)
public class LocalDocumentStorage implements DocumentStorage {

    private final Path root;

    public LocalDocumentStorage(
            @Value("${app.documents.storage-location:./uploads}") String storageLocation) {
        this.root = Path.of(storageLocation).toAbsolutePath().normalize();
    }

    public String store(Long companyId, String extension, byte[] content) {
        Path companyDirectory = root.resolve(companyId.toString()).normalize();
        if (!companyDirectory.startsWith(root)) {
            throw new IllegalArgumentException("Invalid document storage path");
        }

        String storageFileName = UUID.randomUUID() + extension;
        Path file = companyDirectory.resolve(storageFileName).normalize();
        if (!file.startsWith(companyDirectory)) {
            throw new IllegalArgumentException("Invalid document storage path");
        }

        try {
            Files.createDirectories(companyDirectory);
            Files.write(file, content, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return storageFileName;
        } catch (IOException exception) {
            throw new DocumentStorageException("Could not store document", exception);
        }
    }

    public Resource load(Long companyId, String storageFileName) {
        Path companyDirectory = root.resolve(companyId.toString()).normalize();
        Path file = companyDirectory.resolve(storageFileName).normalize();
        if (!file.startsWith(companyDirectory) || !Files.isRegularFile(file)) {
            throw new DocumentStorageException("Stored document is unavailable",
                    new IOException("Document file does not exist"));
        }
        return new FileSystemResource(file);
    }

    public void delete(Long companyId, String storageFileName) {
        Path companyDirectory = root.resolve(companyId.toString()).normalize();
        Path file = companyDirectory.resolve(storageFileName).normalize();
        if (!file.startsWith(companyDirectory)) {
            throw new IllegalArgumentException("Invalid document storage path");
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException exception) {
            throw new DocumentStorageException("Could not delete document", exception);
        }
    }
}
