"use client";

import { ExternalLink, FileCode2 } from "lucide-react";

import type { Citation, Repository } from "@/lib/api";

export function citationHref(repo: Repository, citation: Citation) {
  const line =
    citation.startLine != null
      ? `#L${citation.startLine}${
          citation.endLine && citation.endLine !== citation.startLine
            ? `-L${citation.endLine}`
            : ""
        }`
      : "";
  return `https://github.com/${repo.fullName}/blob/${repo.defaultBranch}/${citation.filePath}${line}`;
}

export function CitationChips({
  repo,
  citations,
  onSelectCitation,
}: {
  repo: Repository;
  citations: Citation[];
  onSelectCitation?: (citation: Citation) => void;
}) {
  if (!citations.length) return null;

  return (
    <div className="flex flex-wrap items-center gap-1.5 pt-2">
      <span className="mr-1 text-[11px] font-medium text-muted-foreground">
        Sources
      </span>
      {citations.map((citation, index) => {
        const label =
          citation.startLine != null
            ? citation.endLine && citation.endLine !== citation.startLine
              ? `${citation.filePath}:${citation.startLine}-${citation.endLine}`
              : `${citation.filePath}:${citation.startLine}`
            : citation.filePath;

        if (onSelectCitation) {
          return (
            <button
              key={`${citation.filePath}-${citation.startLine ?? "all"}-${index}`}
              type="button"
              onClick={() => onSelectCitation(citation)}
              className="group inline-flex max-w-full items-center gap-1.5 rounded-md border bg-card px-2 py-1 font-mono text-[11px] text-muted-foreground transition-colors hover:border-foreground/30 hover:text-foreground"
            >
              <FileCode2 className="size-3 shrink-0 opacity-70" />
              <span className="truncate">{label}</span>
            </button>
          );
        }

        return (
          <a
            key={`${citation.filePath}-${citation.startLine ?? "all"}-${index}`}
            href={citationHref(repo, citation)}
            target="_blank"
            rel="noreferrer"
            className="group inline-flex max-w-full items-center gap-1.5 rounded-md border bg-card px-2 py-1 font-mono text-[11px] text-muted-foreground transition-colors hover:border-foreground/30 hover:text-foreground"
          >
            <FileCode2 className="size-3 shrink-0 opacity-70" />
            <span className="truncate">{label}</span>
            <ExternalLink className="size-3 shrink-0 opacity-40 transition-opacity group-hover:opacity-100" />
          </a>
        );
      })}
    </div>
  );
}
