# The MCP server

`tools/mcp` exposes the engine's editing API as Model Context Protocol tools, over the
official Kotlin SDK (`io.modelcontextprotocol:kotlin-sdk`). It is another embedder of the
same public surface the CLI uses — decode → validate → plan → apply → generate —
reached by protocol instead of by shelling out and reading prose.

This page describes the server as it exists in the code: transports, tools, resources and
the write contract. Behavior is pinned by `McpStdioTest`, a scripted client that drives
this module's own `main` over a real stdio process.

## Running it

Stdio (the default — a host spawns the process and speaks newline-delimited JSON-RPC):

```
./gradlew :tools:mcp:run
```

Streamable HTTP on loopback (default port 8321; `--port=N` overrides):

```
./gradlew :tools:mcp:run --args="--http"
./gradlew :tools:mcp:run --args="--http --port=9000"
```

On Android there is no stdio process to spawn, so the activity serves the same tools over
HTTP behind the **MCP over HTTP** toggle in Settings (off by default, loopback CIO on
port 8321 while it is on). One server definition (`LutterMcp.createServer`) backs every
transport; a fresh server — and a fresh open document — exists per session.

## Tools

| Tool | What it does |
|---|---|
| `open` | Decodes a document file (migrations applied) and makes it current. |
| `validate` | Analyzes the open document (or the file at `path`) and returns every diagnostic. |
| `generate` | Generates Kotlin sources for the document — byte-identical to the CLI's `generate` on the same bytes. |
| `plan` | Plans one intent (`move`, `remove`, `setProperty`, `insert`) against the open document and returns the `Patch` it would apply, with its inverse. Plans never mutate. |
| `apply` | Applies a `Patch` (as returned by `plan`). Refuses — writing nothing — when the patch does not fit or the result would not analyze clean; the refusal carries the diagnostics. |
| `diff` | Computes the `Patch` from one file to another (same identity and app required). |

The `plan` intent fields are `kind`, `node`, `parent`, `slot`, `index`, `property`,
`value` (a document-format `Value`, for `setProperty`) and `type` (for `insert`, one bare
node of a registered component type — the enum is generated from the running schema).

Results carry both a human-readable text content and a `structuredContent` object with
the machine-readable payload (`patch`/`inverse`, `diagnostics`, generated `files`).

## Resources

| URI | Content |
|---|---|
| `lutter://schema` | Every component, modifier, action and function the running schema registers — generated from the registries, never restated. |
| `lutter://format` | The on-disk document format: envelope, versions, canonical encoding. |
| `lutter://document` | The currently open document as canonical JSON. |

## The write contract

**A write is a `Patch`.** `plan` returns a patch without touching anything; `apply` takes
that patch, checks the result still analyzes clean, and only then writes it back to the
opened file (atomically, through the same storage seam the editor autosaves through).
A refused apply leaves the file byte-for-byte intact and returns the diagnostics that
refused it. The patch's inverse is the undo answer, which is why the server holds no
history of its own.

Every mutation reachable here is one the editor's planner already makes — there is no
second implementation of an edit, and no way to write a document the analyzer would
reject. Plugin contributions are a follow-up: v1 validates and generates against the
builtin schema only, exactly as the CLI does without `--plugin`.
