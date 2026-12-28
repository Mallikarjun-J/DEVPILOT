"use client";

import { AlertCircle, Loader2, RotateCcw, Sparkles, X } from "lucide-react";

import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import {
  getRepoProgress,
  useCancelIndexing,
  useStartIndexing,
} from "@/hooks/use-repos";
import type { IndexStatusResponse, Repository } from "@/lib/api";

export function IndexingState({
  repo,
  status,
}: {
  repo: Repository;
  status?: IndexStatusResponse;
}) {
  const indexMutation = useStartIndexing();
  const cancelMutation = useCancelIndexing();
  const filesProcessed = status?.filesProcessed ?? repo.filesProcessed;
  const filesTotal = status?.filesTotal ?? repo.filesTotal;
  const filesSkipped = status?.filesSkipped ?? repo.filesSkipped ?? 0;
  const chunkCount = status?.chunkCount ?? repo.chunkCount;
  const progress = getRepoProgress({ filesProcessed, filesTotal });
  const indexStatus = status?.indexStatus ?? repo.indexStatus;
  const errorMessage = status?.errorMessage ?? repo.errorMessage;

  if (indexStatus === "FAILED") {
    return (
      <div className="flex flex-1 flex-col items-center justify-center p-6 text-center">
        <div className="w-full max-w-md space-y-5 rounded-2xl border border-destructive/30 bg-card p-8">
          <div className="mx-auto flex size-11 items-center justify-center rounded-xl bg-destructive/10 text-destructive">
            <AlertCircle className="size-5" />
          </div>
          <div className="space-y-1.5">
            <h2 className="font-heading text-lg font-semibold">
              Indexing failed
            </h2>
            <p className="text-sm leading-relaxed text-muted-foreground wrap-break-word">
              {errorMessage ||
                "Something went wrong while indexing this repository."}
            </p>
          </div>
          <Button
            onClick={() => indexMutation.mutate(repo.id)}
            disabled={indexMutation.isPending}
          >
            <RotateCcw data-icon="inline-start" className="size-3.5" />
            Retry indexing
          </Button>
        </div>
      </div>
    );
  }

  if (indexStatus === "PENDING") {
    return (
      <div className="flex flex-1 flex-col items-center justify-center p-6 text-center">
        <div className="w-full max-w-md space-y-5 rounded-2xl border bg-card p-8">
          <DevPilotIcon className="mx-auto size-11 rounded-xl" />
          <div className="space-y-1.5">
            <h2 className="font-heading text-lg font-semibold">
              Repository not indexed
            </h2>
            <p className="text-sm leading-relaxed text-muted-foreground">
              Index <span className="font-mono text-foreground">{repo.name}</span>{" "}
              to unlock codebase chat and citations.
            </p>
          </div>
          <Button
            onClick={() => indexMutation.mutate(repo.id)}
            disabled={indexMutation.isPending}
          >
            <Sparkles data-icon="inline-start" className="size-3.5" />
            Start indexing
          </Button>
        </div>
      </div>
    );
  }

  const displayPercent = Math.max(progress, filesTotal ? progress : 10);

  return (
    <div className="flex flex-1 flex-col items-center justify-center p-6 text-center">
      <div className="w-full max-w-md space-y-6 rounded-2xl border bg-card p-8">
        <div className="mx-auto flex size-11 items-center justify-center rounded-xl border bg-muted">
          <Loader2 className="size-5 animate-spin text-foreground" />
        </div>

        <div className="space-y-1.5">
          <h2 className="font-heading text-lg font-semibold tracking-tight">
            Indexing {repo.name}
          </h2>
          <p className="font-mono text-xs text-muted-foreground tabular-nums">
            {filesTotal > 0
              ? `${filesProcessed} / ${filesTotal} files · ${chunkCount.toLocaleString()} chunks${filesSkipped > 0 ? ` · ${filesSkipped} skipped` : ""}`
              : "Fetching repository files and preparing embeddings…"}
          </p>
        </div>

        <div className="space-y-2.5">
          <Progress value={displayPercent} />
          <p className="text-xs text-muted-foreground">
            Chat unlocks automatically when indexing finishes.
          </p>
        </div>

        <Button
          variant="outline"
          size="sm"
          className="border-destructive/30 text-destructive hover:bg-destructive/10 hover:text-destructive"
          onClick={() => cancelMutation.mutate(repo.id)}
          disabled={cancelMutation.isPending}
        >
          {cancelMutation.isPending ? (
            <Loader2 className="size-3.5 animate-spin" data-icon="inline-start" />
          ) : (
            <X data-icon="inline-start" className="size-3.5" />
          )}
          Cancel indexing
        </Button>
      </div>
    </div>
  );
}
