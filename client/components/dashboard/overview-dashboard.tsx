"use client";

import Link from "next/link";
import {
  AlertCircle,
  ArrowRight,
  CheckCircle2,
  FolderGit2,
  LoaderCircle,
  MessageSquareCode,
} from "lucide-react";

import { RepoCard } from "@/components/dashboard/repo-card";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { useRepos } from "@/hooks/use-repos";
import { cn } from "@/lib/utils";

function StatCard({
  label,
  value,
  hint,
  icon: Icon,
  alert = false,
}: {
  label: string;
  value: string | number;
  hint?: string;
  icon: typeof FolderGit2;
  alert?: boolean;
}) {
  return (
    <div
      className={cn(
        "flex flex-col justify-between gap-3 rounded-xl border bg-card p-5",
        alert && "border-destructive/30"
      )}
    >
      <div className="flex items-center justify-between gap-3">
        <span className="text-xs font-medium text-muted-foreground">
          {label}
        </span>
        <Icon
          className={cn(
            "size-4",
            alert ? "text-destructive" : "text-muted-foreground"
          )}
        />
      </div>
      <div>
        <p className="font-heading text-3xl font-semibold tracking-tight tabular-nums">
          {value}
        </p>
        {hint && (
          <p className="mt-1 text-xs text-muted-foreground">{hint}</p>
        )}
      </div>
    </div>
  );
}

export function OverviewDashboard() {
  const reposQuery = useRepos();
  const repos = reposQuery.data ?? [];

  const total = repos.length;
  const readyCount = repos.filter((r) => r.indexStatus === "READY").length;
  const indexingCount = repos.filter((r) => r.indexStatus === "INDEXING").length;
  const pendingCount = repos.filter((r) => r.indexStatus === "PENDING").length;
  const failedCount = repos.filter((r) => r.indexStatus === "FAILED").length;
  const totalChunks = repos.reduce((sum, r) => sum + r.chunkCount, 0);

  const recentRepos = [...repos]
    .sort((a, b) => {
      const aTime = a.indexedAt ? new Date(a.indexedAt).getTime() : 0;
      const bTime = b.indexedAt ? new Date(b.indexedAt).getTime() : 0;
      return bTime - aTime;
    })
    .slice(0, 4);

  const statusRows = [
    { label: "Ready", count: readyCount, bar: "bg-foreground" },
    { label: "Indexing", count: indexingCount, bar: "bg-foreground/55" },
    { label: "Not indexed", count: pendingCount, bar: "bg-muted-foreground/35" },
    { label: "Failed", count: failedCount, bar: "bg-destructive" },
  ];

  return (
    <div className="mx-auto flex w-full max-w-7xl flex-1 flex-col gap-6 p-4 md:p-6">
      {/* KPI strip */}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {reposQuery.isLoading ? (
          Array.from({ length: 4 }).map((_, index) => (
            <Skeleton key={index} className="h-28 rounded-xl" />
          ))
        ) : (
          <>
            <StatCard
              label="Repositories"
              value={total}
              hint="Connected from GitHub"
              icon={FolderGit2}
            />
            <StatCard
              label="Ready to chat"
              value={readyCount}
              hint={`${indexingCount} currently indexing`}
              icon={CheckCircle2}
            />
            <StatCard
              label="Indexed chunks"
              value={totalChunks.toLocaleString()}
              hint="Searchable vector segments"
              icon={MessageSquareCode}
            />
            <StatCard
              label="Needs attention"
              value={failedCount}
              hint={
                failedCount > 0 ? "Review failed jobs" : "All repos healthy"
              }
              icon={failedCount > 0 ? AlertCircle : LoaderCircle}
              alert={failedCount > 0}
            />
          </>
        )}
      </div>

      {/* Main grid */}
      <div className="grid gap-6 xl:grid-cols-[minmax(0,1.6fr)_minmax(0,1fr)]">
        <section className="space-y-4">
          <div className="flex items-end justify-between gap-3">
            <div>
              <h2 className="font-heading text-base font-semibold tracking-tight">
                Recent repositories
              </h2>
              <p className="text-xs text-muted-foreground">
                Jump back into recently indexed codebases.
              </p>
            </div>
            <Link
              href="/dashboard"
              className="inline-flex items-center gap-1 text-xs font-medium text-foreground hover:underline"
            >
              View all
              <ArrowRight className="size-3.5" />
            </Link>
          </div>

          {reposQuery.isLoading ? (
            <div className="grid gap-4 md:grid-cols-2">
              {Array.from({ length: 2 }).map((_, index) => (
                <Skeleton key={index} className="h-48 rounded-xl" />
              ))}
            </div>
          ) : recentRepos.length > 0 ? (
            <div className="grid gap-4 md:grid-cols-2">
              {recentRepos.map((repo) => (
                <RepoCard key={repo.id} repo={repo} />
              ))}
            </div>
          ) : (
            <div className="flex flex-col items-start gap-3 rounded-xl border bg-card p-6">
              <div>
                <h3 className="font-heading text-sm font-semibold">
                  No repositories yet
                </h3>
                <p className="mt-1 text-xs text-muted-foreground">
                  Sync your GitHub repositories to start indexing and chatting.
                </p>
              </div>
              <Button size="sm" render={<Link href="/dashboard" />}>
                Go to repositories
              </Button>
            </div>
          )}
        </section>

        <section className="space-y-4">
          <div>
            <h2 className="font-heading text-base font-semibold tracking-tight">
              Indexing breakdown
            </h2>
            <p className="text-xs text-muted-foreground">
              Status distribution across your workspace.
            </p>
          </div>

          <div className="space-y-5 rounded-xl border bg-card p-5">
            {reposQuery.isLoading ? (
              Array.from({ length: 4 }).map((_, index) => (
                <Skeleton key={index} className="h-6 rounded-md" />
              ))
            ) : (
              <>
                {/* Proportional bar */}
                <div className="flex h-2 w-full overflow-hidden rounded-full bg-muted">
                  {total > 0 &&
                    statusRows.map((row) =>
                      row.count > 0 ? (
                        <div
                          key={row.label}
                          className={cn("h-full transition-all", row.bar)}
                          style={{ width: `${(row.count / total) * 100}%` }}
                          title={`${row.label}: ${row.count}`}
                        />
                      ) : null
                    )}
                </div>

                {/* Counts list */}
                <div className="divide-y">
                  {statusRows.map((row) => (
                    <div
                      key={row.label}
                      className="flex items-center justify-between gap-3 py-2.5 text-sm first:pt-0 last:pb-0"
                    >
                      <span className="inline-flex items-center gap-2 text-muted-foreground">
                        <span className={cn("size-2 rounded-full", row.bar)} />
                        {row.label}
                      </span>
                      <span className="font-mono text-xs font-medium text-foreground tabular-nums">
                        {row.count}
                      </span>
                    </div>
                  ))}
                </div>
              </>
            )}
          </div>
        </section>
      </div>
    </div>
  );
}
