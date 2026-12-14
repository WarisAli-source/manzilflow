package com.manzilflow.document.service;

import org.springframework.core.io.Resource;

/** Where uploaded files are kept: a local folder or an S3-compatible bucket. */
public interface DocumentStorage {

    String store(Long companyId, String extension, byte[] content);

    Resource load(Long companyId, String storageFileName);

    void delete(Long companyId, String storageFileName);
}
