#!/usr/bin/env python3
"""Save pictures of how the bot's command responses look in Discord.

The test bot runs each command in the test server, and headless Chrome draws the responses.
Pictures and message data go to target/screenshots/. Setup and limits: docs/smoke-test.md
"""
import argparse
import html
import json
import os
import re
import shutil
import subprocess
import sys
import webbrowser
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "target" / "screenshots"
REPORT = ROOT / "target" / "failsafe-reports" / "TEST-dev.zawarudo.holo.core.command.DiscordSmokeIT.xml"
DRAW = "src/test/java/dev/zawarudo/holo/core/command/MessageScreenshot.java"
OVERVIEW = """<!DOCTYPE html>
<html lang="en">
<meta charset="utf-8">
<title>Command screenshots</title>
<style>
  body { margin: 40px 48px; background: #121214; color: #fbfbfb; font-family: "gg sans", "Noto Sans", sans-serif; }
  h2 { margin: 48px 0 14px; font-size: 24px; }
  h2:first-of-type { margin-top: 0; }
  /* At most three columns, and fewer in a narrow window */
  div { display: grid; grid-template-columns: repeat(auto-fill, minmax(max(380px, (100% - 56px) / 3), 1fr)); gap: 28px; align-items: start; }
  figure { margin: 0; }
  /* Looks like the message box the command was typed into */
  figcaption { margin-bottom: 10px; padding: 11px 16px; border: 1px solid #2e2f35; border-radius: 8px; background: #222327; overflow-wrap: anywhere; }
  img { display: block; width: 100%; border-radius: 8px; }
</style>
"""


def run_commands(commands: list[str]) -> list[str]:
    """Let the test bot run the commands and save the responses' data. Return what went wrong."""
    REPORT.unlink(missing_ok=True)
    # The commands go through the environment because Windows would change characters such as < and % in an argument
    # The bot's default prefix replaces the one in .env, so the pictures look the same on every computer
    result = subprocess.run(
        [shutil.which("mvn"), "-B", "test-compile", "failsafe:integration-test", "-Dit.test=DiscordSmokeIT#screenshot"],
        cwd=ROOT, env={**os.environ, "DEFAULT_PREFIX": "<", "SCREENSHOT_COMMANDS": "\n".join(commands)},
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
    if not REPORT.exists():
        return ["The test bot did not run:\n" + "\n".join(result.stdout.splitlines()[-30:])]
    # Keep the message of each problem, without the stack trace and JUnit's class names
    return [re.sub(r"org\.opentest4j\.\w+: ?", "", (e.text or e.tag).split("\n\tat ")[0]).strip()
            for e in ET.parse(REPORT).iter() if e.tag in ("failure", "error", "skipped")]


def draw(everything: bool) -> bool:
    """Draw the saved messages that have no up-to-date picture yet, or all of them."""
    def outdated(data: Path) -> bool:
        png = data.with_suffix(".png")
        return not png.exists() or png.stat().st_mtime < data.stat().st_mtime

    messages = [str(data) for data in sorted(OUT.glob("*.json")) if everything or outdated(data)]
    return not messages or subprocess.run(["java", DRAW, *messages], cwd=ROOT).returncode == 0


def open_overview() -> None:
    """Show all pictures in the browser, grouped by command and newest first."""
    groups: dict[str, list[str]] = {}
    for data in sorted(OUT.glob("*.json"), key=lambda p: p.stat().st_mtime, reverse=True):
        if data.with_suffix(".png").exists():
            message = json.loads(data.read_text(encoding="utf-8"))
            typed = html.escape(message["_prefix"] + message["_command"])
            groups.setdefault(message["_command"].split()[0], []).append(
                f'<figure><figcaption>{typed}</figcaption><img src="{data.stem}.png" alt="Response"></figure>')
    if not groups:
        print("No pictures to show yet")
        return
    page = OUT / "index.html"
    page.write_text(OVERVIEW + "".join(
        f"<h2>{html.escape(command)}</h2><div>{''.join(figures)}</div>" for command, figures in groups.items()), encoding="utf-8")
    webbrowser.open(page.as_uri())


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("commands", nargs="*", metavar="COMMAND", help='a command without the prefix, such as whois or "8ball will it work"')
    parser.add_argument("--redraw", action="store_true", help="draw every saved message again, for example after a change to discord-message.html")
    parser.add_argument("--open", action="store_true", help="show all pictures in the browser, grouped by command")
    args = parser.parse_args()
    if not args.commands and not args.redraw and not args.open:
        parser.error("name at least one command, or use --redraw or --open")
    for tool in ("mvn", "java"):
        if not shutil.which(tool):
            parser.error(f"{tool} is not on the PATH")

    problems = run_commands(args.commands) if args.commands else []
    drawn = draw(args.redraw)
    if args.open:
        open_overview()
    for problem in problems:
        print(problem, file=sys.stderr)
    return 0 if drawn and not problems else 1


if __name__ == "__main__":
    sys.exit(main())
