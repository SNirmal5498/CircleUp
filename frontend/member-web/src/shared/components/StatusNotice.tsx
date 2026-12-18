interface StatusNoticeProps {
  title: string;
  message: string;
  tone?: 'neutral' | 'warning' | 'danger';
}

export function StatusNotice({
  title,
  message,
  tone = 'neutral',
}: StatusNoticeProps) {
  const toneClass =
    tone === 'warning'
      ? 'cu-notice cu-notice--warning'
      : tone === 'danger'
        ? 'cu-notice cu-notice--danger'
        : 'cu-notice';

  return (
    <div className={toneClass} role="status">
      <strong>{title}</strong>
      <p className="cu-muted" style={{ margin: '0.25rem 0 0' }}>
        {message}
      </p>
    </div>
  );
}
