# Holobot

## Commands

When you add a capability to `CommandContext` that needs bot-wide config or a singleton, read it from `Bootstrap.holo` inside that method.
Keep the constructor for per-invocation data, because `CommandContextFactory` and command tests construct `CommandContext` directly.

An embed shows who invoked the command exactly once.
For an embed sent with `ctx.reply()`, call `ctx.addInvokerFooterToReply(builder)`: the reply points to the invoking message, so the footer only appears once the bot has deleted that message.
For an embed sent straight to the channel, call `ctx.addInvokerFooter(builder)`.

## Tests

Unit tests (`*Test`) run offline in `mvn test`, which CI runs on every pull request.
Tests that call an external API are integration tests (`*IT`) and run in `mvn verify`, which only the nightly workflow runs.
An integration test that needs a token reads it from `.env` and skips through a JUnit assumption when the token is missing.

## Commits and releases

Commit messages follow Conventional Commits and stay ASCII.
Java comments and identifiers stay ASCII too.
CI checks both, in the `lint-commits` job and with `scripts/check_ascii.py`.

release-please turns the commits on `main` into a release pull request: `feat` makes a minor release and `fix` a patch release.
Merging the release pull request publishes the Docker image and deploys it to the VM right away.
