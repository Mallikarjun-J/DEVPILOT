"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowUpRight } from "lucide-react";

import { ChatMarkdown } from "@/components/chat/chat-markdown";
import { CitationChips } from "@/components/chat/citation-chips";
import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Skeleton } from "@/components/ui/skeleton";
import type { ChatMessage, Citation, Repository } from "@/lib/api";

const STARTER_PROMPTS = [
  "Give me a high-level overview of this repository.",
  "Where is authentication or configuration handled?",
  "Walk me through the main data flow or entry point.",
  "What are the key modules and how do they connect?",
];

function GeneratingIndicator() {
  const [stage, setStage] = useState<"searching" | "drafting">("searching");

  useEffect(() => {
    const timer = window.setTimeout(() => setStage("drafting"), 1800);
    return () => window.clearTimeout(timer);
  }, []);

  return (
    <div role="status" aria-live="polite" className="flex items-start gap-3.5">
      <DevPilotIcon className="mt-0.5 size-7 shrink-0 animate-pulse rounded-lg" />
      <div className="min-w-0 flex-1 space-y-2.5 pt-1">
        <div className="flex items-center gap-2 text-xs text-muted-foreground">
          <span className="inline-flex items-center gap-1" aria-hidden="true">
            <span className="size-1.5 animate-bounce rounded-full bg-foreground/60 [animation-delay:-0.3s]" />
            <span className="size-1.5 animate-bounce rounded-full bg-foreground/60 [animation-delay:-0.15s]" />
            <span className="size-1.5 animate-bounce rounded-full bg-foreground/60" />
          </span>
          <span>
            {stage === "searching"
              ? "Searching repository…"
              : "Generating reply…"}
          </span>
        </div>
        <div className="space-y-2" aria-hidden="true">
          <div className="h-3 w-3/4 animate-pulse rounded-full bg-muted" />
          <div className="h-3 w-1/2 animate-pulse rounded-full bg-muted/70 [animation-delay:150ms]" />
        </div>
      </div>
    </div>
  );
}

export function ChatMessages({
  repo,
  messages,
  streaming = false,
  streamText,
  isLoading,
  onSelectPrompt,
  onSelectCitation,
}: {
  repo: Repository;
  messages: ChatMessage[];
  streaming?: boolean;
  streamText?: string;
  isLoading?: boolean;
  onSelectPrompt?: (prompt: string) => void | Promise<void>;
  onSelectCitation?: (citation: Citation) => void;
}) {
  const bottomRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages, streamText, streaming]);

  if (isLoading) {
    return (
      <div className="mx-auto flex w-full max-w-3xl flex-1 flex-col gap-5 p-6">
        <Skeleton className="ml-auto h-11 w-2/5 rounded-2xl" />
        <Skeleton className="h-24 w-4/5 rounded-2xl" />
        <Skeleton className="ml-auto h-11 w-1/3 rounded-2xl" />
      </div>
    );
  }

  const uniqueMessages = Array.from(
    new Map(messages.map((m) => [m.id, m])).values()
  );

  return (
    <ScrollArea className="min-h-0 flex-1">
      <div className="mx-auto flex w-full max-w-3xl flex-col gap-7 px-4 py-8 sm:px-6">
        {uniqueMessages.length === 0 && !streamText && !streaming && (
          <div className="flex flex-col items-center gap-6 py-8 text-center sm:py-12">
            <DevPilotIcon className="size-12 rounded-xl" />
            <div className="space-y-1.5">
              <h2 className="font-heading text-xl font-semibold tracking-tight">
                Ask anything about {repo.name}
              </h2>
              <p className="max-w-md text-sm text-muted-foreground">
                Start with a question below or type your own. Every answer cites
                matching source files.
              </p>
            </div>

            {onSelectPrompt && (
              <div className="grid w-full max-w-xl grid-cols-1 gap-2 sm:grid-cols-2">
                {STARTER_PROMPTS.map((prompt) => (
                  <button
                    key={prompt}
                    type="button"
                    onClick={() => void onSelectPrompt(prompt)}
                    className="group flex items-start justify-between gap-2 rounded-xl border bg-card px-3.5 py-3 text-left text-xs leading-relaxed text-muted-foreground transition-colors hover:border-foreground/30 hover:text-foreground"
                  >
                    <span>{prompt}</span>
                    <ArrowUpRight className="mt-0.5 size-3.5 shrink-0 opacity-40 transition-opacity group-hover:opacity-100" />
                  </button>
                ))}
              </div>
            )}
          </div>
        )}

        {uniqueMessages.map((message) => {
          const isUser = message.role === "USER";
          if (isUser) {
            return (
              <div key={message.id} className="flex justify-end">
                <div className="max-w-[85%] rounded-2xl rounded-br-sm bg-foreground px-4 py-2.5 text-sm leading-relaxed text-background">
                  <span className="whitespace-pre-wrap">{message.content}</span>
                </div>
              </div>
            );
          }

          return (
            <div key={message.id} className="flex items-start gap-3.5">
              <DevPilotIcon className="mt-0.5 size-7 shrink-0 rounded-lg" />
              <div className="min-w-0 flex-1 space-y-2">
                <div className="text-sm text-foreground">
                  <ChatMarkdown content={message.content} />
                </div>
                {message.citations?.length > 0 && (
                  <CitationChips
                    repo={repo}
                    citations={message.citations}
                    onSelectCitation={onSelectCitation}
                  />
                )}
              </div>
            </div>
          );
        })}

        {streaming && !streamText && <GeneratingIndicator />}

        {streamText && (
          <div className="flex items-start gap-3.5">
            <DevPilotIcon className="mt-0.5 size-7 shrink-0 rounded-lg" />
            <div className="min-w-0 flex-1 text-sm text-foreground">
              <ChatMarkdown content={streamText} isStreaming />
              <span
                aria-hidden="true"
                className="ml-0.5 inline-block h-4 w-1.5 animate-pulse rounded-[1px] bg-foreground/70 align-middle"
              />
            </div>
          </div>
        )}

        <div ref={bottomRef} />
      </div>
    </ScrollArea>
  );
}
