# Data assistant POC

Ask questions about affiliates, products and sales centers in plain language. Answers come from an in-memory cache, with tables and charts.

## Run it

You need Java 17 or later and Maven.

```
mvn spring-boot:run
```

Open http://localhost:8080. Without an API key it starts in **demo mode**, which uses keyword rules rather than AI and only knows common phrasings.

To use the AI agent, set a Claude API key first:

```
export ANTHROPIC_API_KEY=your-key        # Windows PowerShell: $env:ANTHROPIC_API_KEY="your-key"
mvn spring-boot:run
```

The model is set in `src/main/resources/application.properties`. API use is billed to your key.

## How it works

1. `ClaudeAssistant` sends the question and the list of allowed fields to the model.
2. The model calls one tool, `query_cache`, with a structured query. It cannot send SQL or code.
3. `QueryEngine` checks the query against `DataCatalog` and runs it on the cache with Java streams.
4. Totals go back to the model, which may query again and then writes the summary.
5. The page draws the table and chart directly from the Java result, not from the model's text.

"How this was worked out" under each result shows the exact query.

## Connect your own data

| Change | Where |
|---|---|
| Load from your downstream APIs or existing cache | Implement `DownstreamClient`, then return it in `AppConfig` |
| Your fields and entities | `model/` and `DataCatalog` |
| Who can see what | `AccessPolicy` in `AppConfig` |
| The signed-in user | `DEMO_USER` in `ChatController` |

## Before using real data

- There is no login, and `AccessPolicy` lets everyone see everything.
- With an API key, questions, field values (regions, cities, user names in "Created by") and totals are sent to the AI provider. Lists of individual records are not.
- Fields missing from `DataCatalog`, such as `contactEmail`, cannot be queried.
- The cache holds current state only, so it cannot report changes that were later overwritten or deleted.
- Chat history is in memory and is lost on restart.
