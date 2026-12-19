package com.circleup.media.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents metadata and object-storage reference for an uploaded image or video.
 * Database composite FK (album_id, group_id) -> albums(id, group_id) prevents cross-group album links.
 */
@Entity
@Table(name = "media_items", schema = "media_service")
public class Media {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id", nullable = false, updatable = false)
	private UUID id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "album_id")
	private Album album;

	@NotNull
	@Column(name = "group_id", nullable = false)
	private UUID groupId;

	@NotNull
	@Column(name = "uploaded_by", nullable = false)
	private UUID uploadedBy;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "media_type", nullable = false, length = 20)
	private MediaType mediaType;

	@NotBlank
	@Size(max = 255)
	@Column(name = "original_filename", nullable = false, length = 255)
	private String originalFilename;

	@NotBlank
	@Size(max = 100)
	@Column(name = "content_type", nullable = false, length = 100)
	private String contentType;

	@NotNull
	@Positive
	@Column(name = "file_size_bytes", nullable = false)
	private Long fileSizeBytes;

	@NotBlank
	@Size(max = 100)
	@Column(name = "storage_bucket", nullable = false, length = 100)
	private String storageBucket;

	@NotBlank
	@Size(max = 512)
	@Column(name = "storage_key", nullable = false, length = 512, unique = true)
	private String storageKey;

	@NotNull
	@Enumerated(EnumType.STRING)
	@Column(name = "upload_status", nullable = false, length = 20)
	private UploadStatus uploadStatus = UploadStatus.PENDING;

	@Size(max = 500)
	@Column(name = "caption", length = 500)
	private String caption;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		if (createdAt == null) {
			createdAt = now;
		}
		if (updatedAt == null) {
			updatedAt = now;
		}
		if (uploadStatus == null) {
			uploadStatus = UploadStatus.PENDING;
		}
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getId() {
		return id;
	}

	public void setId(UUID id) {
		this.id = id;
	}

	public Album getAlbum() {
		return album;
	}

	public void setAlbum(Album album) {
		this.album = album;
	}

	public UUID getGroupId() {
		return groupId;
	}

	public void setGroupId(UUID groupId) {
		this.groupId = groupId;
	}

	public UUID getUploadedBy() {
		return uploadedBy;
	}

	public void setUploadedBy(UUID uploadedBy) {
		this.uploadedBy = uploadedBy;
	}

	public MediaType getMediaType() {
		return mediaType;
	}

	public void setMediaType(MediaType mediaType) {
		this.mediaType = mediaType;
	}

	public String getOriginalFilename() {
		return originalFilename;
	}

	public void setOriginalFilename(String originalFilename) {
		this.originalFilename = originalFilename;
	}

	public String getContentType() {
		return contentType;
	}

	public void setContentType(String contentType) {
		this.contentType = contentType;
	}

	public Long getFileSizeBytes() {
		return fileSizeBytes;
	}

	public void setFileSizeBytes(Long fileSizeBytes) {
		this.fileSizeBytes = fileSizeBytes;
	}

	public String getStorageBucket() {
		return storageBucket;
	}

	public void setStorageBucket(String storageBucket) {
		this.storageBucket = storageBucket;
	}

	public String getStorageKey() {
		return storageKey;
	}

	public void setStorageKey(String storageKey) {
		this.storageKey = storageKey;
	}

	public UploadStatus getUploadStatus() {
		return uploadStatus;
	}

	public void setUploadStatus(UploadStatus uploadStatus) {
		this.uploadStatus = uploadStatus;
	}

	public String getCaption() {
		return caption;
	}

	public void setCaption(String caption) {
		this.caption = caption;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt = createdAt;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}
}
