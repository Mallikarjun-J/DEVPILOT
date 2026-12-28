import type { IndexStatus, Repository } from "@/lib/api";
import { cn } from "@/lib/utils";

export function indexStatusLabel(status: IndexStatus) {
  switch (status) {
    case "READY":
      return "Ready";
    case "INDEXING":
      return "Indexing";
    case "FAILED":
      return "Failed";
    default:
      return "Not indexed";
  }
}

export function IndexStatusBadge({
  status,
  className,
}: {
  status: IndexStatus;
  className?: string;
}) {
  return (
    <span
      className={cn(
        "inline-flex shrink-0 items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium whitespace-nowrap",
        status === "READY" &&
          "border-foreground/20 bg-foreground text-background",
        status === "INDEXING" &&
          "border-border bg-secondary text-foreground",
        status === "FAILED" &&
          "border-destructive/30 bg-destructive/10 text-destructive",
        status === "PENDING" &&
          "border-border bg-transparent text-muted-foreground",
        className
      )}
    >
      {status === "INDEXING" && (
        <span
          aria-hidden="true"
          className="size-1.5 animate-pulse rounded-full bg-current"
        />
      )}
      {status === "READY" && (
        <span
          aria-hidden="true"
          className="size-1.5 rounded-full bg-current opacity-70"
        />
      )}
      {indexStatusLabel(status)}
    </span>
  );
}

export function languageColor(language: string | null) {
  const map: Record<string, string> = {
    TypeScript: "bg-sky-500",
    JavaScript: "bg-amber-400",
    Java: "bg-orange-500",
    Python: "bg-blue-500",
    Go: "bg-sky-400",
    Rust: "bg-orange-700",
    Kotlin: "bg-violet-500",
  };
  return map[language ?? ""] ?? "bg-muted-foreground";
}

export function RepoMeta({ repo }: { repo: Repository }) {
  return (
    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
      {repo.language && (
        <span className="inline-flex items-center gap-1.5">
          <span
            className={cn("size-2 rounded-full", languageColor(repo.language))}
          />
          {repo.language}
        </span>
      )}
      <span className="font-mono">{repo.defaultBranch}</span>
      {repo.chunkCount > 0 && (
        <span className="tabular-nums">
          {repo.chunkCount.toLocaleString()} chunks
        </span>
      )}
    </div>
  );
}
