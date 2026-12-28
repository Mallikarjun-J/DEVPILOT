"use client";

import Link from "next/link";
import { useRouter, useSearchParams } from "next/navigation";
import { Suspense, useEffect } from "react";
import { AlertCircle, ArrowLeft, Lock } from "lucide-react";

import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import { GitHubIcon } from "@/components/icons/github-icon";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { buttonVariants } from "@/components/ui/button";
import { ModeToggle } from "@/components/ui/mode-toggle";
import { Spinner } from "@/components/ui/spinner";
import { useCurrentUser } from "@/hooks/use-auth";
import { getGithubLoginUrl } from "@/lib/api";
import { cn } from "@/lib/utils";

function LoginLoading() {
  return (
    <div className="flex min-h-svh flex-col items-center justify-center gap-3 bg-background">
      <DevPilotIcon className="size-10 rounded-xl" />
      <Spinner className="size-5 text-muted-foreground" />
    </div>
  );
}

const LoginContent = () => {
  const params = useSearchParams();
  const router = useRouter();
  const error = params.get("error");
  const next = params.get("next") || "/dashboard";
  const { data: user, isLoading } = useCurrentUser();

  useEffect(() => {
    if (!isLoading && user) {
      router.replace(next.startsWith("/") ? next : "/dashboard");
    }
  }, [user, isLoading, next, router]);

  return (
    <div className="flex min-h-svh flex-col bg-background text-foreground">
      <header className="flex h-16 items-center justify-between px-5 sm:px-8">
        <Link
          href="/"
          className="inline-flex items-center gap-2 text-sm font-medium text-muted-foreground transition-colors hover:text-foreground"
        >
          <ArrowLeft className="size-4" />
          Back
        </Link>
        <ModeToggle />
      </header>

      <main className="flex flex-1 items-center justify-center px-5 pb-16">
        <div className="w-full max-w-sm rounded-2xl border bg-card p-8 shadow-sm">
          <div className="flex flex-col items-center gap-4 text-center">
            <DevPilotIcon className="size-12 rounded-xl" />
            <div className="space-y-1.5">
              <h1 className="font-heading text-2xl font-semibold tracking-tight">
                Sign in to DevPilot
              </h1>
              <p className="text-sm leading-relaxed text-muted-foreground">
                Connect GitHub to index your repositories and start chatting
                with your code.
              </p>
            </div>
          </div>

          <div className="mt-7 space-y-4">
            {error && (
              <Alert variant="destructive">
                <AlertCircle className="size-4" />
                <AlertTitle>Sign-in failed</AlertTitle>
                <AlertDescription>
                  Could not complete GitHub sign-in. Please try again.
                </AlertDescription>
              </Alert>
            )}

            <a
              href={getGithubLoginUrl()}
              className={cn(
                buttonVariants({ size: "lg" }),
                "h-11 inline-flex w-full items-center justify-center gap-2 rounded-lg bg-foreground text-sm font-semibold text-background hover:bg-foreground/90"
              )}
            >
              <GitHubIcon className="size-4" />
              Continue with GitHub
            </a>

            <p className="flex items-center justify-center gap-1.5 text-xs text-muted-foreground">
              <Lock className="size-3.5 shrink-0" />
              Access tokens are encrypted before storage.
            </p>
          </div>
        </div>
      </main>
    </div>
  );
};

export default function LoginPage() {
  return (
    <Suspense fallback={<LoginLoading />}>
      <LoginContent />
    </Suspense>
  );
}
