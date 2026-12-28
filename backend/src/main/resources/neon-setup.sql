-- Run this in your Neon SQL Editor (Console -> SQL Editor) before starting the app:

-- 1. Enable pgvector extension for AI embeddings
CREATE EXTENSION IF NOT EXISTS vector;

-- 2. Enable UUID generator support
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";

-- 3. Enable hstore extension
CREATE EXTENSION IF NOT EXISTS hstore;

-- 4. Phase 1 Hybrid Retrieval (Full-Text Search + Metadata filtering)
-- Re-run this script after the app starts once and creates public.vector_store.
-- Uses 'simple' regconfig so code identifiers (e.g. DEVPILOT_SESSION, cancelIndexing)
-- are tokenized cleanly without English stemming.
DO $$
BEGIN
    IF to_regclass('public.vector_store') IS NOT NULL THEN
        ALTER TABLE public.vector_store
            ADD COLUMN IF NOT EXISTS content_tsv tsvector
            GENERATED ALWAYS AS (to_tsvector('simple', coalesce(content, ''))) STORED;

        CREATE INDEX IF NOT EXISTS idx_vector_store_content_tsv
            ON public.vector_store USING GIN (content_tsv);

        CREATE INDEX IF NOT EXISTS idx_vector_store_repo_id
            ON public.vector_store ((metadata->>'repoId'));
    ELSE
        RAISE NOTICE 'public.vector_store does not exist yet. Start the backend once to initialize it, then re-run section 4.';
    END IF;
END $$;

-- 5. Phase 3 Incremental SHA Indexing & DB Fencing-Token Jobs
-- Safe to run on both existing and fresh databases (mirrors Hibernate ddl-auto=update).
CREATE TABLE IF NOT EXISTS public.repo_files (
    id uuid PRIMARY KEY,
    repository_id uuid NOT NULL,
    file_path varchar(1000) NOT NULL,
    blob_sha varchar(64) NOT NULL,
    chunk_count integer NOT NULL DEFAULT 0,
    indexed_at timestamptz NOT NULL,
    CONSTRAINT uq_repo_files_repo_path UNIQUE (repository_id, file_path)
);

CREATE INDEX IF NOT EXISTS idx_repo_files_repository_id
    ON public.repo_files (repository_id);

CREATE TABLE IF NOT EXISTS public.index_jobs (
    id uuid PRIMARY KEY,
    repository_id uuid NOT NULL,
    user_id uuid NOT NULL,
    status varchar(20) NOT NULL,
    files_total integer NOT NULL DEFAULT 0,
    files_processed integer NOT NULL DEFAULT 0,
    files_skipped integer NOT NULL DEFAULT 0,
    chunks_written integer NOT NULL DEFAULT 0,
    error_message text,
    started_at timestamptz NOT NULL,
    finished_at timestamptz
);

CREATE INDEX IF NOT EXISTS idx_index_jobs_repo_started
    ON public.index_jobs (repository_id, started_at DESC);

DO $$
BEGIN
    IF to_regclass('public.repositories') IS NOT NULL THEN
        ALTER TABLE public.repositories
            ADD COLUMN IF NOT EXISTS active_job_id uuid;
        ALTER TABLE public.repositories
            ADD COLUMN IF NOT EXISTS files_skipped integer NOT NULL DEFAULT 0;
    END IF;
END $$;
