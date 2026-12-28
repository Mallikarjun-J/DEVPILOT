"use client";

import { ExternalLink, LogOut, Monitor, Moon, Sun } from "lucide-react";
import { useTheme } from "next-themes";

import { GitHubIcon } from "@/components/icons/github-icon";
import { Avatar, AvatarFallback, AvatarImage } from "@/components/ui/avatar";
import { Button } from "@/components/ui/button";
import { useCurrentUser, useLogout } from "@/hooks/use-auth";
import { cn } from "@/lib/utils";

const THEME_OPTIONS = [
  { value: "light", label: "Light", icon: Sun },
  { value: "dark", label: "Dark", icon: Moon },
  { value: "system", label: "System", icon: Monitor },
] as const;

export function SettingsDashboard() {
  const { data: user } = useCurrentUser();
  const logout = useLogout();
  const { theme, setTheme } = useTheme();
  const activeTheme = theme ?? "dark";

  return (
    <div className="mx-auto flex w-full max-w-2xl flex-1 flex-col gap-6 p-4 md:p-6">
      {/* Profile */}
      <section className="overflow-hidden rounded-xl border bg-card">
        <div className="border-b px-5 py-4">
          <h2 className="font-heading text-sm font-semibold">Profile</h2>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Connected GitHub account used to sync repositories.
          </p>
        </div>

        <div className="space-y-5 p-5">
          <div className="flex items-center gap-4">
            <Avatar className="size-12 rounded-xl border">
              <AvatarImage
                src={user?.avatarUrl ?? undefined}
                alt={user?.displayName}
              />
              <AvatarFallback className="rounded-xl text-sm font-medium">
                {(user?.displayName ?? "DP").slice(0, 2).toUpperCase()}
              </AvatarFallback>
            </Avatar>
            <div className="min-w-0 flex-1">
              <p className="truncate font-medium">{user?.displayName ?? "—"}</p>
              <p className="truncate font-mono text-xs text-muted-foreground">
                @{user?.githubUsername ?? "—"}
              </p>
            </div>
            <span className="inline-flex shrink-0 items-center gap-1.5 rounded-full border bg-muted/50 px-2.5 py-1 text-[11px] font-medium">
              <GitHubIcon className="size-3.5" />
              OAuth
            </span>
          </div>
        </div>
      </section>

      {/* Appearance */}
      <section className="overflow-hidden rounded-xl border bg-card">
        <div className="border-b px-5 py-4">
          <h2 className="font-heading text-sm font-semibold">Appearance</h2>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Choose how DevPilot renders on this device.
          </p>
        </div>

        <div className="p-5">
          <div
            className="grid grid-cols-3 gap-2 rounded-xl border bg-muted/40 p-1"
            role="radiogroup"
            aria-label="Theme preference"
          >
            {THEME_OPTIONS.map((option) => {
              const Icon = option.icon;
              const selected = activeTheme === option.value;
              return (
                <button
                  key={option.value}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  onClick={() => setTheme(option.value)}
                  className={cn(
                    "inline-flex items-center justify-center gap-2 rounded-lg px-3 py-2 text-xs font-medium transition-colors",
                    selected
                      ? "bg-background text-foreground shadow-xs"
                      : "text-muted-foreground hover:text-foreground"
                  )}
                >
                  <Icon className="size-3.5" />
                  <span>{option.label}</span>
                </button>
              );
            })}
          </div>
        </div>
      </section>

      {/* Session */}
      <section className="overflow-hidden rounded-xl border bg-card">
        <div className="border-b px-5 py-4">
          <h2 className="font-heading text-sm font-semibold">Account</h2>
          <p className="mt-0.5 text-xs text-muted-foreground">
            Manage GitHub permissions or sign out of this session.
          </p>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3 p-5">
          <Button
            variant="outline"
            size="sm"
            render={
              <a
                href="https://github.com/settings/applications"
                target="_blank"
                rel="noreferrer"
              />
            }
          >
            Manage on GitHub
            <ExternalLink data-icon="inline-end" className="size-3.5" />
          </Button>

          <Button
            variant="destructive"
            size="sm"
            onClick={() => logout.mutate()}
            disabled={logout.isPending}
          >
            <LogOut data-icon="inline-start" className="size-3.5" />
            {logout.isPending ? "Signing out…" : "Log out"}
          </Button>
        </div>
      </section>
    </div>
  );
}
