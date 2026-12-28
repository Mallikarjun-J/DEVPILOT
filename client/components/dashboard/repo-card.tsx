"use client";

import { useRouter } from "next/navigation";
import {
  ArrowRight,
  ExternalLink,
  GitBranch,
  Lock,
  RotateCcw,
  Sparkles,
  X,
} from "lucide-react";

import { IndexErrorAlert } from "@/components/dashboard/index-error-alert";
import { LanguageBadge } from "@/components/dashboard/language-badge";
import { IndexStatusBadge } from "@/components/dashboard/repo-status";
import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { Spinner } from "@/components/ui/spinner";
import {
  getRepoProgress,
  useCancelIndexing,
  useStartIndexing,
} from "@/hooks/use-repos";
import type { Repository } from "@/lib/api";
import { cn } from "@/lib/utils";

export function RepoCard({ repo }: { repo: Repository }) {
  const router = useRouter();
  const indexMutation = useStartIndexing();
  const cancelMutation = useCancelIndexing();
  const isIndexing = repo.indexStatus === "INDEXING" || indexMutation.isPending;
  const isFailed = repo.indexStatus === "FAILED";
  const isReady = repo.indexStatus === "READY";
  const progress = getRepoProgress(repo);

  function handlePrimary() {
    if (isReady) {
      router.push(`/chat/${repo.id}`);
      return;
    }
    indexMutation.mutate(repo.id, {
      onSuccess: () => router.push(`/chat/${repo.id}`),
    });
  }

  return (
    <article
      className={cn(
        "group flex flex-col overflow-hidden rounded-xl border bg-card transition-colors",
        isFailed
          ? "border-destructive/30 hover:border-destructive/50"
          : "border-border hover:border-foreground/25"
      )}
    >
      {/* Header */}
      <div className="flex items-start justify-between gap-3 p-4 pb-3">
        <div className="flex min-w-0 items-start gap-3">
          <LanguageBadge language={repo.language} showLabel={false} />
          <div className="min-w-0">
            <p className="truncate font-mono text-[11px] text-muted-foreground">
              {repo.owner}
            </p>
            <h3 className="truncate font-heading text-sm font-semibold tracking-tight">
              {repo.name}
            </h3>
          </div>
        </div>
        <IndexStatusBadge status={repo.indexStatus} />
      </div>

      {/* Body */}
      <div className="flex flex-1 flex-col gap-3 px-4 pb-4">
        <p
          className={cn(
            "text-xs leading-relaxed text-muted-foreground",
            isFailed ? "line-clamp-1" : "line-clamp-2 min-h-9"
          )}
        >
          {repo.description || "No description provided."}
        </p>

        <div className="flex flex-wrap items-center gap-x-3 gap-y-1.5 text-[11px] text-muted-foreground">
          {repo.isPrivate && (
            <span className="inline-flex items-center gap-1 font-medium text-foreground/80">
              <Lock className="size-3" />
              Private
            </span>
          )}
          <span className="inline-flex items-center gap-1 font-mono">
            <GitBranch className="size-3" />
            {repo.defaultBranch}
          </span>
          {repo.language && <span>{repo.language}</span>}
          {repo.chunkCount > 0 && (
            <span
              className={cn(
                "tabular-nums",
                isFailed && "text-destructive/90"
              )}
            >
              {repo.chunkCount.toLocaleString()} chunks
            </span>
          )}
          {(repo.filesSkipped ?? 0) > 0 && (
            <span className="tabular-nums text-muted-foreground/80">
              {repo.filesSkipped} skipped
            </span>
          )}
        </div>

        {isIndexing && (
          <div className="space-y-1.5 rounded-lg bg-muted/60 p-3">
            <div className="flex items-center justify-between text-[11px] text-muted-foreground tabular-nums">
              <span>Indexing files…</span>
              <span className="font-mono">
                {repo.filesProcessed}/{repo.filesTotal || "?"}
              </span>
            </div>
            <Progress value={progress || 8} />
          </div>
        )}

        {isFailed && repo.errorMessage && (
          <IndexErrorAlert message={repo.errorMessage} />
        )}
      </div>

      {/* Footer */}
      <div className="mt-auto flex items-center justify-between gap-2 border-t bg-muted/20 px-4 py-3">
        {repo.htmlUrl ? (
          <a
            href={repo.htmlUrl}
            target="_blank"
            rel="noreferrer"
            className="inline-flex items-center gap-1 text-xs font-medium text-muted-foreground transition-colors hover:text-foreground"
          >
            GitHub
            <ExternalLink className="size-3" />
          </a>
        ) : (
          <span />
        )}

        <div className="flex items-center gap-2">
          {isIndexing && (
            <Button
              variant="outline"
              size="sm"
              className="border-destructive/30 text-destructive hover:bg-destructive/10 hover:text-destructive"
              disabled={cancelMutation.isPending}
              onClick={() => cancelMutation.mutate(repo.id)}
            >
              {cancelMutation.isPending ? (
                <Spinner data-icon="inline-start" />
              ) : (
                <X data-icon="inline-start" className="size-3.5" />
              )}
              Cancel
            </Button>
          )}
          <Button
            size="sm"
            variant={isFailed ? "outline" : isReady ? "default" : "secondary"}
            className={cn(
              isFailed &&
                "border-destructive/30 text-destructive hover:bg-destructive/10 hover:text-destructive"
            )}
            disabled={isIndexing}
            onClick={handlePrimary}
          >
            {isIndexing ? (
              <>
                <Spinner data-icon="inline-start" />
                Indexing
              </>
            ) : isReady ? (
              <>
                Open chat
                <ArrowRight data-icon="inline-end" />
              </>
            ) : isFailed ? (
              <>
                <RotateCcw data-icon="inline-start" />
                Retry
              </>
            ) : (
              <>
                <Sparkles data-icon="inline-start" />
                Index
              </>
            )}
          </Button>
        </div>
      </div>
    </article>
  );
}
