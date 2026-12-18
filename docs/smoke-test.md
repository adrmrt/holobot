# Discord smoke test

`DiscordSmokeIT` checks against live Discord that command responses reply, post to the channel and name the invoker as intended.
It also checks that the music player sends audio to a voice channel.
You run it on demand on your machine.
CI and the nightly workflow skip it, because they don't have its keys.

## How it works

- The test starts the bot from your checkout with a separate test bot token and an empty throwaway database.
- It creates two temporary text channels in your test server and deletes them afterward:
	- `smoke-managed`: the bot may delete messages.
	- `smoke-unmanaged`: a channel override takes Manage Messages away from the bot.
- The music checks create a temporary voice channel, `smoke-voice`, and play tones there from a web server that the test runs on your machine.
- The test bot posts each command itself, and the test runs the command directly, because `CommandListener` ignores messages written by bots.
- The test sets the owner to nobody, so a run never messages the real owner.

## What it checks

| Check                                                                                                           | Command                                      |
|-----------------------------------------------------------------------------------------------------------------|----------------------------------------------|
| The invoking message is deleted, and the response goes to the channel with the "Invoked by" footer exactly once | `whois`                                      |
| Without Manage Messages, the response replies to the invoking message and has no footer                         | `whois` in `smoke-unmanaged`                 |
| Five quick repeats never reply to a deleted message                                                             | `whois` five times                           |
| An error embed gets the footer and deletes itself after 30 seconds                                              | `stop` while idle                            |
| The ping edit fills in the numbers and keeps the footer                                                         | `ping`                                       |
| A lasting result replies with its image and keeps the invoking message                                          | `8ball`                                      |
| A command used as a reply answers the replied-to message and names the invoker in a last line                   | `uwu`                                        |
| An error replies to the invoking message and deletes itself and that message after 30 seconds                   | `countdown remove`                           |
| Without Manage Messages, an error replies and leaves the invoking message alone                                 | `countdown remove` in `smoke-unmanaged`      |
| A track plays at normal speed over the voice connection                                                         | `play`, `now`                                |
| The queue commands list and change the queue, and skipping plays the next track                                 | `queue`, `clone`, `shuffle`, `skip`, `clear` |
| The next track starts when one ends, and stopping ends playback                                                 | `play`, `queue history`, `stop`              |

Every command in the test works without third-party APIs, so a run doesn't depend on them.

## What it doesn't check

- Prefix parsing and the permission checks in `CommandListener`, because the test runs commands directly.
- Votes in `skip` and `clear`, because the bot leaves bots out of the listener count and ignores their reactions.
- Whether a listener hears the music. The test only shows that the bot is connected and sends audio at normal speed.
- Joining the invoker's voice channel in `play`. The bot is the invoker here, so the test connects it first.
- YouTube and other music sources. `PlayerManagerIT` checks YouTube.
- Owner-only commands other than `stop`.

Test these by hand in Discord.

## Set up the test bot

Do this once.

1. In the [Discord developer portal](https://discord.com/developers/applications), create a new application.
	Don't reuse the production bot: the test would start a second session as that bot.
2. Open **Bot**, select **Reset Token** and copy the token.
3. Turn on the three privileged gateway intents: **Presence**, **Server Members** and **Message Content**.
	The bot requests all intents at startup and can't log in without them.
4. Turn off **Public Bot**, so that only you can invite the bot.
5. Invite the bot to a private test server with this URL, where `<APP_ID>` is the application ID from **General Information**:
	```
	https://discord.com/oauth2/authorize?client_id=<APP_ID>&scope=bot&permissions=271707152
	```

The permission value `271707152` grants these permissions:

| Permission                                         | Why the test needs it                                    |
|----------------------------------------------------|----------------------------------------------------------|
| View Channels, Send Messages, Read Message History | Post commands and read responses                         |
| Embed Links, Attach Files                          | Send responses with embeds and images                    |
| Manage Messages                                    | Delete invoking messages                                 |
| Manage Channels                                    | Create and delete the temporary channels                 |
| Manage Roles                                       | Set the channel override that takes Manage Messages away |
| Connect, Speak                                     | Play music in the temporary voice channel                |

> [!IMPORTANT]
> Don't give the test bot Administrator.
> Administrator ignores channel overrides, so `smoke-unmanaged` can't take Manage Messages away, and the test stops with an error.

## Configure `.env`

Add two keys to `.env`:

```
SMOKE_BOT_TOKEN=<test bot token>
SMOKE_GUILD_ID=<test server ID>
```

To copy the server ID, turn on **Developer Mode** in the Discord settings under **Advanced**, then right-click the server and select **Copy Server ID**.

The test also reads the production API keys from `.env`, such as `GITHUB_TOKEN`, because the bot connects to GitHub at startup.
It never reads `BOT_TOKEN`.

## Run the test

```
mvn verify -Dit.test=DiscordSmokeIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false
```

`-Dtest=none` skips the unit tests.
A run takes about 2 minutes, because two checks wait for the 30-second and 1-minute delete timers.
Without the two keys, the test skips.

## Troubleshooting

| Error                                                 | Cause                                                                             | Fix                                                    |
|-------------------------------------------------------|-----------------------------------------------------------------------------------|--------------------------------------------------------|
| `The bot did not register its commands`               | Startup failed inside the bot, often because `GITHUB_TOKEN` is missing or invalid | Find the first `ERROR` in the log                      |
| Login fails with close code 4014 (Disallowed intents) | The privileged intents are off                                                    | Turn on all three intents                              |
| `The test bot is not a member of SMOKE_GUILD_ID`      | The bot isn't in the server, or the ID is wrong                                   | Invite the bot or correct the ID                       |
| `The test bot must not be Administrator`              | The bot has Administrator                                                         | Remove Administrator from the bot's roles              |
| `The test bot needs Connect and Speak`                | The bot lacks the voice permissions                                               | Grant them, or invite the bot again with the URL above |
| `No voice connection`                                 | Discord voice is unreachable, often because a firewall or VPN blocks UDP          | Allow outgoing UDP, or run without the VPN             |
| `InsufficientPermissionException` naming a permission | The bot lacks a permission from the table above                                   | Grant it, or invite the bot again with the URL above   |

## Add a check

- Use a command that works without third-party APIs.
- `invoke(channel, command, args...)` posts the command as the bot and runs it.
- `nextResponse(channel)` returns the next message the bot sent that the test didn't post.
- `deletedWithin(message, timeout)` waits until a message is deleted.
- `joinVoice()` connects the bot to `smoke-voice`, and `play(toneUrl(seconds, name))` plays a tone there.
- Each check that waits for a delete timer adds the full timer to the run, so prefer short timers.
