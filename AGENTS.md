# Holobot

## Commands

When you add a capability to `CommandContext` that needs bot-wide config or a singleton, read it from `Bootstrap.holo` inside that method.
Keep the constructor for per-invocation data, because `CommandContextFactory` and command tests construct `CommandContext` directly.

Send every response with `ctx.reply()`.
It replies to the invoking message while that message exists.
Once the bot has deleted it, `ctx.reply()` sends to the channel and names the invoker: an embed in an "Invoked by" footer, text in a last line.
So a response shows who invoked the command exactly once.
Send without `ctx.reply()` only when the response must not be a reply, such as `echo`, or when it already names the invoker, such as an `action` title.

### Response lifetime

Give each response one of four tiers.
The deciding question is whether repeating the command gives a new result: a stable result lasts, and a changing one cleans up so repeats don't flood the channel.

| Tier            | Use for                                                                                                                      | Invoking message | Send with                                 |
|-----------------|------------------------------------------------------------------------------------------------------------------------------|------------------|-------------------------------------------|
| Lasting         | A result that stays the same for a while, such as `aoc` or a search, or that answers the invoker's question, such as `8ball` | Kept             | `ctx.reply().embed(builder)`              |
| Long            | A result with a lot of information, such as `whois`, or one that changes with each invoke, such as `inspiro`                 | Deleted          | `ResponseLifetime.LONG`                   |
| Status          | A short-lived state, such as `ping` or `queue`                                                                               | Deleted          | `ResponseLifetime.STATUS`                 |
| Acknowledgement | A confirmation of an action, such as `stop` or a `config` change                                                             | Deleted          | `ResponseLifetime.ACKNOWLEDGEMENT`        |

Pass the `ResponseLifetime` to `ctx.reply().embed(embed, lifetime)`; the enum holds each tier's duration.

A command that deletes the invoking message calls `ctx.invocation().deleteInvokeIfPossible()` before it responds.
A command that acts on a message the invoker replied to deletes the invoking message and responds with `ctx.reply().to(target)`, which replies to the target and names the invoker.

### Errors

Report every error with `ctx.reply().errorEmbed(message)`, so all errors look the same.
In a server, an error removes itself and the invoking message after `ResponseLifetime.ACKNOWLEDGEMENT`; in a DM it stays, because the bot can't delete the invoking message there.
Treat failed I/O and an external API's error or malformed response as errors to report, and catch them where they occur.
Write the message for the user and log the exception, so its text stays in the log.

### Permissions

Mark server configuration `adminOnly`, which admits server admins and the bot owner.
Keep `ownerOnly` for commands that act on the bot itself, such as `restart` or `blacklist`.

## Tests

Unit tests (`*Test`) run offline in `mvn test`, which CI runs on every pull request.
Tests that call an external API are integration tests (`*IT`) and run in `mvn verify`, which only the nightly workflow runs.
An integration test that needs a token reads it from `.env` and skips through a JUnit assumption when the token is missing.
`DiscordSmokeIT` checks command responses in live Discord and runs only on demand; `docs/smoke-test.md` covers its setup, scope and run command.
To see how a response looks in Discord, run `python scripts/screenshot.py "<command>"` and open the PNG it names; it starts the same test bot.

## Commits and releases

Commit messages follow Conventional Commits and stay ASCII.
Java comments and identifiers stay ASCII too.
CI checks both, in the `lint-commits` job and with `scripts/check_ascii.py`.

release-please turns the commits on `main` into a release pull request: `feat` makes a minor release and `fix` a patch release.
Merging the release pull request publishes the Docker image and deploys it to the VM right away.
