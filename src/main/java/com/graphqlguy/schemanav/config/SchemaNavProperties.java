package com.graphqlguy.schemanav.config;

import com.graphqlguy.schemanav.corpus.CorpusFormat;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Every pluggable choice in the instrument lives here, so an experiment is a
 * one-line change in application.yaml (or a --schemanav.* flag on the command line):
 * which schema, which corpus format, which retrieval backend, which tokenizer.
 */
@ConfigurationProperties(prefix = "schemanav")
public class SchemaNavProperties {

    private final Schema schema = new Schema();
    private final Corpus corpus = new Corpus();
    private final Retrieval retrieval = new Retrieval();
    private final Tokens tokens = new Tokens();
    private final Bench bench = new Bench();
    private final Agent agent = new Agent();
    private final Execute execute = new Execute();

    public Schema getSchema() { return schema; }
    public Corpus getCorpus() { return corpus; }
    public Retrieval getRetrieval() { return retrieval; }
    public Tokens getTokens() { return tokens; }
    public Bench getBench() { return bench; }
    public Agent getAgent() { return agent; }
    public Execute getExecute() { return execute; }

    public static class Schema {
        /**
         * Either a path to an SDL file (ends in .graphql or .graphqls)
         * or an http(s) URL of a GraphQL endpoint to introspect.
         */
        private String source = "schemas/moviedb.graphqls";
        public String getSource() { return source; }
        public void setSource(String source) { this.source = source; }
    }

    public static class Corpus {
        /** How each schema coordinate is rendered into indexable text. */
        private CorpusFormat format = CorpusFormat.GLOSS;
        public CorpusFormat getFormat() { return format; }
        public void setFormat(CorpusFormat format) { this.format = format; }
    }

    public static class Retrieval {
        /** bm25 or embedding. */
        private String backend = "bm25";
        private int topK = 10;
        /**
         * When above zero, the search command returns only as many hits as fit in this
         * many tokens instead of a fixed top-k. Shrinking it on any schema reproduces
         * the pressure a huge schema puts on a normal context window: big schema,
         * small brain, as a dial.
         */
        private int contextBudgetTokens = 0;
        /**
         * Instruction-tuned embedding models embed questions and corpus text differently.
         * These prefixes reproduce sentence-transformers' prompt_name="query" and
         * prompt_name="document": each is prepended unchanged before embedding. The
         * defaults are the fine-tuned GraphQL model's own configuration (documents get
         * no prefix). An index built with the wrong prompt silently underperforms.
         */
        private String queryPrefix =
                "Instruct: Given a web search query, retrieve relevant passages that answer the query\nQuery:";
        private String documentPrefix = "";
        public String getBackend() { return backend; }
        public void setBackend(String backend) { this.backend = backend; }
        public int getTopK() { return topK; }
        public void setTopK(int topK) { this.topK = topK; }
        public String getQueryPrefix() { return queryPrefix; }
        public void setQueryPrefix(String queryPrefix) { this.queryPrefix = queryPrefix; }
        public String getDocumentPrefix() { return documentPrefix; }
        public void setDocumentPrefix(String documentPrefix) { this.documentPrefix = documentPrefix; }
        public int getContextBudgetTokens() { return contextBudgetTokens; }
        public void setContextBudgetTokens(int contextBudgetTokens) { this.contextBudgetTokens = contextBudgetTokens; }
    }

    public static class Tokens {
        /**
         * The one encoding every count uses. Token counts differ per model family, so the
         * instrument pins one encoding and uses it consistently; comparisons need a
         * consistent basis for comparison, not an absolute cost.
         */
        private String encoding = "O200K_BASE";
        public String getEncoding() { return encoding; }
        public void setEncoding(String encoding) { this.encoding = encoding; }
    }

    public static class Agent {
        /** Upper bound on model calls per task; the loop stops there regardless. */
        private int maxSteps = 8;
        public int getMaxSteps() { return maxSteps; }
        public void setMaxSteps(int maxSteps) { this.maxSteps = maxSteps; }

        /**
         * When true, the whole corpus goes into the system message and the agent gets
         * only executeGraphql. This is the control run the navigating agent is measured
         * against, and it is the honest way to answer "would inlining have been cheaper?"
         * on a given schema.
         */
        private boolean inline = false;
        public boolean isInline() { return inline; }
        public void setInline(boolean inline) { this.inline = inline; }
    }

    public static class Execute {
        /**
         * A live GraphQL endpoint the executeGraphql tool posts validated operations to.
         * Blank (the default) means validate-only, which is the honest mode for schemas
         * like GitHub's whose endpoint needs authentication.
         */
        private String endpoint = "";
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    }

    public static class Bench {
        /**
         * Tab-separated file: natural-language question, then the expected Type.field
         * coordinates separated by commas.
         */
        private String file = "benchmarks/moviedb-sample.tsv";
        /** The context budgets (in tokens) the benchmark sweeps. */
        private java.util.List<Integer> budgets = java.util.List.of(125, 250, 500, 1000, 2000);
        public String getFile() { return file; }
        public void setFile(String file) { this.file = file; }
        public java.util.List<Integer> getBudgets() { return budgets; }
        public void setBudgets(java.util.List<Integer> budgets) { this.budgets = budgets; }
    }
}
