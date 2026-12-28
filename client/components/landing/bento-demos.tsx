"use client";

import { useState } from "react";
import { RotateCcw } from "lucide-react";

import { MONO_FONT } from "@/components/landing/landing-data";
import { cn } from "@/lib/utils";

export function IndexingServicePreview() {
  const [cancelled, setCancelled] = useState(false);

  return (
    <div className="flex flex-col gap-4 rounded-xl border border-[#E4E4E7] bg-[#F4F4F5] p-6 sm:p-8 dark:border-[#27272A] dark:bg-[#141417]">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2.5">
          <span
            className={cn(
              "text-sm font-medium text-[#09090B] dark:text-[#FAFAFA]",
              MONO_FONT
            )}
          >
            Indexing
          </span>
          <span
            className={cn(
              "rounded px-2 py-0.5 text-[11px] font-semibold",
              cancelled
                ? "bg-[#E4E4E7] text-[#52525B] dark:bg-[#27272A] dark:text-[#A1A1AA]"
                : "bg-[#09090B] text-[#FAFAFA] dark:bg-[#FAFAFA] dark:text-[#09090B]"
            )}
          >
            {cancelled ? "PENDING" : "Batch 8 / 12"}
          </span>
        </div>

        {cancelled ? (
          <button
            type="button"
            onClick={() => setCancelled(false)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#09090B] px-3 py-1.5 text-xs font-semibold text-[#09090B] transition-colors hover:bg-[#09090B] hover:text-[#FAFAFA] dark:border-[#FAFAFA] dark:text-[#FAFAFA] dark:hover:bg-[#FAFAFA] dark:hover:text-[#09090B]"
          >
            <RotateCcw className="size-3.5" aria-hidden="true" />
            Re-index
          </button>
        ) : (
          <button
            type="button"
            onClick={() => setCancelled(true)}
            className="rounded-lg border border-[#A1A1AA] px-3 py-1.5 text-xs font-semibold text-[#09090B] transition-colors hover:bg-[#09090B] hover:text-[#FAFAFA] dark:border-[#52525B] dark:text-[#FAFAFA] dark:hover:bg-[#FAFAFA] dark:hover:text-[#09090B]"
          >
            Cancel &amp; Reset
          </button>
        )}
      </div>

      <div className="h-2 w-full overflow-hidden rounded-full bg-[#E4E4E7] dark:bg-[#27272A]">
        <div
          className={cn(
            "h-full rounded-full transition-all duration-300",
            cancelled
              ? "w-0 bg-transparent"
              : "w-2/3 bg-[#09090B] dark:bg-[#FAFAFA]"
          )}
        />
      </div>

      <div
        className={cn(
          "flex flex-wrap items-center justify-between gap-2 text-xs text-[#52525B] dark:text-[#A1A1AA]",
          MONO_FONT
        )}
      >
        <span>
          {cancelled
            ? "Partial vectors removed · status reset to PENDING"
            : "Skipped: node_modules, .next, lockfiles"}
        </span>
        <span>
          {cancelled ? "Ready to restart" : "Rate-limit backoff active"}
        </span>
      </div>
    </div>
  );
}
