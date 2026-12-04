# Holobot

## Commands

When you add a capability to `CommandContext` that needs bot-wide config or a singleton, read it from `Bootstrap.holo` inside that method.
Keep the constructor for per-invocation data, because `CommandContextFactory` and command tests construct `CommandContext` directly.

Send every response with `ctx.reply()`.
It replies to the invoking message, or sends to the channel with an "Invoked by" footer once the bot has deleted that message, so an embed shows who invoked the command exactly once.

Whether a command deletes the invoking message depends on how long its response lasts:

- A command whose responses delete themselves calls `ctx.invocation().deleteInvokeIfPossible()` first.
- A command that posts a lasting result, such as an image or a search result, keeps the invoking message, so the result stays attached to the question.
- A command that acts on a message the invoker replied to deletes the invoking message, replies to that target and calls `ctx.addInvokerFooter(builder)`, unless the embed already names the invoker.

Send to the channel without `ctx.reply()` only when the response must not be a reply, such as `echo`, or when `Reply` can't send it, such as several embeds in one message.
Call `ctx.addInvokerFooter(builder)` for those embeds.

## Tests

Unit tests (`*Test`) run offline in `mvn test`, which CI runs on every pull request.
Tests that call an external API are integration tests (`*IT`) and run in `mvn verify`, which only the nightly workflow runs.
An integration test that needs a token reads it from `.env` and skips through a JUnit assumption when the token is missing.
`DiscordSmokeIT` checks command responses in live Discord and runs only on demand; `docs/smoke-test.md` covers its setup, scope and run command.

## Commits and releases

Commit messages follow Conventional Commits and stay ASCII.
Java comments and identifiers stay ASCII too.
CI checks both, in the `lint-commits` job and with `scripts/check_ascii.py`.

release-please turns the commits on `main` into a release pull request: `feat` makes a minor release and `fix` a patch release.
Merging the release pull request publishes the Docker image and deploys it to the VM right away.
