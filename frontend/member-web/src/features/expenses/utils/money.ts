const DECIMAL_PATTERN = /^\d+(?:\.\d+)?$/;
const BASIS_POINTS_HUNDRED_PERCENT = 10_000n;

export interface ParsedDecimal {
  minorUnits: bigint;
  integerDigits: number;
  fractionDigits: number;
}

/**
 * Parses a non-negative decimal input string or numeric payload into exact BigInt minor units
 * (paise at scale 2, or basis points at scale 2 for percentages) without floating-point arithmetic.
 */
export function parseDecimalExact(
  rawValue: string | number,
  scale = 2,
): ParsedDecimal | null {
  const trimmed = String(rawValue).trim();
  if (!DECIMAL_PATTERN.test(trimmed)) {
    return null;
  }

  const [wholeRaw, fracRaw = ''] = trimmed.split('.');
  const normalizedWhole = wholeRaw.replace(/^0+(?=\d)/, '');

  if (fracRaw.length > scale) {
    return {
      minorUnits: 0n,
      integerDigits: normalizedWhole.length,
      fractionDigits: fracRaw.length,
    };
  }

  const paddedFraction = fracRaw.padEnd(scale, '0');
  const combined = `${normalizedWhole}${paddedFraction}`;
  return {
    minorUnits: BigInt(combined),
    integerDigits: normalizedWhole.length,
    fractionDigits: fracRaw.length,
  };
}

/**
 * Parses an amount into exact integer paise (2 decimal places), returning null if invalid
 * or exceeding 12 integer digits / 2 fractional digits.
 */
export function parseRupeesToPaise(rawValue: string | number): bigint | null {
  const parsed = parseDecimalExact(rawValue, 2);
  if (!parsed || parsed.fractionDigits > 2 || parsed.integerDigits > 12) {
    return null;
  }
  return parsed.minorUnits;
}

/**
 * Parses a percentage into exact basis points (100.00% = 10000n), returning null if invalid,
 * exceeding 3 integer digits / 2 fractional digits, or exceeding 100.00%.
 */
export function parsePercentageToBasisPoints(rawValue: string | number): bigint | null {
  const parsed = parseDecimalExact(rawValue, 2);
  if (!parsed || parsed.fractionDigits > 2 || parsed.integerDigits > 3) {
    return null;
  }
  if (parsed.minorUnits > BASIS_POINTS_HUNDRED_PERCENT) {
    return null;
  }
  return parsed.minorUnits;
}

/**
 * Formats integer minor units (scale 2) as an API-ready decimal string (e.g., 10050n -> "100.50").
 */
export function formatMinorUnitsToDecimal(units: bigint): string {
  const negative = units < 0n;
  const abs = negative ? -units : units;
  const whole = abs / 100n;
  const fraction = (abs % 100n).toString().padStart(2, '0');
  return `${negative ? '-' : ''}${whole.toString()}.${fraction}`;
}

/**
 * Formats integer digits using Indian digit grouping (e.g., "1234567" -> "12,34,567")
 * purely via string slicing without Number conversion.
 */
function groupIndianDigits(digits: string): string {
  if (digits.length <= 3) {
    return digits;
  }
  const lastThree = digits.slice(-3);
  const rest = digits.slice(0, -3);
  const groupedRest = rest.replace(/\B(?=(\d{2})+(?!\d))/g, ',');
  return `${groupedRest},${lastThree}`;
}

/**
 * Formats paise as Indian Rupees (₹) using exact integer formatting.
 */
export function formatPaiseAsRupees(paise: bigint): string {
  const negative = paise < 0n;
  const abs = negative ? -paise : paise;
  const whole = (abs / 100n).toString();
  const fraction = (abs % 100n).toString().padStart(2, '0');
  return `${negative ? '-' : ''}₹${groupIndianDigits(whole)}.${fraction}`;
}

/**
 * Formats a raw API decimal value (number or string) as Indian Rupees (₹).
 */
export function formatApiAmountAsRupees(rawValue: string | number): string {
  const raw = String(rawValue).trim();
  const isNegative = raw.startsWith('-');
  const unsigned = isNegative ? raw.slice(1) : raw;
  const paise = parseRupeesToPaise(unsigned);
  if (paise === null) {
    return isNegative ? `-₹${unsigned}` : `₹${unsigned}`;
  }
  return formatPaiseAsRupees(isNegative ? -paise : paise);
}

/**
 * Parses an optionally signed API decimal amount into exact BigInt paise.
 */
export function parseSignedRupeesToPaise(rawValue: string | number): bigint | null {
  const raw = String(rawValue).trim();
  const isNegative = raw.startsWith('-');
  const unsigned = isNegative ? raw.slice(1) : raw;
  const paise = parseRupeesToPaise(unsigned);
  if (paise === null) {
    return null;
  }
  return isNegative ? -paise : paise;
}

/**
 * Formats basis points (e.g., 3334n -> "33.34%").
 */
export function formatBasisPointsAsPercent(basisPoints: bigint): string {
  return `${formatMinorUnitsToDecimal(basisPoints)}%`;
}

/**
 * Sums BigInt minor-unit values exactly.
 */
export function sumBigInts(values: readonly bigint[]): bigint {
  let total = 0n;
  for (const value of values) {
    total += value;
  }
  return total;
}

/**
 * Computes an exact equal-split preview in paise matching backend MoneyPolicy.splitEqually
 * (base share rounded down, remainder paise distributed +1 to the first participants).
 */
export function computeEqualSplitPreview(
  totalPaise: bigint,
  participantCount: number,
): bigint[] {
  if (participantCount <= 0 || totalPaise <= 0n) {
    return [];
  }
  const count = BigInt(participantCount);
  const base = totalPaise / count;
  const remainder = totalPaise % count;

  const shares: bigint[] = [];
  for (let i = 0; i < participantCount; i++) {
    shares.push(BigInt(i) < remainder ? base + 1n : base);
  }
  return shares;
}

export const FULL_PERCENTAGE_BASIS_POINTS = BASIS_POINTS_HUNDRED_PERCENT;
