package com.graphqlguy.schemanav;

import com.graphqlguy.schemanav.agent.AgentRunner;
import com.graphqlguy.schemanav.agent.AgentTools;
import com.graphqlguy.schemanav.agent.ExecuteOnlyTools;
import com.graphqlguy.schemanav.agent.TokenLedger;
import com.graphqlguy.schemanav.bench.BenchmarkRunner;
import com.graphqlguy.schemanav.bench.LabelledQuery;
import com.graphqlguy.schemanav.config.SchemaNavProperties;
import com.graphqlguy.schemanav.corpus.CorpusEntry;
import com.graphqlguy.schemanav.corpus.CorpusFormat;
import com.graphqlguy.schemanav.corpus.CorpusGenerator;
import com.graphqlguy.schemanav.retrieval.SearchBackend;
import com.graphqlguy.schemanav.retrieval.SearchHit;
import com.graphqlguy.schemanav.schema.SchemaSource;
import com.graphqlguy.schemanav.tokens.TokenMeter;
import graphql.schema.GraphQLSchema;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.nio.file.Path;
import java.util.List;

/**
 * The command-line entry point. Commands:
 *
 *   corpus              print corpus statistics per format (entries and token totals)
 *   search <question>   index, then run one query and print ranked hits with token footers
 *   bench [file]        run the labelled-query benchmark and print the accuracy/cost table
 *
 * Everything configurable lives in application.yaml under schemanav.* and can be
 * overridden per run, for example:
 *   --schemanav.schema.source=schemas/github.graphqls
 *   --schemanav.retrieval.backend=embedding
 *   --schemanav.corpus.format=SDL
 */
@SpringBootApplication
@EnableConfigurationProperties(SchemaNavProperties.class)
public class SchemaNavApplication {

    public static void main(String[] args) {
        SpringApplication.run(SchemaNavApplication.class, args);
    }

    @Bean
    ApplicationRunner commands(SchemaNavProperties properties,
                               SchemaSource schemaSource,
                               CorpusGenerator corpusGenerator,
                               SearchBackend backend,
                               BenchmarkRunner benchmarkRunner,
                               TokenMeter tokenMeter,
                               ObjectProvider<ChatModel> chatModels,
                               org.springframework.core.env.Environment environment) {
        return args -> {
            // Non-option arguments only, so that a --schemanav.* override passed on the
            // command line configures the run without becoming part of the question.
            List<String> words = args.getNonOptionArgs();
            if (words.isEmpty()) {
                System.out.println("""
                        Usage:
                          corpus              corpus statistics per format
                          search <question>   one query against the configured backend
                          bench [file]        labelled-query benchmark (accuracy and tokens)
                          agent <task>        run the search/introspect/execute loop with live token spend""");
                return;
            }
            GraphQLSchema schema = schemaSource.load();
            CorpusFormat format = properties.getCorpus().getFormat();
            String command = words.get(0);

            switch (command) {
                case "corpus" -> {
                    System.out.println("schema  : " + schemaSource.describe());
                    for (CorpusFormat f : CorpusFormat.values()) {
                        List<CorpusEntry> corpus = corpusGenerator.generate(schema, f);
                        long tokens = corpus.stream().mapToLong(CorpusEntry::tokenCount).sum();
                        System.out.printf("%-6s : %d coordinates, %d tokens total (%s)%n",
                                f, corpus.size(), tokens, tokenMeter.encodingName());
                    }
                }
                case "search" -> {
                    String question = String.join(" ", words.subList(1, words.size()));
                    if (question.isBlank()) {
                        System.out.println("search needs a question, e.g.: search movies with a high rating");
                        return;
                    }
                    List<CorpusEntry> corpus = corpusGenerator.generate(schema, format);
                    backend.index(corpus);
                    System.out.println("schema  : " + schemaSource.describe());
                    System.out.println("backend : " + backend.name() + ", corpus format " + format);
                    System.out.println("query   : " + question);
                    System.out.println();
                    int budget = properties.getRetrieval().getContextBudgetTokens();
                    List<SearchHit> hits = backend.search(question,
                            budget > 0 ? BenchmarkRunner.RETRIEVAL_DEPTH
                                       : properties.getRetrieval().getTopK());
                    int payloadTokens = 0;
                    int shown = 0;
                    for (SearchHit hit : hits) {
                        if (budget > 0 && payloadTokens + hit.snippetTokens() > budget) {
                            break;
                        }
                        payloadTokens += hit.snippetTokens();
                        shown++;
                        System.out.printf("%2d. %-40s score %.3f  [%d tokens]%n",
                                shown, hit.coordinate(), hit.score(), hit.snippetTokens());
                        System.out.println("    " + hit.snippet().replace("\n", "\n    "));
                    }
                    System.out.println();
                    if (budget > 0) {
                        System.out.println("context budget: " + budget + " tokens; " + shown
                                + " hits fit, using " + payloadTokens + " tokens ("
                                + tokenMeter.encodingName() + ").");
                    } else {
                        System.out.println("result payload: " + payloadTokens + " tokens ("
                                + tokenMeter.encodingName() + "); reading these hits is what the"
                                + " search costs an agent.");
                    }
                }
                case "bench" -> {
                    Path file = Path.of(words.size() > 1
                            ? words.get(1) : properties.getBench().getFile());
                    List<LabelledQuery> queries = benchmarkRunner.load(file);
                    List<CorpusEntry> corpus = corpusGenerator.generate(schema, format);
                    backend.index(corpus);
                    System.out.println("schema  : " + schemaSource.describe());
                    System.out.println("corpus  : format " + format + ", " + corpus.size() + " coordinates");
                    System.out.println("bench   : " + file + ", " + queries.size() + " labelled queries");
                    System.out.println();
                    BenchmarkRunner.Result result = benchmarkRunner.run(
                            backend, queries, properties.getBench().getBudgets());
                    System.out.println(benchmarkRunner.format(result));
                }
                case "agent" -> {
                    String task = String.join(" ", words.subList(1, words.size()));
                    if (task.isBlank()) {
                        System.out.println("agent needs a task, e.g.: agent find repositories"
                                + " with the most open issues");
                        return;
                    }
                    ChatModel chatModel = chatModels.getIfAvailable();
                    if (chatModel == null) {
                        System.out.println("No chat model is configured. Start Ollama and check"
                                + " spring.ai.ollama.chat.* in application.yaml.");
                        return;
                    }
                    List<CorpusEntry> corpus = corpusGenerator.generate(schema, format);
                    backend.index(corpus);
                    long fullSchemaTokens = corpus.stream().mapToLong(CorpusEntry::tokenCount).sum();
                    System.out.println("schema  : " + schemaSource.describe());
                    System.out.println("backend : " + backend.name() + ", corpus format " + format);
                    System.out.println("task    : " + task);
                    System.out.println();
                    TokenLedger ledger = new TokenLedger();
                    AgentTools tools = new AgentTools(schema, backend, tokenMeter, ledger, properties);
                    String chatModelName = environment.getProperty(
                            "spring.ai.ollama.chat.model", "qwen3:8b");
                    AgentRunner runner = new AgentRunner(chatModel, chatModelName, properties);
                    if (properties.getAgent().isInline()) {
                        // The control run: hand over the whole corpus and take the search
                        // tools away, so the only variable left is where the schema came from.
                        // Print the whole schema, not a corpus rendering of it. Both corpus
                        // formats describe output fields only: CorpusGenerator walks object
                        // and interface types, so input object types never appear. A model
                        // handed that cannot fill an argument of type MovieFilter, because it
                        // has never seen MovieFilter's fields, and it invents them instead.
                        // "Handing the model the whole schema" has to mean the schema.
                        String corpusText = new graphql.schema.idl.SchemaPrinter(
                                graphql.schema.idl.SchemaPrinter.Options.defaultOptions()
                                        .includeDirectives(false))
                                .print(schema);
                        long inlineTokens = tokenMeter.count(corpusText);
                        runner.runInline(task, new ExecuteOnlyTools(tools), ledger,
                                corpusText, inlineTokens);
                    } else {
                        runner.run(task, tools, ledger, fullSchemaTokens);
                    }
                }
                default -> System.out.println("Unknown command: " + command);
            }
        };
    }
}
