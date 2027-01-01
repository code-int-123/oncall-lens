# Embedding providers

The knowledge base talks to embeddings through `EmbeddingProvider`. Select a provider with `kb.embeddingProvider` or `ONCALL_LENS_EMBEDDING_PROVIDER`. The index stores provider, model, and dimension. If any of those change, oncall-lens re-embeds the knowledge base automatically.

HTTP providers batch requests (`kb.embeddingBatchSize`, default 16) and retry transient failures with exponential backoff (`kb.embeddingMaxRetries`, `kb.embeddingRetryBackoffMs`).

Local MiniLM stays bundled and is the default. Multilingual ONNX models are downloaded on first use into `kb.embeddingCacheDir` (default `<dataDir>/embeddings`) so the jar stays small.

## Local MiniLM (default)

```yaml
kb:
  embeddingProvider: local
```

Uses the quantized `all-MiniLM-L6-v2` model inside the jar. Dimension 384.

## Local multilingual ONNX

```yaml
kb:
  embeddingProvider: multilingual-e5   # or multilingual-e5-small, multilingual-e5-base, bge-m3
  embeddingCacheDir: data/embeddings
```

| Provider | Default download | Dimension |
| --- | --- | --- |
| `multilingual-e5` / `multilingual-e5-small` | Xenova/multilingual-e5-small quantized ONNX + tokenizer.json | 384 |

multilingual-e5 inputs are prefixed with `passage:` during ingest and `query:` during search.
| `multilingual-e5-base` | Xenova/multilingual-e5-base quantized ONNX + tokenizer.json | 768 |
| `bge-m3` | Xenova/bge-m3 quantized ONNX + tokenizer.json | 1024 |

Override the URLs with `kb.localModelUrl` / `kb.localTokenizerUrl` or `ONCALL_LENS_LOCAL_MODEL_URL` / `ONCALL_LENS_LOCAL_TOKENIZER_URL`.

## OpenAI-compatible

```yaml
kb:
  embeddingProvider: openai
  openai:
    baseUrl: https://api.openai.com/v1
    apiKey: ""          # or OPENAI_API_KEY
    model: text-embedding-3-small
```

## Azure OpenAI

Deployment URL, `api-version`, and either an API key or an Entra token.

```yaml
kb:
  embeddingProvider: azure-openai
  azureOpenai:
    endpoint: https://example.openai.azure.com
    deployment: text-embedding
    apiVersion: "2024-10-21"
    apiKey: ""          # or AZURE_OPENAI_API_KEY
    entraToken: ""      # or AZURE_OPENAI_ENTRA_TOKEN; used instead of apiKey when set
```

Environment: `AZURE_OPENAI_ENDPOINT`, `AZURE_OPENAI_DEPLOYMENT`, `AZURE_OPENAI_API_VERSION`, `AZURE_OPENAI_API_KEY`, `AZURE_OPENAI_ENTRA_TOKEN`.

## Ollama

```yaml
kb:
  embeddingProvider: ollama
  ollama:
    url: http://127.0.0.1:11434
    model: nomic-embed-text
```

Calls native `POST /api/embed`. Environment: `OLLAMA_URL`, `OLLAMA_EMBEDDING_MODEL`.

## AWS Bedrock

SigV4 is implemented with the JDK. No AWS SDK is added to the jar.

```yaml
kb:
  embeddingProvider: bedrock
  bedrock:
    region: us-east-1
    model: amazon.titan-embed-text-v2:0   # or cohere.embed-multilingual-v3
    accessKey: ""       # or AWS_ACCESS_KEY_ID
    secretKey: ""       # or AWS_SECRET_ACCESS_KEY
    sessionToken: ""    # or AWS_SESSION_TOKEN
```

## Google Gemini API

```yaml
kb:
  embeddingProvider: gemini
  gemini:
    apiKey: ""          # or GEMINI_API_KEY
    model: text-embedding-004
```

## Vertex AI

```yaml
kb:
  embeddingProvider: vertex
  vertex:
    project: example-project
    location: us-central1
    model: text-embedding-005
    accessToken: ""     # or VERTEX_ACCESS_TOKEN
```

## Cohere

```yaml
kb:
  embeddingProvider: cohere
  cohere:
    apiKey: ""          # or COHERE_API_KEY
    model: embed-multilingual-v3.0
```

## Voyage AI

```yaml
kb:
  embeddingProvider: voyage
  voyage:
    apiKey: ""          # or VOYAGE_API_KEY
    model: voyage-3
```

## Mistral

```yaml
kb:
  embeddingProvider: mistral
  mistral:
    apiKey: ""          # or MISTRAL_API_KEY
    model: mistral-embed
```

## Jina

```yaml
kb:
  embeddingProvider: jina
  jina:
    apiKey: ""          # or JINA_API_KEY
    model: jina-embeddings-v3
```

## Hash

`embeddingProvider: hash` is a deterministic fallback used in tests and when a local ONNX model cannot load.
