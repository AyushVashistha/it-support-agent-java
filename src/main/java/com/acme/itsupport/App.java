package com.acme.itsupport;

import com.acme.itsupport.ai.IntentClassifier;
import com.acme.itsupport.ai.OpenAiIntentClassifier;
import com.acme.itsupport.ai.OpenAiModelFactory;
import com.acme.itsupport.ai.OpenAiReplyWriter;
import com.acme.itsupport.ai.OpenAiTripleExtractor;
import com.acme.itsupport.ai.ReplyWriter;
import com.acme.itsupport.cli.ConsoleChat;
import com.acme.itsupport.cli.ToolsDemo;
import com.acme.itsupport.config.AppConfig;
import com.acme.itsupport.data.EmployeeDirectory;
import com.acme.itsupport.data.JsonEmployeeDirectory;
import com.acme.itsupport.data.KnowledgeBase;
import com.acme.itsupport.data.MarkdownArticleLoader;
import com.acme.itsupport.data.SqliteTicketStore;
import com.acme.itsupport.data.TicketStore;
import com.acme.itsupport.domain.KbArticle;
import com.acme.itsupport.graph.CreateTicketNode;
import com.acme.itsupport.graph.DecisionNode;
import com.acme.itsupport.graph.KnowledgeNode;
import com.acme.itsupport.graph.LookupNode;
import com.acme.itsupport.graph.PrepareTicketNode;
import com.acme.itsupport.graph.RespondNode;
import com.acme.itsupport.graph.SupportAgent;
import com.acme.itsupport.graph.SupportGraph;
import com.acme.itsupport.guard.InputGuard;
import com.acme.itsupport.guard.ReplyGuard;
import com.acme.itsupport.knowledge.KnowledgeGraphService;
import com.acme.itsupport.observe.Metrics;
import com.acme.itsupport.rag.GraphBuilder;
import com.acme.itsupport.rag.GraphData;
import com.acme.itsupport.rag.GraphRetriever;
import com.acme.itsupport.rag.GraphStore;
import com.acme.itsupport.rag.HybridRetriever;
import com.acme.itsupport.rag.KeywordRetriever;
import com.acme.itsupport.rag.KnowledgeGraph;
import com.acme.itsupport.rag.LiveRetriever;
import com.acme.itsupport.rag.Retriever;
import com.acme.itsupport.rag.TripleExtractor;
import com.acme.itsupport.tickets.TicketService;
import com.acme.itsupport.web.ChatServer;
import com.acme.itsupport.web.GraphApi;
import dev.langchain4j.model.chat.ChatModel;
import org.bsc.langgraph4j.GraphStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Composition root: the only place where concrete classes are created and wired together.
 * Usage: (no args) web UI | --cli console chat | --demo-tools tools only (no API key)
 * | --build-graph [output.json] LLM graph extraction.
 */
public final class App {

    private static final Logger LOG = LoggerFactory.getLogger(App.class);

    private App() {
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();
        String mode = args.length > 0 ? args[0] : "--web";
        switch (mode) {
            case "--build-graph" -> buildGraph(config, args.length > 1 ? args[1] : "data/graph.generated.json");
            case "--demo-tools" -> System.out.println(toolsDemo(config));
            case "--cli" -> new ConsoleChat(createAgent(config, OpenAiModelFactory.create(config))).run();
            case "--web" -> {
                Assistant assistant = createAssistant(config, OpenAiModelFactory.create(config));
                new ChatServer(assistant.agent(), config.getInt("SERVER_PORT"),
                        new GraphApi(assistant.knowledge())).start();
            }
            default -> System.out.println("Usage: [--web | --cli | --demo-tools | --build-graph [output.json]]");
        }
    }

    /** The chat agent plus the knowledge-graph service that the web UI's graph tab uses. */
    public record Assistant(SupportAgent agent, KnowledgeGraphService knowledge) {
    }

    public static SupportAgent createAgent(AppConfig config, ChatModel model) throws GraphStateException {
        return createAssistant(config, model).agent();
    }

    public static Assistant createAssistant(AppConfig config, ChatModel model) throws GraphStateException {
        Metrics metrics = new Metrics();
        return createAssistant(config, new OpenAiIntentClassifier(model, metrics),
                new OpenAiReplyWriter(model, metrics), metrics,
                Optional.of(new OpenAiTripleExtractor(model, metrics)));
    }

    /** Wiring with any classifier/writer, so tests and demos can plug in fakes. */
    public static SupportAgent createAgent(AppConfig config, IntentClassifier classifier,
                                           ReplyWriter writer, Metrics metrics)
            throws GraphStateException {
        return createAssistant(config, classifier, writer, metrics, Optional.empty()).agent();
    }

    public static Assistant createAssistant(AppConfig config, IntentClassifier classifier, ReplyWriter writer,
                                            Metrics metrics, Optional<TripleExtractor> extractor)
            throws GraphStateException {
        EmployeeDirectory employees = new JsonEmployeeDirectory(config.path("EMPLOYEES_FILE"));
        TicketStore tickets = new SqliteTicketStore(config.path("TICKETS_DB"), config.path("SEED_TICKETS_FILE"));
        GraphStore graphStore = new GraphStore(GraphData.load(config.path("GRAPH_FILE")),
                config.path("GRAPH_UPDATES_FILE"));
        KnowledgeBase knowledgeBase = new KnowledgeBase(config.path("KB_DIR"), config.path("KB_UPLOADS_DIR"));
        KnowledgeGraphService knowledge = new KnowledgeGraphService(graphStore, knowledgeBase, tickets, extractor);
        Retriever retriever = new LiveRetriever(graphStore, knowledgeBase,
                (graph, articles) -> hybrid(config, graph, articles, tickets));

        SupportGraph.Nodes nodes = new SupportGraph.Nodes(
                new DecisionNode(classifier, employees),
                new KnowledgeNode(retriever),
                new LookupNode(tickets),
                new PrepareTicketNode(),
                new CreateTicketNode(new TicketService(tickets, employees)),
                new RespondNode(writer, new ReplyGuard(), metrics));
        SupportAgent agent = new SupportAgent(SupportGraph.build(nodes),
                new InputGuard(config.getInt("MAX_INPUT_CHARS")), metrics, knowledge);
        return new Assistant(agent, knowledge);
    }

    /** Retriever over the curated files only (no UI updates); used by --demo-tools for reproducible output. */
    public static Retriever createRetriever(AppConfig config, TicketStore tickets) {
        List<KbArticle> articles = MarkdownArticleLoader.load(config.path("KB_DIR"));
        KnowledgeGraph graph = new KnowledgeGraph(GraphData.load(config.path("GRAPH_FILE")));
        LOG.info("Loaded {} articles and a knowledge graph with {} nodes / {} edges",
                articles.size(), graph.nodes().size(), graph.edgeCount());
        return hybrid(config, graph, articles, tickets);
    }

    private static Retriever hybrid(AppConfig config, KnowledgeGraph graph, List<KbArticle> articles,
                                    TicketStore tickets) {
        return new HybridRetriever(
                new GraphRetriever(graph, articles, tickets, config.getInt("GRAPH_MAX_HOPS")),
                new KeywordRetriever(articles),
                config.getDouble("GRAPH_WEIGHT"),
                config.getDouble("KEYWORD_WEIGHT"),
                config.getInt("KB_TOP_K"));
    }

    private static String toolsDemo(AppConfig config) {
        EmployeeDirectory employees = new JsonEmployeeDirectory(config.path("EMPLOYEES_FILE"));
        TicketStore tickets = new SqliteTicketStore(config.path("TICKETS_DB"), config.path("SEED_TICKETS_FILE"));
        return new ToolsDemo(createRetriever(config, tickets), tickets, employees).run();
    }

    private static void buildGraph(AppConfig config, String output) {
        ChatModel model = OpenAiModelFactory.create(config);
        List<KbArticle> articles = MarkdownArticleLoader.load(config.path("KB_DIR"));
        GraphData data = new GraphBuilder(new OpenAiTripleExtractor(model, new Metrics())).build(articles);
        data.save(Path.of(output));
        LOG.info("Wrote {} nodes and {} edges to {}. Set GRAPH_FILE={} to use it.",
                data.nodes().size(), data.edges().size(), output, output);
    }
}
