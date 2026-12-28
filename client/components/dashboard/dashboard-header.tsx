"use client";

import { RefreshCw, Search, X } from "lucide-react";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { ModeToggle } from "@/components/ui/mode-toggle";
import { SidebarTrigger } from "@/components/ui/sidebar";
import type { IndexStatus } from "@/lib/api";
import { cn } from "@/lib/utils";

type FilterStatus = "ALL" | IndexStatus;

type StatusCounts = Record<FilterStatus, number>;

type DashboardHeaderProps = {
  search: string;
  onSearchChange: (value: string) => void;
  visibility: "all" | "public" | "private";
  onVisibilityChange: (value: "all" | "public" | "private") => void;
  status: FilterStatus;
  onStatusChange: (value: FilterStatus) => void;
  counts?: StatusCounts;
  readyCount?: number;
  totalCount?: number;
  onSync: () => void;
  isSyncing?: boolean;
};

const visibilityFilters = [
  { value: "all" as const, label: "All" },
  { value: "public" as const, label: "Public" },
  { value: "private" as const, label: "Private" },
];

const statusFilters: { value: FilterStatus; label: string }[] = [
  { value: "ALL", label: "All" },
  { value: "READY", label: "Ready" },
  { value: "INDEXING", label: "Indexing" },
  { value: "PENDING", label: "Not indexed" },
  { value: "FAILED", label: "Failed" },
];

export function DashboardHeader({
  search,
  onSearchChange,
  visibility,
  onVisibilityChange,
  status,
  onStatusChange,
  counts,
  totalCount,
  readyCount,
  onSync,
  isSyncing,
}: DashboardHeaderProps) {
  return (
    <header className="sticky top-0 z-20 border-b bg-background/90 backdrop-blur-md">
      <div className="mx-auto flex w-full max-w-7xl flex-col gap-3.5 px-4 py-4 md:px-6">
        {/* Top row */}
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex min-w-0 items-center gap-3">
            <SidebarTrigger className="-ml-1" />
            <div className="min-w-0">
              <h1 className="font-heading text-lg font-semibold tracking-tight">
                Repositories
              </h1>
              <p className="text-xs text-muted-foreground tabular-nums">
                {totalCount != null
                  ? `${totalCount} connected · ${readyCount ?? 0} ready`
                  : "Sync and index a repository to start chatting"}
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <div className="relative min-w-0 flex-1 sm:w-64 sm:flex-none md:w-72">
              <Search className="pointer-events-none absolute top-1/2 left-3 size-3.5 -translate-y-1/2 text-muted-foreground" />
              <Input
                value={search}
                onChange={(e) => onSearchChange(e.target.value)}
                placeholder="Search repositories…"
                aria-label="Search repositories"
                className="h-9 bg-card pr-8 pl-8.5 text-sm shadow-none"
              />
              {search && (
                <button
                  type="button"
                  onClick={() => onSearchChange("")}
                  aria-label="Clear search"
                  className="absolute top-1/2 right-2.5 -translate-y-1/2 rounded-sm p-0.5 text-muted-foreground transition-colors hover:text-foreground"
                >
                  <X className="size-3.5" />
                </button>
              )}
            </div>

            <Button
              variant="outline"
              size="sm"
              className="h-9 shrink-0 px-3"
              onClick={onSync}
              disabled={isSyncing}
            >
              <RefreshCw
                data-icon="inline-start"
                className={cn("size-3.5", isSyncing && "animate-spin")}
              />
              <span className="hidden sm:inline">
                {isSyncing ? "Syncing…" : "Sync"}
              </span>
            </Button>
            <ModeToggle />
          </div>
        </div>

        {/* Clean filter row */}
        <div className="flex flex-col gap-2.5 sm:flex-row sm:items-center sm:justify-between">
          {/* Status tabs */}
          <div
            className="flex items-center gap-1 overflow-x-auto pb-0.5 sm:pb-0"
            role="tablist"
            aria-label="Filter by status"
          >
            {statusFilters.map((filter) => {
              const active = status === filter.value;
              const count = counts?.[filter.value];
              return (
                <button
                  key={filter.value}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => onStatusChange(filter.value)}
                  className={cn(
                    "inline-flex shrink-0 items-center gap-1.5 rounded-lg px-2.5 py-1.5 text-xs font-medium transition-colors",
                    active
                      ? "bg-foreground text-background"
                      : "text-muted-foreground hover:bg-muted hover:text-foreground"
                  )}
                >
                  <span>{filter.label}</span>
                  {count != null && (
                    <span
                      className={cn(
                        "rounded px-1 text-[10px] tabular-nums",
                        active
                          ? "bg-background/20 text-background"
                          : "bg-muted text-muted-foreground"
                      )}
                    >
                      {count}
                    </span>
                  )}
                </button>
              );
            })}
          </div>

          {/* Visibility segmented toggle */}
          <div
            className="inline-flex w-fit items-center rounded-lg border bg-muted/50 p-0.5"
            role="group"
            aria-label="Filter by visibility"
          >
            {visibilityFilters.map((filter) => {
              const active = visibility === filter.value;
              return (
                <button
                  key={filter.value}
                  type="button"
                  onClick={() => onVisibilityChange(filter.value)}
                  className={cn(
                    "rounded-md px-2.5 py-1 text-xs font-medium transition-colors",
                    active
                      ? "bg-background text-foreground shadow-xs"
                      : "text-muted-foreground hover:text-foreground"
                  )}
                >
                  {filter.label}
                </button>
              );
            })}
          </div>
        </div>
      </div>
    </header>
  );
}
