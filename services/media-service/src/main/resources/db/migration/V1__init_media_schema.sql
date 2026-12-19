CREATE TABLE albums (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    created_by UUID NOT NULL,
    title VARCHAR(150) NOT NULL,
    description VARCHAR(1000) NULL,
    visibility VARCHAR(30) NOT NULL DEFAULT 'GROUP_MEMBERS',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_albums_visibility CHECK (visibility IN ('GROUP_MEMBERS', 'PRIVATE')),
    CONSTRAINT uq_albums_id_group_id UNIQUE (id, group_id)
);

CREATE INDEX idx_albums_group_id ON albums (group_id, created_at DESC);
CREATE INDEX idx_albums_created_by ON albums (created_by);

CREATE TABLE media_items (
    id UUID PRIMARY KEY,
    album_id UUID NULL,
    group_id UUID NOT NULL,
    uploaded_by UUID NOT NULL,
    media_type VARCHAR(20) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    storage_bucket VARCHAR(100) NOT NULL,
    storage_key VARCHAR(512) NOT NULL,
    upload_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    caption VARCHAR(500) NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_media_items_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_media_items_album_group FOREIGN KEY (album_id, group_id)
        REFERENCES albums (id, group_id) ON DELETE RESTRICT,
    CONSTRAINT chk_media_items_media_type CHECK (media_type IN ('IMAGE', 'VIDEO')),
    CONSTRAINT chk_media_items_upload_status CHECK (upload_status IN ('PENDING', 'READY', 'FAILED')),
    CONSTRAINT chk_media_items_file_size_bytes CHECK (file_size_bytes > 0)
);

CREATE INDEX idx_media_items_album_id ON media_items (album_id, created_at DESC);
CREATE INDEX idx_media_items_group_id ON media_items (group_id, created_at DESC);
CREATE INDEX idx_media_items_uploaded_by ON media_items (uploaded_by);
