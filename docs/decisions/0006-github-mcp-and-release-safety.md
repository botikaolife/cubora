# ADR 0006: GitHub MCP updates and guarded releases

**Status:** accepted

## Context

The owner intends to connect GitHub MCP so Claude Code can update the repository. Routine source updates should be efficient, while direct default-branch writes and accidental public releases must be prevented.

## Decision

1. Once GitHub MCP is connected and the repository identity is confirmed, Claude may create/use a scoped `claude/<job-id>-<short-description>` branch, commit only the active job's changes, push that branch and create/update a DRAFT PR.
2. The standing MCP permission does not include merging, direct default-branch pushes, force pushes, branch deletion, repository settings/secrets/permission changes, deployments, package publication, tag creation or release publication.
3. GitHub Actions are manual-only by default; Claude does not dispatch CI or release workflows without explicit owner instruction.
4. The release workflow is triggered only by `workflow_dispatch`, requires an exact existing version tag and explicit confirmation, verifies tag ancestry against `main`, runs the release build and then publishes the JAR.
5. Pushing a version tag does not trigger a release. The owner creates/pushes release tags and manually dispatches the workflow. Each release requires separate explicit owner approval for the exact version.

## Consequences

Routine development can update GitHub without risking the default branch or publishing incomplete code. Draft PRs provide a review boundary. Release publication remains a deliberate owner action and produces build evidence for the exact release commit.
