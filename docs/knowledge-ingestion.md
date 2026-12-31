# Knowledge ingestion

1. The web client uploads a source document to `POST /api/v1/knowledge/parse` as multipart field `file`.
2. `LlamaParseClient` submits it to LlamaParse API v2 (`POST /api/v2/parse/upload`) and polls `GET /api/v2/parse/{job_id}?expand=markdown`.
3. The endpoint returns parsed Markdown and the provider job ID. It does not publish the document to retrieval yet.
4. The next ingestion stage persists document metadata/version and chunks in PostgreSQL, embeds approved chunks into Milvus, and only then marks the version PUBLISHED.

Configure `LLAMA_CLOUD_API_KEY` in the environment. The API key is never sent to the browser.
