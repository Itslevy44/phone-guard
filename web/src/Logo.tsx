/**
 * PhoneGuard shield-and-pin logo.
 * Drop-in replacement for the plain "P" brand mark.
 * size controls both width and height in pixels.
 */
export function Logo({ size = 48 }: { size?: number }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 48 48"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-label="PhoneGuard logo"
    >
      {/* Background rounded rect */}
      <rect width="48" height="48" rx="13" fill="#0E5C37" />

      {/* Shield outer — white */}
      <path
        d="M24 8L38 14V26Q38 36 24 43Q10 36 10 26V14Z"
        fill="white"
      />

      {/* Shield inner — brand green */}
      <path
        d="M24 11.5L35 17V26.5Q35 34.5 24 40.5Q13 34.5 13 26.5V17Z"
        fill="#1A7A4A"
      />

      {/* Pin circle — white */}
      <circle cx="24" cy="22" r="5" fill="white" />

      {/* Pin tail — white teardrop */}
      <path d="M24 27L20 33.5Q24 36 28 33.5Z" fill="white" />

      {/* Checkmark in pin — dark green */}
      <path
        d="M21.5 22L23.2 23.8L26.5 20"
        stroke="#0E5C37"
        strokeWidth="1.6"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}
