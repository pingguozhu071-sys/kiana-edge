-- Kiana Edge D1 Database Schema
-- Run: wrangler d1 execute kiana-db --file=schema.sql

-- Tasks table - crawl task management
CREATE TABLE IF NOT EXISTS tasks (
    id TEXT PRIMARY KEY,
    url TEXT NOT NULL,
    domain TEXT NOT NULL,
    status TEXT DEFAULT 'pending',
    max_depth INTEGER DEFAULT 3,
    max_pages INTEGER DEFAULT 500,
    pages_crawled INTEGER DEFAULT 0,
    config_json TEXT,
    created_at TEXT DEFAULT (datetime('now')),
    completed_at TEXT,
    error TEXT
);

-- Crawl results - individual page results
CREATE TABLE IF NOT EXISTS crawl_results (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    task_id TEXT NOT NULL,
    url TEXT NOT NULL,
    domain TEXT NOT NULL,
    status_code INTEGER,
    title TEXT,
    content_type TEXT,
    content_length INTEGER,
    title_hash TEXT,
    fetch_time_ms INTEGER,
    depth INTEGER,
    summary TEXT,
    quality_score REAL,
    category TEXT,
    language TEXT,
    r2_key TEXT,
    created_at TEXT DEFAULT (datetime('now')),
    FOREIGN KEY (task_id) REFERENCES tasks(id)
);

-- Extracted files - files found during crawling
CREATE TABLE IF NOT EXISTS extracted_files (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    task_id TEXT NOT NULL,
    url TEXT NOT NULL,
    filename TEXT NOT NULL,
    content_type TEXT,
    size INTEGER,
    source_page TEXT,
    file_type TEXT DEFAULT 'document',
    r2_key TEXT,
    created_at TEXT DEFAULT (datetime('now')),
    FOREIGN KEY (task_id) REFERENCES tasks(id)
);

-- AI analysis results - LLM analysis of crawled pages
CREATE TABLE IF NOT EXISTS ai_analysis (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    result_id INTEGER NOT NULL,
    model TEXT NOT NULL,
    summary TEXT,
    category TEXT,
    quality_json TEXT,
    embedding_stored INTEGER DEFAULT 0,
    latency_ms INTEGER,
    tokens_used INTEGER,
    estimated_cost_usd REAL,
    langfuse_trace_id TEXT,
    created_at TEXT DEFAULT (datetime('now')),
    FOREIGN KEY (result_id) REFERENCES crawl_results(id)
);

-- Indexes for performance
CREATE INDEX IF NOT EXISTS idx_results_domain ON crawl_results(domain);
CREATE INDEX IF NOT EXISTS idx_results_task ON crawl_results(task_id);
CREATE INDEX IF NOT EXISTS idx_results_created ON crawl_results(created_at);
CREATE INDEX IF NOT EXISTS idx_files_task ON extracted_files(task_id);
CREATE INDEX IF NOT EXISTS idx_files_type ON extracted_files(file_type);
CREATE INDEX IF NOT EXISTS idx_ai_result ON ai_analysis(result_id);
CREATE INDEX IF NOT EXISTS idx_tasks_status ON tasks(status);
CREATE INDEX IF NOT EXISTS idx_tasks_domain ON tasks(domain);
