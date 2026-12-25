const LOCAL_DATETIME_PATTERN =
  /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})(?::(\d{2}))?$/;

function pad2(value: number): string {
  return String(value).padStart(2, '0');
}

/**
 * Converts a browser `datetime-local` value (`YYYY-MM-DDTHH:mm`) to an ISO-8601
 * UTC timestamp suitable for Spring `OffsetDateTime`. Returns null when invalid.
 */
export function parseLocalDateTimeInputToIso(value: string): string | null {
  const trimmed = value.trim();
  if (!trimmed) {
    return null;
  }

  const match = LOCAL_DATETIME_PATTERN.exec(trimmed);
  if (!match) {
    return null;
  }

  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const hour = Number(match[4]);
  const minute = Number(match[5]);
  const second = match[6] ? Number(match[6]) : 0;

  const date = new Date(year, month - 1, day, hour, minute, second, 0);
  if (
    Number.isNaN(date.getTime()) ||
    date.getFullYear() !== year ||
    date.getMonth() !== month - 1 ||
    date.getDate() !== day ||
    date.getHours() !== hour ||
    date.getMinutes() !== minute ||
    date.getSeconds() !== second
  ) {
    return null;
  }

  return date.toISOString();
}

/**
 * Formats an API ISO-8601 timestamp into `YYYY-MM-DDTHH:mm` for `<input type="datetime-local">`.
 */
export function formatIsoToLocalDateTimeInput(
  isoString: string | null | undefined,
): string {
  if (!isoString) {
    return '';
  }
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return '';
  }

  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}T${pad2(date.getHours())}:${pad2(date.getMinutes())}`;
}

export function formatEventDateTime(
  isoString: string | null | undefined,
): string {
  if (!isoString) {
    return '—';
  }
  const date = new Date(isoString);
  if (Number.isNaN(date.getTime())) {
    return isoString;
  }

  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

export function formatEventTimeRange(
  startTime: string,
  endTime: string | null,
): string {
  const startLabel = formatEventDateTime(startTime);
  if (!endTime) {
    return startLabel;
  }

  const startDate = new Date(startTime);
  const endDate = new Date(endTime);
  if (Number.isNaN(startDate.getTime()) || Number.isNaN(endDate.getTime())) {
    return `${startLabel} – ${formatEventDateTime(endTime)}`;
  }

  const sameDay =
    startDate.getFullYear() === endDate.getFullYear() &&
    startDate.getMonth() === endDate.getMonth() &&
    startDate.getDate() === endDate.getDate();

  if (sameDay) {
    const endTimeOnly = endDate.toLocaleTimeString(undefined, {
      hour: 'numeric',
      minute: '2-digit',
    });
    return `${startLabel} – ${endTimeOnly}`;
  }

  return `${startLabel} – ${formatEventDateTime(endTime)}`;
}

export function isPastTimestamp(
  isoString: string | null | undefined,
  referenceNow: Date = new Date(),
): boolean {
  if (!isoString) {
    return false;
  }
  const time = new Date(isoString).getTime();
  if (Number.isNaN(time)) {
    return false;
  }
  return time <= referenceNow.getTime();
}
