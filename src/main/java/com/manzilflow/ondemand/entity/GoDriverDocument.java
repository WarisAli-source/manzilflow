package com.manzilflow.ondemand.entity;

import com.manzilflow.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "go_driver_documents")
public class GoDriverDocument extends BaseEntity {

    @Column(name = "application_id", nullable = false) private Long applicationId;
    @Column(name = "doc_type", nullable = false, length = 20) private String docType;
    @Column(name = "storage_name", nullable = false) private String storageName;
    @Column(name = "original_name") private String originalName;
    @Column(name = "content_type", length = 100) private String contentType;
}
