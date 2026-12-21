# GitHub MCP and safe publishing workflow

This repository is designed for optional GitHub MCP integration. Normal code updates may be automated; merging and publishing remain owner-controlled.

## Allowed routine update after MCP is connected

The owner has authorized this limited standing workflow when the connected repository is confirmed:

1. Read the repository identity, default branch, active branch and current status.
2. Create/use `claude/<job-id>-<short-description>`.
3. Make only the active job's changes and preserve unrelated work.
4. Commit the scoped changes with a factual message.
5. Push only the feature branch.
6. Create or update a DRAFT PR against the default branch.
7. Include an honest summary of behavior, module toggles, permissions, migrations, risks and verification state.

If MCP is unavailable or does not have the required write access, leave local changes intact and report that GitHub synchronization was not completed.

## Never permitted by standing permission

- Push directly to the default branch.
- Merge a PR or enable auto-merge.
- Force-push, delete branches or discard owner changes.
- Change repository visibility, branch protection, secrets, access controls or workflow permissions.
- Dispatch CI/release workflows, deploy or publish packages.
- Create/push version tags or GitHub Releases.

These actions require separate, explicit owner approval. A general request to “update GitHub” is not release approval.

## Recommended repository safeguards

Configure these settings in GitHub as owner actions:

- Protect the default branch and require PRs.
- Require owner review before merge.
- Disable force pushes and deletion on the default branch.
- Restrict who can create releases and publish packages.
- Create a GitHub Environment named `minecord-release` and require maintainer approval for deployments/releases where GitHub plan/settings support it.
- Review GitHub MCP scopes; grant the minimum repository permissions needed for branch/PR updates.
- Keep secrets out of issues, PRs, logs and commit messages.

## CI workflow

`.github/workflows/ci.yml` is `workflow_dispatch` only. It does not poll, run on a timer or automatically run on every push/PR. The owner may manually dispatch it when a remote build/test checkpoint is wanted. Claude must not dispatch it without explicit instruction.

## Release workflow

`.github/workflows/release.yml` is manual-only. It requires a version tag and an explicit confirmation input. It targets the protected `minecord-release` environment, checks that the tag points to a commit reachable from `main`, builds/verifies the plugin, then creates the GitHub Release with the JAR. Configure required environment reviewers in GitHub as an additional approval gate.

Pushing a `v*` tag alone does not publish anything. Claude must never create a release tag during normal feature development. Before release, the owner must explicitly approve the exact version, for example:

```text
RELEASE APPROVED: v1.2.3
```

This approval applies only to that version and does not authorize future releases. Claude may prepare the release notes and checklist. The owner creates/pushes the reviewed tag and manually dispatches the workflow; Claude does not publish autonomously.

## Release review checklist

- The intended changes are merged to the default branch and the exact commit is known.
- The draft PR has been reviewed and merged by the owner.
- Database/config migrations and backup/rollback instructions have been reviewed.
- Local Maven or manually dispatched CI evidence is available as required.
- Relevant live Paper/Discord behavior has been checked where the risk warrants it.
- The version/tag, release notes, JAR and known limitations have been reviewed.
- The manual release workflow is dispatched with explicit confirmation.
