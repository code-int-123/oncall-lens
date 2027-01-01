# Changelog

## 0.2.0

- Slimmed the runnable jar: quantized MiniLM model, ONNX Runtime without macOS debug symbols, pruned SQLite natives, and no LangChain4j/DJL runtime.
- Added a multi-stage Docker image and Compose demo, plus a tag workflow that publishes `ghcr.io/code-int-123/oncall-lens`.
- Added a ServiceNow connector for incidents, change requests, and CMDB CI lookup. Work notes stay behind the writes flag.
- Made knowledge-base storage pluggable: SQLite remains the default, Postgres is optional.
- Added GitHub Actions CI with JaCoCo coverage artifacts.
- Documented a 5-minute quickstart, connector config, and MCP client examples.
- Added pluggable metrics sources for PromQL-compatible backends, InfluxDB, and Elasticsearch/OpenSearch.
- Added `generate_incident_report` with Markdown and JSON output, plus optional template files.
- Added native KB embedding providers for Azure OpenAI, Ollama, Bedrock, Gemini, Vertex AI, Cohere, Voyage, Mistral, and Jina, plus on-demand multilingual ONNX models. The index records provider, model, and dimension and re-embeds when they change.

## 0.1.0

- Initial Java 21 MCP server with demo mode, official-API connectors, local knowledge base, and ranked root-cause suggestions.
