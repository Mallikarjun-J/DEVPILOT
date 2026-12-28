"use client";

import { useState } from "react";
import { formatDistanceToNow } from "date-fns";
import { MessageSquare, Plus, RotateCcw, Trash2 } from "lucide-react";

import { IndexStatusBadge } from "@/components/dashboard/repo-status";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { Button } from "@/components/ui/button";
import { ScrollArea } from "@/components/ui/scroll-area";
import { Skeleton } from "@/components/ui/skeleton";
import {
  useChatSessions,
  useCreateChatSession,
  useDeleteChatSession,
} from "@/hooks/use-chat";
import { useStartIndexing } from "@/hooks/use-repos";
import type { ChatSession, Repository } from "@/lib/api";
import { cn } from "@/lib/utils";

export function ChatSidebar({
  repo,
  sessionId,
  onSelectSession,
  onSessionDeleted,
}: {
  repo: Repository;
  sessionId: string | null;
  onSelectSession: (id: string) => void;
  onSessionDeleted?: (id: string) => void;
}) {
  const ready = repo.indexStatus === "READY";
  const sessionsQuery = useChatSessions(repo.id, ready);
  const createSession = useCreateChatSession(repo.id);
  const deleteSession = useDeleteChatSession(repo.id);
  const reindex = useStartIndexing();
  const [pendingDelete, setPendingDelete] = useState<ChatSession | null>(null);

  const sessions = Array.from(
    new Map((sessionsQuery.data ?? []).map((s) => [s.id, s])).values()
  );

  const handleConfirmDelete = () => {
    if (!pendingDelete) return;
    const targetId = pendingDelete.id;
    deleteSession.mutate(targetId, {
      onSuccess: () => {
        setPendingDelete(null);
        onSessionDeleted?.(targetId);
      },
      onError: () => {
        setPendingDelete(null);
      },
    });
  };

  return (
    <aside className="flex max-h-56 w-full shrink-0 flex-col border-b bg-card/40 md:max-h-none md:w-72 md:border-r md:border-b-0">
      <div className="space-y-3 border-b p-4">
        <div className="space-y-1.5">
          <p className="truncate font-mono text-xs font-medium text-foreground">
            {repo.fullName}
          </p>
          <div className="flex flex-wrap items-center gap-2">
            <IndexStatusBadge status={repo.indexStatus} />
            {repo.isPrivate && (
              <span className="text-[11px] text-muted-foreground">Private</span>
            )}
          </div>
        </div>

        <div className="flex gap-2">
          <Button
            size="sm"
            className="flex-1"
            disabled={!ready || createSession.isPending}
            onClick={() =>
              createSession.mutate("New chat", {
                onSuccess: (session) => onSelectSession(session.id),
              })
            }
          >
            <Plus data-icon="inline-start" className="size-3.5" />
            New chat
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={reindex.isPending || repo.indexStatus === "INDEXING"}
            onClick={() => reindex.mutate(repo.id)}
            aria-label="Re-index repository"
            title="Re-index repository"
          >
            <RotateCcw
              className={cn(
                "size-3.5",
                (reindex.isPending || repo.indexStatus === "INDEXING") &&
                  "animate-spin"
              )}
            />
          </Button>
        </div>
      </div>

      <div className="px-4 pt-3 pb-1.5 text-[11px] font-medium tracking-wider text-muted-foreground uppercase">
        Sessions
      </div>

      <ScrollArea className="min-h-0 flex-1">
        <div className="space-y-1 px-2 pb-4">
          {!ready && (
            <p className="px-2 py-1 text-xs text-muted-foreground">
              Sessions unlock after indexing completes.
            </p>
          )}

          {sessionsQuery.isLoading &&
            Array.from({ length: 3 }).map((_, i) => (
              <Skeleton key={i} className="h-12 rounded-lg" />
            ))}

          {sessions.map((session) => {
            const active = sessionId === session.id;
            return (
              <div
                key={session.id}
                className={cn(
                  "group flex items-start gap-1 rounded-lg px-2 py-2 transition-colors",
                  active
                    ? "bg-muted text-foreground"
                    : "text-muted-foreground hover:bg-muted/60 hover:text-foreground"
                )}
              >
                <button
                  type="button"
                  onClick={() => onSelectSession(session.id)}
                  className="flex min-w-0 flex-1 items-start gap-2.5 text-left focus-visible:outline-none"
                >
                  <MessageSquare className="mt-0.5 size-3.5 shrink-0 opacity-65" />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-xs font-medium text-foreground">
                      {session.title}
                    </p>
                    <p className="mt-0.5 text-[11px] text-muted-foreground">
                      {formatDistanceToNow(new Date(session.createdAt), {
                        addSuffix: true,
                      })}
                    </p>
                  </div>
                </button>
                <button
                  type="button"
                  aria-label={`Delete ${session.title}`}
                  title="Delete chat"
                  disabled={deleteSession.isPending}
                  onClick={() => setPendingDelete(session)}
                  className={cn(
                    "mt-0.5 shrink-0 rounded-md p-1 text-muted-foreground transition-opacity hover:bg-background hover:text-foreground focus-visible:opacity-100 focus-visible:outline-none",
                    active ? "opacity-75" : "opacity-100 md:opacity-0 md:group-hover:opacity-100"
                  )}
                >
                  <Trash2 className="size-3.5" />
                </button>
              </div>
            );
          })}

          {ready && sessionsQuery.isSuccess && sessions.length === 0 && (
            <p className="px-2 py-1 text-xs text-muted-foreground">
              No chats yet. Start one above.
            </p>
          )}
        </div>
      </ScrollArea>

      <AlertDialog
        open={Boolean(pendingDelete)}
        onOpenChange={(open) => {
          if (!open && !deleteSession.isPending) {
            setPendingDelete(null);
          }
        }}
      >
        <AlertDialogContent size="sm">
          <AlertDialogHeader>
            <AlertDialogTitle>Delete chat session?</AlertDialogTitle>
            <AlertDialogDescription>
              This permanently removes{" "}
              <span className="font-medium text-foreground">
                {pendingDelete?.title}
              </span>{" "}
              and all messages inside it.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={deleteSession.isPending}>
              Cancel
            </AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={deleteSession.isPending}
              onClick={handleConfirmDelete}
            >
              {deleteSession.isPending ? "Deleting…" : "Delete"}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </aside>
  );
}
