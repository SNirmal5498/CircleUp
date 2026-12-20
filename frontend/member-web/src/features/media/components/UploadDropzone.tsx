import { useId, useRef, useState, type ChangeEvent, type DragEvent } from 'react';
import { ImageIcon } from '../../../shared/components/Icons';
import {
  ALLOWED_IMAGE_ACCEPT_ATTRIBUTE,
  MAX_CAPTION_LENGTH,
  formatFileSize,
  validateMediaFile,
} from '../utils/validation';

interface UploadDropzoneProps {
  onUpload: (file: File, caption?: string) => Promise<void> | void;
  isUploading?: boolean;
  disabled?: boolean;
}

export function UploadDropzone({
  onUpload,
  isUploading = false,
  disabled = false,
}: UploadDropzoneProps) {
  const inputId = useId();
  const captionId = useId();
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [selectedFile, setSelectedFile] = useState<File | null>(null);
  const [caption, setCaption] = useState('');
  const [validationError, setValidationError] = useState<string | null>(null);
  const [isDragging, setIsDragging] = useState(false);

  const controlsDisabled = disabled || isUploading;

  function applySelectedFile(file: File | undefined) {
    if (!file) {
      return;
    }
    const result = validateMediaFile(file);
    if (!result.valid) {
      setSelectedFile(null);
      setValidationError(result.error);
      return;
    }
    setValidationError(null);
    setSelectedFile(file);
  }

  function handleFileInputChange(event: ChangeEvent<HTMLInputElement>) {
    applySelectedFile(event.target.files?.[0]);
  }

  function handleDragOver(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    if (!controlsDisabled) {
      setIsDragging(true);
    }
  }

  function handleDragLeave(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setIsDragging(false);
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setIsDragging(false);
    if (controlsDisabled) {
      return;
    }
    applySelectedFile(event.dataTransfer.files?.[0]);
  }

  async function handleUploadClick() {
    if (!selectedFile || controlsDisabled) {
      return;
    }
    const result = validateMediaFile(selectedFile);
    if (!result.valid) {
      setValidationError(result.error);
      return;
    }

    await onUpload(selectedFile, caption.trim() || undefined);
    setSelectedFile(null);
    setCaption('');
    if (fileInputRef.current) {
      fileInputRef.current.value = '';
    }
  }

  return (
    <section className="cu-card" aria-label="Media upload">
      <div
        onDragOver={handleDragOver}
        onDragLeave={handleDragLeave}
        onDrop={handleDrop}
        style={{
          border: `1.5px dashed ${
            validationError
              ? 'var(--cu-color-danger)'
              : isDragging
                ? 'var(--cu-color-primary)'
                : 'var(--cu-color-border-strong)'
          }`,
          borderRadius: 'var(--cu-radius-md)',
          padding: 'var(--cu-space-6)',
          textAlign: 'center',
          backgroundColor: isDragging
            ? 'var(--cu-color-primary-soft)'
            : 'var(--cu-color-surface-muted)',
          transition: 'var(--cu-transition)',
        }}
      >
        <div style={{ marginBottom: '0.5rem', color: 'var(--cu-color-primary)' }}>
          <ImageIcon size={24} />
        </div>

        <p style={{ margin: 0, fontWeight: 600 }}>
          Drag and drop an image here, or browse your device
        </p>
        <p className="cu-muted" style={{ margin: '0.25rem 0 0.75rem', fontSize: '0.8125rem' }}>
          Supported: JPEG, PNG, WebP up to 10 MB (video uploads are currently disabled)
        </p>

        <input
          ref={fileInputRef}
          id={inputId}
          type="file"
          accept={ALLOWED_IMAGE_ACCEPT_ATTRIBUTE}
          disabled={controlsDisabled}
          onChange={handleFileInputChange}
          aria-label="Choose image file"
          style={{ display: 'none' }}
        />

        <button
          type="button"
          className="cu-btn cu-btn--sm"
          disabled={controlsDisabled}
          onClick={() => fileInputRef.current?.click()}
        >
          Choose Image
        </button>
      </div>

      {validationError && (
        <p className="cu-field-error" role="alert" style={{ marginTop: '0.75rem' }}>
          {validationError}
        </p>
      )}

      {selectedFile && (
        <div style={{ marginTop: '1rem' }}>
          <p style={{ margin: '0 0 0.75rem', fontSize: '0.875rem' }}>
            Selected: <strong>{selectedFile.name}</strong> ({formatFileSize(selectedFile.size)})
          </p>

          <div className="cu-field">
            <label htmlFor={captionId} className="cu-field-hint">
              Caption (optional, max {MAX_CAPTION_LENGTH} characters)
            </label>
            <input
              id={captionId}
              type="text"
              className="cu-input"
              maxLength={MAX_CAPTION_LENGTH}
              value={caption}
              disabled={controlsDisabled}
              onChange={(event) => setCaption(event.target.value)}
              placeholder="Add an optional caption"
            />
          </div>

          <div style={{ display: 'flex', justifyContent: 'flex-end', marginTop: '0.75rem' }}>
            <button
              type="button"
              className="cu-btn cu-btn--primary"
              disabled={controlsDisabled}
              onClick={() => void handleUploadClick()}
            >
              {isUploading ? 'Uploading...' : 'Upload Image'}
            </button>
          </div>
        </div>
      )}
    </section>
  );
}
