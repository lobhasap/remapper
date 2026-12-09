# Remapper

No-root Android app (Kotlin / Jetpack Compose) for the Nothing Phone (3): Essential Key and Moto-style motion gestures feeding one trigger → action mapping table. See `README.md`.

## Agent skills

Matt Pocock's skill set ([aihero.dev/skills](https://www.aihero.dev/skills), source `mattpocock/skills`) is installed for OpenCode at two levels:

### Installation

- **Global (every project, every session):** the 31 stable skills (all of `mattpocock/skills` except the 9 under `skills/in-progress/`) are installed user-level in `~/.agents/skills/` (`C:\Users\lobha\.agents\skills\`), alongside the pre-existing `find-skills`. OpenCode discovers `~/.agents/skills` as a global compatibility source in any directory, and the skills CLI tracks them in `~/.agents/.skill-lock.json`.
  - Update: `npx skills@latest update -g`
  - Add the in-progress skills later (optional): `npx skills@latest add mattpocock/skills -g -a opencode -s chief-of-staff -s loop-me -y` (repeat `-s` per skill)
- **Project (this repo):** all 40 skills in `.agents/skills/`, tracked by the repo-root `skills-lock.json`. Both are gitignored (local install, not app code). Restore on a fresh clone with `npx skills@latest install`, or re-add with `npx skills@latest add mattpocock/skills -a opencode`.
  - Update: `npx skills@latest update -p`

### Slash commands

Skills are not `/commands` in OpenCode, so main-flow wrappers exist in both places (same content; the project copy wins in this repo):

- Global: `~/.config/opencode/commands/<skill>.md` — operable in every project/session
- Project: `.opencode/commands/<skill>.md`

Available: `/ask-matt` (router), `/grill-with-docs`, `/grill-me`, `/prototype`, `/handoff`, `/to-spec`, `/to-tickets`, `/implement`, `/implement-spec`, `/tdd`, `/code-review`, `/pr`, `/retro`, `/setup-matt-pocock-skills`. Each loads the skill of the same name and passes your arguments through. All other installed skills load via `@<skill-id>` mention or the skill tool. To regen after a skills update: `npx skills@latest update -g` and `npx skills@latest update -p`, then re-check the `description:` frontmatter in each command file still matches its `SKILL.md`.

### Issue tracker

Not configured — the per-repo docs setup (`docs/agents/issue-tracker.md` etc.) was deliberately skipped on 2026-12-09. Run `/setup-matt-pocock-skills` in this repo to configure it (GitHub Issues is the natural fit: `origin` is `github.com/lobhasap/remapper`).

### Triage labels

Not configured. See `docs/agents/triage-labels.md` once `/setup-matt-pocock-skills` has run.

### Domain docs

Not configured (no `GLOSSARY.md` / `docs/adr/` yet). `/setup-matt-pocock-skills` defaults to single-context: root `GLOSSARY.md` + `docs/adr/`. See `docs/agents/domain.md` once it has run.
