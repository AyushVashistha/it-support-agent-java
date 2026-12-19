# AI IT Support Assistant: Architecture and Project Report

IIT Patna GenAI Development Program (Batch 2), Final Evaluation, **Project 3: AI Operations Assistant Using Agentic AI**.
Implementation: Java 17 · LangGraph4j · LangChain4j (OpenAI) · Hybrid Graph RAG · SQLite.

---

## Contents
1. [What we did: project journey](#1-what-we-did-project-journey)
2. [Problem and requirements](#2-problem-and-requirements)
3. [System context](#3-system-context)
4. [Layered architecture](#4-layered-architecture)
5. [Component and package view](#5-component-and-package-view)
6. [The agent: LangGraph4j workflow](#6-the-agent-langgraph4j-workflow)
7. [Agent state and memory](#7-agent-state-and-memory)
8. [Request lifecycle (sequence diagrams)](#8-request-lifecycle-sequence-diagrams)
9. [Ticket creation with human-in-the-loop](#9-ticket-creation-with-human-in-the-loop)
10. [Knowledge search: hybrid Graph RAG](#10-knowledge-search-hybrid-graph-rag)
11. [LLM usage and prompts](#11-llm-usage-and-prompts)
12. [Data model](#12-data-model)
13. [Guardrails, error handling and security](#13-guardrails-error-handling-and-security)
14. [Observability](#14-observability)
15. [Configuration](#15-configuration)
16. [Testing strategy](#16-testing-strategy)
17. [Runtime and deployment view](#17-runtime-and-deployment-view)
18. [Design principles (SOLID and KISS)](#18-design-principles-solid-and-kiss)
19. [Mapping to the course](#19-mapping-to-the-course)
20. [Requirement traceability](#20-requirement-traceability)
21. [Limitations and future work](#21-limitations-and-future-work)

---

## 1. What we did: project journey

```mermaid
flowchart TB
    A["Read evaluation doc<br/>(3 project options)"] --> B["Reviewed all 190 course items<br/>(106 videos + 84 resources)"]
    B --> C["Chose Project 3<br/>Agentic AI IT Support"]
    C --> D["v1: Python<br/>LangGraph + Streamlit"]
    D --> E["v2: Java rewrite<br/>SOLID + KISS"]
    E --> F["Added hybrid<br/>Graph RAG"]
    F --> G["Tests, docs,<br/>samples, git"]
    G --> H["Live Knowledge<br/>Graph tab"]
```

| Step | What happened | Outcome |
|------|---------------|---------|
| 1. Requirements | Read `IITPatna-USDC-GenAI-Development-Program-Final-Evaluation.docx.pdf`, which offers three projects. Only one is chosen. It also lists the mandatory README sections, sample data, demo and GitHub repo. | Requirement checklist ([§20](#20-requirement-traceability)) |
| 2. Course review | Read every lecture and resource on the IIT Patna learning portal (Modules 1–7) to find the techniques we are expected to apply. | Patterns used: LangGraph state/nodes/conditional edges, MemorySaver, router node, structured output, tool calling, BM25/hybrid retrieval, guardrails, metrics, human-in-the-loop, **Knowledge Graphs & Graph RAG** (M7 W3) |
| 3. Project choice | **Project 3: AI Operations Assistant Using Agentic AI**, built as an IT helpdesk assistant. | Three tools: knowledge search, ticket lookup, ticket creation |
| 4. v1 (Python) | LangGraph + LangChain + Streamlit + BM25 + SQLite, 15 tests. | Kept at `~/it-support-agent` as a reference / fallback |
| 5. v2 (Java) | Rewritten in Java 17 for clean SOLID/KISS code. LangGraph4j is the Java port of LangGraph, so the same concepts carry over. | This repository |
| 6. Graph RAG | Added a knowledge graph next to BM25: a curated graph plus an optional LLM triple-extraction builder. The UI shows the graph path behind every answer. | Finds root-cause articles that keyword search misses |
| 7. Quality | 22 offline tests, a local fake OpenAI server for wiring tests, web/CLI smoke tests, README, samples, git commit with no secrets. | Ready to demo once an API key is added |
| 8. Live Knowledge Graph | Added a **Knowledge Graph** tab to the UI. Tickets, manual edits, uploaded KB articles and chat mentions update the graph while the app runs, and the UI shows each change live. Edits are kept in an overlay so the curated graph stays untouched. 9 more tests (31 total). | [§10.5](#105-live-knowledge-graph-tab) |

---

## 2. Problem and requirements

Employees ask the IT helpdesk the same questions over and over, and agents spend their time on lookups and on filling in
tickets. The assistant must:

| # | Functional requirement | How it is met |
|---|------------------------|---------------|
| F1 | Understand the user's request | LLM **decision node** with JSON-schema structured output (`Decision`) |
| F2 | Decide which tool is needed | **Conditional edges** route by `Decision.intent` |
| F3 | Knowledge search | `KnowledgeNode` → hybrid Graph RAG + BM25 |
| F4 | Ticket lookup | `LookupNode` → SQLite, by employee or ticket ID |
| F5 | Ticket creation | `PrepareTicketNode` (validate + confirm) → `CreateTicketNode` |
| F6 | Ask for missing info | Directive to the reply writer listing the missing fields |
| F7 | Confirm before acting | Explicit **yes/no** (human-in-the-loop) |
| F8 | Avoid duplicates | Active ticket in the same category → return the existing one |
| F9 | Multi-turn memory | `MemorySaver` checkpointer keyed by `threadId` |
| F10 | Grounded, friendly replies | Reply writer only sees tool results; `ReplyGuard` removes invented ticket IDs |
| F11 | Graceful errors | Every tool/LLM call is wrapped; friendly messages; metrics count errors |

---

## 3. System context

```mermaid
flowchart LR
    User(["Employee"]) -- "browser / terminal" --> App["IT Support Assistant<br/>(Java process, 127.0.0.1)"]
    App -- "HTTPS: chat completions<br/>(JSON schema)" --> OpenAI[("OpenAI API<br/>gpt-4o-mini")]
    App -- JDBC --> DB[("SQLite<br/>data/tickets.db")]
    App -- read --> Files[("data/<br/>employees.json · graph.json<br/>kb/*.md · tickets_seed.json")]
    App -- "read / write" --> Live[("data/<br/>graph.updates.json<br/>kb_uploads/*.md")]
```

- The only external dependency is the OpenAI API. `OPENAI_BASE_URL` can point at any OpenAI-compatible endpoint.
- All data is local, so an evaluator can run the project with sample data only.

---

## 4. Layered architecture

```mermaid
flowchart TB
    P["<b>Presentation</b><br/>web/ChatServer + GraphApi + index.html (Chat, Knowledge Graph) · cli/ConsoleChat · cli/ToolsDemo"]
    AG["<b>Agent orchestration (LangGraph4j)</b><br/>graph/SupportAgent · SupportGraph · *Node · SupportState"]
    SV["<b>Services and AI</b><br/>ai/ IntentClassifier, ReplyWriter, TripleExtractor (+ OpenAI impls)<br/>rag/ Graph, Keyword, Hybrid, Live retrievers, GraphStore · knowledge/ KnowledgeGraphService<br/>tickets/ TicketService, TicketRules · guard/ InputGuard, ReplyGuard · observe/ Metrics"]
    DA["<b>Data access</b><br/>data/ EmployeeDirectory, TicketStore, MarkdownArticleLoader, KnowledgeBase"]
    STORE[("SQLite · JSON · Markdown")]
    P --> AG --> SV --> DA --> STORE
    X["<b>Cross-cutting</b><br/>config/AppConfig · domain/ records + enums · common/Json"]
    APP["<b>App</b> (composition root)<br/>creates and wires every implementation"]
    APP -.-> P
    X -.-> SV
```

Each layer only calls the layer below it, through interfaces. `App` is the **only** class that creates concrete
implementations. This is manual dependency injection, with no framework.

---

## 5. Component and package view

```mermaid
classDiagram
    class IntentClassifier {
        <<interface>>
        +classify(ConversationContext) Decision
    }
    class ReplyWriter {
        <<interface>>
        +write(ReplyRequest) String
    }
    class TripleExtractor {
        <<interface>>
        +extract(KbArticle) List~Triple~
    }
    class Retriever {
        <<interface>>
        +retrieve(String) RetrievalResult
    }
    class TicketStore {
        <<interface>>
        +findById()
        +findByEmployee()
        +findActiveByCategory()
        +save()
    }
    class EmployeeDirectory {
        <<interface>>
        +findById(String) Optional~Employee~
    }

    IntentClassifier <|.. OpenAiIntentClassifier
    ReplyWriter <|.. OpenAiReplyWriter
    TripleExtractor <|.. OpenAiTripleExtractor
    Retriever <|.. GraphRetriever
    Retriever <|.. KeywordRetriever
    Retriever <|.. HybridRetriever
    TicketStore <|.. SqliteTicketStore
    EmployeeDirectory <|.. JsonEmployeeDirectory

    HybridRetriever o-- GraphRetriever
    HybridRetriever o-- KeywordRetriever
    GraphRetriever --> KnowledgeGraph
    GraphRetriever --> EntityLinker
    GraphRetriever --> TicketStore

    DecisionNode --> IntentClassifier
    DecisionNode --> EmployeeDirectory
    KnowledgeNode --> Retriever
    LookupNode --> TicketStore
    CreateTicketNode --> TicketService
    TicketService --> TicketStore
    TicketService --> EmployeeDirectory
    RespondNode --> ReplyWriter
    RespondNode --> ReplyGuard
    SupportAgent --> InputGuard
    SupportAgent --> Metrics
```

| Package | Responsibility | Key classes |
|---------|----------------|-------------|
| `domain` | Immutable data (Java records, `Serializable` for checkpointing) | `Employee`, `Ticket`, `TicketDraft`, `Decision`, `Intent`, `Confirmation`, `Turn`, `ToolResult`, `KbArticle` |
| `config` | Load settings: `application.properties` < `.env` < environment variables | `AppConfig` |
| `data` | Storage interfaces and their implementations | `TicketStore`/`SqliteTicketStore`, `EmployeeDirectory`/`JsonEmployeeDirectory`, `MarkdownArticleLoader`, `KnowledgeBase` (built-in + uploaded articles) |
| `tickets` | Ticket business rules | `TicketRules` (validation), `TicketService` (create + duplicate check), `CreateOutcome` |
| `rag` | Retrieval and the knowledge graph | `KnowledgeGraph`, `EntityLinker`, `GraphRetriever`, `KeywordRetriever` (BM25), `HybridRetriever`, `GraphBuilder`, `GraphStore` (curated graph + overlay), `LiveRetriever` |
| `knowledge` | Live graph for the UI | `KnowledgeGraphService` (tickets, chats, KB uploads), `GraphView`, `KbUploadResult` |
| `ai` | LLM access behind interfaces | `OpenAiIntentClassifier`, `OpenAiReplyWriter`, `OpenAiTripleExtractor`, `OpenAiModelFactory`, `Prompts`, `LlmUsage` |
| `graph` | LangGraph4j workflow | `SupportState`, `DecisionNode`, `KnowledgeNode`, `LookupNode`, `PrepareTicketNode`, `CreateTicketNode`, `RespondNode`, `SupportGraph`, `SupportAgent`, `ChatObserver` |
| `guard` | Input/output safety | `InputGuard`, `ReplyGuard` |
| `observe` | Metrics | `Metrics` |
| `web`, `cli` | User interfaces | `ChatServer` (+ `index.html`), `GraphApi` (a `WebModule`), `Http`, `ConsoleChat`, `ToolsDemo` |
| root | Composition root and entry point | `App` |

---

## 6. The agent: LangGraph4j workflow

```mermaid
flowchart TD
    S((START)) --> D["decision<br/>LLM → Decision (intent + params)<br/>resolve employee ID"]
    D -->|"KNOWLEDGE_SEARCH"| K["knowledge<br/>Hybrid Graph RAG"]
    D -->|"TICKET_LOOKUP"| L["lookup<br/>SQLite tickets"]
    D -->|"TICKET_CREATE"| P["prepare_ticket<br/>merge draft · validate · confirm"]
    D -->|"CHITCHAT or error"| R["respond<br/>LLM reply + ReplyGuard"]
    P -->|"directive = CREATE<br/>(user said yes)"| C["create_ticket<br/>TicketService.create"]
    P -->|"missing fields /<br/>awaiting yes / declined"| R
    K --> R
    L --> R
    C --> R
    R --> E((END))
```

**Routing functions** (`SupportGraph`):

- `routeByIntent`: if `error` is set, go to `respond`. Otherwise use the intent: `KNOWLEDGE_SEARCH` → `knowledge`,
  `TICKET_LOOKUP` → `lookup`, `TICKET_CREATE` → `prepare_ticket`, `CHITCHAT` → `respond`.
- `routeAfterPrepare`: go to `create_ticket` only when `prepare_ticket` set the `CREATE` directive. Otherwise go to `respond`.

**Node responsibilities**

| Node | Reads | Writes | LLM? |
|------|-------|--------|------|
| `decision` | messages, employee, draft, awaitingConfirmation | decision, employee, awaitingConfirmation, toolResults (employee-not-found), error | ✅ classify |
| `knowledge` | last user message + `decision.searchQuery` | toolResults (`knowledge_search`), directive | ❌ |
| `lookup` | employee, `decision.ticketId` | toolResults (`ticket_lookup`) or "ask for ID" directive | ❌ |
| `prepare_ticket` | employee, decision, draft, awaitingConfirmation | draft, awaitingConfirmation, directive | ❌ |
| `create_ticket` | draft | toolResults (`ticket_create`), draft, directive | ❌ |
| `respond` | messages, directive, employee, toolResults, error | messages (assistant turn) | ✅ write |

There are at most **two LLM calls per turn**: one to classify and one to write the reply. Every action in between is
deterministic Java code, which makes the agent's behaviour predictable and testable.

**Why an explicit graph and not a free ReAct agent?** The LLM *chooses* a route, but the actions themselves run in
code. A ticket can never be created by a hallucinated tool call. It needs validation, a known employee and an explicit
yes, and all of these checks are enforced by code.

---

## 7. Agent state and memory

`SupportState` (extends LangGraph4j `AgentState`):

| Key | Type | Channel | Purpose |
|-----|------|---------|---------|
| `messages` | `List<Turn>` | **append** (duplicates allowed) | Conversation history; "yes" can be said twice |
| `employee` | `Employee` | replace | Identified employee, kept across turns |
| `decision` | `Decision` | replace | Output of the decision node for this turn |
| `draft` | `TicketDraft` | replace | Ticket being prepared over several turns |
| `awaitingConfirmation` | `boolean` | replace | A yes/no question is pending |
| `toolResults` | `List<ToolResult>` | replace (reset each turn) | Tool outputs shown to the reply writer and the UI |
| `directive` | `String` | replace (reset each turn) | Instruction from a node to the reply writer |
| `error` | `String` | replace (reset each turn) | LLM failure, which short-circuits to `respond` |

```mermaid
flowchart LR
    T1["Turn 1<br/>invoke(input, threadId=abc)"] --> CP[("MemorySaver<br/>checkpoints by threadId")]
    CP --> T2["Turn 2<br/>restore state + merge new input"]
    T2 --> CP
```

- Each UI chat has its own `threadId`. *New chat* creates a new one.
- On each turn, `SupportAgent` sends the new user `Turn` and resets `toolResults`, `directive` and `error`. Everything
  else is restored from the last checkpoint.
- `CompileConfig.releaseThread(false)` keeps a thread's checkpoints after a run finishes, so the next turn continues
  from them.
- State values are cloned with Java serialization, which is why all domain records implement `Serializable`.

---

## 8. Request lifecycle (sequence diagrams)

### 8.1 Knowledge question
```mermaid
sequenceDiagram
    actor U as User
    participant W as ChatServer
    participant A as SupportAgent
    participant IG as InputGuard
    participant G as CompiledGraph
    participant D as decision
    participant LLM as OpenAI
    participant K as knowledge
    participant H as HybridRetriever
    participant R as respond
    participant RG as ReplyGuard
    U->>W: POST /api/chat {thread_id, message}
    W->>A: chat(threadId, message)
    A->>IG: check(message)
    IG-->>A: ok
    A->>G: invoke(input, threadId)
    G->>D: apply(state)
    D->>LLM: classify (JSON schema)
    LLM-->>D: Decision intent=KNOWLEDGE_SEARCH
    G->>K: apply(state)
    K->>H: retrieve(query)
    H-->>K: articles + graph paths + known issues
    G->>R: apply(state)
    R->>LLM: write reply (directive + tool results)
    LLM-->>R: draft reply
    R->>RG: clean(reply, toolResults)
    RG-->>R: safe reply
    G-->>A: final state (checkpoint saved)
    A-->>W: ChatReply(reply, toolResults, employee)
    W-->>U: JSON, chat bubble + tool panel
```

### 8.2 Ticket creation across turns
```mermaid
sequenceDiagram
    actor U as User
    participant G as Agent graph
    participant T as TicketService
    participant DB as SQLite
    U->>G: My VPN keeps disconnecting, raise a ticket
    G-->>U: Please share your employee ID
    U->>G: EMP1027
    Note over G: employee saved in state
    U->>G: raise the VPN ticket
    G-->>U: Missing priority (low / medium / high)?
    U->>G: high
    G-->>U: Draft vpn / high / summary. Create it? (yes/no)
    Note over G: awaitingConfirmation = true
    U->>G: yes
    G->>T: create(draft)
    T->>DB: active ticket for same employee + category?
    DB-->>T: none
    T->>DB: INSERT TKT-1005
    G-->>U: Created TKT-1005 (Open, high)
```

---

## 9. Ticket creation with human-in-the-loop

```mermaid
stateDiagram-v2
    [*] --> NeedEmployee: TICKET_CREATE, employee unknown
    [*] --> Collecting: TICKET_CREATE, employee known
    NeedEmployee --> Collecting: user gives a valid EMP ID
    Collecting --> Collecting: fields still missing (ask for them)
    Collecting --> AwaitingYes: all fields valid (show draft)
    AwaitingYes --> Creating: user says YES
    AwaitingYes --> Cancelled: user says NO (draft cleared)
    AwaitingYes --> Cancelled: user changes topic
    Creating --> Created: no active duplicate
    Creating --> Duplicate: active ticket, same category
    Creating --> Rejected: validation or DB error
    Created --> [*]
    Duplicate --> [*]
    Rejected --> [*]
    Cancelled --> [*]
```

**Validation rules** (`TicketRules`): `employee_id` required; `category` ∈ {vpn, email, laptop, network, software,
access, other}; `summary` ≥ 10 characters; `priority` ∈ {low, medium, high}.

**Duplicate rule** (`TicketService`): the same employee already has an *Open / In Progress* ticket in the same category.
In that case the existing ticket is returned and nothing is inserted.

**Defence in depth:** `PrepareTicketNode` checks the fields before asking for confirmation, and `TicketService` checks
them again (plus the employee and duplicates) right before inserting.

---

## 10. Knowledge search: hybrid Graph RAG

### 10.1 Pipeline
```mermaid
flowchart LR
    Q["Query<br/>(user words + LLM search query)"] --> EL["EntityLinker<br/>whole-word alias match"]
    EL --> BFS["KnowledgeGraph.shortestPaths<br/>BFS, both directions, ≤ 2 hops"]
    BFS --> GS["GraphRetriever<br/>score(article) = Σ 1 / distance<br/>keep shortest path"]
    BFS --> KI["Known issues<br/>active tickets in categories<br/>of nodes ≤ 1 hop"]
    Q --> BM["KeywordRetriever<br/>BM25 over kb/*.md"]
    GS --> HY["HybridRetriever<br/>normalise to 0..1<br/>0.6 · graph + 0.4 · keyword<br/>top-k = 3"]
    BM --> HY
    HY --> OUT["articles: title, content, score,<br/>found_by, graph_path"]
    KI --> OUT
```

### 10.2 Knowledge graph schema
```mermaid
flowchart LR
    C["Component<br/>(has ticket category)"] -- "authenticates_with / managed_by / part_of" --> C
    S["Symptom"] -- affects --> C
    E["Event"] -- "can_cause" --> S
    E -- "requires_update_in / requires_reset_of" --> C
    C -- installed_from --> C
    C -- documented_in --> A["Article (KB file)"]
    S -- documented_in --> A
    E -- documented_in --> A
```
`data/graph.json` has **23 nodes and 35 edges**:

- **Components:** VPN, Outlook/Email, Wi-Fi, Laptop, SSO, Corporate password, MFA, Software Center.
- **Symptoms:** connection drops, mail not syncing, account locked, slow, battery drain.
- **Events:** password changed/reset, lost phone.
- **Articles:** 8 KB articles.

Each entity has aliases (for example "locked out", "lockout") that are used for entity linking.

### 10.3 Worked example: "I keep getting locked out"
```mermaid
flowchart LR
    AL["Account locked<br/>(Symptom)"] -- documented_in --> A1["Account locked or MFA problems"]
    PC["Password changed / reset<br/>(Event)"] -- can_cause --> AL
    PC -- documented_in --> A2["After changing your corporate password"]
    style AL fill:#ffe9a8
    style A2 fill:#c8f7c5
```
| Article | Score | Found by | Graph path |
|---------|-------|----------|------------|
| Account locked or MFA problems | 1.0 | graph + keyword | `Account locked -documented_in-> Account locked or MFA problems` |
| **After changing your corporate password** | 0.3 | **graph only** | `Account locked <-can_cause- Password changed / reset -documented_in-> After changing…` |
| Outlook not syncing or sending email | 0.278 | keyword | – |

The root-cause article shares no keywords with the question, so BM25 alone does not find it. The graph reaches it in two
hops and returns the path. The UI shows that path, so the user can see *why* the article is relevant.

### 10.4 LLM-built graph (`--build-graph`)
```mermaid
flowchart LR
    KB["kb/*.md"] --> TE["OpenAiTripleExtractor<br/>JSON-schema output"]
    TE --> TR["(subject, relation, object)<br/>+ entity types"]
    TR --> GB["GraphBuilder<br/>slug IDs · documented_in edges<br/>category if ID is a ticket category"]
    GB --> OUT["data/graph.generated.json"]
    OUT -. "GRAPH_FILE=..." .-> KG["KnowledgeGraph"]
```
This shows how a graph can be extracted automatically from documents, which is how Graph RAG is usually built. The curated
`graph.json` is the default because its output is predictable for the demo.

### 10.5 Live Knowledge Graph tab

The web UI has a **Knowledge Graph** tab (`http://localhost:8080/#graph`). It draws the graph with a force-directed layout
on an HTML canvas, with no extra libraries. Users can search, filter by type, drag, zoom, and click a node to see its
aliases and connections. The graph changes while the app runs, and each change appears in the UI within a few seconds.

**Four update sources**

```mermaid
flowchart LR
    subgraph Sources
        T["Ticket created<br/>(chat or seed)"]
        M["Manual edit<br/>(graph tab forms)"]
        K["KB article upload<br/>(graph tab form)"]
        C["Chat turn"]
    end
    subgraph Backend
        TS[("SQLite<br/>tickets")]
        GS["GraphStore<br/>graph.json + overlay"]
        KB["KnowledgeBase<br/>kb/ + kb_uploads/"]
        TE["TripleExtractor<br/>(LLM, optional)"]
        KGS["KnowledgeGraphService"]
        LR["LiveRetriever"]
    end
    T --> TS --> KGS
    M -- "GraphApi" --> GS
    K -- "POST /api/kb" --> KGS
    KGS --> KB
    KGS -- "documented_in links" --> GS
    KGS -. triples .-> TE
    TE -.-> GS
    C -- "ChatObserver.onTurn" --> KGS -- "Chat node + mentions" --> GS
    GS -- "retrievalVersion changed" --> LR
    KB -- "version changed" --> LR
    LR --> KN["KnowledgeNode<br/>(agent answers use the new graph)"]
    KGS -- "GET /api/graph" --> UI["Knowledge Graph tab<br/>polls /api/graph/version every 3 s"]
```

| Source | Graph change | Stored in | Used by the agent's retrieval |
|--------|--------------|-----------|-------------------------------|
| Ticket | `ticket:TKT-…` node, `reported_for` edges to entities in the summary (falls back to components of the same category) | Built on the fly from SQLite | No (display only) |
| Manual edit | Add Component/Symptom/Event nodes, relationships and aliases; delete nodes and edges (curated ones too) | `graph.updates.json` | **Yes** |
| KB upload | Article node, `documented_in` edges from linked entities, LLM triples if a key is set | `kb_uploads/*.md` + `graph.updates.json` | **Yes** |
| Chat mention | `chat:<thread>` Conversation node with `mentions` edges. The message text is not stored | `graph.updates.json` | No |

**Overlay persistence.** `GraphStore` loads the curated `graph.json` and applies an overlay
`{nodes, edges, removed_nodes, removed_edges}` from `GRAPH_UPDATES_FILE`. The overlay is saved atomically (temp file +
move) after each change. Removing a curated node or edge records its ID in `removed_*`, and re-adding it restores it.
The curated file is never written, so deleting the overlay and `kb_uploads/` resets the demo.

**Retrieval stays consistent.** `LiveRetriever` wraps the hybrid retriever and rebuilds it only when
`GraphStore.retrievalVersion()` or `KnowledgeBase.version()` changes. Chat nodes do not change `retrievalVersion`, so
chatting never triggers a rebuild, and Conversation nodes are excluded from retrieval.

**Live UI.** The browser polls `GET /api/graph/version`, a cheap marker made of the store version, the KB version and a
hash of the tickets. When the marker changes it fetches `GET /api/graph` and compares it with the previous copy:

- new nodes pulse;
- updated nodes get a gold border and updated edges are gold dashed lines;
- every change goes into the **Live updates** feed;
- the tab shows an unseen-changes badge.

**Show in Knowledge Graph** on a knowledge-search result highlights the linked entities, the graph path and the
conversation's chat node.

```mermaid
sequenceDiagram
    actor U as User
    participant UI as Graph tab
    participant API as GraphApi
    participant S as KnowledgeGraphService
    participant KB as KnowledgeBase
    participant GS as GraphStore
    participant LR as LiveRetriever
    U->>UI: Add KB article (title, content)
    UI->>API: POST /api/kb (application/json)
    API->>S: addArticle(title, content)
    S->>KB: add() → kb_uploads/<slug>.md, version++
    S->>GS: merge(Article node, documented_in edges, LLM triples)
    GS->>GS: save graph.updates.json, version++
    API-->>UI: KbUploadResult (linked entities, LLM status)
    UI->>API: GET /api/graph
    UI-->>U: New nodes pulse, activity feed updated
    Note over LR: Next chat question
    LR->>GS: retrievalVersion changed?
    LR->>LR: rebuild hybrid retriever (new article is searchable)
```

**Safety.** The POST endpoints only accept `application/json`, which blocks simple cross-site form posts. Bodies are
limited to 64 KB and titles/content have length limits. Validation errors return 400 with a message. If the LLM triple
extraction fails, the upload still succeeds with alias-based links, and the status explains what happened.

---

## 11. LLM usage and prompts

| Call | Class | Technique | Output |
|------|-------|-----------|--------|
| Classify intent and extract parameters | `OpenAiIntentClassifier` | LangChain4j `AiServices` with a `@SystemMessage` template, variables `{{employee}}`, `{{pending}}`, `{{draft}}`, last 12 turns as transcript, **JSON-schema structured output** from the `Decision` record (`@Description` per field) | `Decision` |
| Write the reply | `OpenAiReplyWriter` | System prompt (rules + DIRECTIVE + KNOWN EMPLOYEE + TOOL RESULTS) + chat history | Text |
| Extract graph triples | `OpenAiTripleExtractor` | Structured output | `List<Triple>` |

**Prompt rules** (`ai/Prompts`):

- Use only tool results for facts. Never invent ticket IDs, statuses or steps.
- Label "From the knowledge base / ticket records" separately from "Suggestion".
- Mention `graph_path` and related `known_issues` where they help.
- Follow the node's DIRECTIVE exactly, for example "ask for missing fields" or "ask yes/no".
- Classifier: extract only values the user actually stated, and keep `TICKET_CREATE` while a confirmation is pending
  unless the topic changes.

**Model settings:** `gpt-4o-mini`, temperature 0, retries with backoff (`LLM_MAX_RETRIES`), request timeout
(`LLM_TIMEOUT_SECONDS`). All of them can be changed in config.

---

## 12. Data model

```mermaid
erDiagram
    EMPLOYEE ||--o{ TICKET : raises
    EMPLOYEE {
        string employee_id PK "EMP1024"
        string name
        string email
        string department
        string location
    }
    TICKET {
        string ticket_id PK "TKT-1001"
        string employee_id FK
        string category "vpn|email|laptop|network|software|access|other"
        string summary
        string priority "low|medium|high"
        string status "Open|In Progress|Resolved"
        string created_at
    }
    GRAPH_NODE ||--o{ GRAPH_EDGE : "from / to"
    GRAPH_NODE {
        string id PK
        string type "Component|Symptom|Event|Article"
        string label
        string category "ticket category (Components)"
        list aliases
    }
    GRAPH_EDGE {
        string from FK
        string relation
        string to FK
    }
    KB_ARTICLE ||--|| GRAPH_NODE : "kb:<file>"
    KB_ARTICLE {
        string id PK "file name"
        string title
        string content
    }
```

| File | Contents |
|------|----------|
| `data/employees.json` | 4 sample employees (EMP1024–EMP1027) |
| `data/tickets_seed.json` | 4 seed tickets. Copied into `data/tickets.db` on first run; delete the DB to reset |
| `data/kb/*.md` | 8 articles: VPN reset, VPN troubleshooting, Outlook sync, account locked/MFA, Wi-Fi, laptop slow/battery, software install, password change sync |
| `data/graph.json` | Curated knowledge graph |

---

## 13. Guardrails, error handling and security

```mermaid
flowchart LR
    IN["User input"] --> IG{"InputGuard<br/>empty? > 1000 chars?<br/>injection patterns?"}
    IG -- blocked --> REF["Polite refusal<br/>(no LLM call, metric++)"]
    IG -- ok --> GRAPH["Agent graph"]
    GRAPH --> RG{"ReplyGuard<br/>TKT-IDs present in<br/>tool results?"}
    RG -- unknown ID --> RED["Replace with<br/>[unverified ticket ID removed]"]
    RG -- ok --> OUT["Reply"]
    RED --> OUT
```

| Concern | Control |
|---------|---------|
| Prompt injection | Regexes for "ignore previous instructions", "reveal system prompt", "developer/DAN mode" and chat-template tokens such as `im_start`. Blocked before the LLM is called |
| Hallucinated tickets | `ReplyGuard` + the "only use tool results" prompt rule |
| Unsafe side effects | Ticket creation needs valid fields, a known employee, an explicit yes and a duplicate check |
| Privacy | A ticket-ID lookup only returns tickets of the identified employee. Known issues contain no employee IDs |
| LLM failure / timeout | Retries with backoff, then `error` in state → `respond` gives a short friendly message |
| Tool / DB failure | Each tool node catches exceptions and returns `ToolResult(ok=false, {"error": ...})`, which the reply explains |
| Unexpected failure | `SupportAgent` catches everything, so the UI always gets an answer and never a stack trace |
| Secrets | `OPENAI_API_KEY` only in `.env` or the environment. `.env`, `tickets.db` and `target/` are git-ignored |
| Network exposure | Web server binds to `127.0.0.1` only |
| Graph edits from other sites | Graph/KB POST endpoints require `Content-Type: application/json` (415 otherwise), bodies ≤ 64 KB, validated input (400 on errors) |
| Curated data integrity | Runtime edits go to `graph.updates.json` / `kb_uploads/` (git-ignored); `graph.json` and `kb/` are read-only |

---

## 14. Observability

- **Logging (SLF4J):**
  - intent and employee per turn
  - created and duplicate tickets
  - blocked inputs
  - removed ticket IDs
  - all failures with their stack traces
- **Metrics (`/api/metrics`, `/metrics` in CLI):**
  - `turns`, `avg_turn_latency_ms`
  - `llm_calls`, `avg_llm_latency_ms`, `input_tokens`, `output_tokens`
  - `tool_calls`, `errors`, `blocked_inputs`, `blocked_replies`
- **UI tool panel:** for every turn it shows the raw tool results: linked entities, article scores, `found_by`, graph
  paths, known issues, tickets and the raw JSON. This makes the agent's reasoning visible during the demo.

---

## 15. Configuration

```mermaid
flowchart LR
    P["application.properties<br/>(defaults, in jar)"] --> M["AppConfig"]
    E[".env<br/>(local, git-ignored)"] --> M
    V["Environment variables<br/>(highest priority)"] --> M
```
Settings: model, base URL, temperature, retries, timeout, data paths, `KB_TOP_K`, `GRAPH_FILE`, `GRAPH_UPDATES_FILE`,
`KB_UPLOADS_DIR`, `GRAPH_MAX_HOPS`,
`GRAPH_WEIGHT`, `KEYWORD_WEIGHT`, `MAX_INPUT_CHARS` and `SERVER_PORT`. No values are hard-coded in the logic.
See the README for the full table.

---

## 16. Testing strategy

```mermaid
flowchart LR
    subgraph Unit
        KGT["KnowledgeGraphTest<br/>BFS, paths, describe"]
        RT["RetrievalTest<br/>graph finds root cause,<br/>keyword misses it, hybrid"]
        GBT["GraphBuilderTest<br/>triples → graph"]
        GT["GuardsTest<br/>injection, redaction"]
        GST["GraphStoreTest (5)<br/>overlay persistence, remove/restore,<br/>aliases, validation"]
    end
    subgraph Live["Live graph"]
        KGST["KnowledgeGraphServiceTest (4)<br/>tickets linked, chats kept out of retrieval,<br/>KB upload searchable, agent records chats"]
    end
    subgraph Flow["Agent flow (fake LLM)"]
        SGT["SupportGraphTest (10)<br/>routing, memory, missing fields,<br/>confirm yes/no, duplicates, topic change,<br/>thread isolation, errors, guards"]
    end
    subgraph Wiring["LLM wiring"]
        OAT["OpenAiWiringTest<br/>local fake OpenAI server:<br/>JSON-schema request, prompt vars,<br/>tokens, reply contents"]
    end
```
- **31 tests**, all offline: no API key and no network needed. Run them with `mvn test`.
- The LLM sits behind interfaces, so flow tests use `ScriptedClassifier` and `RecordingWriter` fakes, and each test can
  assert exactly what the reply writer received.
- The real OpenAI classes are tested against a local HTTP server that imitates the OpenAI API.
- Manual smoke tests: `/api/health`, a blocked injection prompt, the friendly error with an invalid key, CLI commands,
  and `--demo-tools` output (`samples/tool_outputs.json`).
- The Knowledge Graph tab was tested in headless Chrome with a script that checks the forms, KB upload, node selection,
  deletes, the live updates feed, the badge, and that a chat shows up as a new node.

---

## 17. Runtime and deployment view

```mermaid
flowchart TB
    subgraph Laptop["Developer / evaluator machine"]
        JAR["java -jar target/it-support-agent.jar"]
        JAR --> M1["--web (default)<br/>http://127.0.0.1:8080"]
        JAR --> M2["--cli<br/>console chat"]
        JAR --> M3["--demo-tools<br/>tools only, no key"]
        JAR --> M4["--build-graph<br/>LLM triples → JSON"]
        DATA[("data/")]
    end
    M1 & M2 & M4 --> OAI[("OpenAI API")]
    M1 & M2 & M3 & M4 --> DATA
```
Runtime files: `data/tickets.db`, `data/graph.updates.json` and `data/kb_uploads/` are created on first use and are git-ignored.

Build: `mvn -q package` runs the tests and produces a single shaded jar. The only requirement is Java 17+; there is no
Docker and no cloud deployment (the evaluation doc requires neither).

---

## 18. Design principles (SOLID and KISS)

| Principle | Applied as |
|-----------|-----------|
| **S**ingle responsibility | One class per node. Validation (`TicketRules`), business rules (`TicketService`) and storage (`SqliteTicketStore`) are separate. Prompts live in one place |
| **O**pen/closed | A new retriever (for example Neo4j or embeddings) or LLM provider is a new implementation of an interface, and the graph code does not change |
| **L**iskov substitution | Any `Retriever` (graph, keyword, hybrid) can replace another. Fakes replace OpenAI classes in tests |
| **I**nterface segregation | Small interfaces: `IntentClassifier`, `ReplyWriter`, `TripleExtractor`, `Retriever`, `TicketStore`, `EmployeeDirectory` |
| **D**ependency inversion | Nodes depend on interfaces, and `App` is the only place they are wired |
| **KISS** | No DI or web framework (JDK `HttpServer` + one HTML page), records for data, in-memory graph, at most two LLM calls per turn |

---

## 19. Mapping to the course

| Course module / topic | Used in |
|-----------------------|---------|
| M4: Structured output, prompt templates, memory | `Decision` JSON schema, `Prompts`, message history |
| M5: Tool calling with LangChain | Tool nodes + `ToolResult` |
| M5: LangGraph crash course (state, nodes, edges, conditional routing, MemorySaver, thread_id) | `SupportState`, `SupportGraph`, `SupportAgent` |
| M5: Agentic RAG with LangGraph | Knowledge node inside the agent graph |
| M5: Hybrid search / BM25 | `KeywordRetriever`, `HybridRetriever` |
| M5: Human-in-the-loop | `PrepareTicketNode` yes/no confirmation |
| M5/M6: Router pattern, SOLID agent design | `DecisionNode` + one class per node |
| M6: MCP lab (IT-helpdesk tools: classify, priority, tickets) | Ticket categories and priorities, lookup/create tools |
| M6: Production-grade agents (guardrails, observability, retries) | `InputGuard`, `ReplyGuard`, `Metrics`, logging, retry/timeout |
| M7: Knowledge Graphs & Graph RAG | `KnowledgeGraph`, `EntityLinker`, `GraphRetriever`, `GraphBuilder`, live graph (`GraphStore`, `KnowledgeGraphService`, Knowledge Graph tab) |
| M7: Config / `.env` / engineering practices | `AppConfig`, `.env.example`, git hygiene, tests |

---

## 20. Requirement traceability

| Evaluation doc item | Where |
|---------------------|-------|
| Complete source code, modular, no hard-coded values, clear names | `src/main/java`, `AppConfig` |
| README: title, problem, solution, architecture diagram, tech stack, structure, setup, env vars, how to run, sample inputs/outputs, design decisions, limitations | `README.md` (+ this document) |
| Sample data so the evaluator need not create any | `data/` |
| Demonstration | Web UI + `samples/sample_inputs.md` script (record a video or demo it live) |
| GitHub repo: code, README, sample data, requirements file, example env, architecture diagram, no secrets | `requirements.txt` (versions; Maven installs from `pom.xml`), `.env.example`, `docs/ARCHITECTURE.md`, `.gitignore` |
| Project 3 functional requirements | [§2](#2-problem-and-requirements) |
| Evaluation areas: functional completeness, GenAI use, architecture, technical depth, code quality, error handling, UX, documentation, engineering practices | §§6–18 |

---

## 21. Limitations and future work

| Limitation | Possible next step |
|------------|-------------------|
| Conversations are kept in memory, so they are lost on restart | A persistent checkpoint saver (database-backed) |
| The graph is small and curated, and entity linking uses aliases | An LLM-built graph (`--build-graph`) reviewed by a person, plus embedding-based entity linking |
| In-memory graph | A Neo4j `Retriever` implementation for a large KB |
| Duplicate detection is per category only | Semantic similarity between summaries |
| No authentication (the employee ID is trusted) | SSO / OAuth identity |
| Anyone using the local UI can edit the graph, with no review or audit | Role-based edits for IT staff, an audit log, an approval queue for LLM triples |
| The UI polls every 3 s | Server-sent events or WebSockets |
| No ticket update or close | More tools and intents |
| Java, while the brief prefers Python | The Python version (`~/it-support-agent`) is available if required |
