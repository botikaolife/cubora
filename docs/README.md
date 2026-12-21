# MineCord documentation hub

**Start here:** `NEXT.md` for the one active job, `ROADMAP.md` for the 12-job plan, and `OWNER_GUIDE.md` for the owner-controlled workflow.

## Fast Claude Code workflow

Open the repository root in Claude Code and send `continue`. Claude reads `NEXT.md`, the matching job only, and the relevant code references. It implements one bounded vertical slice and stops. There are 12 meaningful roadmap jobs, not hundreds of micro-packets.

- Pro: one active job per 5-hour rolling window; target no more than roughly 70–75% of current available usage, retaining reserve.
- Free: one small subtask from the active job per rolling window.
- Do not chain jobs or knowingly exceed the account usage limit.
- The 12 jobs reduce coordination overhead; they are not a guarantee that every long-term capability fits into exactly 12 windows.

**The owner controls Maven and local tests.** Claude Code never runs them. The owner may run `cd plugin && mvn -B -q verify` whenever desired and report the result.

## Active documents

| Document | Purpose |
|---|---|
| [NEXT.md](NEXT.md) | The single active job and owner controls |
| [ROADMAP.md](ROADMAP.md) | 12 meaningful jobs grouped into Beta and Major bands |
| [VISION.md](VISION.md) | Product ambition and design principles |
| [SESSION_PROMPT.md](SESSION_PROMPT.md) | Claude Code session and usage protocol |
| [OWNER_GUIDE.md](OWNER_GUIDE.md) | Maven, Claude usage, GitHub MCP and release workflow |
| [GITHUB_WORKFLOW.md](GITHUB_WORKFLOW.md) | GitHub branch/PR rules and guarded release process |
| [STATUS.md](STATUS.md) | Honest implementation and verification summary |
| [FEATURE_CATALOG.md](FEATURE_CATALOG.md) | Module inventory and toggle requirements |
| [FEATURE_AUDIT.md](FEATURE_AUDIT.md) | Earlier implementation evidence; consult selectively |
| [CODE_MAP.md](CODE_MAP.md) | Source locations and implementation recipes |
| [ARCHITECTURE.md](ARCHITECTURE.md) | Runtime boundaries, module lifecycle and shared services |
| [DESIGN_MINECRAFT.md](DESIGN_MINECRAFT.md) | Minecraft command, GUI and message experience |
| [DESIGN_DISCORD.md](DESIGN_DISCORD.md) | Discord commands, embeds, onboarding and permissions |
| [GAMEPLAY.md](GAMEPLAY.md) | Gameplay systems and server-mode composition |
| [BUILD_LOG.md](BUILD_LOG.md) | Owner-reported Maven results only |
| [TEST_CHECKLIST.md](TEST_CHECKLIST.md) | Optional owner-directed checks; never auto-run |
| [MIGRATION_PLAN.md](MIGRATION_PLAN.md) | Config/database/data migration rules |
| [decisions/](decisions/) | Accepted architecture and workflow decisions |

## Source directories

- `plugin/` — active Paper plugin and embedded JDA bot.
- `backend/` and `supabase/` — earlier hosted-platform experiment; parked and not part of the default runtime.
- `docs/archive/` — historical snapshots. Do not load these during normal implementation.
