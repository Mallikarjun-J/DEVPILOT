"use client";

import { useState } from "react";
import {
  FileText,
  FolderOpen,
  Lock,
  RefreshCw,
  Send,
} from "lucide-react";

import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import {
  CITED_CODE_TABS,
  MONO_FONT,
  type CitedCodeTab,
} from "@/components/landing/landing-data";
import { cn } from "@/lib/utils";

const TAB_ICONS: Record<CitedCodeTab["id"], typeof FileText> = {
  retriever: FileText,
  security: Lock,
  indexing: RefreshCw,
};

export function HeroShowcase() {
  const [activeId, setActiveId] = useState<CitedCodeTab["id"]>("retriever");
  const activeTab =
    CITED_CODE_TABS.find((tab) => tab.id === activeId) ?? CITED_CODE_TABS[0];

  return (
    <div className="mx-auto max-w-6xl overflow-hidden rounded-xl border border-[#E4E4E7] bg-white shadow-sm dark:border-[#27272A] dark:bg-[#0E0E11]">
      {/* Window Chrome */}
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#E4E4E7] bg-[#F4F4F5] px-6 py-3 dark:border-[#27272A] dark:bg-[#141417]">
        <div className="flex flex-wrap items-center gap-2.5">
          <FolderOpen
            className="size-4 shrink-0 text-[#09090B] dark:text-[#FAFAFA]"
            aria-hidden="true"
          />
          <span
            className={cn(
              "text-xs font-medium text-[#09090B] dark:text-[#FAFAFA]",
              MONO_FONT
            )}
          >
            acme/api-service
          </span>
          <span className="rounded border border-[#D4D4D8] bg-[#E4E4E7] px-2 py-0.5 text-[11px] font-semibold text-[#09090B] dark:border-[#3F3F46] dark:bg-[#27272A] dark:text-[#FAFAFA]">
            INDEXED · 768-dim HNSW
          </span>
        </div>

        <span
          className={cn(
            "text-xs text-[#52525B] dark:text-[#A1A1AA]",
            MONO_FONT
          )}
        >
          SSE Stream · 180s timeout
        </span>
      </div>

      {/* Split Chat + Source Code Viewer */}
      <div className="grid grid-cols-12">
        {/* Left: Grounded Chat */}
        <div className="col-span-12 flex flex-col justify-between gap-6 border-b border-[#E4E4E7] p-6 sm:p-8 lg:col-span-6 lg:border-r lg:border-b-0 dark:border-[#27272A]">
          <div className="flex flex-col gap-6">
            {/* User Prompt */}
            <div className="flex flex-col gap-1.5">
              <span className="text-[11px] font-semibold tracking-wider text-[#52525B] uppercase dark:text-[#A1A1AA]">
                Developer
              </span>
              <div className="rounded-lg bg-[#F4F4F5] px-4 py-3 text-[15px] leading-relaxed text-[#09090B] dark:bg-[#18181B] dark:text-[#FAFAFA]">
                How does DevPilot scope vector retrieval to the selected
                repository and seal GitHub OAuth2 tokens?
              </div>
            </div>

            {/* Assistant Answer */}
            <div className="flex flex-col gap-3">
              <div className="flex items-center gap-2">
                <DevPilotIcon className="size-5 rounded-[5px]" />
                <span className="text-[11px] font-semibold tracking-wider text-[#09090B] uppercase dark:text-[#FAFAFA]">
                  DevPilot · Grounded RAG
                </span>
              </div>

              <p className="text-[15px] leading-relaxed text-[#09090B] dark:text-[#FAFAFA]">
                <code
                  className={cn(
                    "rounded bg-[#F4F4F5] px-1 py-0.5 text-[13px] font-medium text-[#09090B] dark:bg-[#1F1F23] dark:text-[#FAFAFA]",
                    MONO_FONT
                  )}
                >
                  CodeContextRetriever
                </code>{" "}
                enforces a metadata filter on{" "}
                <code className={cn("text-[13px]", MONO_FONT)}>repoId</code>{" "}
                and retrieves the top 8 cosine-matching chunks from pgvector
                before streaming tokens over SSE.
              </p>

              <p className="text-[15px] leading-relaxed text-[#09090B] dark:text-[#FAFAFA]">
                During login,{" "}
                <code
                  className={cn(
                    "rounded bg-[#F4F4F5] px-1 py-0.5 text-[13px] font-medium text-[#09090B] dark:bg-[#1F1F23] dark:text-[#FAFAFA]",
                    MONO_FONT
                  )}
                >
                  SecurityConfig
                </code>{" "}
                issues the{" "}
                <code className={cn("text-[13px]", MONO_FONT)}>
                  DEVPILOT_SESSION
                </code>{" "}
                cookie and seals GitHub OAuth2 access tokens with Spring
                Security&apos;s{" "}
                <code className={cn("text-[13px]", MONO_FONT)}>
                  TextEncryptor
                </code>{" "}
                before PostgreSQL persistence.
              </p>

              {/* Clickable Citation Chips */}
              <div className="flex flex-col gap-2 pt-1">
                <span className="text-xs font-medium text-[#52525B] dark:text-[#A1A1AA]">
                  Cited sources (click to inspect)
                </span>
                <div
                  className="flex flex-wrap items-center gap-2"
                  role="tablist"
                  aria-label="Cited Java files"
                >
                  {CITED_CODE_TABS.map((tab) => {
                    const Icon = TAB_ICONS[tab.id];
                    const selected = tab.id === activeTab.id;
                    return (
                      <button
                        key={tab.id}
                        type="button"
                        role="tab"
                        aria-selected={selected}
                        aria-controls={`code-panel-${tab.id}`}
                        onClick={() => setActiveId(tab.id)}
                        className={cn(
                          "inline-flex items-center gap-1.5 rounded-md border px-2.5 py-1 text-xs font-medium transition-colors duration-150",
                          MONO_FONT,
                          selected
                            ? "border-[#09090B] bg-[#09090B] text-[#FAFAFA] dark:border-[#FAFAFA] dark:bg-[#FAFAFA] dark:text-[#09090B]"
                            : "border-[#E4E4E7] bg-[#F4F4F5] text-[#52525B] hover:border-[#09090B] hover:text-[#09090B] dark:border-[#27272A] dark:bg-[#18181B] dark:text-[#A1A1AA] dark:hover:border-[#FAFAFA] dark:hover:text-[#FAFAFA]"
                        )}
                      >
                        <Icon className="size-3.5 shrink-0" aria-hidden="true" />
                        <span>{tab.label}</span>
                      </button>
                    );
                  })}
                </div>
              </div>
            </div>
          </div>

          {/* Input Bar Preview */}
          <div className="flex items-center justify-between gap-3 rounded-lg border border-[#E4E4E7] bg-[#F4F4F5] px-4 py-2.5 dark:border-[#27272A] dark:bg-[#141417]">
            <span className="truncate text-[13px] text-[#52525B] dark:text-[#A1A1AA]">
              Ask a follow-up question...
            </span>
            <Send
              className="size-4 shrink-0 text-[#09090B] dark:text-[#FAFAFA]"
              aria-hidden="true"
            />
          </div>
        </div>

        {/* Right: Dark Monochrome Source Code Inspector */}
        <div className="col-span-12 flex flex-col justify-between gap-4 bg-[#0A0A0C] p-6 text-[#E4E4E7] sm:p-8 lg:col-span-6">
          <div
            id={`code-panel-${activeTab.id}`}
            role="tabpanel"
            className="flex flex-col gap-4"
          >
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#27272A] pb-3">
              <span
                className={cn(
                  "truncate text-xs font-medium text-[#FAFAFA]",
                  MONO_FONT
                )}
              >
                {activeTab.filePath}
              </span>
              <span
                className={cn("shrink-0 text-xs text-[#8A8A93]", MONO_FONT)}
              >
                {activeTab.badge}
              </span>
            </div>

            <pre
              className={cn(
                "overflow-x-auto text-[12.5px] leading-[1.7] text-[#E4E4E7]",
                MONO_FONT
              )}
            >
              <code>{activeTab.code}</code>
            </pre>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#27272A] pt-3">
            <span className={cn("text-xs text-[#8A8A93]", MONO_FONT)}>
              pgvector · 768-dim HNSW cosine index
            </span>
            <span className={cn("text-xs text-[#FAFAFA]", MONO_FONT)}>
              Cited source
            </span>
          </div>
        </div>
      </div>
    </div>
  );
}
