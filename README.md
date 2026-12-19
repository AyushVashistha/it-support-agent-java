# AI IT Support Assistant: Agentic AI with LangGraph4j and Graph RAG (Java)

IIT Patna GenAI Development Program (Batch 2), Final Evaluation, **Project 3: AI Operations Assistant Using Agentic AI**.

> **Language note:** the brief asks for "primarily Python". This version is written in **Java 17**, using
> **LangGraph4j**, the Java port of LangGraph, and **LangChain4j**. It uses the same concepts taught in the course:
> state, nodes, conditional edges, a checkpointer with a thread ID, structured output, tools, guardrails and metrics.
> Each concept is mapped to its course module [below](#mapping-to-the-course).

## Demo video
[`docs/demo/IT-Support-Assistant-Demo.mp4`](docs/demo/IT-Support-Assistant-Demo.mp4) is a narrated, 4-minute walkthrough
with subtitles in [`IT-Support-Assistant-Demo.srt`](docs/demo/IT-Support-Assistant-Demo.srt). It covers:
- setup and run commands;
- the problem and what was built;
- the agent architecture (LangGraph4j state graph, guards, structured output, routing);
- how hybrid Graph RAG works (BM25 plus graph traversal, combined scoring);
- a knowledge question where the graph finds the root cause;
- a ticket lookup;
- ticket creation with a draft and confirmation;
- the duplicate check and the prompt-injection guard;
- the live Knowledge Graph tab, a KB upload, and the agent using the new article.

> The video was recorded against a local OpenAI-compatible test endpoint (`OPENAI_BASE_URL`), not a live OpenAI key.
> Routing, tools, Graph RAG, guards and the live graph are the real application. The wording of each reply was built
> from the real tool results.

## Problem statement
Employees ask the IT helpdesk the same questions over and over ("How do I reset my VPN password?", "What's the status of
my laptop ticket?"), and agents spend their time on lookups and on filling in tickets. We need an assistant that:
- understands the request,
- decides which tool is needed,
- runs that tool safely,
- answers with grounded, friendly replies that never invent tickets or facts.

## Solution overview
- A **LangGraph4j `StateGraph`** with explicit state, one class per node, and conditional edges.
- **Decision node:** one LLM call with **structured output (JSON schema)** returns a typed `Decision` record holding the
  intent and the extracted parameters (employee ID, ticket ID, search query, ticket fields, yes/no).
- **Three tools** chosen by routing:
  1. **Knowledge search** using **hybrid Graph RAG**, a knowledge graph combined with BM25 keyword search.
  2. **Ticket lookup** in SQLite, by employee or by ticket ID. A ticket ID lookup only shows that employee's own tickets.
  3. **Ticket creation**, which runs only after:
     - the required fields are present,
     - the employee is known,
     - the user has given an explicit **yes**,
     - a **duplicate check** has passed.
- **Respond node:** writes the reply from tool results only, and separates *retrieved facts* from *suggestions*.
- **Memory:** a `MemorySaver` checkpointer keyed by `threadId` keeps messages, the employee and the ticket draft across turns.
- **Guardrails:**
  - a prompt-injection, length and empty-input check runs before any LLM call;
  - an output guard redacts ticket IDs that no tool returned.
- **Observability:** logging plus a metrics endpoint covering turns, latency, LLM calls, tokens, tool calls, errors and blocked messages.
- **UI:** a single-page web chat showing:
  - example prompts and a *New chat* button;
  - a **tool panel** with linked entities, articles (score, `found_by`, **graph path**), known issues, tickets and raw JSON;
  - live metrics.

  A console mode is also available.

## Architecture
The full architecture document, with 18 diagrams and detailed explanations, is [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md). It is also available as [PDF](docs/ARCHITECTURE.pdf) and [HTML](docs/ARCHITECTURE.html).

### Agent graph (LangGraph4j)
```mermaid
flowchart TD
    U[User message] --> G{InputGuard}
    G -->|blocked| X[Polite refusal, no LLM call]
    G -->|ok| D[decision<br/>LLM structured output → Decision<br/>+ employee resolution]
    D -->|KNOWLEDGE_SEARCH| K[knowledge<br/>Hybrid Graph RAG]
    D -->|TICKET_LOOKUP| L[lookup<br/>SQLite tickets]
    D -->|TICKET_CREATE| P[prepare_ticket<br/>validate · ask missing · confirm]
    D -->|CHITCHAT / error| R[respond<br/>LLM reply from tool results]
    P -->|user said yes| C[create_ticket<br/>duplicate check + insert]
    P -->|missing info / awaiting yes| R
    K --> R
    L --> R
    C --> R
    R --> O{ReplyGuard}
    O --> A[Answer + tool results]
    M[(MemorySaver<br/>state per threadId)] -.-> D
```
ASCII fallback:
```
User → InputGuard → decision ─┬─ KNOWLEDGE_SEARCH → knowledge ─────┐
                              ├─ TICKET_LOOKUP    → lookup ────────┤
                              ├─ TICKET_CREATE    → prepare_ticket ┼─(yes)→ create_ticket ─┐
                              └─ CHITCHAT / error ─────────────────┴──────────────────────→ respond → ReplyGuard → Answer
```

### Graph RAG (knowledge search)
```mermaid
flowchart LR
    Q[Question] --> EL[EntityLinker<br/>alias match]
    EL --> KG[KnowledgeGraph<br/>BFS ≤ 2 hops]
    KG --> GR[GraphRetriever<br/>score = Σ 1/distance<br/>+ best path]
    Q --> KW[KeywordRetriever<br/>BM25]
    GR --> H[HybridRetriever<br/>0.6·graph + 0.4·keyword]
    KW --> H
    KG --> KI[Known issues<br/>active tickets in nearby categories]
    H --> OUT[Top-k articles + graph paths]
    KI --> OUT
```
`data/graph.json` is a curated knowledge graph with 23 nodes and 35 edges:
- **Components:** VPN, Outlook, Wi-Fi, laptop, SSO, password, MFA, Software Center. Each component is linked to a ticket category.
- **Symptoms:** connection drops, mail not syncing, account locked, slow, battery drain.
- **Events:** password changed, lost phone.
- **Articles:** the KB markdown files.

A small part of the graph:
```mermaid
graph LR
    PC[Password changed] -- can_cause --> AL[Account locked]
    PC -- requires_update_in --> OL[Outlook / Email]
    PC -- requires_update_in --> VPN
    PC -- documented_in --> A1[After changing your corporate password]
    AL -- documented_in --> A2[Account locked or MFA problems]
    VPN -- authenticates_with --> PW[Corporate password]
    PW -- documented_in --> A1
```
**Why a graph?** For *"I keep getting locked out"*:
- Keyword search finds the lockout article.
- The graph also follows `Account locked <-can_cause- Password changed / reset -documented_in-> …` to the root-cause
  article. That article shares no keywords with the question.

The UI shows this path for every article. See `samples/tool_outputs.json`.

**LLM-built graph (optional).** `--build-graph` sends each KB article to the LLM and extracts
`(subject, relation, object)` triples. They are saved to `data/graph.generated.json`. Set `GRAPH_FILE` to use that file.

### Knowledge Graph tab (live)
The web UI has two tabs: **Chat** and **Knowledge Graph** (open it directly at `http://localhost:8080/#graph`).
The graph tab is an interactive force-directed view of the knowledge graph. You can drag, zoom, search, filter by type
and click a node to see its aliases and connections.

The graph updates while the app runs. The UI polls `/api/graph/version` every 3 seconds, highlights new nodes and edges
in gold, lists every change in a **Live updates** feed and shows a badge on the tab when something changed in the background.

| Update source | What is added | Used for retrieval? |
|---------------|---------------|---------------------|
| **Tickets** (created in chat or seeded) | A `Ticket` node with `reported_for` edges to the systems/symptoms in its summary | No (display only) |
| **Manual edits** in the graph tab | Nodes (Component / Symptom / Event), relationships, aliases; delete nodes and edges | **Yes, immediately** |
| **KB upload** (form in the graph tab) | A new Markdown article, `documented_in` links to the entities it mentions, plus LLM-extracted triples if an API key is set | **Yes, immediately** |
| **Chat mentions** | A `Chat` node per conversation with `mentions` edges to the entities discussed (message text is not stored) | No (display only) |

After an answer, **Show in Knowledge Graph** on the knowledge-search card highlights the graph path behind that answer.

Updates are stored in an overlay, so the curated `data/graph.json` is never modified:
- `data/graph.updates.json`: added/removed nodes, edges and aliases (`GRAPH_UPDATES_FILE`)
- `data/kb_uploads/*.md`: uploaded articles (`KB_UPLOADS_DIR`)

Both are git-ignored. Delete them to reset the graph to the curated version.

API (POST bodies must be `application/json`):
```
GET  /api/graph                 merged graph + tickets + chats
GET  /api/graph/version         change marker for polling
POST /api/graph/nodes           {label, type, category?, aliases?}
POST /api/graph/nodes/delete    {id}
POST /api/graph/edges           {from, relation, to}
POST /api/graph/edges/delete    {from, relation, to}
POST /api/graph/aliases         {id, alias}
POST /api/kb                    {title, content}
```

## Technology stack
| Area | Choice |
|------|--------|
| Language / build | Java 17, Maven |
| Agent orchestration | LangGraph4j 1.9 (`StateGraph`, conditional edges, `MemorySaver`) |
| LLM | LangChain4j 1.24 + OpenAI `gpt-4o-mini` (configurable), JSON-schema structured output |
| Retrieval | In-memory knowledge graph (BFS) + BM25, hybrid merge |
| Storage | SQLite (`sqlite-jdbc`) for tickets, JSON for employees and graph, Markdown for KB |
| Web | JDK `HttpServer` + a single HTML page (no framework) |
| JSON / logging | Jackson, SLF4J simple |
| Tests | JUnit 6, fake classifier/writer, local fake OpenAI server |

## Project structure
```
it-support-agent-java/
├── pom.xml
├── requirements.txt                 # requirements + library versions (installed by Maven from pom.xml)
├── .env.example                     # copy to .env, add OPENAI_API_KEY
├── data/
│   ├── employees.json               # sample employees (EMP1024–EMP1027)
│   ├── tickets_seed.json            # seeds data/tickets.db on first run
│   ├── graph.json                   # curated knowledge graph (never modified at runtime)
│   ├── graph.updates.json           # live graph edits (created at runtime, git-ignored)
│   ├── kb_uploads/*.md              # articles uploaded in the UI (created at runtime, git-ignored)
│   └── kb/*.md                      # 8 IT knowledge-base articles
├── docs/
│   ├── ARCHITECTURE.{md,html,pdf}   # architecture document with diagrams
│   └── demo/                        # demo video (.mp4) and subtitles (.srt)
├── samples/
│   ├── sample_inputs.md             # demo script
│   └── tool_outputs.json            # tool outputs (generated, no API key)
└── src/main/java/com/acme/itsupport/
    ├── App.java                     # composition root + modes (--web, --cli, --demo-tools, --build-graph)
    ├── config/AppConfig             # application.properties < .env < environment variables
    ├── domain/                      # records: Employee, Ticket, TicketDraft, Decision, Intent, Turn, ToolResult …
    ├── data/                        # EmployeeDirectory, TicketStore (+ JSON / SQLite impls), MarkdownArticleLoader,
    │                                #   KnowledgeBase (built-in + uploaded articles)
    ├── tickets/                     # TicketRules (validation), TicketService (create + duplicate check)
    ├── rag/                         # KnowledgeGraph, EntityLinker, Graph/Keyword/HybridRetriever, GraphBuilder,
    │                                #   GraphStore (curated graph + live overlay), LiveRetriever (rebuilds on change)
    ├── knowledge/                   # KnowledgeGraphService (tickets, chats, KB uploads → graph view), GraphView
    ├── ai/                          # IntentClassifier, ReplyWriter, TripleExtractor + OpenAI impls, Prompts
    ├── graph/                       # SupportState, one class per node, SupportGraph (wiring), SupportAgent
    ├── guard/                       # InputGuard, ReplyGuard
    ├── observe/Metrics
    ├── web/                         # ChatServer, GraphApi (WebModule), resources/web/index.html (Chat + Knowledge Graph tabs)
    └── cli/ConsoleChat, ToolsDemo
```

## Setup
Prerequisites: **JDK 17+** and **Maven 3.9+**. [`requirements.txt`](requirements.txt) lists every requirement and library
with its version. Maven installs the libraries from `pom.xml`, which is the Java equivalent of `pip install -r requirements.txt`.
```bash
git clone <repo-url> && cd it-support-agent-java
mvn -q package                  # runs the tests and builds target/it-support-agent.jar
```

### Environment variables
Defaults live in `src/main/resources/application.properties`. `.env` overrides them, and real environment variables override both.

| Variable | Required | Default | Purpose |
|----------|----------|---------|---------|
| `OPENAI_API_KEY` | yes (chat, build-graph) | – | OpenAI API key |
| `OPENAI_MODEL` | no | `gpt-4o-mini` | Chat model |
| `OPENAI_BASE_URL` | no | `https://api.openai.com/v1` | Any OpenAI-compatible endpoint |
| `LLM_TEMPERATURE` | no | `0` | Sampling temperature |
| `LLM_MAX_RETRIES` / `LLM_TIMEOUT_SECONDS` | no | `3` / `60` | Retry with backoff, request timeout |
| `KB_TOP_K` | no | `3` | Articles returned |
| `GRAPH_FILE` | no | `data/graph.json` | Knowledge graph used for Graph RAG |
| `GRAPH_UPDATES_FILE` | no | `data/graph.updates.json` | Overlay with live graph edits |
| `KB_UPLOADS_DIR` | no | `data/kb_uploads` | Articles uploaded from the UI |
| `GRAPH_MAX_HOPS` | no | `2` | Graph traversal depth |
| `GRAPH_WEIGHT` / `KEYWORD_WEIGHT` | no | `0.6` / `0.4` | Hybrid score weights |
| `TICKETS_DB` | no | `data/tickets.db` | SQLite ticket database |
| `MAX_INPUT_CHARS` | no | `1000` | Input guard limit |
| `SERVER_PORT` | no | `8080` | Web UI port (binds to 127.0.0.1) |

## How to run
```bash
java -jar target/it-support-agent.jar                 # web UI → http://localhost:8080 (graph tab: /#graph)
java -jar target/it-support-agent.jar --cli           # console chat (/tools, /metrics, /reset, /quit)
java -jar target/it-support-agent.jar --demo-tools    # tool outputs only, no API key → stdout
java -jar target/it-support-agent.jar --build-graph   # LLM triple extraction → data/graph.generated.json
mvn test                                              # 31 tests, no API key or network needed
```
`mvn -q exec:java` (with `-Dexec.args="--cli"`) also works. Delete `data/tickets.db` to reset tickets to the seed data.

## Sample inputs
See [`samples/sample_inputs.md`](samples/sample_inputs.md) for a 12-step script that covers every requirement. Example:
```
User: What is the status of my laptop issue?
Agent: Could you share your employee ID (e.g. EMP1024)?
User: EMP1024
Agent: Hi Ayush. From ticket records: TKT-1001 – Laptop battery drains within one hour – In Progress (medium).
User: My VPN keeps disconnecting, please raise a ticket.
Agent: I need a priority (low / medium / high) …
User: high
Agent: Here is the draft … shall I create it? (yes/no)
User: yes
Agent: Ticket TKT-1005 created – status Open, priority high.
```

## Sample outputs
- [`samples/tool_outputs.json`](samples/tool_outputs.json) contains real tool output, generated by `--demo-tools`:
  - Graph RAG results with scores, `found_by` and graph paths;
  - known issues;
  - a ticket lookup;
  - ticket creation, covering the created, duplicate and rejected cases.
- An excerpt for *"I keep getting locked out"*:
  ```json
  { "title": "After changing your corporate password", "score": 0.3, "found_by": "graph",
    "graph_path": "Account locked <-can_cause- Password changed / reset -documented_in-> After changing your corporate password" }
  ```
- In the web UI, each answer comes with its tool results in the side panel. `/api/metrics` returns output like this (illustrative values):
  ```json
  { "turns": 6, "avg_turn_latency_ms": 1450, "llm_calls": 12, "input_tokens": 9800, "output_tokens": 900,
    "tool_calls": 5, "errors": 0, "blocked_inputs": 1, "blocked_replies": 0 }
  ```

## Key design decisions
- **Explicit graph instead of a free-form ReAct agent.** One structured decision is followed by deterministic routing.
  The behaviour can be tested, and the LLM never performs side effects on its own.
- **SOLID and KISS:**
  - Each node class does one job (SRP).
  - Nodes depend on interfaces such as `IntentClassifier`, `ReplyWriter`, `Retriever` and `TicketStore` (DIP), and
    `App` is the only place they are wired.
  - A new retriever, for example Neo4j, is a new `Retriever` implementation (OCP).
  - There is no DI framework and no web framework.
- **Structured output:** a typed `Decision` record built from a JSON schema, instead of parsing free text.
- **Safety before side effects:** a ticket is created only after all of these: validation, a known employee, an explicit
  yes, and a duplicate check (same employee and category with an Open / In Progress ticket). Changing the topic cancels a pending confirmation.
- **Hybrid Graph RAG:**
  - The graph finds related root causes that keyword search misses, and the path is shown so the answer is explainable.
  - BM25 still catches articles that the graph has not linked.
  - Known issues are summarised without employee IDs, so no personal data leaks.
- **Grounding:** the respond node only sees tool results, and `ReplyGuard` removes any ticket ID that no tool returned.
- **Testability:** the LLM is behind interfaces, so the whole graph is tested with scripted fakes. The OpenAI wiring
  (JSON-schema request, prompt variables, token counts) is tested against a local fake server.
- **Graceful errors:** LLM, tool and database failures become short, friendly messages and are counted in metrics. The app never crashes.

## Mapping to the course
| Course topic | Where it is used |
|--------------|------------------|
| LangGraph: state, nodes, edges, conditional routing, MemorySaver + thread_id | `graph/SupportGraph`, `SupportState`, `SupportAgent` |
| Router node, SOLID / SRP agent design | `DecisionNode`, one class per node |
| Structured output / Pydantic models | `domain/Decision` + LangChain4j JSON schema |
| Tool calling, IT-helpdesk tools (MCP lab) | knowledge / lookup / create nodes, `TicketService` |
| Hybrid retrieval (BM25) | `rag/KeywordRetriever`, `HybridRetriever` |
| Knowledge graphs & Graph RAG | `rag/KnowledgeGraph`, `GraphRetriever`, `GraphBuilder` |
| Human-in-the-loop confirmation | `PrepareTicketNode` + `Confirmation` |
| Guardrails, observability, production agents | `guard/*`, `observe/Metrics`, logging, retries, `.env` config |

## Limitations
- The checkpointer is in memory, so conversations are lost when the app restarts. Tickets are kept in SQLite.
- The knowledge graph is small and curated. Entity linking uses aliases, not embeddings, so unseen synonyms are missed.
  The triples built by `--build-graph` depend on the LLM and should be reviewed.
- The graph is in memory. A large KB would use a graph database such as Neo4j behind the `Retriever` interface.
- There is no authentication: the employee ID is trusted as given. A real system would take identity from SSO.
- Graph edits in the UI are not access-controlled (local demo only). A real system would restrict them to IT staff and
  keep an audit log.
- Updating and closing tickets are out of scope. Duplicate detection works per category, not by meaning.
- The project is written in Java, while the brief prefers Python.
