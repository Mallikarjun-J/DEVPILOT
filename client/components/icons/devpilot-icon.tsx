import { useId, type SVGProps } from "react";

import { cn } from "@/lib/utils";

type DevPilotIconProps = SVGProps<SVGSVGElement> & {
  variant?: "color" | "mono";
};

function DeltaMark({
  upperFill,
  lowerFill,
  lowerOpacity = 1,
  nodeFill,
}: {
  upperFill: string;
  lowerFill: string;
  lowerOpacity?: number;
  nodeFill: string;
}) {
  return (
    <g transform="translate(0.5 -0.5)">
      {/* Upper leading wing (pilot delta) */}
      <path
        d="M44.2 15.3L15.1 26.2C13.7 26.7 13.7 28.7 15.2 29.1L27.1 32.1C28.1 32.3 29.1 32.0 29.8 31.3L45.1 16.5C45.9 15.7 45.2 14.9 44.2 15.3Z"
        fill={upperFill}
      />
      {/* Lower trailing wing (folded vector facet) */}
      <path
        d="M48.7 19.8L37.8 48.9C37.3 50.3 35.3 50.3 34.9 48.8L31.9 36.9C31.7 35.9 32.0 34.9 32.7 34.2L47.5 18.9C48.3 18.1 49.1 18.8 48.7 19.8Z"
        fill={lowerFill}
        fillOpacity={lowerOpacity}
      />
      {/* Citation / vector anchor node */}
      <circle cx="20.5" cy="43.5" r="4.6" fill={nodeFill} />
    </g>
  );
}

export function DevPilotIcon({
  className,
  variant = "color",
  ...props
}: DevPilotIconProps) {
  const mono = variant === "mono";
  const uid = useId().replace(/:/g, "");
  const bgId = `dp-bg-${uid}`;
  const glowId = `dp-glow-${uid}`;
  const rimId = `dp-rim-${uid}`;

  return (
    <svg
      viewBox="0 0 64 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      className={cn("shrink-0", className)}
      {...props}
    >
      {!mono && (
        <defs>
          <linearGradient
            id={bgId}
            x1="4"
            y1="60"
            x2="60"
            y2="4"
            gradientUnits="userSpaceOnUse"
          >
            <stop offset="0%" stopColor="#09090B" />
            <stop offset="55%" stopColor="#18181B" />
            <stop offset="100%" stopColor="#27272A" />
          </linearGradient>
          <radialGradient
            id={glowId}
            cx="0"
            cy="0"
            r="1"
            gradientUnits="userSpaceOnUse"
            gradientTransform="translate(46 18) rotate(135) scale(42)"
          >
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.22" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
          </radialGradient>
          <linearGradient
            id={rimId}
            x1="8"
            y1="4"
            x2="56"
            y2="60"
            gradientUnits="userSpaceOnUse"
          >
            <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.34" />
            <stop offset="50%" stopColor="#FFFFFF" stopOpacity="0.12" />
            <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0.06" />
          </linearGradient>
        </defs>
      )}

      <rect
        width="64"
        height="64"
        rx="16"
        fill={mono ? "currentColor" : `url(#${bgId})`}
      />
      {!mono && (
        <>
          <rect width="64" height="64" rx="16" fill={`url(#${glowId})`} />
          <rect
            x="0.75"
            y="0.75"
            width="62.5"
            height="62.5"
            rx="15.25"
            stroke={`url(#${rimId})`}
            strokeWidth="1.5"
          />
        </>
      )}

      <DeltaMark
        upperFill={mono ? "var(--background)" : "#FAFAFA"}
        lowerFill={mono ? "var(--background)" : "#A1A1AA"}
        lowerOpacity={mono ? 0.65 : 1}
        nodeFill={mono ? "var(--background)" : "#FAFAFA"}
      />
    </svg>
  );
}

export function DevPilotLogo({
  className,
  ...props
}: SVGProps<SVGSVGElement>) {
  const uid = useId().replace(/:/g, "");
  const bgId = `dp-logo-bg-${uid}`;
  const glowId = `dp-logo-glow-${uid}`;
  const rimId = `dp-logo-rim-${uid}`;

  return (
    <svg
      viewBox="0 0 220 64"
      fill="none"
      xmlns="http://www.w3.org/2000/svg"
      aria-hidden="true"
      className={cn("shrink-0", className)}
      {...props}
    >
      <defs>
        <linearGradient
          id={bgId}
          x1="4"
          y1="60"
          x2="60"
          y2="4"
          gradientUnits="userSpaceOnUse"
        >
          <stop offset="0%" stopColor="#09090B" />
          <stop offset="55%" stopColor="#18181B" />
          <stop offset="100%" stopColor="#27272A" />
        </linearGradient>
        <radialGradient
          id={glowId}
          cx="0"
          cy="0"
          r="1"
          gradientUnits="userSpaceOnUse"
          gradientTransform="translate(46 18) rotate(135) scale(42)"
        >
          <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.22" />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0" />
        </radialGradient>
        <linearGradient
          id={rimId}
          x1="8"
          y1="4"
          x2="56"
          y2="60"
          gradientUnits="userSpaceOnUse"
        >
          <stop offset="0%" stopColor="#FFFFFF" stopOpacity="0.34" />
          <stop offset="50%" stopColor="#FFFFFF" stopOpacity="0.12" />
          <stop offset="100%" stopColor="#FFFFFF" stopOpacity="0.06" />
        </linearGradient>
      </defs>

      <rect width="64" height="64" rx="16" fill={`url(#${bgId})`} />
      <rect width="64" height="64" rx="16" fill={`url(#${glowId})`} />
      <rect
        x="0.75"
        y="0.75"
        width="62.5"
        height="62.5"
        rx="15.25"
        stroke={`url(#${rimId})`}
        strokeWidth="1.5"
      />
      <DeltaMark
        upperFill="#FAFAFA"
        lowerFill="#A1A1AA"
        nodeFill="#FAFAFA"
      />
      <path
        fill="currentColor"
        d="M80 44.5V19.5h8.4c5.2 0 8.6 2.7 8.6 7.2 0 3.1-1.6 5.4-4.2 6.4l5.1 11.4h-5.9l-4.6-10.4h-2.4v10.4H80zm5.2-14.6h2.8c2.5 0 3.9-1.2 3.9-3.3s-1.4-3.2-3.9-3.2h-2.8v6.5zM108.2 44.9c-6.1 0-10.1-4.2-10.1-10.6s4-10.6 10.1-10.6 10.1 4.2 10.1 10.6-4 10.6-10.1 10.6zm0-4.5c3.1 0 4.9-2.3 4.9-6.1s-1.8-6.1-4.9-6.1-4.9 2.3-4.9 6.1 1.8 6.1 4.9 6.1zM131.6 44.5V19.5h5.2v25h-5.2zM145.8 44.5l8.7-25h5.7l8.7 25h-5.6l-1.5-4.6h-9.1l-1.5 4.6h-5.4zm10.1-15.9-3.1 9.6h6.2l-3.1-9.6zM176.8 44.9c-6.1 0-10.1-4.2-10.1-10.6s4-10.6 10.1-10.6c3.6 0 6.4 1.5 7.9 4.1l-4.4 2.5c-.7-1.3-1.9-2-3.5-2-2.8 0-4.7 2.2-4.7 6s1.9 6 4.7 6c1.6 0 2.8-.7 3.5-2l4.4 2.5c-1.5 2.6-4.3 4.1-7.9 4.1zM199.8 44.5V19.5h8.4c5.2 0 8.6 2.7 8.6 7.2 0 3.1-1.6 5.4-4.2 6.4l5.1 11.4h-5.9l-4.6-10.4h-2.4v10.4h-5.2zm5.2-14.6h2.8c2.5 0 3.9-1.2 3.9-3.3s-1.4-3.2-3.9-3.2h-2.8v6.5z"
      />
    </svg>
  );
}
