package com.manzilflow.document.service;

import com.manzilflow.document.exception.DocumentStorageException;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Shared checks for every uploaded file: size, name, type and leading bytes. */
@Component
public class DocumentFileValidator {

    private static final Map<String, String> SUPPORTED_TYPES = Map.of(
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".png", "image/png",
            ".pdf", "application/pdf"
    );

    private final long maxFileSize;

    public DocumentFileValidator(
            @Value("${app.documents.max-size-bytes:10485760}") long maxFileSize) {
        this.maxFileSize = maxFileSize;
    }

    public ValidatedFile validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A non-empty file is required");
        }
        if (file.getSize() > maxFileSize) {
            throw new IllegalArgumentException("File exceeds the 10 MB size limit");
        }

        String original = file.getOriginalFilename();
        if (original == null || original.isBlank()) {
            throw new IllegalArgumentException("File name is required");
        }
        String fileName = original.replace('\\', '/');
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1).trim();
        if (fileName.isBlank() || fileName.length() > 255) {
            throw new IllegalArgumentException("Invalid file name");
        }

        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "" : fileName.substring(dot).toLowerCase(Locale.ROOT);
        String expectedContentType = SUPPORTED_TYPES.get(extension);
        if (expectedContentType == null) {
            throw new IllegalArgumentException("Only JPG, JPEG, PNG, and PDF files are supported");
        }
        if (!expectedContentType.equalsIgnoreCase(file.getContentType())) {
            throw new IllegalArgumentException("File content type does not match its extension");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new DocumentStorageException("Could not read uploaded document", exception);
        }
        if (!hasExpectedSignature(extension, content)) {
            throw new IllegalArgumentException("File content does not match its extension");
        }
        return new ValidatedFile(fileName, extension, expectedContentType, content);
    }

    private boolean hasExpectedSignature(String extension, byte[] content) {
        return switch (extension) {
            case ".jpg", ".jpeg" -> content.length >= 3
                    && (content[0] & 0xFF) == 0xFF
                    && (content[1] & 0xFF) == 0xD8
                    && (content[2] & 0xFF) == 0xFF;
            case ".png" -> content.length >= 8
                    && (content[0] & 0xFF) == 0x89
                    && content[1] == 0x50
                    && content[2] == 0x4E
                    && content[3] == 0x47
                    && content[4] == 0x0D
                    && content[5] == 0x0A
                    && content[6] == 0x1A
                    && content[7] == 0x0A;
            case ".pdf" -> content.length >= 5
                    && content[0] == 0x25
                    && content[1] == 0x50
                    && content[2] == 0x44
                    && content[3] == 0x46
                    && content[4] == 0x2D;
            default -> false;
        };
    }

    public record ValidatedFile(String originalFileName, String extension,
                                String contentType, byte[] content) {}
}
