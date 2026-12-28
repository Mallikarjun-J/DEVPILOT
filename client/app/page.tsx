import Link from "next/link";
import { ArrowDown, Cookie, LockKeyhole, ShieldCheck } from "lucide-react";

import { DevPilotIcon } from "@/components/icons/devpilot-icon";
import { GitHubIcon } from "@/components/icons/github-icon";
import { IndexingServicePreview } from "@/components/landing/bento-demos";
import { HeroShowcase } from "@/components/landing/hero-showcase";
import {
  MONO_FONT,
  POLYGLOT_TAGS,
  WORKFLOW_STEPS,
} from "@/components/landing/landing-data";
import { ModeToggle } from "@/components/ui/mode-toggle";
import { getGithubLoginUrl } from "@/lib/api";
import { cn } from "@/lib/utils";

export default function HomePage() {
  const loginUrl = getGithubLoginUrl();

  return (
    <div className="flex min-h-svh flex-col bg-[#FAFAFA] text-[#09090B] selection:bg-[#09090B] selection:text-[#FAFAFA] dark:bg-[#09090B] dark:text-[#FAFAFA] dark:selection:bg-[#FAFAFA] dark:selection:text-[#09090B]">
      {/* Top Navigation */}
      <header className="sticky top-0 z-40 border-b border-[#E4E4E7] bg-[#FAFAFA]/95 backdrop-blur-md dark:border-[#27272A] dark:bg-[#09090B]/95">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-6 px-5 sm:px-8 lg:px-16">
          <Link
            href="/"
            className="flex shrink-0 items-center gap-2.5 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#71717A]"
          >
            <DevPilotIcon className="size-8 rounded-lg" />
            <span className="font-heading text-lg font-semibold tracking-tight text-[#09090B] dark:text-[#FAFAFA]">
              DevPilot
            </span>
          </Link>

          <nav
            aria-label="Primary navigation"
            className="hidden items-center gap-8 md:flex"
          >
            <a
              href="#capabilities"
              className="text-sm font-medium text-[#52525B] transition-colors hover:text-[#09090B] dark:text-[#A1A1AA] dark:hover:text-[#FAFAFA]"
            >
              Features
            </a>
            <a
              href="#workflow"
              className="text-sm font-medium text-[#52525B] transition-colors hover:text-[#09090B] dark:text-[#A1A1AA] dark:hover:text-[#FAFAFA]"
            >
              How it works
            </a>
          </nav>

          <div className="flex items-center gap-2">
            <ModeToggle />
            <Link
              href="/login"
              className="hidden rounded-lg px-3.5 py-2 text-sm font-semibold text-[#09090B] transition-colors hover:bg-[#EFEFF2] sm:inline-flex dark:text-[#FAFAFA] dark:hover:bg-[#18181B]"
            >
              Sign in
            </Link>
            <a
              href={loginUrl}
              className="inline-flex items-center justify-center gap-2 rounded-lg bg-[#09090B] px-3.5 py-2 text-sm font-semibold text-[#FAFAFA] transition-colors hover:bg-[#27272A] dark:bg-[#FAFAFA] dark:text-[#09090B] dark:hover:bg-[#E4E4E7]"
            >
              <GitHubIcon className="size-4" />
              <span className="hidden sm:inline">Continue with GitHub</span>
              <span className="sm:hidden">Sign in</span>
            </a>
          </div>
        </div>
      </header>

      <main className="flex-1">
        {/* Centered Hero */}
        <section className="px-5 pt-20 pb-12 sm:px-8 lg:px-16 lg:pt-24">
          <div className="mx-auto flex max-w-3xl flex-col items-center gap-6 text-center">
            <h1 className="font-heading text-4xl font-bold leading-[1.08] tracking-[-0.025em] text-balance text-[#09090B] sm:text-5xl lg:text-[3.5rem] dark:text-[#FAFAFA]">
              Ask your codebase anything. Verify every line.
            </h1>

            <p className="max-w-xl text-base leading-relaxed text-pretty text-[#52525B] sm:text-lg dark:text-[#A1A1AA]">
              Connect your GitHub repositories, index your code, and stream
              answers backed directly by source citations.
            </p>

            <div className="flex flex-wrap items-center justify-center gap-3 pt-1">
              <a
                href={loginUrl}
                className="inline-flex items-center justify-center gap-2 rounded-lg bg-[#09090B] px-6 py-3 text-sm font-semibold text-[#FAFAFA] transition-colors hover:bg-[#27272A] dark:bg-[#FAFAFA] dark:text-[#09090B] dark:hover:bg-[#E4E4E7]"
              >
                <GitHubIcon className="size-4" />
                Continue with GitHub
              </a>
              <a
                href="#workflow"
                className="inline-flex items-center justify-center gap-2 rounded-lg border border-[#E4E4E7] bg-white px-6 py-3 text-sm font-semibold text-[#09090B] transition-colors hover:bg-[#F4F4F5] dark:border-[#27272A] dark:bg-[#141417] dark:text-[#FAFAFA] dark:hover:bg-[#1F1F23]"
              >
                <ArrowDown
                  className="size-4 text-[#09090B] dark:text-[#FAFAFA]"
                  aria-hidden="true"
                />
                See how it works
              </a>
            </div>
          </div>
        </section>

        {/* Full-Width Product Preview */}
        <section
          aria-label="Product preview"
          className="px-5 pb-24 sm:px-8 lg:px-16 lg:pb-28"
        >
          <HeroShowcase />
        </section>

        {/* Features */}
        <section
          id="capabilities"
          className="scroll-mt-16 border-t border-[#E4E4E7] bg-white px-5 py-20 sm:px-8 lg:px-16 lg:py-24 dark:border-[#27272A] dark:bg-[#0E0E11]"
        >
          <div className="mx-auto flex max-w-6xl flex-col gap-20">
            {/* Feature 1 */}
            <div className="grid grid-cols-12 items-center gap-8 lg:gap-12">
              <div className="col-span-12 flex flex-col gap-4 lg:col-span-6">
                <h2 className="font-heading text-3xl font-semibold leading-tight tracking-[-0.02em] text-balance text-[#09090B] sm:text-4xl dark:text-[#FAFAFA]">
                  Private repositories, safely connected
                </h2>
                <p className="text-base leading-relaxed text-pretty text-[#52525B] sm:text-[1.0625rem] dark:text-[#A1A1AA]">
                  Sign in with GitHub to sync public and private repositories.
                  Access tokens are encrypted before they are stored.
                </p>
              </div>

              <div className="col-span-12 flex flex-col gap-4 rounded-xl border border-[#E4E4E7] bg-[#F4F4F5] p-6 sm:p-8 lg:col-span-6 dark:border-[#27272A] dark:bg-[#141417]">
                <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#E4E4E7] pb-3 dark:border-[#27272A]">
                  <span
                    className={cn(
                      "text-xs font-medium text-[#09090B] dark:text-[#FAFAFA]",
                      MONO_FONT
                    )}
                  >
                    Token Pipeline
                  </span>
                  <span className="text-xs font-semibold text-[#09090B] dark:text-[#FAFAFA]">
                    Encrypted at rest
                  </span>
                </div>

                <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                  {[
                    {
                      Icon: ShieldCheck,
                      title: "GitHub OAuth2",
                      subtitle: "Public & private",
                    },
                    {
                      Icon: LockKeyhole,
                      title: "TextEncryptor",
                      subtitle: "Sealed at rest",
                    },
                    {
                      Icon: Cookie,
                      title: "DEVPILOT_SESSION",
                      subtitle: "HttpOnly cookie",
                    },
                  ].map((step) => (
                    <div
                      key={step.title}
                      className="flex min-w-0 flex-col items-center gap-1 rounded-lg border border-[#E4E4E7] bg-white px-2.5 py-4 text-center dark:border-[#27272A] dark:bg-[#09090B]"
                    >
                      <step.Icon
                        className="mb-1 size-5 text-[#09090B] dark:text-[#FAFAFA]"
                        aria-hidden="true"
                      />
                      <span className="max-w-full truncate text-[11px] font-semibold text-[#09090B] sm:text-xs dark:text-[#FAFAFA]">
                        {step.title}
                      </span>
                      <span className="text-xs text-[#52525B] dark:text-[#A1A1AA]">
                        {step.subtitle}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            </div>

            {/* Feature 2 */}
            <div className="grid grid-cols-12 items-center gap-8 lg:gap-12">
              <div className="col-span-12 flex flex-col gap-4 lg:order-2 lg:col-span-6">
                <h2 className="font-heading text-3xl font-semibold leading-tight tracking-[-0.02em] text-balance text-[#09090B] sm:text-4xl dark:text-[#FAFAFA]">
                  Control indexing anytime
                </h2>
                <p className="text-base leading-relaxed text-pretty text-[#52525B] sm:text-[1.0625rem] dark:text-[#A1A1AA]">
                  Repositories index in batches with automatic rate-limit
                  backoff. Stop any run mid-way to clear partial embeddings and
                  reset cleanly.
                </p>
              </div>

              <div className="col-span-12 lg:order-1 lg:col-span-6">
                <IndexingServicePreview />
              </div>
            </div>

            {/* Feature 3 */}
            <div className="grid grid-cols-12 items-center gap-8 lg:gap-12">
              <div className="col-span-12 flex flex-col gap-4 lg:col-span-6">
                <h2 className="font-heading text-3xl font-semibold leading-tight tracking-[-0.02em] text-balance text-[#09090B] sm:text-4xl dark:text-[#FAFAFA]">
                  Built for multi-language codebases
                </h2>
                <p className="text-base leading-relaxed text-pretty text-[#52525B] sm:text-[1.0625rem] dark:text-[#A1A1AA]">
                  Supports 45 file types across backend services, frontend apps,
                  SQL, and Dockerfiles—isolated per repository so answers stay
                  focused.
                </p>
              </div>

              <div className="col-span-12 flex flex-wrap gap-2.5 rounded-xl border border-[#E4E4E7] bg-[#F4F4F5] p-6 sm:p-8 lg:col-span-6 dark:border-[#27272A] dark:bg-[#141417]">
                {POLYGLOT_TAGS.map((tag) => (
                  <span
                    key={tag}
                    className={cn(
                      "rounded-lg border border-[#E4E4E7] bg-white px-3 py-1.5 text-xs font-medium text-[#09090B] dark:border-[#27272A] dark:bg-[#09090B] dark:text-[#FAFAFA]",
                      MONO_FONT
                    )}
                  >
                    {tag}
                  </span>
                ))}
                <span
                  className={cn(
                    "rounded-lg bg-[#09090B] px-3 py-1.5 text-xs font-semibold text-[#FAFAFA] dark:bg-[#FAFAFA] dark:text-[#09090B]",
                    MONO_FONT
                  )}
                >
                  +37 more types
                </span>
              </div>
            </div>
          </div>
        </section>

        {/* How it works */}
        <section
          id="workflow"
          className="scroll-mt-16 border-t border-[#E4E4E7] bg-[#FAFAFA] px-5 py-20 sm:px-8 lg:px-16 lg:py-24 dark:border-[#27272A] dark:bg-[#09090B]"
        >
          <div className="mx-auto flex max-w-6xl flex-col gap-10">
            <h2 className="font-heading text-3xl font-semibold tracking-[-0.02em] text-[#09090B] sm:text-4xl dark:text-[#FAFAFA]">
              How it works
            </h2>

            <div className="grid grid-cols-1 gap-8 border-t border-[#E4E4E7] pt-8 md:grid-cols-3 lg:gap-10 dark:border-[#27272A]">
              {WORKFLOW_STEPS.map((step) => (
                <div key={step.number} className="flex flex-col gap-2.5">
                  <span
                    className={cn(
                      "text-sm font-medium text-[#52525B] tabular-nums dark:text-[#A1A1AA]",
                      MONO_FONT
                    )}
                  >
                    {step.number}
                  </span>
                  <h3 className="font-heading text-xl font-semibold text-[#09090B] dark:text-[#FAFAFA]">
                    {step.title}
                  </h3>
                  <p className="text-[15px] leading-relaxed text-[#52525B] dark:text-[#A1A1AA]">
                    {step.description}
                  </p>
                </div>
              ))}
            </div>
          </div>
        </section>

        {/* Closing CTA */}
        <section className="border-t border-[#E4E4E7] bg-white px-5 py-20 sm:px-8 lg:px-16 lg:py-24 dark:border-[#27272A] dark:bg-[#0E0E11]">
          <div className="mx-auto flex max-w-3xl flex-col items-center gap-6 text-center">
            <h2 className="font-heading text-3xl font-semibold tracking-[-0.02em] text-balance text-[#09090B] sm:text-4xl dark:text-[#FAFAFA]">
              Start chatting with your repositories
            </h2>
            <a
              href={loginUrl}
              className="inline-flex items-center justify-center gap-2 rounded-lg bg-[#09090B] px-8 py-3.5 text-sm font-semibold text-[#FAFAFA] transition-colors hover:bg-[#27272A] dark:bg-[#FAFAFA] dark:text-[#09090B] dark:hover:bg-[#E4E4E7]"
            >
              <GitHubIcon className="size-4" />
              Continue with GitHub
            </a>
          </div>
        </section>
      </main>

      {/* Footer */}
      <footer className="border-t border-[#E4E4E7] bg-[#FAFAFA] px-5 py-8 sm:px-8 lg:px-16 dark:border-[#27272A] dark:bg-[#09090B]">
        <div className="mx-auto flex max-w-7xl flex-col items-center justify-between gap-4 sm:flex-row">
          <div className="flex items-center gap-2.5">
            <DevPilotIcon className="size-6 rounded-md" />
            <span className="text-[13px] font-medium text-[#09090B] dark:text-[#FAFAFA]">
              DevPilot
            </span>
          </div>

          <div className="flex items-center gap-6">
            <Link
              href="/login"
              className="text-[13px] font-medium text-[#52525B] transition-colors hover:text-[#09090B] dark:text-[#A1A1AA] dark:hover:text-[#FAFAFA]"
            >
              Sign in
            </Link>
            <Link
              href="/dashboard"
              className="text-[13px] font-medium text-[#52525B] transition-colors hover:text-[#09090B] dark:text-[#A1A1AA] dark:hover:text-[#FAFAFA]"
            >
              Dashboard
            </Link>
          </div>
        </div>
      </footer>
    </div>
  );
}
