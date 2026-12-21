# Claude Code startup prompt

Copy and send the following message to Claude Code after opening this repository and connecting GitHub MCP (if available).

---

Read `CLAUDE.md` and `docs/NEXT.md`.

Start the active MineCord roadmap job.

Follow the 12-job roadmap and all usage restrictions strictly. I use Claude Pro, so optimize for substantial implementation rather than tiny tasks.

Use the existing codebase. Do not waste usage auditing unrelated features, rewriting working code, or running Maven/tests.

I run Maven myself whenever I choose.

Use GitHub MCP to update a dedicated feature branch and create a draft PR when connected. Never push directly to `main`, merge, create release tags or publish anything without my explicit approval.

Focus on delivering actual working functionality. Everything user-facing must be independently toggleable.

Start working.

---

## Owner reminders

- Open the extracted `minecord` project folder in Claude Code.
- Connect GitHub MCP before asking Claude to create or update a remote branch or draft PR.
- Review the branch and draft PR yourself.
- Run Maven whenever you choose; report the exact command and result to Claude.
- Do not provide Claude with GitHub credentials or tokens in chat. Use the MCP connection's supported authentication flow.
