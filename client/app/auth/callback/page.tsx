"use client";

import { useRouter } from "next/navigation";
import { useEffect } from "react";

import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import { Spinner } from "@/components/ui/spinner";
import { useCurrentUser } from "@/hooks/use-auth";

export default function AuthCallbackPage() {
  const router = useRouter();
  const { data: user, isLoading, isError, isFetched } = useCurrentUser();

  useEffect(() => {
    if (!isFetched || isLoading) return;

    if (user) {
      router.replace("/dashboard");
      return;
    }

    router.replace("/login?error=session");
  }, [user, isLoading, isFetched, isError, router]);

  return (
    <div className="flex min-h-svh flex-col items-center justify-center gap-4 bg-background px-5 text-center">
      <DevPilotIcon className="size-11 rounded-xl" />
      <div className="flex items-center gap-2.5 text-sm text-muted-foreground">
        <Spinner className="size-4" />
        <span>Finishing GitHub sign-in…</span>
      </div>
    </div>
  );
}
