"use client";

import { type KeyboardEvent, useEffect, useMemo, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Check, Copy, ExternalLink, FileCode2 } from "lucide-react";

import { citationHref } from "@/components/chat/citation-chips";
import { Button } from "@/components/ui/button";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { Skeleton } from "@/components/ui/skeleton";
import { api, type Citation, type Repository } from "@/lib/api";
import { cn } from "@/lib/utils";

const DEFAULT_DRAWER_WIDTH = 640;
const MIN_DRAWER_WIDTH = 360;
const MAX_DRAWER_WIDTH = 1280;

export function CitationDrawer({
  repo,
  citation,
  onClose,
}: {
  repo: Repository;
  citation: Citation | null;
  onClose: () => void;
}) {
  const targetLineRef = useRef<HTMLDivElement>(null);
  const [copied, setCopied] = useState(false);
  const [drawerWidth, setDrawerWidth] = useState(DEFAULT_DRAWER_WIDTH);
  const [isResizing, setIsResizing] = useState(false);

  const clampWidth = (raw: number) => {
    const viewportCap =
      typeof window !== "undefined" ? Math.max(MIN_DRAWER_WIDTH, window.innerWidth - 48) : MAX_DRAWER_WIDTH;
    return Math.round(Math.min(Math.max(raw, MIN_DRAWER_WIDTH), Math.min(MAX_DRAWER_WIDTH, viewportCap)));
  };

  useEffect(() => {
    if (!isResizing) return;

    const handlePointerMove = (event: PointerEvent) => {
      const nextWidth = window.innerWidth - event.clientX;
      setDrawerWidth(clampWidth(nextWidth));
    };

    const stopResizing = () => {
      setIsResizing(false);
    };

    const prevUserSelect = document.body.style.userSelect;
    const prevCursor = document.body.style.cursor;
    document.body.style.userSelect = "none";
    document.body.style.cursor = "col-resize";

    window.addEventListener("pointermove", handlePointerMove);
    window.addEventListener("pointerup", stopResizing);
    window.addEventListener("pointercancel", stopResizing);

    return () => {
      document.body.style.userSelect = prevUserSelect;
      document.body.style.cursor = prevCursor;
      window.removeEventListener("pointermove", handlePointerMove);
      window.removeEventListener("pointerup", stopResizing);
      window.removeEventListener("pointercancel", stopResizing);
    };
  }, [isResizing]);

  const handleResizeKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === "ArrowLeft") {
      event.preventDefault();
      setDrawerWidth((prev) => clampWidth(prev + 40));
    } else if (event.key === "ArrowRight") {
      event.preventDefault();
      setDrawerWidth((prev) => clampWidth(prev - 40));
    }
  };

  const fileQuery = useQuery({
    queryKey: [
      "repo-file",
      repo.id,
      citation?.filePath ?? "",
      citation?.startLine ?? null,
      citation?.endLine ?? null,
    ],
    queryFn: () =>
      api.getFileSnippet(
        repo.id,
        citation!.filePath,
        citation!.startLine,
        citation!.endLine
      ),
    enabled: Boolean(citation),
    staleTime: 60_000,
  });

  const lines = useMemo(() => {
    if (!fileQuery.data?.content) return [];
    const raw = fileQuery.data.content.split("\n");
    if (raw.length > 1 && raw[raw.length - 1] === "") {
      return raw.slice(0, -1);
    }
    return raw;
  }, [fileQuery.data?.content]);

  const highlightStart = fileQuery.data?.startLine ?? citation?.startLine ?? null;
  const highlightEnd =
    fileQuery.data?.endLine ?? citation?.endLine ?? highlightStart;

  useEffect(() => {
    if (!fileQuery.data || highlightStart == null) return;
    const frame = requestAnimationFrame(() => {
      targetLineRef.current?.scrollIntoView({ block: "center" });
    });
    return () => cancelAnimationFrame(frame);
  }, [fileQuery.data, highlightStart]);

  useEffect(() => {
    setCopied(false);
  }, [citation?.filePath, citation?.startLine, citation?.endLine]);

  const handleCopy = async () => {
    if (!fileQuery.data) return;
    const slice =
      highlightStart != null && highlightEnd != null
        ? lines.slice(highlightStart - 1, highlightEnd).join("\n")
        : fileQuery.data.content;
    try {
      await navigator.clipboard.writeText(slice);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      // Clipboard unavailable in restricted context
    }
  };

  const githubUrl = fileQuery.data?.htmlUrl ?? (citation ? citationHref(repo, citation) : "#");
  const rangeLabel =
    highlightStart != null
      ? highlightEnd != null && highlightEnd !== highlightStart
        ? `Lines ${highlightStart}–${highlightEnd}`
        : `Line ${highlightStart}`
      : null;

  return (
    <Sheet
      open={Boolean(citation)}
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <SheetContent
        side="right"
        style={{ width: `${drawerWidth}px`, maxWidth: "calc(100vw - 1.5rem)" }}
        className={cn(
          "flex flex-col gap-0 border-l bg-background p-0 data-[side=right]:w-auto data-[side=right]:sm:max-w-none sm:max-w-none",
          isResizing && "transition-none"
        )}
      >
        <div
          role="separator"
          aria-orientation="vertical"
          aria-label="Resize source drawer"
          aria-valuemin={MIN_DRAWER_WIDTH}
          aria-valuemax={MAX_DRAWER_WIDTH}
          aria-valuenow={drawerWidth}
          tabIndex={0}
          onPointerDown={(event) => {
            event.preventDefault();
            setIsResizing(true);
          }}
          onDoubleClick={() => setDrawerWidth(DEFAULT_DRAWER_WIDTH)}
          onKeyDown={handleResizeKeyDown}
          title="Drag to resize (double-click to reset)"
          className={cn(
            "group absolute inset-y-0 left-0 z-20 flex w-2 -translate-x-1/2 cursor-col-resize items-center justify-center touch-none outline-none focus-visible:bg-foreground/15"
          )}
        >
          <span
            className={cn(
              "h-full w-px bg-transparent transition-colors group-hover:bg-foreground/40",
              isResizing && "w-0.5 bg-foreground/60"
            )}
          />
        </div>
        <SheetHeader className="shrink-0 border-b px-5 py-4 pr-12">
          <div className="flex items-center gap-2 min-w-0">
            <FileCode2 className="size-4 shrink-0 text-muted-foreground" />
            <SheetTitle className="truncate font-mono text-sm font-medium">
              {citation?.filePath}
            </SheetTitle>
          </div>
          <SheetDescription className="flex flex-wrap items-center gap-2 pt-1 font-mono text-[11px]">
            <span>{repo.fullName}</span>
            <span>·</span>
            <span>{fileQuery.data?.branch ?? repo.defaultBranch}</span>
            {rangeLabel && (
              <>
                <span>·</span>
                <span className="rounded border bg-muted px-1.5 py-0.5 text-foreground">
                  {rangeLabel}
                </span>
              </>
            )}
            {fileQuery.data?.language && (
              <span className="uppercase">{fileQuery.data.language}</span>
            )}
          </SheetDescription>

          <div className="flex items-center gap-2 pt-2.5">
            <Button
              variant="outline"
              size="sm"
              disabled={!fileQuery.data}
              onClick={() => void handleCopy()}
            >
              {copied ? (
                <Check data-icon="inline-start" className="size-3.5" />
              ) : (
                <Copy data-icon="inline-start" className="size-3.5" />
              )}
              {copied
                ? "Copied"
                : rangeLabel
                  ? "Copy cited lines"
                  : "Copy file"}
            </Button>
            <Button
              variant="outline"
              size="sm"
              nativeButton={false}
              render={
                <a href={githubUrl} target="_blank" rel="noreferrer" />
              }
            >
              Open on GitHub
              <ExternalLink data-icon="inline-end" className="size-3.5" />
            </Button>
          </div>
        </SheetHeader>

        <div className="min-h-0 flex-1 overflow-auto bg-card/30">
          {fileQuery.isLoading && (
            <div className="space-y-2 p-5">
              {Array.from({ length: 14 }).map((_, i) => (
                <Skeleton key={i} className="h-4 w-full rounded" />
              ))}
            </div>
          )}

          {fileQuery.isError && (
            <div className="flex flex-col items-center justify-center gap-3 px-6 py-12 text-center">
              <p className="text-sm text-muted-foreground">
                {(fileQuery.error as Error)?.message ??
                  "Could not load source file."}
              </p>
              <Button
                variant="outline"
                size="sm"
                nativeButton={false}
                render={<a href={githubUrl} target="_blank" rel="noreferrer" />}
              >
                View on GitHub
                <ExternalLink data-icon="inline-end" className="size-3.5" />
              </Button>
            </div>
          )}

          {fileQuery.isSuccess && (
            <div className="min-w-max py-3 font-mono text-xs leading-6">
              {lines.map((lineText, idx) => {
                const lineNumber = idx + 1;
                const isHighlighted =
                  highlightStart != null &&
                  highlightEnd != null &&
                  lineNumber >= highlightStart &&
                  lineNumber <= highlightEnd;
                const isFirstHighlight = lineNumber === highlightStart;

                return (
                  <div
                    key={lineNumber}
                    ref={isFirstHighlight ? targetLineRef : undefined}
                    className={cn(
                      "flex border-l-2 pr-5 transition-colors",
                      isHighlighted
                        ? "border-foreground bg-muted/75 text-foreground"
                        : "border-transparent text-muted-foreground hover:bg-muted/30"
                    )}
                  >
                    <span className="w-12 shrink-0 select-none pr-3 text-right tabular-nums text-muted-foreground/55">
                      {lineNumber}
                    </span>
                    <span className="whitespace-pre">{lineText || " "}</span>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </SheetContent>
    </Sheet>
  );
}
