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
import com.acme.itsupport.observe.Metrics;
import com.acme.itsupport.rag.GraphBuilder;
import com.acme.itsupport.rag.GraphData;
import com.acme.itsupport.rag.GraphRetriever;
import com.acme.itsupport.rag.HybridRetriever;
import com.acme.itsupport.rag.KeywordRetriever;
import com.acme.itsupport.rag.KnowledgeGraph;
import com.acme.itsupport.rag.Retriever;
import com.acme.itsupport.tickets.TicketService;
import com.acme.itsupport.web.ChatServer;
import dev.langchain4j.model.chat.ChatModel;
import org.bsc.langgraph4j.GraphStateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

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
            case "--web" -> new ChatServer(
                    createAgent(config, OpenAiModelFactory.create(config)), config.getInt("SERVER_PORT")).start();
            default -> System.out.println("Usage: [--web | --cli | --demo-tools | --build-graph [output.json]]");
        }
    }

    public static SupportAgent createAgent(AppConfig config, ChatModel model) throws GraphStateException {
        Metrics metrics = new Metrics();
        return createAgent(config, new OpenAiIntentClassifier(model, metrics),
                new OpenAiReplyWriter(model, metrics), metrics);
    }

    /** Wiring with any classifier/writer, so tests and demos can plug in fakes. */
    public static SupportAgent createAgent(AppConfig config, IntentClassifier classifier,
                                           ReplyWriter writer, Metrics metrics)
            throws GraphStateException {
        EmployeeDirectory employees = new JsonEmployeeDirectory(config.path("EMPLOYEES_FILE"));
        TicketStore tickets = new SqliteTicketStore(config.path("TICKETS_DB"), config.path("SEED_TICKETS_FILE"));
        Retriever retriever = createRetriever(config, tickets);

        SupportGraph.Nodes nodes = new SupportGraph.Nodes(
                new DecisionNode(classifier, employees),
                new KnowledgeNode(retriever),
                new LookupNode(tickets),
                new PrepareTicketNode(),
                new CreateTicketNode(new TicketService(tickets, employees)),
                new RespondNode(writer, new ReplyGuard(), metrics));
        return new SupportAgent(SupportGraph.build(nodes), new InputGuard(config.getInt("MAX_INPUT_CHARS")), metrics);
    }

    public static Retriever createRetriever(AppConfig config, TicketStore tickets) {
        List<KbArticle> articles = MarkdownArticleLoader.load(config.path("KB_DIR"));
        KnowledgeGraph graph = new KnowledgeGraph(GraphData.load(config.path("GRAPH_FILE")));
        LOG.info("Loaded {} articles and a knowledge graph with {} nodes / {} edges",
                articles.size(), graph.nodes().size(), graph.edgeCount());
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
