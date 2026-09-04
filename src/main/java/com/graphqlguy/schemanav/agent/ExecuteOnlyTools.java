package com.graphqlguy.schemanav.agent;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * The tool surface for the inlined comparison run: execution and nothing else.
 *
 * The navigating agent gets searchSchema, introspectType and executeGraphql. The
 * inlined agent is handed the whole corpus in its system message instead, so it has
 * no reason to search or introspect, and advertising those tools would let it spend
 * calls on them anyway. Exposing one method keeps the two runs comparable: same
 * model, same task, same loop, and the only difference is where the schema knowledge
 * comes from.
 */
public class ExecuteOnlyTools {

    private final AgentTools delegate;

    public ExecuteOnlyTools(AgentTools delegate) {
        this.delegate = delegate;
    }

    @Tool(description = "Validate a GraphQL operation against the schema, and run it when a"
            + " live endpoint is configured. Returns validation errors to fix, or the result."
            + " Always check your operation here before answering.")
    public String executeGraphql(
            @ToolParam(description = "The complete GraphQL operation document")
            String query) {
        return delegate.executeGraphql(query);
    }
}
